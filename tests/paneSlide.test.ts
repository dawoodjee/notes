import { describe, expect, it } from './harness';
import { paneSlide, slideOffset } from '../lib/layout/paneSlide';

const W = { folders: 240, list: 320 };
const both = { folders: true, list: true };
const none = { folders: false, list: false };
const listOnly = { folders: false, list: true };

describe('paneSlide', () => {
  it('maximising sends both panes out together', () => {
    expect(paneSlide(both, none, W)).toEqual({ direction: 'closing', moving: both, distance: 560 });
  });
  it('hiding only the folders moves by their width', () => {
    expect(paneSlide(both, listOnly, W)!.distance).toBe(240);
  });
  it('nothing to do when nothing changed, or nothing was ever measured', () => {
    expect(paneSlide(both, both, W)).toBe(null);
    expect(paneSlide(none, both, { folders: 0, list: 0 })).toBe(null);
  });
  it('starts where things were and ends where they belong', () => {
    const out = paneSlide(both, none, W)!;
    expect([slideOffset(out, true, 0), slideOffset(out, true, 1)]).toEqual([-0, -560]);
    expect([slideOffset(out, false, 0), slideOffset(out, false, 1)]).toEqual([560, 0]);
    const back = paneSlide(none, both, W)!;
    expect([slideOffset(back, true, 0), slideOffset(back, false, 0)]).toEqual([-560, -560]);
  });
});
