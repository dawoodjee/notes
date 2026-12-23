import React from 'react';
import { Dimensions, Platform, Pressable, useWindowDimensions, View } from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { useTheme } from '@/contexts/ThemeContext';
import { useVault } from '@/contexts/VaultContext';
import { backdropColour, sheetShape, SHEET_WIDTH } from '@/lib/layout/sheetShape';
import { useEditorChrome } from '@/lib/layout/useEditorChrome';
import { ModalBottomSheet } from './ModalSheet';

/**
 * Draws a sheet's contents in its shape: the whole screen on a phone, a card in
 * the middle on iPad and web. Pressing beside the card closes it.
 */
export function SheetFrame({
  width = SHEET_WIDTH,
  height = 640,
  fitContent = false,
  onClose,
  children,
}: {
  width?: number;
  height?: number;
  /** Web: only as tall as what's inside, up to `height`, then it scrolls. */
  fitContent?: boolean;
  onClose: () => void;
  children: React.ReactNode;
}) {
  const phone = useEditorChrome() === 'phone';
  const insets = useSafeAreaInsets();
  const shape = sheetShape({ phone, window: useWindowDimensions(), insets, width, height });

  if (shape.kind === 'cover') {
    return (
      <View
        className="bg-background"
        style={{ flex: 1, paddingTop: insets.top, paddingBottom: insets.bottom }}
      >
        {children}
      </View>
    );
  }

  return (
    <View style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}>
      <Pressable
        onPress={onClose}
        style={{ position: 'absolute', top: 0, left: 0, right: 0, bottom: 0 }}
        className="web:cursor-default"
        accessibilityLabel="Close"
      />
      <View
        className="bg-background border border-border/60"
        style={{
          width: shape.width,
          borderRadius: 20,
          overflow: 'hidden',
          ...(fitContent && Platform.OS === 'web'
            ? { maxHeight: shape.height }
            : { height: shape.height }),
        }}
      >
        {children}
      </View>
    </View>
  );
}

/**
 * The app's sheet: Settings, Sync & Devices, the folder picker, the passcode.
 *
 * Underneath is still the native bottom sheet, opened to the full height, for
 * what it already does well: it sits above everything, keeps React context
 * (a Modal's portal doesn't), routes Android's Back, and drags down to close.
 */
export function AppSheet({
  isOpen,
  onClose,
  onRequestClose = onClose,
  dragToClose = true,
  width,
  height,
  fitContent,
  children,
}: {
  isOpen: boolean;
  onClose: () => void;
  /** Back on Android, Escape on web. Pass it to step out of a sub-view first. */
  onRequestClose?: () => void;
  /**
   * Turn off when closing can be refused. A drag has already moved the sheet
   * away by the time anyone can refuse it.
   */
  dragToClose?: boolean;
  width?: number;
  height?: number;
  fitContent?: boolean;
  children: React.ReactNode;
}) {
  const { colors } = useTheme();
  const { status } = useVault();
  const window = useWindowDimensions();

  // The sheet floats above the whole app, the lock screen included, so it
  // steps out of the way while locked and comes back after.
  const open = isOpen && status !== 'locked';

  // Points, not a fraction: the library reads 0.8 as under one point. The
  // native sheet trims this to the window; the browser's stand-in doesn't.
  const fullHeight = Platform.OS === 'web' ? window.height : Dimensions.get('screen').height;

  return (
    <ModalBottomSheet
      nativeOverlay
      extendUnderStatusBar
      scrimColor={backdropColour(colors.background)}
      detents={[dragToClose ? 0 : { value: 0, programmatic: true }, fullHeight]}
      index={open ? 1 : 0}
      onSettle={(index) => {
        if (index === 0 && open) onClose();
      }}
      onRequestClose={onRequestClose}
    >
      <SheetFrame width={width} height={height} fitContent={fitContent} onClose={onClose}>
        {children}
      </SheetFrame>
    </ModalBottomSheet>
  );
}
