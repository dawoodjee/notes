import { describe, it, expect } from './harness';
import { BAR_ORDER, isSupported } from '../lib/notes/toolbarContext';

describe("BAR_ORDER: the phone's bar", () => {
  it('EVERY BUTTON WORKS: nothing on it is something the editor cannot do', () => {
    expect(BAR_ORDER.filter((key) => !isSupported(key))).toEqual([]);
  });

  it('never repeats a button', () => {
    expect(new Set(BAR_ORDER).size).toBe(BAR_ORDER.length);
  });

  it("starts as Apple's does, with the checklist and then B I U S", () => {
    expect(BAR_ORDER.slice(0, 5)).toEqual([
      'checklist',
      'bold',
      'italic',
      'underline',
      'strikethrough',
    ]);
  });

  it('Dashed list sits right after Bulleted list', () => {
    expect(BAR_ORDER.indexOf('dashedList')).toBe(BAR_ORDER.indexOf('bulletList') + 1);
  });
});
