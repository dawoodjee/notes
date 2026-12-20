import { describe, it, expect } from './harness';
import { encodeLinkQr } from '../lib/crypto/deviceLink';
import { brandedQr, DOT_RADIUS, QUIET } from '../lib/qr/brandedQr';

const link = encodeLinkQr({
  id: '3f2b8c1e-7a4d-4e0b-9c55-0d6a1b2c3d4e',
  publicKey: new Uint8Array(32).map((_, i) => (i * 73 + 19) % 256),
});
const qr = brandedQr(link);
const dots = [...qr.dots.matchAll(/M([\d.]+) ([\d.]+)a/g)].map((m) => ({
  x: Number(m[1]) + DOT_RADIUS,
  y: Number(m[2]),
}));

describe('brandedQr: a smiling code that still scans', () => {
  it('HIDES UNDER 5% of the code, well inside the 15% it can lose', () => {
    expect(qr.hiddenShare < 0.05).toBe(true);
  });

  it('keeps the empty margin on every side', () => {
    const inside = (n: number) => n > QUIET && n < qr.extent - QUIET;
    expect(dots.length > 0 && dots.every((d) => inside(d.x) && inside(d.y))).toBe(true);
  });

  it('leaves the middle clear for the smile', () => {
    const mid = qr.extent / 2;
    expect(dots.some((d) => Math.abs(d.x - mid) < 6.5 && Math.abs(d.y - mid) < 2.5)).toBe(false);
  });

  it('draws three eyes, each a ring and a centre', () => {
    expect((qr.eyes.match(/M/g) ?? []).length).toBe(9);
  });
});
