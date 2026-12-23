/**
 * The launch screen's background, which is NOT the app's.
 *
 * These two values are owned by the expo-splash-screen plugin block in
 * app.json and baked into the native projects at prebuild time -- iOS gets a
 * SplashScreenBackground.colorset, Android gets values/colors.xml and
 * values-night/colors.xml. Nothing reads app.json at runtime, so the only way
 * for JavaScript to paint the same colour is to repeat it here.
 *
 * Duplicated by necessity, therefore, and the duplication has to be maintained
 * by hand: change one and the boot screen stops matching the frame before it,
 * which is the exact seam this constant exists to hide.
 *
 * Light is deliberately the brand cream rather than the app's white -- the step
 * to white happens later, when the note list arrives.
 */
export const SPLASH_BACKGROUND = { light: '#f5ede4', dark: '#0a0a0a' } as const;

/** Matches `imageWidth` in app.json's expo-splash-screen block. */
export const LOGO_BOX = 288;

/**
 * The smile for the WEB launch screen, as a picture small enough to live inside
 * the page itself (under 1 KB). The page shows it before any other file has
 * arrived, and BootLogo.web.tsx draws the very same picture once the app
 * starts, so there is nothing to download and nothing to see change.
 *
 * Traced from splash-light.png and splash-dark.png. In those the smile is
 * 563 x 125 in the middle of a 1024 square, which sets the size here.
 */
const SMILE_PATH =
  'M19 40C110 62 245 62 352 3L395 0Q403 1 397 7L366 36C245 100 110 100 11 73A17 17 0 0 1 19 40Z';
const SMILE_WIDTH = (LOGO_BOX * 563) / 1024;
const SMILE_HEIGHT = (LOGO_BOX * 125) / 1024;

function smile(ink: string): string {
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 400 89" preserveAspectRatio="none"><path fill="${ink}" d="${SMILE_PATH}"/></svg>`;
  return `url("data:image/svg+xml,${encodeURIComponent(svg)}")`;
}

/** In the two inks of the splash pictures. */
const SMILE_IMAGE = { light: smile('#3d3b3a'), dark: smile('#eee7de') } as const;

/** The whole `background`, smile in the middle. The page and the app both fill
 *  the window with this one value, so they can't differ by even part of a pixel. */
export function bootBackground(scheme: 'light' | 'dark'): string {
  return `${SPLASH_BACKGROUND[scheme]} ${SMILE_IMAGE[scheme]} center/${SMILE_WIDTH}px ${SMILE_HEIGHT}px no-repeat`;
}

/**
 * The launch screen as plain CSS, for the page. `:empty` is what ends it: the
 * moment the app draws anything into #root, these rules stop applying. It
 * follows the computer's setting, as the native splash does; the app's own
 * setting isn't readable until its database is open.
 *
 * The margin is the browser's own, which the app's stylesheet removes a moment
 * later. Left alone, the smile would move when that arrives.
 */
export function bootScreenCss(): string {
  return (
    `body{margin:0}#root:empty{background:${bootBackground('light')}}` +
    `@media (prefers-color-scheme:dark){#root:empty{background:${bootBackground('dark')}}}`
  );
}
