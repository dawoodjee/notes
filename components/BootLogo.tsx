import { Image } from 'react-native';

import { LOGO_BOX } from '@/lib/theme/splash';

const SPLASH_LOGO = {
  light: require('@/assets/images/splash-light.png'),
  dark: require('@/assets/images/splash-dark.png'),
};

/** The native splash's own picture, at its size and place. */
export function BootLogo({ scheme }: { scheme: 'light' | 'dark' }) {
  return (
    <Image
      source={SPLASH_LOGO[scheme]}
      style={{ width: LOGO_BOX, height: LOGO_BOX }}
      resizeMode="contain"
    />
  );
}
