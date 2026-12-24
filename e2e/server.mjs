/**
 * Serves the built test copy, the way web.notes.casa serves the real one: a
 * path that isn't a file gets index.html, so the app's own router handles it.
 * A missing script stays a 404, or it would arrive as HTML and fail confusingly.
 *
 *   node e2e/server.mjs <folder> <port>
 */
import { createReadStream, existsSync, statSync } from 'node:fs';
import { createServer } from 'node:http';
import { extname, join, normalize, resolve, sep } from 'node:path';

const [, , folder, port] = process.argv;
const root = resolve(folder);
const TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json',
  '.webmanifest': 'application/manifest+json',
  '.wasm': 'application/wasm',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.ttf': 'font/ttf',
  '.woff2': 'font/woff2',
};

if (!existsSync(join(root, 'index.html'))) {
  console.error(`${root} has no index.html. Run \`npm run test:web:build\` first.`);
  process.exit(1);
}

createServer((req, res) => {
  const path = normalize(decodeURIComponent(new URL(req.url, 'http://x').pathname));
  let file = join(root, path);
  if (file !== root && !file.startsWith(root + sep)) return res.writeHead(403).end();
  if (!existsSync(file) || !statSync(file).isFile()) {
    if (extname(path)) return res.writeHead(404).end();
    file = join(root, 'index.html');
  }
  res.writeHead(200, {
    'content-type': TYPES[extname(file)] ?? 'application/octet-stream',
    'cache-control': 'no-cache',
  });
  createReadStream(file).pipe(res);
}).listen(Number(port), '127.0.0.1');
