// Hands out short-lived links to send or fetch one encrypted image (stage 4b).
//
// The picture never passes through here: the app talks to the store directly,
// with a link that is good for one file, one direction and 10 minutes. The
// store's key stays in this function's environment.
//
// Images are encrypted before they leave a device, so the store and this
// function see sizes and times, never a picture. The store deletes files after
// 7 days by a rule set on the bucket itself.
//
// `verify_jwt = false` like the other functions: the token is checked below,
// by the auth server.

import { createClient } from 'npm:@supabase/supabase-js@2';
import { handleImage, type ImageServer } from './rules.ts';
import { presign, type Presign } from './sigv4.ts';

const env = (name: string) => Deno.env.get(name) ?? '';
const admin = createClient(env('SUPABASE_URL'), env('SUPABASE_SERVICE_ROLE_KEY'), {
  auth: { persistSession: false, autoRefreshToken: false },
});

const store = {
  endpoint: env('IMAGES_S3_ENDPOINT').replace(/\/+$/, ''),
  bucket: env('IMAGES_S3_BUCKET'),
  region: env('IMAGES_S3_REGION') || 'auto',
  accessKey: env('IMAGES_S3_ACCESS_KEY'),
  secretKey: env('IMAGES_S3_SECRET_KEY'),
};
const LINK_SECONDS = 600;

const signed = (method: Presign['method'], path: string, headers?: Record<string, string>) =>
  presign({
    method,
    url: `${store.endpoint}/${store.bucket}/${path}`,
    region: store.region,
    accessKey: store.accessKey,
    secretKey: store.secretKey,
    seconds: LINK_SECONDS,
    now: new Date(),
    headers,
  });

function must<T>({ data, error }: { data: T; error: { message: string } | null }): T {
  if (error) throw new Error(error.message);
  return data;
}

const server: ImageServer = {
  ready: Boolean(store.endpoint && store.bucket && store.accessKey && store.secretKey),
  row: async (user, id) =>
    must(await admin.from('images').select('sent_at').eq('id', id).eq('user_id', user).maybeSingle()),
  reserve: async (user, id, size) =>
    must(await admin.rpc('reserve_image_upload', { p_user: user, p_image: id, p_bytes: size })),
  reserved: async (user, id) =>
    must(await admin.from('image_uploads').select('bytes').eq('image_id', id).eq('user_id', user).maybeSingle())
      ?.bytes ?? null,
  markSent: async (user, id, size) => {
    must(
      await admin
        .from('images')
        .update({ sent_at: new Date().toISOString(), wanted_at: null, bytes: size })
        .eq('id', id)
        .eq('user_id', user)
    );
  },
  link: (method, path, size) =>
    signed(
      method,
      path,
      size === undefined ? undefined : { 'content-length': String(size), 'content-type': 'application/octet-stream' }
    ),
  sizeOf: async (path) => {
    const answer = await fetch(await signed('HEAD', path), { method: 'HEAD' });
    if (answer.status === 404) return null;
    if (!answer.ok) throw new Error(`store answered ${answer.status}`);
    return Number(answer.headers.get('content-length'));
  },
  remove: async (path) => {
    await (await fetch(await signed('DELETE', path), { method: 'DELETE' })).body?.cancel();
  },
};

const CORS = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, x-client-info, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
};

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { ...CORS, 'Content-Type': 'application/json' } });

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: CORS });
  if (req.method !== 'POST') return json({ error: 'method not allowed' }, 405);

  const token = (req.headers.get('Authorization') ?? '').replace(/^Bearer\s+/i, '');
  if (!token) return json({ error: 'not signed in' }, 401);
  const { data, error } = await admin.auth.getUser(token);
  if (error || !data.user) return json({ error: 'not signed in' }, 401);

  let body: unknown;
  try {
    body = await req.json();
  } catch {
    return json({ error: 'expected a JSON body' }, 400);
  }

  try {
    const answer = await handleImage(server, data.user.id, body);
    return json(answer.body, answer.status);
  } catch (err) {
    console.error('[images]', err instanceof Error ? err.message : err);
    return json({ error: 'try again later' }, 500);
  }
});
