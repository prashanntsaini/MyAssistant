// Self-test for public sign-up, the global daily cap and the privacy pages.
const { spawn } = require('child_process');
const assert = require('assert');

(async () => {
  const OWNER = 'o'.repeat(32);
  const env = {
    ...process.env, PORT: '18098', APP_TOKEN: OWNER, GEMINI_API_KEYS: 'g-ok',
    PUBLIC_SIGNUP: 'on', FREE_DAILY_LIMIT: '2', SIGNUP_PER_IP_PER_DAY: '3', GLOBAL_DAILY_LIMIT: '3',
    RATE_PER_MINUTE: '1000', SUPPORT_EMAIL: 'help@example.com', GEMINI_BASE_URL: 'http://127.0.0.1:1',
  };
  const proxy = spawn('node', ['server.js'], { env, stdio: 'inherit' });
  await new Promise((r) => setTimeout(r, 700));
  const url = 'http://127.0.0.1:18098';
  const signup = (device) => fetch(url + '/signup', { method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ device }) });
  try {
    const a = await signup('device-aaaaaaaaaaaaaaaa');
    assert.strictEqual(a.status, 200);
    const ja = await a.json();
    assert.ok(ja.token.startsWith('ma1.') && ja.daily_limit === 2);

    // the same phone gets the same user id
    const again = await (await signup('device-aaaaaaaaaaaaaaaa')).json();
    const idOf = (t) => JSON.parse(Buffer.from(t.split('.')[1], 'base64url').toString()).i;
    assert.strictEqual(idOf(again.token), idOf(ja.token));

    assert.strictEqual((await signup('short')).status, 400);                       // bad device id
    const rb = await signup('device-bbbbbbbbbbbbbbbb');                            // 2nd new phone from this address
    assert.strictEqual(rb.status, 200);
    const tokenB = (await rb.json()).token;
    assert.strictEqual((await signup('device-cccccccccccccccc')).status, 200);     // 3rd new phone
    assert.strictEqual((await signup('device-aaaaaaaaaaaaaaaa')).status, 200);     // a known phone is never refused
    assert.strictEqual((await signup('device-dddddddddddddddd')).status, 429);     // 4th new phone: over the per-address cap

    // the free token works, Claude and voice are off, and the per-user daily limit holds
    const me = await (await fetch(url + '/me', { headers: { authorization: 'Bearer ' + ja.token } })).json();
    assert.strictEqual(me.claude, false);
    assert.strictEqual(me.voice, false);
    const claude = await fetch(url + '/v1/messages', { method: 'POST', headers: { authorization: 'Bearer ' + ja.token, 'content-type': 'application/json' }, body: '{}' });
    assert.strictEqual(claude.status, 403);

    // per-user daily limit (2) and the global cap (3 for all users together)
    const call = (t) => fetch(url + '/openai/gemini/chat/completions', { method: 'POST', headers: { authorization: 'Bearer ' + t, 'content-type': 'application/json' }, body: '{}' });
    // The upstream is dead on purpose, so judge by the server's own message, not only the status.
    const msg = async (t) => JSON.stringify(await (await call(t)).json().catch(() => ({})));
    assert.ok(!(await msg(ja.token)).includes('used up'));
    assert.ok(!(await msg(ja.token)).includes('used up'));
    assert.ok((await msg(ja.token)).includes('used up'), 'user A is over their own limit');
    assert.ok(!(await msg(tokenB)).includes('full for today'));                    // global use is now 3
    assert.ok((await msg(tokenB)).includes('full for today'), 'global cap stops everybody');

    // public pages
    const priv = await (await fetch(url + '/privacy')).text();
    assert.ok(priv.includes('Privacy Policy') && priv.includes('help@example.com'));
    assert.strictEqual((await fetch(url + '/terms')).status, 200);
    console.log('PASS test-signup');
  } catch (e) {
    console.error('FAIL', e.message);
    process.exitCode = 1;
  } finally {
    proxy.kill();
  }
})();
