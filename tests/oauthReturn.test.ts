import { describe, it, expect } from './harness';
import { readFileSync } from 'node:fs';
import { readOAuthReturn } from '../lib/auth/oauthReturn.web';
import { classifyOAuthError } from '../lib/auth/oauthErrors';

/** Run the fallback page's own script as a given browser would. */
function returnPage(userAgent: string, maxTouchPoints: number, search: string, hash = '') {
  const script = readFileSync('public/sign-in-return.html', 'utf8').match(/<script>([\s\S]*)<\/script>/)![1];
  const links: Record<string, any> = { app: { style: {} }, web: { style: {} } };
  let went = '';
  new Function('location', 'document', 'navigator', script)(
    { search, hash, replace: (to: string) => (went = to) },
    { getElementById: (id: string) => links[id] },
    { userAgent, maxTouchPoints }
  );
  return went;
}
const MAC = 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15';
const EXPIRED = '?error=invalid_request&error_code=bad_oauth_state&error_description=OAuth+state+not+found';

describe('the page a sign-in falls back to', () => {
  it('a computer goes to web Notes, never to notes:// (Apple Notes on a Mac)', () => {
    expect(returnPage(MAC, 0, EXPIRED)).toBe('./' + EXPIRED);
    expect(returnPage('Mozilla/5.0 (Windows NT 10.0; Win64; x64)', 10, EXPIRED)).toBe('./' + EXPIRED);
  });
  it('phones and tablets go to the app, with the answer untouched', () => {
    expect(returnPage('Mozilla/5.0 (iPhone; CPU iPhone OS 18_0)', 5, EXPIRED, '#a=1')).toBe('notes://' + EXPIRED + '#a=1');
    expect(returnPage('Mozilla/5.0 (Linux; Android 15)', 5, EXPIRED)).toBe('notes://' + EXPIRED);
    expect(returnPage(MAC, 5, EXPIRED)).toBe('notes://' + EXPIRED);
  });
  it('web Notes then says it expired', () => {
    const params = readOAuthReturn('https://example.org/' + EXPIRED)!;
    expect(classifyOAuthError(params)?.name).toBe('OAuthExpiredError');
  });
});

describe('readOAuthReturn', () => {
  it('an ordinary load is not a return', () => {
    expect(readOAuthReturn('https://example.org/web/')).toBe(null);
    expect(readOAuthReturn('https://example.org/web/note/abc?folder=1#top')).toBe(null);
  });
  it('tokens arrive in the fragment (implicit flow)', () => {
    const p = readOAuthReturn('https://example.org/web/#access_token=a&refresh_token=r&type=signup');
    expect(p?.access_token).toBe('a');
    expect(p?.refresh_token).toBe('r');
  });
  it('a refusal can arrive in the query or the fragment', () => {
    expect(readOAuthReturn('https://example.org/web/?error=access_denied')?.error).toBe('access_denied');
    expect(readOAuthReturn('https://example.org/web/#error_code=otp_expired')?.error_code).toBe('otp_expired');
  });
});
