import { describe, expect, it } from './harness';
import { nameAndVersion, versionFrom } from '../lib/about';
const appJson = require('../app.json') as { expo: { version: string } };

describe('About: the version', () => {
  it("reads app.json's version", () => {
    expect(versionFrom(appJson.expo)).toBe(appJson.expo.version);
    expect(nameAndVersion(versionFrom(appJson.expo))).toBe(`open-notes ${appJson.expo.version}`);
  });
  it('gives "" when the version is missing or odd, and the name stands alone', () => {
    expect(versionFrom(null)).toBe('');
    expect(versionFrom(undefined)).toBe('');
    expect(versionFrom({})).toBe('');
    expect(versionFrom({ version: 3 })).toBe('');
    expect(nameAndVersion('')).toBe('open-notes');
  });
});
