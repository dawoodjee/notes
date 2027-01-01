import { describe, expect, it } from './harness';
import { address } from '../lib/notes/address';

describe('public links', () => {
  it('promotes domains and requires HTTPS for pictures', () => {
    expect(address('dolomites.org')).toBe('https://dolomites.org');
    expect(address('http://example.org')).toBe('http://example.org');
    expect(address('http://example.org', true)).toBe(null);
    expect(address('example.org', true)).toBe(null);
  });
  it('refuses unsafe addresses', () => {
    for (const raw of ['javascript:alert(1)', 'data:text/html,x', 'file:///a', 'a@b.org',
      ...['user:pass@example.org','localhost','localHost.','a.local','a.localhost','10.1.0.2',
      '0.0.0.0','127.1','0x7f000001','100.64.0.1','100.127.255.255','169.254.1.2',
      '172.31.0.2','192.168.0.1','[::]','[::1]','[fc00::1]','[fe80::2]',
      '[::ffff:192.168.1.2]','[::ffff:7f00:1]'].map(host => 'https://' + host)]) {
      expect(address(raw)).toBe(null);
      expect(address(raw, true)).toBe(null);
    }
  });
});
