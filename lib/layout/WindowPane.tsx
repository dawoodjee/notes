import React, { createContext, useContext, useEffect, useMemo, useState } from 'react';
import { Platform, useWindowDimensions, View } from 'react-native';
import { SafeAreaInsetsContext, useSafeAreaInsets } from 'react-native-safe-area-context';

import { editorChrome } from './editorChrome';
import { NO_STRIP, stripFrom, windowEdges, type Pane, type WindowStrip } from './windowStrip';

const Strip = createContext<WindowStrip>(NO_STRIP);
const Edge = createContext({ left: 0, right: 0 });

interface Overlay extends EventTarget {
  visible: boolean;
  getTitlebarAreaRect(): DOMRect;
}

const overlay = (): Overlay | undefined =>
  Platform.OS === 'web' && typeof navigator !== 'undefined'
    ? (navigator as unknown as { windowControlsOverlay?: Overlay }).windowControlsOverlay
    : undefined;

const read = (): WindowStrip => {
  const controls = overlay();
  return controls?.visible
    ? stripFrom(controls.getTitlebarAreaRect(), window.innerWidth)
    : NO_STRIP;
};

/**
 * Knows where the window's buttons are, for everything inside. In a narrow
 * window there is no room beside them, so the whole app starts below them
 * instead, the way it starts below a phone's notch.
 */
export function WindowStripProvider({ children }: { children: React.ReactNode }) {
  const [strip, setStrip] = useState(read);
  useEffect(() => {
    const controls = overlay();
    if (!controls) return;
    const update = () => setStrip(read());
    controls.addEventListener('geometrychange', update);
    return () => controls.removeEventListener('geometrychange', update);
  }, []);

  const { width } = useWindowDimensions();
  const narrow =
    editorChrome({ width, platform: 'web', isPad: false, touch: false }) === 'phone';
  const insets = useSafeAreaInsets();
  const below = useMemo(
    () => ({ ...insets, top: Math.max(insets.top, strip.height) }),
    [insets, strip.height]
  );

  if (strip.height === 0) return <>{children}</>;
  return (
    <Strip.Provider value={narrow ? NO_STRIP : strip}>
      <SafeAreaInsetsContext.Provider value={narrow ? below : insets}>
        {children}
        {narrow ? (
          <View
            {...windowBar}
            style={{ position: 'absolute', top: 0, left: 0, right: 0, height: strip.height }}
          />
        ) : null}
      </SafeAreaInsetsContext.Provider>
    </Strip.Provider>
  );
}

/** Put on a bar whose empty parts should drag the window (global.css). */
export const windowBar = (
  Platform.OS === 'web' ? { dataSet: { windowBar: 'true' } } : {}
) as object;

/** Around a pane, so its bar can make room for the window's buttons. */
export function WindowPane({
  pane,
  folders,
  list,
  children,
}: {
  pane: Pane;
  folders: boolean;
  list: boolean;
  children: React.ReactNode;
}) {
  const strip = useContext(Strip);
  const value = useMemo(() => {
    const touches = windowEdges(pane, { folders, list });
    return { left: touches.left ? strip.left : 0, right: touches.right ? strip.right : 0 };
  }, [pane, folders, list, strip]);
  return <Edge.Provider value={value}>{children}</Edge.Provider>;
}

/** How much of this bar's sides the window's buttons cover; 0 everywhere else. */
export const useWindowButtons = () => useContext(Edge);
