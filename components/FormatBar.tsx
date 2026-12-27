import React, { useEffect, useState } from 'react';
import { ScrollView, Text as RNText, View } from 'react-native';
import Animated, {
  useAnimatedStyle,
  useDerivedValue,
} from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useKeyboardHeight } from '@/lib/layout/useKeyboardHeight';
import {
  ChevronLeft,
  Code,
  Highlighter,
  Mic,
  Quote,
  X,
} from 'lucide-react-native';

import { Breathe } from './Breathe';
import { FORMAT_LETTERS } from './formatLetters';
import { FormatPanel, type FormatControls } from './FormatPanel';
import { IconButton } from './IconButton';
import { ListeningBar, type VoiceControls } from './ListeningBar';
import { useVoicePhase } from '@/lib/voice/useVoice';
import { BulletedList, CircleChecklist, DashedList, Indent, NumberedList, Outdent } from './icons';
import { HUE_DOT, HueSwatches } from './HueSwatches';
import { BAR, DOCK, ROW_GAP } from '@/lib/layout/formatPanel';
import { spring, SPRING_EXPAND } from '@/lib/theme/motion';
import { BAR_ORDER, type BarTool } from '@/lib/notes/toolbarContext';
import { LIST_KINDS } from '@/lib/notes/formatUse';
import { useLastUsed } from '@/lib/notes/useFormatUse';

/**
 * The phone's formatting: a bar above the keyboard, and a panel that takes the
 * keyboard's place. Both follow Adam's recording of Apple Notes; the sizes are
 * in lib/layout/formatPanel.ts.
 *
 * The bar is one row that scrolls sideways, in a fixed order -- a button that
 * stays put is one you can reach without looking. One slot moves, right after
 * Aa (Stage 8b): on a list line it holds Outdent and Indent, anywhere else the
 * list type you last used.
 */
const TOOLS: Record<BarTool, { icon?: React.ComponentType<any>; label: string }> = {
  checklist: { icon: CircleChecklist, label: 'Checklist' },
  bold: { label: 'Bold' },
  italic: { label: 'Italic' },
  underline: { label: 'Underline' },
  strikethrough: { label: 'Strikethrough' },
  highlight: { icon: Highlighter, label: 'Highlight' },
  textColor: { icon: Highlighter, label: 'Highlight colour' },
  outdent: { icon: Outdent, label: 'Outdent' },
  indent: { icon: Indent, label: 'Indent' },
  blockquote: { icon: Quote, label: 'Block quote' },
  bulletList: { icon: BulletedList, label: 'Bulleted list' },
  dashedList: { icon: DashedList, label: 'Dashed list' },
  numberedList: { icon: NumberedList, label: 'Numbered list' },
  code: { icon: Code, label: 'Code' },
};

export interface FormatBarProps extends FormatControls {
  /** The bar is wanted: someone is typing, or text is selected. */
  visible: boolean;
  /** The panel is in the keyboard's place. The bar gives way to it. */
  panelOpen: boolean;
  onOpenPanel: () => void;
  onClosePanel: () => void;
  /** How much of the screen's bottom each covers, so the note ends above it. */
  onBarHeight: (height: number) => void;
  onPanelHeight: (height: number) => void;
  /** Missing where the device can't turn speech into text by itself. */
  voice?: VoiceControls;
}

export function FormatBar({
  visible,
  panelOpen,
  onOpenPanel,
  onClosePanel,
  onBarHeight,
  onPanelHeight,
  voice,
  ...controls
}: FormatBarProps) {
  const { active, blocked, onRun, hue, onPickHue } = controls;
  const listening = useVoicePhase() !== 'off' && !!voice;
  const barShown = visible && !panelOpen;
  const last = useLastUsed();
  const onListLine = LIST_KINDS.some((kind) => active[kind] === true);
  const front: BarTool[] = onListLine ? ['outdent', 'indent'] : [last.list];
  const rest = BAR_ORDER.filter(
    (key) => !front.includes(key) && key !== 'outdent' && key !== 'indent'
  );

  // The colours replace the bar's buttons, so they don't cover the note. Put
  // away with the bar, so it never comes back mid-pick.
  const [huesOpen, setHuesOpen] = useState(false);
  useEffect(() => {
    if (!barShown) setHuesOpen(false);
  }, [barShown]);

  const insets = useSafeAreaInsets();
  const keyboardHeight = useKeyboardHeight();
  // Clear of the home indicator for the moment the bar outlives the keyboard.
  const bottomPad = useDerivedValue(() => (keyboardHeight.value > 0 ? 0 : insets.bottom));

  // Riding the keyboard and appearing are two entries in ONE transform. Two
  // styles would replace each other, and the bar would stop following.
  const barStyle = useAnimatedStyle(() => ({
    opacity: spring(barShown ? 1 : 0, SPRING_EXPAND),
    transform: [
      { translateY: -keyboardHeight.value },
      { translateY: spring(barShown ? 0 : BAR.height + BAR.aboveKeyboard, SPRING_EXPAND) },
    ],
    paddingBottom: bottomPad.value + BAR.aboveKeyboard,
  }));

  const [panelHeight, setPanelHeight] = useState(320);
  // Past the home indicator too: while the panel is away, the note's pane ends
  // above that strip, and the panel's top edge would show in it.
  const away = panelHeight + insets.bottom + 40;
  const panelStyle = useAnimatedStyle(() => ({
    transform: [{ translateY: spring(panelOpen ? 0 : away, SPRING_EXPAND) }],
  }));

  const slot = (key: string, child: React.ReactNode) => (
    <View key={key} style={{ width: BAR.pitch, alignItems: 'center' }}>
      {child}
    </View>
  );

  return (
    <>
      <Animated.View
        // 'none' while hidden: a bar on its way out must not take a tap meant
        // for the note.
        pointerEvents={barShown ? 'box-none' : 'none'}
        style={[{ position: 'absolute', left: 0, right: 0, bottom: 0 }, barStyle]}
        onLayout={(e) => onBarHeight(e.nativeEvent.layout.height)}
      >
        <Breathe
          scrolls
          className="bg-popover border border-border"
          containerStyle={{ marginHorizontal: BAR.side, marginTop: 8 }}
          style={{
            height: BAR.height,
            borderRadius: BAR.height / 2,
            overflow: 'hidden',
          }}
        >
          {listening ? <ListeningBar {...voice!} size={BAR.circle} /> : <ScrollView
            horizontal
            showsHorizontalScrollIndicator={false}
            keyboardShouldPersistTaps="always"
            contentContainerStyle={{ alignItems: 'center', height: BAR.height - 2 }}
          >
            {huesOpen ? (
              <>
                {slot(
                  'back',
                  <IconButton
                    icon={ChevronLeft}
                    label="Back to formatting"
                    surface="none"
                    onPress={() => setHuesOpen(false)}
                  />
                )}
                <HueSwatches
                  current={hue}
                  onPick={(key) => {
                    onPickHue(key);
                    setHuesOpen(false);
                  }}
                />
              </>
            ) : (
              <>
                {slot(
                  'styles',
                  <IconButton glyph="Aa" label="Text styles" surface="none" size={BAR.circle} circle={BAR.circle} onPress={onOpenPanel} />
                )}
                {voice
                  ? slot('voice', <IconButton icon={Mic} label="Dictate" surface="none" size={BAR.circle} circle={BAR.circle} onPress={voice.onStart} />)
                  : null}
                {[...front, ...rest].map((key) =>
                  slot(
                    key,
                    <IconButton
                      icon={key === 'textColor' ? HUE_DOT[hue] : TOOLS[key].icon}
                      {...FORMAT_LETTERS[key]}
                      label={TOOLS[key].label}
                      surface="none"
                      size={BAR.circle}
                      circle={BAR.circle}
                      selected={active[key] === true}
                      disabled={blocked?.[key] === true}
                      disabledReason="Not available where the cursor is"
                      onPress={() => (key === 'textColor' ? setHuesOpen(true) : onRun(key))}
                      // Hold Highlight for its colours (Stage 8b).
                      onLongPress={key === 'highlight' ? () => setHuesOpen(true) : undefined}
                      delayLongPress={400}
                    />
                  )
                )}
              </>
            )}
          </ScrollView>}
        </Breathe>
      </Animated.View>

      <Animated.View
        pointerEvents={panelOpen ? 'auto' : 'none'}
        accessibilityElementsHidden={!panelOpen}
        importantForAccessibility={panelOpen ? 'auto' : 'no-hide-descendants'}
        onLayout={(e) => {
          const height = e.nativeEvent.layout.height;
          setPanelHeight(height);
          onPanelHeight(height + DOCK.side);
        }}
        className="bg-popover border border-border"
        style={[
          {
            position: 'absolute',
            left: DOCK.side,
            right: DOCK.side,
            bottom: DOCK.side,
            borderRadius: DOCK.radius,
            paddingHorizontal: 16,
            paddingTop: 12,
            paddingBottom: Math.max(16, insets.bottom - DOCK.side),
            gap: 10,
          },
          panelStyle,
        ]}
      >
        <View style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' }}>
          <RNText maxFontSizeMultiplier={1.3} className="text-lg font-bold text-foreground">
            Format
          </RNText>
          <IconButton icon={X} label="Close format panel" onPress={onClosePanel} />
        </View>
        <FormatPanel {...controls} gap={ROW_GAP} />
      </Animated.View>
    </>
  );
}
