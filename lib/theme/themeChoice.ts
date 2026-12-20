/**
 * Which theme shows, from what was picked and where the app is running.
 *
 * One theme is picked at a time, with where it applies (Adam, 2026-12-20).
 * Anywhere it doesn't apply gets that place's own default, because Apple's Mac
 * app is tinted and its phone app is plain.
 *
 * Pure, so every combination can be tested: tests/themeChoice.test.ts.
 */
export type AvailableTheme = 'minimal' | 'flat' | 'lime';
export type ThemePlace = 'web' | 'mobile';
export type ThemeScope = 'all' | ThemePlace;

/** What the synced setting `theme.v2` holds. */
export interface ThemeChoice {
  theme: AvailableTheme;
  scope: ThemeScope;
}

/** `flat` is Moss: the name it was stored under when it was the only theme. */
export const DEFAULT_THEME: Record<ThemePlace, AvailableTheme> = { web: 'flat', mobile: 'minimal' };

const THEMES: readonly string[] = ['minimal', 'flat', 'lime'];
const SCOPES: readonly string[] = ['all', 'web', 'mobile'];

/** The browser, or an installed app. A phone's browser is still web. */
export const placeFor = (os: string): ThemePlace => (os === 'web' ? 'web' : 'mobile');

/**
 * What is stored, or null for "never picked". The value can come from a newer
 * version of the app, so anything this one can't paint counts as not picked.
 *
 * `old` is the setting before this one, a bare theme name. Lime was a choice
 * and stays everywhere. Moss was the default, so it says nothing.
 */
export function readThemeChoice(stored: unknown, old: string | null): ThemeChoice | null {
  if (stored && typeof stored === 'object') {
    const { theme, scope } = stored as Record<string, unknown>;
    if (THEMES.includes(theme as string) && SCOPES.includes(scope as string)) {
      return { theme, scope } as ThemeChoice;
    }
  }
  return old === 'lime' ? { theme: 'lime', scope: 'all' } : null;
}

/** With nothing picked, Settings shows this place's default, on this place.
 *  It gives the same result everywhere, so it is the truth, not a guess. */
export const shownChoice = (choice: ThemeChoice | null, place: ThemePlace): ThemeChoice =>
  choice ?? { theme: DEFAULT_THEME[place], scope: place };

export const themeFor = (choice: ThemeChoice | null, place: ThemePlace): AvailableTheme =>
  choice && (choice.scope === 'all' || choice.scope === place) ? choice.theme : DEFAULT_THEME[place];
