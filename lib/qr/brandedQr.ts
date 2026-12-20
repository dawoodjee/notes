import createQr from 'qrcode-generator';

/**
 * The shapes of our link code: round dots, soft square "eyes" in the corners,
 * and the app's pencil smile in the middle.
 *
 * Pure geometry, measured in modules (one module = one QR square), so it can be
 * tested without drawing anything.
 *
 * The smile works because a QR code carries spare data. Level 'M' survives
 * losing about 15% of it, and the gap for the smile uses under 5%. Keep that
 * margin: glare and a shaky hand have to fit in it too.
 */

/** Modules of empty margin. The QR standard asks for four; scanners rely on it. */
export const QUIET = 4;
export const DOT_RADIUS = 0.43;
export const SMILE_GAP = { width: 13, height: 5 };

const EYE = 7;

/** The pencil stroke from the app icon, in the icon's own 1024 x 1024 units. */
export const SMILE_PATH =
  'M200 487C400 530 590 515 780 422Q786 419 794 419L864 415C871 415 873 421 868 426L812 474Q806 479 798 483C600 580 390 590 190 546A30 30 0 0 1 200 487Z';
const SMILE_BOX = { width: 707, centreX: 516.5, centreY: 494 };

export type BrandedQr = {
  /** Side of the whole drawing, margin included. */
  extent: number;
  dots: string;
  /** Rings and centres together; fill with the even-odd rule so rings stay hollow. */
  eyes: string;
  smileTransform: string;
  /** Dark modules hidden by the smile, as a share of the whole code. */
  hiddenShare: number;
};

function circle(cx: number, cy: number, r: number): string {
  return `M${cx - r} ${cy}a${r} ${r} 0 1 0 ${2 * r} 0a${r} ${r} 0 1 0 ${-2 * r} 0z`;
}

function roundedSquare(x: number, y: number, side: number, r: number): string {
  const s = side - 2 * r;
  return (
    `M${x + r} ${y}h${s}a${r} ${r} 0 0 1 ${r} ${r}v${s}a${r} ${r} 0 0 1 ${-r} ${r}` +
    `h${-s}a${r} ${r} 0 0 1 ${-r} ${-r}v${-s}a${r} ${r} 0 0 1 ${r} ${-r}z`
  );
}

export function brandedQr(value: string): BrandedQr {
  // Type 0 = the smallest code that fits.
  const qr = createQr(0, 'M');
  qr.addData(value);
  qr.make();
  const count = qr.getModuleCount();
  const extent = count + QUIET * 2;

  const gapLeft = (count - SMILE_GAP.width) / 2;
  const gapTop = (count - SMILE_GAP.height) / 2;
  const inGap = (row: number, col: number) =>
    row >= gapTop && row < gapTop + SMILE_GAP.height && col >= gapLeft && col < gapLeft + SMILE_GAP.width;
  const inEye = (row: number, col: number) =>
    (row < EYE && (col < EYE || col >= count - EYE)) || (row >= count - EYE && col < EYE);

  let dots = '';
  for (let row = 0; row < count; row++) {
    for (let col = 0; col < count; col++) {
      if (!qr.isDark(row, col) || inEye(row, col) || inGap(row, col)) continue;
      dots += circle(col + QUIET + 0.5, row + QUIET + 0.5, DOT_RADIUS);
    }
  }

  const far = count - EYE + QUIET;
  const eyes = [[QUIET, QUIET], [far, QUIET], [QUIET, far]]
    .map(([x, y]) => roundedSquare(x, y, 7, 2.4) + roundedSquare(x + 1, y + 1, 5, 1.4) + roundedSquare(x + 2, y + 2, 3, 0.95))
    .join('');

  const scale = (SMILE_GAP.width - 1.6) / SMILE_BOX.width;
  return {
    extent,
    dots,
    eyes,
    smileTransform: `translate(${extent / 2} ${extent / 2}) scale(${scale}) translate(${-SMILE_BOX.centreX} ${-SMILE_BOX.centreY})`,
    hiddenShare: (SMILE_GAP.width * SMILE_GAP.height) / (count * count),
  };
}
