import { describe, expect, it } from './harness';
import { blockSpace, readWriting } from '../lib/settings/writing';
import { ALL_SETTING_KEYS, WRITING_KEY } from '../lib/settings/settingKeys';
import { isValidSettingKey } from '../lib/settings/settingRowId';

describe('Settings > Writing', () => {
  it('spaces headings and lists unless someone turned it off', () => {
    for (const none of [null, undefined, 'x', 3, [], {}, { blockSpacing: 'no' }]) {
      expect(readWriting(none).blockSpacing).toBe(true);
    }
    expect(readWriting({ blockSpacing: false }).blockSpacing).toBe(false);
  });
  it('off is no space at all', () => {
    expect(blockSpace(true, 'desktop')).toBe(6);
    expect(blockSpace(true, 'phone')).toBe(8);
    expect(blockSpace(false, 'phone')).toBe(0);
  });
  it('syncs like the other settings', () => {
    expect(ALL_SETTING_KEYS.includes(WRITING_KEY)).toBe(true);
    expect(isValidSettingKey(WRITING_KEY)).toBe(true);
  });
});
