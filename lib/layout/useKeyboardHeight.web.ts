import { useSharedValue } from 'react-native-reanimated';

/** Always 0: a browser moves the page itself when its keyboard opens. */
export const useKeyboardHeight = () => useSharedValue(0);
