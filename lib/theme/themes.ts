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

export const midnightColors: ThemeColors = {
  background: '#000000',
  foreground: '#8c8e86',
  card: '#0a0a09',
  popover: '#0f100e',
  popoverForeground: '#8c8e86',
  secondary: '#060605',
  secondaryForeground: '#8c8e86',
  muted: '#141512',
  mutedForeground: '#5a5d55',
  primary: '#8c8e86',
  primaryForeground: '#000000',
  accent: '#141512',
  accentForeground: '#8c8e86',
  border: '#1e201c',
  input: '#1e201c',
  ring: '#3d4039',
  destructive: '#a84a4c',
  onAccent: '#8c8e86',
  tint: '#6f7f49',
  tintFill: '#4e5e2d',
  tintButton: '#2a3318',
  code: '#0f100e',
  tintFade: '#060605',
};
