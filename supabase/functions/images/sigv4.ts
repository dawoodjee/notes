// Signed links for S3-style storage (AWS Signature Version 4, in the address).
//
// A link carries a signature over exactly one method, file, time and, for an
// upload, size. Whoever has the link can do that one thing until it runs out;
// the storage key itself never leaves the function.
//
// Written by hand because it is 40 lines, against pulling Amazon's SDK into a
// function that holds secrets. Checked against Amazon's published example in
// tests/images.test.ts. Runs in Deno and Node: Web Crypto only.

const text = new TextEncoder();
const hex = (bytes: ArrayBuffer) => [...new Uint8Array(bytes)].map((b) => b.toString(16).padStart(2, '0')).join('');
const sha256 = async (value: string) => hex(await crypto.subtle.digest('SHA-256', text.encode(value)));

async function hmac(key: BufferSource, value: string): Promise<ArrayBuffer> {
  const imported = await crypto.subtle.importKey('raw', key, { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return crypto.subtle.sign('HMAC', imported, text.encode(value));
}

// encodeURIComponent leaves !'()* alone; the signature rules don't.
const encode = (value: string) =>
  encodeURIComponent(value).replace(/[!'()*]/g, (c) => `%${c.charCodeAt(0).toString(16).toUpperCase()}`);

export interface Presign {
  method: 'GET' | 'PUT' | 'HEAD' | 'DELETE';
  /** Without a query. */
  url: string;
  region: string;
  accessKey: string;
  secretKey: string;
  seconds: number;
  now: Date;
  /** Lower-case names. The request must send exactly these values. */
  headers?: Record<string, string>;
}

export async function presign(p: Presign): Promise<string> {
  const url = new URL(p.url);
  const time = p.now.toISOString().replace(/[-:]|\.\d{3}/g, '');
  const day = time.slice(0, 8);
  const scope = `${day}/${p.region}/s3/aws4_request`;
  const headers = Object.entries({ ...p.headers, host: url.host }).sort(([a], [b]) => (a < b ? -1 : 1));
  const signed = headers.map(([name]) => name).join(';');

  const query = Object.entries({
    'X-Amz-Algorithm': 'AWS4-HMAC-SHA256',
    'X-Amz-Credential': `${p.accessKey}/${scope}`,
    'X-Amz-Date': time,
    'X-Amz-Expires': String(p.seconds),
    'X-Amz-SignedHeaders': signed,
  })
    .map(([name, value]) => `${name}=${encode(value)}`)
    .join('&');

  const request = [
    p.method,
    url.pathname,
    query,
    ...headers.map(([name, value]) => `${name}:${value.trim()}`),
    '',
    signed,
    'UNSIGNED-PAYLOAD',
  ].join('\n');
  const toSign = ['AWS4-HMAC-SHA256', time, scope, await sha256(request)].join('\n');

  let key = await hmac(text.encode(`AWS4${p.secretKey}`), day);
  for (const part of [p.region, 's3', 'aws4_request']) key = await hmac(key, part);
  return `${url.origin}${url.pathname}?${query}&X-Amz-Signature=${hex(await hmac(key, toSign))}`;
}
