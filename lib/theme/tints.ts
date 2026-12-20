/**
 * The accent of each theme: what's selected, what's a link, what's the main
 * button. The greys around it are lib/theme/palette.ts and are the same for
 * every theme.
 *
 * ThemeContext hands the chosen set to the classes `text-tint`, `bg-tint`,
 * `bg-tint-fill/20` and `bg-tint-button`. global.css repeats Moss as the value
 * before any setting has been read; tests/palette.test.ts checks the two agree.
 * Import this only where a class can't reach: the editor, spinners, SVG.
 */
export interface Tint {
  /** Icons, links and labels, on a list or a note. */
  tint: string;
  /** Laid over a surface at 20%: the selected row, a pressed toggle. */
  tintFill: string;
  /** The main button, solid, under normal-coloured text. */
  tintButton: string;
  /** The top of the folder pane, fading down into the list grey. */
  tintFade: string;
}

/** Moss is stored as `flat`, the name it had when it was the only theme. */
export type TintedTheme = 'flat' | 'lime';

export const TINTS: Record<TintedTheme, { light: Tint; dark: Tint }> = {
  flat: {
    light: { tint: '#5c7330', tintFill: '#708c3a', tintButton: '#b5c398', tintFade: '#e7ebda' },
    dark: { tint: '#aebf7a', tintFill: '#b0ca6a', tintButton: '#55662e', tintFade: '#2b3020' },
  },
  // The bright accents the app had before moss (Adam, 2026-12-20). Its light
  // text is 2.7:1, under our 4.5:1 goal: the original look, kept on request.
  lime: {
    light: { tint: '#65a30d', tintFill: '#84cc16', tintButton: '#cef096', tintFade: '#def0c2' },
    dark: { tint: '#a3e635', tintFill: '#84cc16', tintButton: '#4d6a1d', tintFade: '#26351a' },
  },
};

export const tintFor = (theme: string, scheme: 'light' | 'dark'): Tint =>
  (TINTS[theme as TintedTheme] ?? TINTS.flat)[scheme];
