import assert from 'node:assert/strict';
import test from 'node:test';
import { createServer } from 'vite';

test('Vite serves a generated Scala.js route through the HonoX Node adapter', async t => {
  const server = await createServer({ server: { host: '127.0.0.1', port: 0, hmr: false } });
  t.after(() => server.close());
  await server.listen();
  const { port } = server.httpServer.address();
  const response = await fetch(`http://127.0.0.1:${port}/api/notes/2`);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { id: '2', text: 'Return the book' });
});
