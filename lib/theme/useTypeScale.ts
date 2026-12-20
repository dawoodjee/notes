import { Platform, useWindowDimensions } from 'react-native';

import { editorChrome } from '../layout/editorChrome';
import { scaled, TYPE_SCALE, type TypeScale } from './typeScale';

/** A browser's text-size setting changes the root font size, and pixel sizes
 *  ignore it. iOS and Android scale text themselves, so they get 1. */
const rootFactor = () =>
  Platform.OS === 'web' && typeof document !== 'undefined'
    ? (parseFloat(getComputedStyle(document.documentElement).fontSize) || 16) / 16
    : 1;

const FACTOR = rootFactor();
const SCALES = {
  desktop: scaled(TYPE_SCALE.desktop, FACTOR),
  pad: scaled(TYPE_SCALE.pad, FACTOR),
  phone: scaled(TYPE_SCALE.phone, FACTOR),
};

/** The type scale for this window. Follows a resize or Split View. */
export function useTypeScale(): TypeScale {
  const { width } = useWindowDimensions();
  return SCALES[
    editorChrome({
      width,
      platform: Platform.OS as 'ios' | 'android' | 'web',
      isPad: Platform.OS === 'ios' && Platform.isPad,
    })
  ];
}
