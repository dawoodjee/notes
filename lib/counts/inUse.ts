import { AppState } from 'react-native';

/** Whether someone is using the app now. On a phone, having it in front is
 *  using it: the screen goes dark by itself otherwise. See inUse.web.ts. */
export const inUse = (): boolean => AppState.currentState === 'active';
