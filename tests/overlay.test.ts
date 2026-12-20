import { describe, it, expect } from './harness';
import { claimOverlay } from '../lib/layout/overlay';

describe('claimOverlay: one thing open at a time', () => {
  it('opening a second closes the first', () => {
    const closed: string[] = [];
    claimOverlay(() => closed.push('menu'));
    const release = claimOverlay(() => closed.push('panel'));
    expect(closed).toEqual(['menu']);
    release();
  });

  it('one that already closed is not closed again', () => {
    const closed: string[] = [];
    claimOverlay(() => closed.push('menu'))();
    claimOverlay(() => closed.push('sheet'))();
    expect(closed).toEqual([]);
  });

  it('A LATE RELEASE does not free the slot under its new owner', () => {
    // React runs the first one's cleanup after the second has already opened.
    const closed: string[] = [];
    const releaseMenu = claimOverlay(() => closed.push('menu'));
    claimOverlay(() => closed.push('panel'));
    releaseMenu();
    claimOverlay(() => closed.push('sheet'))();
    expect(closed).toEqual(['menu', 'panel']);
  });
});
