import { describe, expect, it } from './harness';
import { tooManyPixels, usedImages } from '../lib/images/checks';

describe('web picture safety', () => {
  it('refuses oversized PNG, GIF and JPEG before decoding', () => {
    expect(tooManyPixels(Uint8Array.of(137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,1,0,0,0,1,0,0))).toBe(true);
    expect(tooManyPixels(Uint8Array.of(71,73,70,56,57,97,255,255,255,255))).toBe(true);
    expect(tooManyPixels(Uint8Array.of(255,216,255,192,0,17,8,255,255,255,255))).toBe(true);
    expect(tooManyPixels(Uint8Array.of(255,216,255))).toBe(false);
  });
  it('keeps every file on partial sync or a decryption failure, and counts trash', () => {
    const id = '3f0c9a52-6a1e-4c0b-9a57-0d6a1a2b3c4d';
    const trash = { body: `<img src="notes-image:${id}"/>`, isTrashed: true };
    expect(usedImages(false, [trash])).toBe(null);
    expect(usedImages(true, [trash, { body: '', decryptFailed: true }])).toBe(null);
    expect([...(usedImages(true, [trash]) ?? [])]).toEqual([id]);
  });
});
