import React, { useMemo } from 'react';
import { Platform, StyleSheet, View, type ViewStyle } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import Animated, {
  measure,
  useAnimatedRef,
  useAnimatedStyle,
  useSharedValue,
} from 'react-native-reanimated';

import { useTheme } from '@/contexts/ThemeContext';
import { BREATHE, BREATHE_IN, BREATHE_OUT, timing, useReducedMotion } from '@/lib/theme/motion';

/** Wide enough to fade out well before its edge. */
const GLOW = 150;

/**
 * A bar of buttons that swells a little under a finger, with a faint glow that
 * follows it. Copied from Apple Notes' format bar, frame by frame.
 *
 * It only WATCHES the touch, so the buttons still get their taps. A bar that
 * stays put uses a `Manual` gesture, which never activates. A bar that scrolls
 * can't: the moment iOS starts scrolling it stops telling other gestures where
 * the finger is, and the glow froze with the bar stuck swollen. Its scroll view
 * reports its own touches instead (`Gesture.Native`).
 *
 * On web it is a plain view: a bar that moves under a passing cursor isn't calm.
 */
export function Breathe({
  className,
  style,
  containerStyle,
  scrolls = false,
  children,
}: {
  /** The bar's fill and border. */
  className?: string;
  /** The bar's own box. Needs a `borderRadius`, which the glow is clipped to. */
  style: ViewStyle;
  /** How it sits in its parent: `flex`, margins. */
  containerStyle?: ViewStyle;
  /** The bar is one ScrollView, passed as the only child. */
  scrolls?: boolean;
  children: React.ReactNode;
}) {
  const { colors } = useTheme();
  const reduced = useReducedMotion();
  const held = useSharedValue(0);
  const x = useSharedValue(0);

  const bar = useAnimatedRef<Animated.View>();
  const left = useSharedValue(0);

  const watch = useMemo(() => {
    // Every handler says 'worklet' itself. Babel only adds it to handlers
    // chained straight onto `Gesture.X()`, and one missed handler moves them
    // all to the slower JS thread.
    const letGo = () => {
      'worklet';
      held.value = timing(0, BREATHE_OUT);
    };
    const gesture = scrolls
      ? // A tap never "ends" for a scroll view, so listen for the finger itself.
        Gesture.Native()
          .onTouchesUp((e) => {
            'worklet';
            if (e.numberOfTouches === 0) letGo();
          })
          .onTouchesCancelled(letGo)
      : Gesture.Manual()
          .cancelsTouchesInView(false)
          .onTouchesUp((e, manager) => {
            'worklet';
            if (e.numberOfTouches === 0) manager.fail();
          })
          .onTouchesCancelled((_, manager) => {
            'worklet';
            manager.fail();
          });
    return gesture
      .enabled(!reduced)
      .onTouchesDown((e) => {
        'worklet';
        // From the window, not the view: inside a scroll view, the view's own
        // positions move with what has been scrolled.
        left.value = measure(bar)?.pageX ?? 0;
        x.value = (e.allTouches[0]?.absoluteX ?? 0) - left.value;
        held.value = timing(1, BREATHE_IN);
      })
      .onTouchesMove((e) => {
        'worklet';
        const touch = e.allTouches[0];
        if (touch) x.value = touch.absoluteX - left.value;
      })
      .onFinalize(letGo);
  }, [bar, held, left, reduced, scrolls, x]);

  /** A second way out, from React Native's own touches: if something else takes
   *  the finger over, the gesture above may never hear that it ended. */
  const release = scrolls
    ? undefined
    : () => {
        held.value = timing(0, BREATHE_OUT);
      };

  const swell = useAnimatedStyle(() => ({
    transform: [{ scale: 1 + held.value * (BREATHE.scale - 1) }],
  }));
  const follow = useAnimatedStyle(() => ({
    opacity: held.value,
    transform: [{ translateX: x.value - GLOW / 2 }],
  }));

  if (Platform.OS === 'web') {
    return (
      <View className={className} style={{ ...containerStyle, ...style }}>
        {children}
      </View>
    );
  }

  const body = (
    <Animated.View
      ref={bar}
      style={[containerStyle, swell]}
      onTouchEnd={release}
      onTouchCancel={release}
    >
      <View className={className} style={style}>
        {/* Clipped in a layer of its own. Clipping the bar itself would also cut
            off the buttons' touch areas, which reach past its edge. */}
        <View
          pointerEvents="none"
          style={[StyleSheet.absoluteFill, { borderRadius: style.borderRadius, overflow: 'hidden' }]}
        >
          <Animated.View
            style={[
              {
                position: 'absolute',
                top: '50%',
                marginTop: -GLOW / 2,
                width: GLOW,
                height: GLOW,
                experimental_backgroundImage: `radial-gradient(circle, ${colors.tintFill}${BREATHE.glow}, ${colors.tintFill}00 70%)`,
              } as ViewStyle,
              follow,
            ]}
          />
        </View>
        {scrolls ? <GestureDetector gesture={watch}>{children}</GestureDetector> : children}
      </View>
    </Animated.View>
  );
  return scrolls ? body : <GestureDetector gesture={watch}>{body}</GestureDetector>;
}
