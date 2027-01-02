import { createServer } from 'node:http';
import { once } from 'node:events';
import { presign, type Presign } from '../supabase/functions/images/sigv4';
import type { Page } from './fixtures';

// Dev function settings: endpoint http://host.docker.internal:8194, bucket
// pictures, region auto, access key local, secret key test-only.
const origin = 'http://host.docker.internal:8194';
export async function imageStore() {
  const files = new Map<string, Buffer>();
  const puts: string[] = [];
  const damaged = new Set<string>();
  const server = createServer(async (req, res) => {
    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('Access-Control-Allow-Headers', 'content-type');
    res.setHeader('Access-Control-Allow-Methods', 'PUT, GET, OPTIONS');
    if (req.method === 'OPTIONS') return res.writeHead(204).end();
    const url = new URL(req.url!, origin);
    const stamp = url.searchParams.get('X-Amz-Date') ?? '';
    const now = new Date(stamp.replace(/^(....)(..)(..)T(..)(..)(..)Z$/, '$1-$2-$3T$4:$5:$6Z'));
    if (!(Math.abs(Date.now() - now.getTime()) < 600000)) return res.writeHead(403).end();
    const method = req.method as Presign['method'];
    const signed = await presign({
      method, url: origin + url.pathname, region: 'auto', accessKey: 'local', secretKey: 'test-only',
      now, seconds: 600, headers: method === 'PUT' ? {
        'content-length': String(req.headers['content-length']), 'content-type': String(req.headers['content-type']),
      } : undefined,
    });
    if (signed !== url.href) return res.writeHead(403).end();
    const id = url.pathname.split('/').pop()!;
    if (method === 'PUT') {
      const chunks = [];
      for await (const chunk of req) chunks.push(chunk);
      files.set(id, Buffer.concat(chunks));
      puts.push(id);
      return res.end();
    }
    if (method === 'DELETE') return void res.end(files.delete(id) ? 'removed' : '');
    const file = files.get(id);
    if (!file) return res.writeHead(404).end();
    if (method === 'HEAD') return res.writeHead(200, { 'content-length': file.length }).end();
    if (damaged.has(id)) return res.end(file.subarray(0, 12));
    return res.end(file);
  });
  server.listen(8194);
  await once(server, 'listening');
  return { files, puts, damaged, close: () => { server.close(); server.closeAllConnections(); } };
}

// Keep the signed host for Docker. Substitute only the transport address
// delivered to the browser, so the fixture still refuses non-local requests.
export async function localLinks(page: Page) {
  await page.route('**/functions/v1/images', async route => {
    const response = await route.fetch();
    await route.fulfill({ response, body: (await response.text()).replace(origin, 'http://127.0.0.1:8194') });
  });
}
