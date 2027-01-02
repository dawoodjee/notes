import { describe, expect, it } from './harness';
import { tooManyPixels, usedImages } from '../lib/images/checks';

import { htmlToMarkdown } from '../lib/dataio/htmlToMarkdown';
import { markdownToHtml } from '../lib/dataio/markdownToHtml';
import { imageTag } from '../lib/images/imageTag';

import { stripMetadata } from '../lib/images/metadata';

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

describe('archive images', () => {
  it('uses a relative path and restores only validated archive pictures with escaped descriptions', () => {
    const image = { id: '3f0c9a52-6a1e-4c0b-9a57-0d6a1a2b3c4d', width: 30, height: 40, alt: '水 & "A" [B]' };
    const body = '<html>\n<p>' + imageTag(image) + '</p>\n</html>';
    const path = '../Images/' + image.id + '.png';
    const md = htmlToMarkdown(body, () => path).markdown;
    expect(md.includes('](' + path + ')')).toBe(true);
    expect(markdownToHtml(md, src => src === path ? image : undefined).html).toBe(body);
    expect(markdownToHtml(md).html.includes('notes-image:')).toBe(false);
  });
});
describe('canvas output', () => {
  it('removes even the EXIF that WebKit adds to a new JPEG, leaving scan bytes alone', () => {
    const file = Uint8Array.of(255,216,255,225,0,6,69,120,105,102,255,218,0,2,7,255,217);
    expect([...stripMetadata(file, 'image/jpeg')]).toEqual([255,216,255,218,0,2,7,255,217]);
  });
});
