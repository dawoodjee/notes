import type { ToolKey } from '../notes/toolbarContext';

/**
 * Every keyboard shortcut in the app, once. The web listens for these keys
 * itself; on an iPad iOS is handed the list (modules/app-shortcuts) and also
 * shows it when Cmd is held. Both end up calling the same handler by `id`.
 *
 * Keys are Apple Notes' own, from its published list. `mod` is always implied:
 * Cmd on Apple devices, Ctrl elsewhere.
 */
export type ShortcutId =
  | ToolKey
  | 'tick'
  | 'moveUp'
  | 'moveDown'
  | 'newNote'
  | 'newFolder'
  | 'searchNotes'
  | 'findInNote'
  | 'toggleFolders';

export interface Keys {
  /** As on a US keyboard, lower case; 'up' and 'down' for the arrows. */
  key: string;
  shift?: boolean;
  alt?: boolean;
  /** Ctrl as well as Cmd. Apple only: elsewhere Ctrl already is `mod`. */
  ctrl?: boolean;
}

export interface Shortcut extends Keys {
  id: ShortcutId;
  /** Shown by iPadOS while Cmd is held. */
  title: string;
  /** `editor`: only with the caret in a note. */
  scope: 'editor' | 'app';
  /** Different keys outside Apple devices, where Ctrl+Cmd doesn't exist. */
  elsewhere?: Keys;
  webOnly?: boolean;
}

export const SHORTCUTS: readonly Shortcut[] = [
  { id: 'newNote', title: 'New Note', scope: 'app', key: 'n' },
  { id: 'newFolder', title: 'New Folder', scope: 'app', key: 'n', shift: true },
  { id: 'searchNotes', title: 'Search All Notes', scope: 'app', key: 'f', alt: true },
  { id: 'findInNote', title: 'Find in Note', scope: 'app', key: 'f' },
  {
    id: 'toggleFolders',
    title: 'Show or Hide Folders',
    scope: 'app',
    key: 's',
    ctrl: true,
    elsewhere: { key: '\\' },
  },

  { id: 'bold', title: 'Bold', scope: 'editor', key: 'b' },
  { id: 'italic', title: 'Italic', scope: 'editor', key: 'i' },
  { id: 'underline', title: 'Underline', scope: 'editor', key: 'u' },
  { id: 'strikethrough', title: 'Strikethrough', scope: 'editor', key: 's', shift: true },

  { id: 'heading', title: 'Title', scope: 'editor', key: 't', shift: true },
  { id: 'heading2', title: 'Heading', scope: 'editor', key: 'h', shift: true },
  { id: 'heading3', title: 'Subheading', scope: 'editor', key: 'j', shift: true },
  { id: 'body', title: 'Body', scope: 'editor', key: 'b', shift: true },
  { id: 'codeBlock', title: 'Monostyled', scope: 'editor', key: 'm', shift: true },
  { id: 'blockquote', title: 'Block Quote', scope: 'editor', key: "'" },

  { id: 'bulletList', title: 'Bulleted List', scope: 'editor', key: '7', shift: true },
  { id: 'dashedList', title: 'Dashed List', scope: 'editor', key: '8', shift: true },
  { id: 'numberedList', title: 'Numbered List', scope: 'editor', key: '9', shift: true },
  { id: 'checklist', title: 'Checklist', scope: 'editor', key: 'l', shift: true },
  { id: 'tick', title: 'Mark as Checked', scope: 'editor', key: 'u', shift: true },
  { id: 'indent', title: 'Indent', scope: 'editor', key: ']' },
  { id: 'outdent', title: 'Outdent', scope: 'editor', key: '[' },
  {
    id: 'moveUp',
    title: 'Move Item Up',
    scope: 'editor',
    key: 'up',
    ctrl: true,
    elsewhere: { key: 'up', alt: true },
    webOnly: true,
  },
  {
    id: 'moveDown',
    title: 'Move Item Down',
    scope: 'editor',
    key: 'down',
    ctrl: true,
    elsewhere: { key: 'down', alt: true },
    webOnly: true,
  },
];

export interface KeyPress {
  key: string;
  code: string;
  metaKey: boolean;
  ctrlKey: boolean;
  altKey: boolean;
  shiftKey: boolean;
}

/** KeyboardEvent.code for keys whose `key` changes with Shift, Alt or layout. */
const CODES: Record<string, string> = {
  '[': 'BracketLeft',
  ']': 'BracketRight',
  '\\': 'Backslash',
  "'": 'Quote',
  up: 'ArrowUp',
  down: 'ArrowDown',
};

const codeOf = (key: string): string =>
  CODES[key] ?? (/\d/.test(key) ? `Digit${key}` : `Key${key.toUpperCase()}`);

/**
 * Is this the key? A letter goes by what it types, so it follows the keyboard
 * layout. Digits and symbols go by position too, because Shift+7 types "&", and
 * so does a letter with Alt held, because Alt+F types "ƒ" on a Mac.
 */
function isKey(press: KeyPress, key: string): boolean {
  if (press.key.toLowerCase() === key) return true;
  const letter = /^[a-z]$/.test(key);
  return (!letter || press.altKey) && press.code === codeOf(key);
}

/** The shortcut a key press on the web stands for. */
export function matchShortcut(press: KeyPress, apple: boolean): Shortcut | undefined {
  return SHORTCUTS.find((shortcut) => {
    const keys: Keys = apple ? shortcut : (shortcut.elsewhere ?? shortcut);
    return (
      press.metaKey === apple &&
      press.ctrlKey === (apple ? !!keys.ctrl : true) &&
      press.shiftKey === !!keys.shift &&
      press.altKey === !!keys.alt &&
      isKey(press, keys.key)
    );
  });
}

/** How a menu writes a shortcut: "⇧⌘T" on Apple devices, "Ctrl+Shift+T" elsewhere.
 *  Empty for something that has none. */
export function shortcutLabel(id: string, apple: boolean): string {
  const shortcut = SHORTCUTS.find((s) => s.id === id);
  if (!shortcut) return '';
  const keys: Keys = apple ? shortcut : (shortcut.elsewhere ?? shortcut);
  const key = ({ up: '↑', down: '↓' } as Record<string, string>)[keys.key] ?? keys.key.toUpperCase();
  if (apple) {
    return `${keys.ctrl ? '⌃' : ''}${keys.alt ? '⌥' : ''}${keys.shift ? '⇧' : ''}⌘${key}`;
  }
  return ['Ctrl', keys.alt && 'Alt', keys.shift && 'Shift', key].filter(Boolean).join('+');
}
