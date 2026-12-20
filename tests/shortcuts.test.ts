import { describe, expect, it } from './harness';
import { addHandlers, available, pauseShortcuts, run } from '../lib/keyboard/handlers';
import { matchShortcut, SHORTCUTS, type KeyPress, type Keys } from '../lib/keyboard/shortcuts';

const press = (key: string, code: string, held: string): KeyPress => ({
  key,
  code,
  metaKey: held.includes('cmd'),
  ctrlKey: held.includes('ctrl'),
  altKey: held.includes('alt'),
  shiftKey: held.includes('shift'),
});
const on = (apple: boolean) => (key: string, code: string, held: string) =>
  matchShortcut(press(key, code, held), apple)?.id;
const mac = on(true);
const windows = on(false);

describe('shortcuts', () => {
  it('uses each key combination once, on Apple devices and elsewhere', () => {
    const combo = (k: Keys) => [k.key, !!k.shift, !!k.alt, !!k.ctrl].join();
    expect(new Set(SHORTCUTS.map(combo)).size).toBe(SHORTCUTS.length);
    expect(new Set(SHORTCUTS.map((s) => combo(s.elsewhere ?? s))).size).toBe(SHORTCUTS.length);
  });
  it('gives anything that needs Ctrl+Cmd other keys elsewhere', () => {
    expect(SHORTCUTS.filter((s) => s.ctrl && !s.elsewhere).length).toBe(0);
  });
  it('reads the keys as a Mac sends them', () => {
    expect(mac('S', 'KeyS', 'cmd shift')).toBe('strikethrough');
    expect(mac('s', 'KeyS', 'cmd ctrl')).toBe('toggleFolders');
    expect(mac('&', 'Digit7', 'cmd shift')).toBe('bulletList');
    expect(mac('ƒ', 'KeyF', 'cmd alt')).toBe('searchNotes');
    expect(mac('f', 'KeyF', 'cmd')).toBe('findInNote');
    expect(mac('ArrowUp', 'ArrowUp', 'cmd ctrl')).toBe('moveUp');
  });
  it('reads the keys as Windows sends them', () => {
    expect(windows('S', 'KeyS', 'ctrl shift')).toBe('strikethrough');
    expect(windows('\\', 'Backslash', 'ctrl')).toBe('toggleFolders');
    expect(windows('s', 'KeyS', 'ctrl')).toBe(undefined);
  });
  it('leaves ordinary typing and other combinations alone', () => {
    expect(mac('s', 'KeyS', '')).toBe(undefined);
    expect(mac('s', 'KeyS', 'cmd')).toBe(undefined);
    expect(mac('b', 'KeyB', 'ctrl')).toBe(undefined);
  });
  it('follows the keyboard layout for letters', () => {
    // Dvorak: the key in B's place types x.
    expect(mac('x', 'KeyB', 'cmd')).toBe(undefined);
    expect(mac('b', 'KeyN', 'cmd')).toBe('bold');
  });
});

describe('shortcut handlers', () => {
  it('asks the newest one, and reports when it declines', () => {
    const calls: string[] = [];
    const first = addHandlers({ current: { newNote: () => void calls.push('first') } });
    const second = addHandlers({ current: { newNote: () => void calls.push('second'), tick: () => false } });
    expect(run('newNote')).toBe(true);
    expect(run('tick')).toBe(false);
    expect(available().map((s) => s.id).join()).toBe('newNote,tick');
    second();
    run('newNote');
    expect(calls.join()).toBe('second,first');
    first();
    expect(run('newNote')).toBe(false);
  });
  it('does nothing while something covers the notes', () => {
    const remove = addHandlers({ current: { newNote: () => {} } });
    const resume = pauseShortcuts();
    expect(run('newNote')).toBe(false);
    resume();
    expect(run('newNote')).toBe(true);
    remove();
  });
});
