// Realtime voice relay: phone <-> this server <-> Gemini Live API (WebSocket). No npm dependencies.
//
// The phone connects to  wss://YOUR-SERVER/live  with the same  Authorization: Bearer <token>  it uses for
// everything else. The server opens the upstream WebSocket with one of its own Gemini keys (switching keys
// like the chat routes do) and passes messages both ways, so the phone never holds a key.
//
// Needs Node 22+ (global WebSocket client). The server side of the WebSocket (handshake and frames) is
// written here, because the server is dependency-free.
//
// Environment (all optional):
//   LIVE_UPSTREAM_URL   default wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent
//   LIVE_MAX_SECONDS    longest session, default 900 (15 minutes)
//   LIVE_COST_PER_MINUTE how many "requests" one minute of live talk costs a personal token, default 1
//   LIVE_MAX_MESSAGE_BYTES biggest single message from the phone (screen pictures), default 2 MB

const crypto = require('crypto');

const UPSTREAM_URL = process.env.LIVE_UPSTREAM_URL ||
  'wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent';
const MAX_SECONDS = Number(process.env.LIVE_MAX_SECONDS || 900);
const COST_PER_MINUTE = Math.max(0, Number(process.env.LIVE_COST_PER_MINUTE || 1));
const MAX_MESSAGE_BYTES = Number(process.env.LIVE_MAX_MESSAGE_BYTES || 2 * 1024 * 1024);
const CONNECT_TIMEOUT_MS = 12_000;
const GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';

// ---------------------------------------------------------------- tiny WebSocket server side

/** Frame to send to the phone (server frames are never masked). */
function encodeFrame(opcode, payload) {
  const len = payload.length;
  let head;
  if (len < 126) {
    head = Buffer.from([0x80 | opcode, len]);
  } else if (len < 65536) {
    head = Buffer.alloc(4);
    head[0] = 0x80 | opcode; head[1] = 126; head.writeUInt16BE(len, 2);
  } else {
    head = Buffer.alloc(10);
    head[0] = 0x80 | opcode; head[1] = 127; head.writeBigUInt64BE(BigInt(len), 2);
  }
  return Buffer.concat([head, payload]);
}

/**
 * Reads frames the phone sends (always masked). Calls onMessage(isText, buffer), onPing(buffer), onClose(code).
 * Returns { push(chunk) }. Throws on a protocol error or a message over the size limit.
 */
function makeFrameReader({ onMessage, onPing, onClose, maxBytes }) {
  let buf = Buffer.alloc(0);
  let fragments = [];
  let fragmentSize = 0;
  let fragmentText = false;
  return {
    push(chunk) {
      buf = buf.length ? Buffer.concat([buf, chunk]) : chunk;
      for (;;) {
        if (buf.length < 2) return;
        const fin = (buf[0] & 0x80) !== 0;
        const opcode = buf[0] & 0x0f;
        const masked = (buf[1] & 0x80) !== 0;
        let len = buf[1] & 0x7f;
        let offset = 2;
        if (len === 126) {
          if (buf.length < 4) return;
          len = buf.readUInt16BE(2); offset = 4;
        } else if (len === 127) {
          if (buf.length < 10) return;
          const big = buf.readBigUInt64BE(2);
          if (big > BigInt(maxBytes)) throw new Error('message too large');
          len = Number(big); offset = 10;
        }
        if (!masked) throw new Error('client frame is not masked');
        if (len > maxBytes) throw new Error('message too large');
        if (buf.length < offset + 4 + len) return;
        const mask = buf.subarray(offset, offset + 4);
        const data = Buffer.from(buf.subarray(offset + 4, offset + 4 + len));
        for (let i = 0; i < data.length; i++) data[i] ^= mask[i & 3];
        buf = buf.subarray(offset + 4 + len);

        if (opcode === 0x8) { onClose(data.length >= 2 ? data.readUInt16BE(0) : 1005); return; }
        if (opcode === 0x9) { onPing(data); continue; }
        if (opcode === 0xa) continue;
        if (opcode === 0x1 || opcode === 0x2) {
          fragments = [data]; fragmentSize = data.length; fragmentText = opcode === 0x1;
        } else if (opcode === 0x0) {
          fragments.push(data); fragmentSize += data.length;
          if (fragmentSize > maxBytes) throw new Error('message too large');
        } else {
          throw new Error('unknown opcode');
        }
        if (fin) {
          const whole = fragments.length === 1 ? fragments[0] : Buffer.concat(fragments);
          fragments = []; fragmentSize = 0;
          onMessage(fragmentText, whole);
        }
      }
    },
  };
}

// ---------------------------------------------------------------- upstream (Gemini)

/** Opens one upstream socket with this key. Resolves with the socket once open, rejects on failure. */
function openUpstream(key) {
  return new Promise((resolve, reject) => {
    if (typeof WebSocket === 'undefined') {
      reject(Object.assign(new Error('This server needs Node 22 or newer for realtime voice.'), { fatal: true }));
      return;
    }
    let done = false;
    const sep = UPSTREAM_URL.includes('?') ? '&' : '?';
    const ws = new WebSocket(`${UPSTREAM_URL}${sep}key=${encodeURIComponent(key)}`);
    ws.binaryType = 'arraybuffer';
    const timer = setTimeout(() => fail(new Error('timed out')), CONNECT_TIMEOUT_MS);
    function fail(err) {
      if (done) return;
      done = true;
      clearTimeout(timer);
      try { ws.close(); } catch (e) { /* ignore */ }
      reject(err);
    }
    ws.addEventListener('open', () => {
      if (done) return;
      done = true;
      clearTimeout(timer);
      resolve(ws);
    });
    ws.addEventListener('error', () => fail(new Error('could not connect')));
    ws.addEventListener('close', () => fail(new Error('closed before open')));
  });
}

// ---------------------------------------------------------------- the relay

/**
 * deps: { identify(req), charge(who), pool (KeyPool for Gemini), failedTooOften(ip), noteFail(ip), limited(ip), log }
 * Hooks into server.on('upgrade').
 */
function attachLive(server, deps) {
  const { identify, charge, pool, failedTooOften, noteFail, limited } = deps;
  const active = new Set();

  function reject(socket, status, message, extra = {}) {
    const body = JSON.stringify({ error: { message } });
    const lines = [`HTTP/1.1 ${status} ${status === 401 ? 'Unauthorized' : status === 429 ? 'Too Many Requests' : status === 403 ? 'Forbidden' : 'Error'}`,
      'Content-Type: application/json', `Content-Length: ${Buffer.byteLength(body)}`, 'Connection: close'];
    for (const [k, v] of Object.entries(extra)) lines.push(`${k}: ${v}`);
    socket.end(lines.join('\r\n') + '\r\n\r\n' + body);
  }

  server.on('upgrade', async (req, socket) => {
    socket.on('error', () => {});
    try {
      const path = (req.url || '').split('?')[0];
      if (path !== '/live') return reject(socket, 404, 'Not found');
      const ip = (req.headers['x-forwarded-for'] || req.socket.remoteAddress || 'unknown').toString().split(',')[0].trim();
      if (failedTooOften(ip)) return reject(socket, 429, 'Too many wrong attempts. Wait one minute.', { 'Retry-After': '60' });
      if (limited(ip)) return reject(socket, 429, 'Too many requests, slow down');
      const who = identify(req);
      if (!who) { noteFail(ip); return reject(socket, 401, 'The token is wrong or empty. Enter your token in the app under Settings > Server.'); }
      if (who.blocked) return reject(socket, 403, 'Your access has been blocked.');
      const clientKey = req.headers['sec-websocket-key'];
      if (!clientKey || (req.headers['upgrade'] || '').toLowerCase() !== 'websocket') return reject(socket, 400, 'WebSocket upgrade required');
      const no = charge(who);
      if (no) return reject(socket, no.status, no.message, no.retry ? { 'Retry-After': String(no.retry) } : {});

      // Connect upstream first, so a dead key can be swapped before the phone is told "connected".
      const tried = new Set();
      let upstream = null;
      let entry = null;
      let sawRealError = null;
      while (!upstream) {
        entry = pool.pick(tried);
        if (!entry) break;
        tried.add(entry);
        try {
          upstream = await openUpstream(entry.key);
        } catch (e) {
          sawRealError = e;
          if (e.fatal) return reject(socket, 503, e.message);
          pool.rest(entry, 30_000, 'live connect failed');
          if (tried.size >= 3) break;
        }
      }
      if (!upstream) {
        if (pool.size === 0) return reject(socket, 503, 'No Gemini key is set on the server.');
        const wait = pool.waitSeconds() || 30;
        return reject(socket, 429, `Realtime voice is busy (${sawRealError ? sawRealError.message : 'all keys resting'}). Try again in ${wait}s.`, { 'Retry-After': String(wait) });
      }
      if (socket.destroyed) { try { upstream.close(); } catch (e) { /* ignore */ } return; }

      const accept = crypto.createHash('sha1').update(clientKey + GUID).digest('base64');
      socket.write(['HTTP/1.1 101 Switching Protocols', 'Upgrade: websocket', 'Connection: Upgrade', `Sec-WebSocket-Accept: ${accept}`, '', ''].join('\r\n'));
      socket.setNoDelay(true);
      pool.success(entry);

      let closed = false;
      let setupSeen = false;
      const session = { who };
      active.add(session);
      const sendClose = (code, reason) => {
        if (socket.destroyed) return;
        const r = Buffer.from(String(reason || '').slice(0, 100));
        const payload = Buffer.alloc(2 + r.length);
        payload.writeUInt16BE(code, 0); r.copy(payload, 2);
        socket.write(encodeFrame(0x8, payload));
        socket.end();
      };
      const finish = (code, reason) => {
        if (closed) return;
        closed = true;
        clearInterval(meter);
        clearTimeout(limit);
        active.delete(session);
        try { upstream.close(); } catch (e) { /* ignore */ }
        sendClose(code, reason);
      };

      // Time cost and the hard time limit.
      let minutes = 0;
      const meter = setInterval(() => {
        minutes += 1;
        for (let i = 0; i < COST_PER_MINUTE; i++) {
          const stop = charge(who);
          if (stop) return finish(1008, 'Daily limit reached');
        }
      }, 60_000);
      const limit = setTimeout(() => finish(1000, "Session time ended"), MAX_SECONDS * 1000);

      // Phone -> Gemini
      const reader = makeFrameReader({
        maxBytes: MAX_MESSAGE_BYTES,
        onMessage: (isText, data) => {
          if (closed) return;
          if (!setupSeen) {
            // The first message must be the setup with a Gemini model. Nothing else may open a session.
            let ok = false;
            try {
              const first = JSON.parse(data.toString('utf8'));
              ok = !!(first && first.setup && /^models\/gemini[-\w.]*$/.test(String(first.setup.model || '')));
            } catch (e) { ok = false; }
            if (!ok) return finish(1008, 'First message must be a Gemini setup');
            setupSeen = true;
          }
          try { upstream.send(isText ? data.toString('utf8') : data); } catch (e) { finish(1011, 'Upstream send failed'); }
        },
        onPing: (data) => { if (!socket.destroyed) socket.write(encodeFrame(0xa, data)); },
        onClose: () => finish(1000, 'bye'),
      });
      socket.on('data', (chunk) => {
        try { reader.push(chunk); } catch (e) { finish(1009, e.message); }
      });
      socket.on('close', () => finish(1000, 'gone'));

      // Gemini -> phone
      upstream.addEventListener('message', (event) => {
        if (closed || socket.destroyed) return;
        const d = event.data;
        if (typeof d === 'string') socket.write(encodeFrame(0x1, Buffer.from(d, 'utf8')));
        else socket.write(encodeFrame(0x2, Buffer.from(d)));
      });
      upstream.addEventListener('close', (event) => {
        const reason = String(event.reason || '');
        const text = reason.toLowerCase();
        if (/quota|exhausted|rate/.test(text)) pool.rest(entry, /per ?day|daily/.test(text) ? 6 * 3600_000 : 60_000, 'live quota');
        else if (/api key|permission|denied|invalid/.test(text)) pool.rest(entry, 12 * 3600_000, 'live key rejected');
        finish(event.code && event.code >= 1000 && event.code < 5000 && event.code !== 1005 && event.code !== 1006 ? event.code : 1011, reason || 'Upstream closed');
      });
      upstream.addEventListener('error', () => finish(1011, 'Upstream error'));
    } catch (e) {
      console.error('live relay error:', e && e.message);
      try { reject(socket, 500, 'Server error'); } catch (err) { /* ignore */ }
    }
  });

  return { activeCount: () => active.size };
}

module.exports = { attachLive, encodeFrame, makeFrameReader };
