import { useAnimatedKeyboard } from 'react-native-reanimated';

/** The on-screen keyboard's height, following it as it moves. Web has its own
 *  version of this file: the library has none there, and warns if asked. */
export const useKeyboardHeight = () => useAnimatedKeyboard().height;
