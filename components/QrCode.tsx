import React, { useMemo } from 'react';
import Svg, { Path, Rect } from 'react-native-svg';
import { brandedQr, QUIET, SMILE_PATH } from '@/lib/qr/brandedQr';
import { PALETTE } from '@/lib/theme/palette';

const INK = PALETTE.light.foreground;
const PAPER = PALETTE.light.background;

/**
 * Our link code, drawn with react-native-svg. The shapes come from
 * lib/qr/brandedQr; this only colours them. All the dots are one path rather
 * than hundreds of circles, which keeps it cheap to render.
 *
 * Always dark on light, whatever the theme. Many camera decoders expect that
 * polarity, and an inverted code in dark mode is a common reason a scan
 * silently fails.
 */
export function QrCode({ value, size }: { value: string; size: number }) {
  const { extent, dots, eyes, smileTransform } = useMemo(() => brandedQr(value), [value]);
  return (
    <Svg width={size} height={size} viewBox={`0 0 ${extent} ${extent}`} accessibilityLabel="Link code">
      <Rect width={extent} height={extent} rx={QUIET} fill={PAPER} />
      <Path d={dots} fill={INK} />
      <Path d={eyes} fill={INK} fillRule="evenodd" />
      <Path d={SMILE_PATH} fill={INK} transform={smileTransform} />
    </Svg>
  );
}
