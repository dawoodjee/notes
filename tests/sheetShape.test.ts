import { describe, it, expect } from './harness';
import { backdropColour, sheetShape } from '../lib/layout/sheetShape';

const size = { width: 560, height: 640 };

describe('sheetShape: one shape for every sheet', () => {
  it('covers the screen on a phone', () => {
    expect(sheetShape({ phone: true, window: { width: 390, height: 844 }, ...size })).toEqual({
      kind: 'cover',
    });
  });

  it('is a card of its own size on a wide screen', () => {
    expect(sheetShape({ phone: false, window: { width: 1440, height: 900 }, ...size })).toEqual({
      kind: 'card',
      ...size,
    });
  });

  it('A SHORT WINDOW shortens the card, clear of the bars, so Close stays reachable', () => {
    const shape = sheetShape({
      phone: false,
      window: { width: 1024, height: 400 },
      insets: { top: 24, bottom: 20 },
      ...size,
    });
    expect(shape).toEqual({ kind: 'card', width: 560, height: 308 });
  });
});

describe('backdropColour', () => {
  it('keeps the colour and sets how solid it is', () => {
    expect(backdropColour('#151612', 0.95)).toBe('rgba(21, 22, 18, 0.95)');
  });
});
