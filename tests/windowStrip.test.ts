import { describe, expect, it } from './harness';
import { besideNote, clearOf, NO_STRIP, stripFrom, windowEdges } from '../lib/layout/windowStrip';

describe('the installed app without its title strip', () => {
  it('finds the buttons on the left on a Mac and on the right on Windows', () => {
    expect(JSON.stringify(stripFrom({ x: 80, width: 1360, height: 38 }, 1440))).toBe(
      JSON.stringify({ left: 80, right: 0, height: 38 })
    );
    expect(JSON.stringify(stripFrom({ x: 0, width: 1300, height: 33 }, 1440))).toBe(
      JSON.stringify({ left: 0, right: 140, height: 33 })
    );
    expect(stripFrom({ x: 0, width: 0, height: 0 }, 1440)).toBe(NO_STRIP);
  });
  it('only the note clears the left, and only when it is the one pane open', () => {
    const left = (open: { folders: boolean; list: boolean }) =>
      (['folders', 'list', 'editor'] as const).filter((p) => windowEdges(p, open).left).join();
    expect(left({ folders: true, list: true })).toBe('');
    expect(left({ folders: false, list: true })).toBe('');
    expect(left({ folders: false, list: false })).toBe('editor');
  });
  it('rounds the corner of the pane beside the note', () => {
    expect(besideNote({ folders: true, list: true })).toBe('list');
    expect(besideNote({ folders: true, list: false })).toBe('folders');
    expect(besideNote({ folders: false, list: false })).toBe(null);
  });
  it('always gives the right side to the editor', () => {
    expect(windowEdges('editor', { folders: true, list: true }).right).toBe(true);
    expect(windowEdges('list', { folders: false, list: true }).right).toBe(false);
  });
  it('pads only as much as the buttons need', () => {
    expect(clearOf(0, 16)).toBe(16);
    expect(clearOf(80, 16)).toBe(88);
  });
});
