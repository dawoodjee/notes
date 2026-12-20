import { Platform, useWindowDimensions } from 'react-native';

import { hasCoarsePointer } from '../notes/swipeIndent';
import { editorChrome, type EditorChromeKind } from './editorChrome';

/**
 * Which layout this window gets right now: phone, iPad or desktop. The one
 * place that asks the device; `editorChrome` holds the rule and its tests.
 * Follows a resize, Split View, or a browser moved to a touch screen.
 */
export function useEditorChrome(): EditorChromeKind {
  const { width } = useWindowDimensions();
  return editorChrome({
    width,
    platform: Platform.OS === 'ios' ? 'ios' : Platform.OS === 'web' ? 'web' : 'android',
    isPad: Platform.OS === 'ios' && Platform.isPad,
    touch: Platform.OS === 'web' && hasCoarsePointer(),
  });
}
