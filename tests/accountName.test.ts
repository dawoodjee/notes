import { describe, expect, it } from './harness';
import { FIRST, SECOND, randomName } from '../lib/auth/randomName';
import { getInitials } from '../lib/auth/initials';

describe('randomName: every name it can make passes the username rules', () => {
  it('3 to 20 characters, a-z with one underscore between', () => {
    const bad = FIRST.flatMap((a) => SECOND.map((b) => `${a}_${b}`)).filter(
      (name) => !/^[a-z]+_[a-z]+$/.test(name) || name.length < 3 || name.length > 20
    );
    expect(bad.join()).toBe('');
  });

  it('no word is listed twice', () => {
    expect(new Set(FIRST).size).toBe(FIRST.length);
    expect(new Set(SECOND).size).toBe(SECOND.length);
  });

  it('reaches the first and last words', () => {
    expect(randomName(() => 0)).toBe('amber_anchor');
    expect(randomName(() => 0.9999)).toBe('zen_zephyr');
  });
});

describe('getInitials', () => {
  it('the name, then the username, then the email', () => {
    expect(getInitials('Ada King Lovelace', 'quiet_comet', 'me@x.com')).toBe('AL');
    expect(getInitials('  ', 'quiet_comet', 'me@x.com')).toBe('QC');
    expect(getInitials(null, 'ada', 'me@x.com')).toBe('A');
    expect(getInitials(null, null, 'me@x.com')).toBe('ME');
    expect(getInitials(null, null, null)).toBe('?');
  });
});
