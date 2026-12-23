// Totals for the private numbers page on notes.casa.
//
// The page's server asks once a day. This checks a shared secret, runs one
// read-only database function, and returns counts. It never returns a row about
// an account: see supabase/migrations/20261223200000_product_totals.sql for
// what may and may not be counted.
//
// There is no user involved, so there is no user token to check
// (`verify_jwt = false`), and no CORS headers: a browser has no reason to call
// this, so browsers on other sites are refused by default.

import { createClient } from 'npm:@supabase/supabase-js@2';

const NUMBERS_SECRET = Deno.env.get('NUMBERS_SECRET') ?? '';

const admin = createClient(
  Deno.env.get('SUPABASE_URL') ?? '',
  Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? '',
  { auth: { persistSession: false, autoRefreshToken: false } }
);

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });
}

/** Constant-time comparison, as in account-deletion. An unset secret matches nothing. */
function sameSecret(a: string, b: string): boolean {
  const x = new TextEncoder().encode(a);
  const y = new TextEncoder().encode(b);
  if (x.length !== y.length || x.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

Deno.serve(async (req) => {
  if (req.method !== 'POST') return json({ error: 'method not allowed' }, 405);
  if (!sameSecret(req.headers.get('x-numbers-secret') ?? '', NUMBERS_SECRET)) {
    return json({ error: 'forbidden' }, 403);
  }
  const { data, error } = await admin.rpc('product_totals');
  if (error) {
    // The message stays in the function's own log: it can describe the schema.
    console.error('product_totals failed:', error.message);
    return json({ error: 'unavailable' }, 500);
  }
  return json(data);
});
