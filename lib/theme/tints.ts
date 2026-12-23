import type { AvailableTheme } from './themeChoice';

/**
 * The accent of each theme: what's selected, what's a link, what's the main
 * button. The greys around it are in lib/theme/palette.ts.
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
  /** The block behind monospace text. Lighter than the note in dark; a step
   *  darker in light, where nothing can be lighter than the page. */
  code: string;
}

/** Moss is stored as `flat`, the name it had when it was the only theme. */
export const TINTS: Record<AvailableTheme, { light: Tint; dark: Tint }> = {
  flat: {
    light: { tint: '#5c7330', tintFill: '#708c3a', tintButton: '#b5c398', tintFade: '#e7ebda', code: '#f0f1eb' },
    dark: { tint: '#aebf7a', tintFill: '#b0ca6a', tintButton: '#55662e', tintFade: '#2b3020', code: '#23251f' },
  },
  // Moss accents on plain greys. Its fade is the pane's own grey: no fade.
  minimal: {
    light: { tint: '#536a2a', tintFill: '#708c3a', tintButton: '#b5c398', tintFade: '#f1f1ef', code: '#e9e9e6' },
    dark: { tint: '#aebf7a', tintFill: '#b0ca6a', tintButton: '#55662e', tintFade: '#202020', code: '#2b2b2b' },
  },
  // The bright accents the app had before moss (Adam, 2026-12-20). Its light
  // text is 2.7:1, under our 4.5:1 goal: the original look, kept on request.
  lime: {
    light: { tint: '#65a30d', tintFill: '#84cc16', tintButton: '#cef096', tintFade: '#def0c2', code: '#f0f0ee' },
    dark: { tint: '#a3e635', tintFill: '#84cc16', tintButton: '#4d6a1d', tintFade: '#26351a', code: '#242424' },
  },
};
