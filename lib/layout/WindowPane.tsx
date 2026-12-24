import React, { createContext, useContext, useEffect, useMemo, useState } from 'react';
import { Platform, useWindowDimensions, View } from 'react-native';
import { SafeAreaInsetsContext, useSafeAreaInsets } from 'react-native-safe-area-context';

import { editorChrome } from './editorChrome';
import { useEditorChrome } from './useEditorChrome';
import { useTheme } from '@/contexts/ThemeContext';
import { TOP_BAR_HEIGHT } from './chromeMetrics';
import { besideNote, NO_STRIP, stripFrom, windowEdges, type Pane, type WindowStrip } from './windowStrip';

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

/**
 * The installed app with the browser's own title strip above it, which a new
 * install starts with. The strip is painted in the note's colour too.
 */
const underTitleStrip = () =>
  Platform.OS === 'web' &&
  typeof window !== 'undefined' &&
  !!window.matchMedia?.('(display-mode: standalone)').matches;

/** How round the side panes' free top corner is. */
const CORNER = 12;

/**
 * Around a pane, for the window's buttons.
 *
 * The browser paints ONE colour behind both top corners of the window, and the
 * list and the note have different backgrounds, so one corner always showed a
 * patch of the wrong colour. Now the top of the window is a single bar in the
 * note's colour, which is what the browser is told (`theme-color`), and the
 * folders and list start below it (Adam's choice, 2026-12-23).
 */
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
  // Folders floating over the list (not one of the panes) keep their own place.
  const below = strip.height > 0 && (pane === 'list' || (pane === 'folders' && folders));
  const desktop = useEditorChrome() === 'desktop';
  const rounded = besideNote({ folders, list }) === pane;
  const top = below ? TOP_BAR_HEIGHT : 0;
  return (
    <Edge.Provider value={value}>
      {below || (rounded && desktop && underTitleStrip()) ? (
        <View style={{ height: '100%', flexDirection: 'row', paddingTop: top }}>
          {children}
          {below ? (
            <View
              {...windowBar}
              className="bg-background"
              style={{ position: 'absolute', top: 0, left: 0, right: 0, height: top }}
            />
          ) : null}
          {rounded ? <RoundCorner top={top} /> : null}
        </View>
      ) : (
        children
      )}
    </Edge.Provider>
  );
}

/** Painted over the pane's square corner. Clipping the pane instead would also
 *  cut the resize handle, which sticks out past its edge. */
function RoundCorner({ top }: { top: number }) {
  const { colors } = useTheme();
  return (
    <View
      pointerEvents="none"
      style={
        {
          position: 'absolute',
          top,
          right: 0,
          width: CORNER,
          height: CORNER,
          backgroundImage: `radial-gradient(circle at 0 100%, transparent ${CORNER - 0.5}px, ${colors.background} ${CORNER}px)`,
        } as object
      }
    />
  );
}

/** How much of this bar's sides the window's buttons cover; 0 everywhere else. */
export const useWindowButtons = () => useContext(Edge);
