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
  /** Shown as a pill beside the name, as on notes.casa. Remove both together. */
  stage: 'Beta',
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
  if (typeof version !== 'string' || !version.trim()) return '';
  return withTestBuild(version.trim(), process.env.EXPO_PUBLIC_TEST_BUILD);
}

/**
 * Test builds installed over a release keep its version, so they install
 * with notes and sign-in kept; a number set at build time tells them apart:
 * "0.3.2-4" is the fourth test build on top of 0.3.2.
 */
export function withTestBuild(version: string, testBuild: string | undefined): string {
  const n = testBuild?.trim();
  return n ? `${version}-${n}` : version;
}

/** "open-notes 0.3.2", or just the name without a version. */
export const nameAndVersion = (version: string): string =>
  version ? `${ABOUT.name} ${version}` : ABOUT.name;
