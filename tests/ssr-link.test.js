import assert from 'node:assert/strict';
import { chmod, mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import test from 'node:test';
import { build } from 'vite';
import hx4s from '../vite/dist/index.js';

const root = path.resolve(fileURLToPath(new URL('..', import.meta.url)));
const named = (plugins, name) => plugins.flat(Infinity).filter((plugin) => plugin?.name === name);

/** Builds a server entry with ssrLink: "server". A stand-in for sbt logs its arguments and prints the directory with the given link output */
async function buildServer(linkOutput) {
  const fixture = await mkdtemp(path.join(root, 'tests', '.ssr-link-'));
  const previousPath = process.env.PATH;
  try {
    const output = path.join(fixture, 'server-opt');
    const bin = path.join(fixture, 'bin');
    await mkdir(output);
    await mkdir(bin);
    for (const [name, source] of Object.entries(linkOutput)) await writeFile(path.join(output, name), source);
    const log = path.join(fixture, 'sbt.log');
    await writeFile(path.join(bin, 'sbt'), `#!/bin/sh\necho "$*" >> '${log}'\necho '${output}'\n`);
    await chmod(path.join(bin, 'sbt'), 0o755);
    await writeFile(path.join(bin, 'sbt.bat'), `@echo %* >> "${log}"\r\n@echo ${output}\r\n`);
    process.env.PATH = `${bin}${path.delimiter}${previousPath}`;
    await writeFile(path.join(fixture, 'entry.js'), "export { page } from 'scalajs:server.js';\n");
    const plugins = hx4s({ mode: 'production', sbt: { cwd: fixture }, client: { ssrLink: 'server' } });
    const result = await build({
      configFile: false,
      root: fixture,
      logLevel: 'silent',
      plugins: named(plugins, 'scalajs:sbt-scalajs-plugin'),
      build: { ssr: path.join(fixture, 'entry.js'), write: false },
    });
    return { code: result.output.map((chunk) => chunk.code ?? '').join('\n'), sbt: await readFile(log, 'utf8') };
  } finally {
    process.env.PATH = previousPath;
    await rm(fixture, { recursive: true, force: true });
  }
}

test('ssrLink: "server" registers only the server Scala.js project and no client alias', () => {
  const plugins = hx4s({ mode: 'production', client: { ssrLink: 'server' } });
  assert.equal(named(plugins, 'scalajs:sbt-scalajs-plugin').length, 1);
  assert.equal(named(plugins, 'hx4s:client-alias').length, 0);
  assert.ok(plugins.flat(Infinity).some((plugin) => plugin?.name?.startsWith('honox')), 'includes the honox() plugins');
});

test('ssrLink: "server" does not change the client build', () => {
  const plugins = hx4s({ mode: 'client', client: { ssrLink: 'server', projectID: 'islands' } });
  assert.equal(named(plugins, 'scalajs:sbt-scalajs-plugin').length, 1);
  assert.equal(named(plugins, 'hx4s:client-build').length, 1);
});

test('ssrLink: "server" links only the server project', async () => {
  const { code, sbt } = await buildServer({ 'server.js': 'export const page = () => "linked page";\n' });
  assert.match(code, /linked page/);
  assert.match(sbt, /server\/fullLinkJSOutput/);
  assert.doesNotMatch(sbt, /client\//);
});

test('ssrLink: "server" fails when an island is missing from the server link output', async () => {
  await assert.rejects(
    buildServer({ 'server.js': 'import { Probe } from "scalajs:island.js";\nexport const page = () => Probe;\n' }),
    /scalajs:island\.js is not in the link output of server .*hx4sLinkClientInServer/s,
  );
});
