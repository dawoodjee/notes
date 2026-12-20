import { describe, expect, it } from './harness';
import {
  readThemeChoice,
  shownChoice,
  themeFor,
  type AvailableTheme,
  type ThemePlace,
} from '../lib/theme/themeChoice';

const PLACES: ThemePlace[] = ['web', 'mobile'];
const THEMES: AvailableTheme[] = ['minimal', 'flat', 'lime'];

describe('themeFor', () => {
  it('nothing picked: Moss on web, Minimal in the apps', () => {
    expect(PLACES.map((p) => themeFor(null, p))).toEqual(['flat', 'minimal']);
  });
  it('every theme, in every scope, on both places', () => {
    for (const theme of THEMES) {
      const shown = (scope: 'all' | ThemePlace) => PLACES.map((p) => themeFor({ theme, scope }, p));
      expect(shown('all')).toEqual([theme, theme]);
      expect(shown('web')).toEqual([theme, 'minimal']);
      expect(shown('mobile')).toEqual(['flat', theme]);
    }
  });
  it('what Settings shows with nothing picked gives the same result everywhere', () => {
    for (const from of PLACES) {
      const shown = shownChoice(null, from);
      expect(PLACES.map((p) => themeFor(shown, p))).toEqual(PLACES.map((p) => themeFor(null, p)));
    }
  });
});

describe('readThemeChoice', () => {
  it('reads a stored choice, which outranks the old setting', () => {
    expect(readThemeChoice({ theme: 'minimal', scope: 'web' }, 'lime')).toEqual({
      theme: 'minimal',
      scope: 'web',
    });
  });
  it('keeps an old Lime everywhere, and treats an old Moss as not picked', () => {
    expect(readThemeChoice(null, 'lime')).toEqual({ theme: 'lime', scope: 'all' });
    expect(readThemeChoice(null, 'flat')).toBe(null);
    expect(readThemeChoice(null, '')).toBe(null);
  });
  it('ignores what this version cannot paint', () => {
    const bad = [{ theme: 'glass', scope: 'all' }, { theme: 'lime' }, { theme: 'lime', scope: 'tv' }, 'lime', 3];
    expect(bad.map((b) => readThemeChoice(b, null))).toEqual(bad.map(() => null));
  });
});
