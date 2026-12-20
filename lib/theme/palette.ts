/**
 * Every neutral colour in the app, once.
 *
 * Moss grey (Adam, 2026-12-20): greys carrying a hint of the lime, the way
 * Apple Notes tints its own. Nothing is pure white or black.
 *
 * CSS can't import TypeScript, so `global.css` repeats these values in three
 * blocks (system dark, forced dark, forced light). `tests/palette.test.ts`
 * fails if any of them drifts. Change a colour HERE first, then there.
 *
 * Components use classes (`bg-background`, `text-foreground`). Import this only
 * where a class can't reach: the editor, `placeholderTextColor`, the native
 * root view, SVG strokes.
 */
export interface Palette {
  /** The note itself, and full-screen sheets. */
  background: string;
  foreground: string;
  /** Raised blocks: grouped rows on a phone, panels. */
  card: string;
  popover: string;
  popoverForeground: string;
  /** The folder and note list panes. */
  secondary: string;
  secondaryForeground: string;
  /** Quiet fills: neutral buttons, icon discs. */
  muted: string;
  /** Dates, previews, placeholders. */
  mutedForeground: string;
  primary: string;
  primaryForeground: string;
  accent: string;
  accentForeground: string;
  border: string;
  input: string;
  ring: string;
  destructive: string;
  /** Labels on a fixed coloured fill. Deliberately the same in both themes. */
  onAccent: string;
}

export const PALETTE: { light: Palette; dark: Palette } = {
  light: {
    background: '#fafaf6',
    foreground: '#2a2c26',
    card: '#fdfdfa',
    popover: '#fdfdfa',
    popoverForeground: '#2a2c26',
    secondary: '#f1f2ec',
    secondaryForeground: '#2a2c26',
    muted: '#e9ebe2',
    mutedForeground: '#66695f',
    primary: '#2a2c26',
    primaryForeground: '#fafaf6',
    accent: '#eef0e7',
    accentForeground: '#2a2c26',
    border: '#dfe1d7',
    input: '#dfe1d7',
    ring: '#c8cbbe',
    destructive: '#d4000a',
    onAccent: '#fafaf6',
  },
  dark: {
    background: '#151612',
    foreground: '#e4e6dd',
    card: '#282a23',
    popover: '#282a23',
    popoverForeground: '#e4e6dd',
    secondary: '#1e201a',
    secondaryForeground: '#e4e6dd',
    muted: '#33362d',
    mutedForeground: '#9b9e92',
    primary: '#e4e6dd',
    primaryForeground: '#2a2c26',
    accent: '#33362d',
    accentForeground: '#e4e6dd',
    border: '#363930',
    input: '#363930',
    ring: '#6f7366',
    destructive: '#ff6467',
    onAccent: '#fafaf6',
  },
};

/** `mutedForeground` -> `--muted-foreground`. */
export const cssVariable = (token: string) =>
  `--${token.replace(/[A-Z]/g, (c) => `-${c.toLowerCase()}`)}`;

/** `#1e201a` -> `30 32 26`, the form global.css stores. */
export const cssChannels = (hex: string) =>
  [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)).join(' ');
