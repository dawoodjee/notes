/**
 * What the About card says (Stage 7c). One place, so the rename to `notes`
 * (iteration 4, Stage 11) changes the name and links here and nowhere else.
 *
 * Pure: the version is passed in rather than read from expo-constants here,
 * so the tests run in plain Node (tests/about.test.ts).
 */
export const ABOUT = {
  name: 'open-notes',
  oneLiner: 'Private notes that open instantly and sync across your devices.',
  author: 'Adam Dawoodjee',
  links: [
    { label: 'Website', url: 'https://notes.casa' },
    { label: 'Source code', url: 'https://github.com/dawoodjee/open-notes' },
  ],
} as const;

/**
 * The version from the app's own config (app.json's `version`, as
 * expo-constants hands it over). Anything unexpected gives "", so a build
 * without it shows the name alone instead of breaking Settings.
 */
export function versionFrom(config: unknown): string {
  if (!config || typeof config !== 'object') return '';
  const { version } = config as { version?: unknown };
  return typeof version === 'string' ? version.trim() : '';
}

/** "open-notes 0.3.2", or just the name without a version. */
export const nameAndVersion = (version: string): string =>
  version ? `${ABOUT.name} ${version}` : ABOUT.name;
