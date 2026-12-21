import { describe, expect, it } from './harness';
import { padBarLayout, padBarWidth } from '../lib/layout/padTopBar';
import { shortcutLabel } from '../lib/keyboard/shortcuts';

describe('padBarLayout', () => {
  it('all three formats and full gaps where there is room', () => {
    expect(padBarLayout(null).shown).toBe(3);
    expect(padBarLayout(1024).shown).toBe(3);
  });

  it('whatever it returns fits, down to where only Aa is left', () => {
    for (let w = padBarWidth(0, 12); w <= 1400; w++) {
      const { shown, gap } = padBarLayout(w);
      if (padBarWidth(shown, gap) > w) throw new Error(`overflow at ${w}`);
    }
    expect(padBarLayout(padBarWidth(3, 12) - 1).shown).toBe(2);
    expect(padBarLayout(padBarWidth(2, 12) - 1).shown).toBe(1);
    expect(padBarLayout(padBarWidth(1, 12) - 1).shown).toBe(0);
  });
});

describe('shortcutLabel', () => {
  it('as each system writes it, and nothing for a format without one', () => {
    expect(shortcutLabel('bold', true)).toBe('⌘B');
    expect(shortcutLabel('bold', false)).toBe('Ctrl+B');
    expect(shortcutLabel('checklist', true)).toBe('⇧⌘L');
    expect(shortcutLabel('nothing', true)).toBe('');
  });
});
