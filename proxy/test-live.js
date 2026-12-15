// Local self-test of the realtime relay (live.js): a fake Gemini Live server, the real server, a WebSocket client.
// Run: node test-live.js   (Node 22+)
const { spawn } = require('child_process');
const http = require('http');
const crypto = require('crypto');
const assert = require('assert');
const { encodeFrame, makeFrameReader } = require('./live');

const GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';
const received = [];
const keysSeen = [];

// Fake Gemini: accepts a socket, answers setup with setupComplete (as a BINARY frame, like the real one), echoes the rest.
const fake = http.createServer((req, res) => { res.writeHead(404); res.end(); });
fake.on('upgrade', (req, socket) => {
  const key = new URL(req.url, 'http://x').searchParams.get('key');
  keysSeen.push(key);
  if (key === 'bad-key') { socket.end('HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n'); return; }
  const accept = crypto.createHash('sha1').update(req.headers['sec-websocket-key'] + GUID).digest('base64');
  socket.write(`HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ${accept}\r\n\r\n`);
  const reader = makeFrameReader({
    maxBytes: 10 * 1024 * 1024,
    onMessage: (isText, data) => {
      const text = data.toString('utf8');
      received.push(text);
      const msg = JSON.parse(text);
      if (msg.setup) socket.write(encodeFrame(0x2, Buffer.from(JSON.stringify({ setupComplete: {} }))));
      else socket.write(encodeFrame(0x1, Buffer.from(JSON.stringify({ echo: msg }))));
    },
    onPing: () => {}, onClose: () => socket.end(),
  });
  socket.on('data', (c) => reader.push(c));
  socket.on('error', () => {});
});

fake.listen(0, async () => {
  const TOKEN = 'y'.repeat(32);
  const env = {
    ...process.env, PORT: '18098', APP_TOKEN: TOKEN, GEMINI_API_KEYS: 'bad-key,good-key',
    LIVE_UPSTREAM_URL: `ws://127.0.0.1:${fake.address().port}/ws`, LIVE_MAX_MESSAGE_BYTES: '300000', RATE_PER_MINUTE: '1000',
    DEFAULT_DAILY_LIMIT: '2',
  };
  const proxy = spawn('node', ['server.js'], { env, stdio: 'inherit' });
  await new Promise((r) => setTimeout(r, 700));
  const open = (token, path = '/live') => new Promise((resolve) => {
    const ws = new WebSocket(`ws://127.0.0.1:18098${path}`, { headers: token ? { authorization: 'Bearer ' + token } : {} });
    ws.binaryType = 'arraybuffer';
    const inbox = [];
    ws.onopen = () => resolve({ ws, inbox, ok: true });
    ws.onerror = () => resolve({ ok: false });
    ws.onmessage = (e) => inbox.push(typeof e.data === 'string' ? e.data : Buffer.from(e.data).toString('utf8'));
  });
  const waitFor = async (fn, ms = 3000) => { const t = Date.now(); while (Date.now() - t < ms) { if (fn()) return; await new Promise((r) => setTimeout(r, 20)); } throw new Error('timed out waiting'); };
  try {
    // No token or wrong token: refused.
    assert.equal((await open(null)).ok, false, 'no token must be refused');
    assert.equal((await open('wrong')).ok, false, 'wrong token must be refused');
    assert.equal((await open(TOKEN, '/other')).ok, false, 'other paths are not websockets');

    // Good session: the bad key is skipped, setup goes through, audio message is relayed both ways.
    const s = await open(TOKEN);
    assert.ok(s.ok, 'owner can connect');
    assert.ok(keysSeen.includes('bad-key') && keysSeen.includes('good-key'), 'dead key tried, then good key used: ' + keysSeen);
    s.ws.send(JSON.stringify({ setup: { model: 'models/gemini-test-native-audio' } }));
    await waitFor(() => s.inbox.some((m) => m.includes('setupComplete')));
    const big = 'A'.repeat(200000);
    s.ws.send(JSON.stringify({ realtimeInput: { video: { data: big, mimeType: 'image/jpeg' } } }));
    await waitFor(() => s.inbox.some((m) => m.includes('echo') && m.length > 190000));
    assert.equal(received.length, 2);
    s.ws.close();

    // The first message must be a Gemini setup: anything else closes the session.
    const t = await open(TOKEN);
    const closed = new Promise((r) => { t.ws.onclose = (e) => r(e.code); });
    t.ws.send(JSON.stringify({ clientContent: { turns: [] } }));
    assert.equal(await closed, 1008);
    const t2 = await open(TOKEN);
    const closed2 = new Promise((r) => { t2.ws.onclose = (e) => r(e.code); });
    t2.ws.send(JSON.stringify({ setup: { model: 'models/other-vendor' } }));
    assert.equal(await closed2, 1008);

    // Too-big messages close the session instead of filling memory.
    const u = await open(TOKEN);
    const closed3 = new Promise((r) => { u.ws.onclose = (e) => r(e.code); });
    u.ws.send(JSON.stringify({ setup: { model: 'models/gemini-x' } }));
    await waitFor(() => u.inbox.length > 0);
    u.ws.send('B'.repeat(400000));
    assert.equal(await closed3, 1009);

    console.log('ALL LIVE TESTS PASSED');
  } catch (e) {
    console.error('LIVE TEST FAILED:', e);
    process.exitCode = 1;
  } finally {
    proxy.kill();
    fake.close();
    setTimeout(() => process.exit(process.exitCode || 0), 100);
  }
});
