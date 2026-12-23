import React, { createContext, useContext, useMemo, useState } from 'react';
import { Linking, Pressable, ScrollView, Text as RNText, View, type ScrollViewProps } from 'react-native';
import { Gesture, GestureDetector, type NativeGesture } from 'react-native-gesture-handler';
import Animated, {
  ReduceMotion,
  runOnJS,
  useAnimatedRef,
  useAnimatedStyle,
  useScrollOffset,
  useSharedValue,
  withDelay,
  withSequence,
  withTiming,
  type SharedValue,
} from 'react-native-reanimated';

import { logIssue } from '@/lib/errors/issueLog';
import { wholePixels } from '@/lib/layout/pixels';
import { dragFor, pullDistance, staysOpen } from '@/lib/notes/pull';
import { SAYINGS, nextSayingIndex, sayingSearchUrl, type Saying } from '@/lib/notes/sayings';
import { EASE } from '@/lib/theme/motion';

/** The least room a saying gets, and what iOS's pull control holds open. */
export const SAYING_SPACE = 64;
const HOLD_MS = 4000;

const settle = { duration: 320, easing: EASE.inOut, reduceMotion: ReduceMotion.System };

type Scroller = { native: NativeGesture; offset: SharedValue<number> };
const ScrollerContext = createContext<Scroller | null>(null);

/**
 * Android's pull-down saying. The list follows the finger and uncovers it; let
 * go with it showing and the list rests open for a few seconds, then closes.
 *
 * Ours rather than the system's pull control, which only ever says "pulled far
 * enough" and never moves the list. The list must use `PullScroll` as its
 * scroller, so the two can agree on who has the finger.
 */
export function PullForSaying({ enabled, children }: { enabled: boolean; children: React.ReactNode }) {
  const [index, setIndex] = useState(() => nextSayingIndex(null));
  const showNext = () => setIndex((i) => nextSayingIndex(i));

  const offset = useSharedValue(0);
  const slide = useSharedValue(0);
  const sayingHeight = useSharedValue(0);
  const downX = useSharedValue(0);
  const downY = useSharedValue(0);
  const dragBase = useSharedValue(0);
  const claimed = useSharedValue(false);
  /** This saying has rested open, so the next pull gets another. */
  const seen = useSharedValue(false);

  const native = useMemo(() => Gesture.Native(), []);
  const scroller = useMemo(() => ({ native, offset }), [native, offset]);

  // Only once it is out of sight, so the words never change while being read.
  const closed = (done?: boolean) => {
    'worklet';
    if (!done || !seen.value) return;
    seen.value = false;
    runOnJS(showNext)();
  };

  const pull = Gesture.Pan()
    .enabled(enabled)
    // The list waits for this one to decide, and it decides within a few
    // points: it wants the finger only for a downward pull from the very top,
    // or for any vertical drag while a saying is showing.
    .blocksExternalGesture(native)
    .manualActivation(true)
    .onTouchesDown((e, manager) => {
      claimed.value = false;
      const t = e.allTouches[0];
      downX.value = t.absoluteX;
      downY.value = t.absoluteY;
      if (e.numberOfTouches > 1 || (offset.value > 0.5 && slide.value === 0)) manager.fail();
    })
    .onTouchesMove((e, manager) => {
      if (claimed.value) return;
      const t = e.allTouches[0];
      const dx = Math.abs(t.absoluteX - downX.value);
      const dy = t.absoluteY - downY.value;
      const vertical = Math.abs(dy) > dx;
      if (vertical && (dy > 6 || (slide.value > 0 && dy < -6))) {
        claimed.value = true;
        manager.activate();
      } else if (dx > 10 || dy < -6 || (slide.value === 0 && dy < -2)) {
        manager.fail();
      }
    })
    .onStart((e) => {
      // Caught partway, it carries on from where it is.
      dragBase.value = dragFor(slide.value) - e.translationY;
    })
    .onUpdate((e) => {
      slide.value = pullDistance(dragBase.value + e.translationY);
    })
    .onFinalize(() => {
      if (!claimed.value) return;
      claimed.value = false;
      if (!staysOpen(slide.value, sayingHeight.value)) {
        slide.value = withTiming(0, settle, closed);
        return;
      }
      seen.value = true;
      slide.value = withSequence(
        ReduceMotion.Never,
        withTiming(sayingHeight.value, settle),
        withDelay(HOLD_MS, withTiming(0, settle, closed), ReduceMotion.Never)
      );
    });

  const listStyle = useAnimatedStyle(() => ({ transform: [{ translateY: slide.value }] }));
  // Only the uncovered part shows, so the list's edge really does cover it.
  const clipStyle = useAnimatedStyle(() => ({ height: slide.value }));

  return (
    <GestureDetector gesture={pull}>
      <View style={{ flex: 1, overflow: 'hidden' }} collapsable={false}>
        <Animated.View
          style={[{ position: 'absolute', top: 0, left: 32, right: 32, overflow: 'hidden' }, clipStyle]}
        >
          <View
            // Out of the flow, so the clip around it can't squash it.
            style={{ position: 'absolute', top: 0, left: 0, right: 0 }}
            onLayout={(e) => {
              sayingHeight.value = wholePixels(e.nativeEvent.layout.height);
            }}
          >
            <SayingText saying={SAYINGS[index]} />
          </View>
        </Animated.View>
        <Animated.View style={[{ flex: 1 }, listStyle]}>
          <ScrollerContext.Provider value={scroller}>{children}</ScrollerContext.Provider>
        </Animated.View>
      </View>
    </GestureDetector>
  );
}

/**
 * The list's scroller inside `PullForSaying`.
 *
 * It leaves out the "started gliding" and "stopped gliding" messages. React
 * Native uses them to turn a tap on a gliding list into "stop", and when
 * another gesture takes the finger, "stopped" may never come: the list then
 * swallows every tap. Android stops a glide on touch by itself.
 */
export function PullScroll({ ref, ...props }: ScrollViewProps & { ref?: React.Ref<ScrollView> }) {
  const scroller = useContext(ScrollerContext);
  if (!scroller) throw new Error('PullScroll belongs inside PullForSaying');
  const animatedRef = useAnimatedRef<ScrollView>();
  // Read off the scroller itself, not through JS: "is it at the top?" has to
  // be right at the moment the finger lands.
  useScrollOffset(animatedRef, scroller.offset);
  const setRef = React.useCallback(
    (node: ScrollView | null) => {
      if (node) animatedRef(node);
      if (typeof ref === 'function') ref(node);
      else if (ref) ref.current = node;
    },
    [animatedRef, ref]
  );
  return (
    <GestureDetector gesture={scroller.native}>
      <ScrollView {...props} ref={setRef} onMomentumScrollBegin={undefined} onMomentumScrollEnd={undefined} />
    </GestureDetector>
  );
}

/** A saying and, quieter beneath it, who it is from. Tapping it looks it up. */
export function SayingText({ saying }: { saying: Saying }) {
  const lookUp = () =>
    void Linking.openURL(sayingSearchUrl(saying)).catch((err) =>
      logIssue('app:open-link', "Couldn't open the link", err)
    );
  return (
    <Pressable
      onPress={lookUp}
      accessibilityRole="link"
      accessibilityHint="Searches Google for what it means"
      style={{
        minHeight: SAYING_SPACE,
        justifyContent: 'center',
        alignItems: 'center',
        paddingHorizontal: 14,
        paddingVertical: 8,
      }}
    >
      <RNText className="text-muted-foreground" style={{ fontSize: 14, lineHeight: 19, textAlign: 'center' }}>
        {saying.text}
      </RNText>
      <RNText
        className="text-muted-foreground"
        style={{ fontSize: 12, lineHeight: 16, marginTop: 3, opacity: 0.6, textAlign: 'center' }}
      >
        {saying.from}
      </RNText>
    </Pressable>
  );
}
