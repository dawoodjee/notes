import { MINIMAL_PALETTE, PALETTE, type Palette } from './palette';
import type { AvailableTheme } from './themeChoice';
import { TINTS, type Tint } from './tints';

/** Everything a theme paints with, in light or dark. */
export interface ThemeColors extends Palette, Tint {}

/** The greys: Moss and Lime share theirs, Minimal has its own. */
export const paletteFor = (theme: AvailableTheme, scheme: 'light' | 'dark'): Palette =>
  (theme === 'minimal' ? MINIMAL_PALETTE : PALETTE)[scheme];

export const colorsFor = (theme: AvailableTheme, scheme: 'light' | 'dark'): ThemeColors => ({
  ...paletteFor(theme, scheme),
  ...TINTS[theme][scheme],
});
