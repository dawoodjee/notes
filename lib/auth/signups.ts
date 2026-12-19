/**
 * What this server offers at sign-in: new accounts (Stage 16), and email.
 *
 * ENFORCEMENT IS THE SERVER'S, NOT THIS FILE'S. GoTrue refuses a new address
 * with 422 `signup_disabled` whatever the app does -- measured on the dev stack
 * against both the code request and a direct POST /signup. Everything here is
 * UX: warning before someone types, and an honest sentence after a refusal.
 *
 * Decided (Decisions Log, 2026-09-30): the app ASKS the server, via GoTrue's
 * public /auth/v1/settings, rather than mirroring the setting in an
 * EXPO_PUBLIC_ variable. A mirrored copy is baked into each build and drifts;
 * on live the real switch is a dashboard setting nothing in the repo can see.
 * When the two could still disagree -- offline at open, or flipped while the
 * screen sat open -- the refusal itself is translated, so the worst case is no
 * warning followed by an honest refusal, never GoTrue's raw text.
 *
 * No expo/supabase imports, so the pure half runs under the Node test harness.
 */

export const SIGNUPS_CLOSED_NOTICE =
  'New accounts are closed on this server. Existing accounts can still sign in.';

export const SIGNUPS_CLOSED_MESSAGE =
  "This server isn't accepting new accounts. If you already have one, check the address — existing accounts can still sign in.";

// `otp_disabled` is what GoTrue answers when the caller also said
// create_user:false; the app never does, but it is the same situation.
const CLOSED_CODES = ['signup_disabled', 'otp_disabled'];

/** Matched on GoTrue's error CODE -- its message wording is not a contract. */
export function isSignupClosedError(error: unknown): boolean {
  const code = (error as { code?: unknown } | null)?.code;
  return typeof code === 'string' && CLOSED_CODES.includes(code);
}

export function isSignupClosedCode(code: string | undefined): boolean {
  return !!code && CLOSED_CODES.includes(code);
}

/**
 * Shown over a greyed-out email option. The switch is Supabase's own Email
 * provider: while live has no custom SMTP, Supabase only emails the project's
 * own team, so the provider is turned off there and every installed app greys
 * the option out. Turning it back on brings the option back, with no release.
 */
export const EMAIL_SIGN_IN_OFF_NOTICE = "Email sign-in isn't available yet. Use Google for now.";

// The first is the provider turned off; the second is Supabase's built-in
// sender refusing an address outside the project's team.
const EMAIL_OFF_CODES = ['email_provider_disabled', 'email_address_not_authorized'];

export function isEmailSignInOffError(error: unknown): boolean {
  const code = (error as { code?: unknown } | null)?.code;
  return typeof code === 'string' && EMAIL_OFF_CODES.includes(code);
}

/** null = could not tell (offline, old server, anything odd): change nothing. */
export interface SignInOptions {
  signupsClosed: boolean | null;
  emailOff: boolean | null;
}

/** The pure half: GoTrue's /settings body, or anything else, into options. */
export function readSignInOptions(body: any): SignInOptions {
  const email = body?.external?.email;
  return {
    signupsClosed: typeof body?.disable_signup === 'boolean' ? body.disable_signup : null,
    emailOff: typeof email === 'boolean' ? !email : null,
  };
}

export async function fetchSignInOptions(
  url = process.env.EXPO_PUBLIC_SUPABASE_URL,
  anonKey = process.env.EXPO_PUBLIC_SUPABASE_ANON_KEY
): Promise<SignInOptions> {
  if (!url || !anonKey) return readSignInOptions(null);
  try {
    const response = await fetch(`${url}/auth/v1/settings`, { headers: { apikey: anonKey } });
    return readSignInOptions(response.ok ? await response.json() : null);
  } catch {
    return readSignInOptions(null);
  }
}
