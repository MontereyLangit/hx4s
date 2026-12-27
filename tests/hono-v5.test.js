import assert from 'node:assert/strict';
import test from 'node:test';
import { Hono } from 'hono';
import { getSignedCookie, setSignedCookie } from 'hono/cookie';

test('strict routing, optional parameters and wildcard middleware order', async () => {
  const calls = [];
  const app = new Hono();
  app.use('/items/*', async (_, next) => {
    calls.push('before');
    await next();
    calls.push('after');
  });
  app.get('/items/:id?', c => {
    calls.push('handler');
    return c.text(c.req.param('id') ?? 'list');
  });
  for (const [path, body] of [['/items', 'list'], ['/items/42', '42']]) {
    assert.equal(await (await app.request(path)).text(), body);
    assert.deepEqual(calls.splice(0), ['before', 'handler', 'after']);
  }
  for (const path of ['/items/', '/items/42/', '/items/42/details']) {
    assert.equal((await app.request(path)).status, 404);
    assert.deepEqual(calls.splice(0), ['before', 'after']);
  }
});

test('onError receives serialization errors and wraps non-Error throws', async () => {
  const app = new Hono();
  const errors = [];
  app.onError((error, c) => {
    errors.push(error);
    return c.text('failed', 500);
  });
  app.get('/json', c => c.json(undefined));
  app.get('/throw', () => { throw 'failure'; });
  for (const path of ['/json', '/throw']) {
    assert.equal((await app.request(path)).status, 500);
  }
  assert.ok(errors[0] instanceof TypeError);
  assert.ok(errors[1] instanceof Error);
  assert.equal(errors[1].cause, 'failure');
});

test('only a valid v5 session cookie authenticates', async () => {
  const secret = 'test-secret';
  const app = new Hono();
  app.get('/login', async c => {
    await setSignedCookie(c, 'session', 'alice', secret);
    return c.text('ok');
  });
  app.get('/', async c => {
    const user = await getSignedCookie(c, secret, 'session');
    return user ? c.text(user) : c.text('unauthorized', 401);
  });
  const read = cookie => app.request('/', { headers: { cookie } });
  // Generated with Hono 4.13.18 generateSignedCookie('session', 'alice', secret).
  const legacy = 'session=alice.teU34x4eNJ99E7xvQqM83G4jaRellKUK703d9GvY%2Bx8%3D';
  assert.equal((await read(legacy)).status, 401);
  const cookie = (await app.request('/login')).headers.get('set-cookie').split(';')[0];
  assert.equal(await (await read(cookie)).text(), 'alice');
  assert.equal((await read(cookie.replace('alice', 'bob'))).status, 401);
});
