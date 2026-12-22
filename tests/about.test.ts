import { describe, expect, it } from './harness';
import { ABOUT, nameAndVersion, versionFrom, withTestBuild } from '../lib/about';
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

describe('About: the stage', () => {
  it('says Beta, and keeps it out of the quiet version line', () => {
    expect(ABOUT.stage).toBe('Beta');
    expect(nameAndVersion('0.3.2')).toBe('open-notes 0.3.2');
  });
});

describe('About: test builds', () => {
  it('adds the test build number, and nothing when there is none', () => {
    expect(withTestBuild('0.3.2', '4')).toBe('0.3.2-4');
    expect(withTestBuild('0.3.2', undefined)).toBe('0.3.2');
    expect(withTestBuild('0.3.2', ' ')).toBe('0.3.2');
  });
});
