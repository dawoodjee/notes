import { describe, it, expect } from './harness';
import { placeUnder } from '../lib/layout/formatPanel';

const button = (x: number) => ({ x, y: 10, width: 36, height: 36 });

describe('placeUnder: the format panel hangs from its button', () => {
  it('is centred under the button', () => {
    const p = placeUnder(button(700), { width: 1440, height: 900 });
    expect(p.left + p.width / 2).toBe(718);
    expect(p.top).toBe(54);
  });

  it('stays inside the window beside either edge', () => {
    const window = { width: 1024, height: 768 };
    const right = placeUnder(button(1000), window);
    expect(right.left + right.width).toBe(1016);
    expect(placeUnder(button(0), window).left).toBe(8);
  });

  it('A SHORT WINDOW limits its height, so its last row is never cut off', () => {
    const p = placeUnder(button(700), { width: 1440, height: 220 });
    expect(p.top + p.maxHeight).toBe(212);
  });

  it('shrinks to fit a window narrower than it is', () => {
    expect(placeUnder(button(100), { width: 320, height: 700 }).width).toBe(304);
  });
});
