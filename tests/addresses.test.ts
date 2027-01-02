import { describe, expect, it } from './harness';
import privateHosts from './fixtures/privateHosts.json';
import publicHosts from './fixtures/publicHosts.json';
import { address } from '../lib/notes/address';

describe('public links', () => {
  it('promotes domains and requires HTTPS for pictures', () => {
    expect(address('dolomites.org')).toBe('https://dolomites.org');
    expect(address('http://example.org')).toBe('http://example.org');
    expect(address('http://example.org', true)).toBe(null);
    expect(address('example.org', true)).toBe(null);
  });
  it('opens email, phone and home addresses, which somebody chose', () => {
    for (const raw of ['mailto:sam@example.org', 'tel:+39 0471'.replace(' ', ''), 'http://192.168.0.1/', 'http://localhost:3000', 'https://nas.local/files']) {
      expect(address(raw)).toBe(raw);
      expect(address(raw, true)).toBe(null);
    }
  });
  it('never opens what runs, reads files or carries a password', () => {
    for (const raw of ['javascript:alert(1)', ' JavaScript:alert(1)', 'java\nscript:alert(1)', 'data:text/html,x', 'file:///a', 'blob:x', 'a@b.org', 'https://user:pass@example.org', 'https://example.org@evil.org', 'mailto:', 'tel:javascript']) {
      expect(address(raw)).toBe(null);
      expect(address(raw, true)).toBe(null);
    }
  });
  it('a picture never loads from the reader\'s own network', () => {
    for (const host of privateHosts)
      expect(address('https://' + host + '/a.png', true)).toBe(null);
    // 192.0.66.x is WordPress's host, next to two reserved blocks.
    for (const host of publicHosts)
      expect(address('https://' + host + '/a.png?x=1', true)).toBe('https://' + host + '/a.png?x=1');
  });
});
