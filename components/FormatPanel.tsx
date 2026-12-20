import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  Platform,
  Pressable,
  ScrollView,
  Text as RNText,
  useWindowDimensions,
  View,
} from 'react-native';
import {
  Highlighter,
  Quote,
} from 'lucide-react-native';

import { Breathe } from './Breathe';
import { FORMAT_LETTERS } from './formatLetters';
import { IconButton } from './IconButton';
import { BulletedList, CircleChecklist, DashedList, Indent, NumberedList, Outdent } from './icons';
import { HUE_DOT, HueSwatches } from './HueSwatches';
import { PagePortal } from './PagePortal';
import { ROW_HEIGHT, placeUnder, type Rect } from '@/lib/layout/formatPanel';
import type { HueKey } from '@/lib/notes/colourPalette';
import { useEscape } from '@/lib/layout/useOverlay';
import { isSupported, type ToolKey } from '@/lib/notes/toolbarContext';
import { activeTextStyle } from '@/lib/notes/paragraphStyle';

/**
 * The format panel: one set of contents for every device, after Apple Notes'.
 *
 *   styles as pills, scrolling sideways, the active one filled
 *   B I U S  ·  highlighter and its colour
 *   the lists  ·  outdent and indent  ·  block quote
 *
 * Only where it opens differs. `FormatPopover` hangs it under the Aa button on
 * iPad and web; FormatBar.tsx puts it in the keyboard's place on a phone. Which
 * style is active and what is dimmed are decided in lib/notes.
 */

export interface FormatControls {
  active: Partial<Record<ToolKey, boolean>>;
  /** Tools that can't be applied where the cursor is. */
  blocked?: Partial<Record<ToolKey, boolean>>;
  onRun: (key: ToolKey) => void;
  /** The highlighter's current colour, and how to pick another. */
  hue: HueKey;
  onPickHue: (key: HueKey) => void;
}

const STYLES: { key: ToolKey; label: string; className: string }[] = [
  { key: 'heading', label: 'Title', className: 'text-xl font-bold' },
  { key: 'heading2', label: 'Heading', className: 'text-lg font-bold' },
  { key: 'heading3', label: 'Subheading', className: 'text-base font-bold' },
  { key: 'body', label: 'Body', className: 'text-base' },
  { key: 'codeBlock', label: 'Monostyled', className: 'text-base font-mono' },
];

type Tool = { key: ToolKey; icon?: React.ComponentType<any>; label: string };

const INLINE: Tool[] = [
  { key: 'bold', label: 'Bold' },
  { key: 'italic', label: 'Italic' },
  { key: 'underline', label: 'Underline' },
  { key: 'strikethrough', label: 'Strikethrough' },
];
const MARKS: Tool[] = [
  { key: 'highlight', icon: Highlighter, label: 'Highlight' },
  // Drawn as a dot in the current colour; opens the colours.
  { key: 'textColor', icon: Highlighter, label: 'Highlight colour' },
];
const LISTS: Tool[] = [
  { key: 'bulletList', icon: BulletedList, label: 'Bulleted list' },
  { key: 'dashedList', icon: DashedList, label: 'Dashed list' },
  { key: 'numberedList', icon: NumberedList, label: 'Numbered list' },
  { key: 'checklist', icon: CircleChecklist, label: 'Checklist' },
];
const NESTING: Tool[] = [
  { key: 'outdent', icon: Outdent, label: 'Outdent' },
  { key: 'indent', icon: Indent, label: 'Indent' },
];
const QUOTE: Tool[] = [{ key: 'blockquote', icon: Quote, label: 'Block quote' }];

/**
 * The styles are mutually exclusive, which is what `menuitemradio` means and
 * what makes `aria-checked` valid. Cast because React Native's own roles don't
 * include it.
 */
const MENU_RADIO = { role: 'menuitemradio' } as unknown as { role: 'menuitem' };

export function FormatPanel({
  active,
  blocked,
  onRun,
  hue,
  onPickHue,
  gap,
}: FormatControls & { gap: number }) {
  const style = activeTextStyle(active);
  const [huesOpen, setHuesOpen] = useState(false);

  // The active pill starts in view. The row is wider than the panel, and the
  // style you opened it to check must not be the one scrolled off the edge.
  const pills = useRef<ScrollView>(null);
  const showPill = useCallback((x: number) => {
    pills.current?.scrollTo({ x: Math.max(0, x - 24), animated: false });
  }, []);

  const unavailable = (key: ToolKey) => !isSupported(key) || blocked?.[key] === true;

  const capsule = (tools: Tool[]) => (
    <Breathe
      className="bg-foreground/10"
      containerStyle={{ flex: tools.length }}
      style={{ height: ROW_HEIGHT, borderRadius: ROW_HEIGHT / 2, flexDirection: 'row' }}
    >
      {tools.map(({ key, icon, label }, i) => (
        <View
          key={key}
          className={i > 0 ? 'border-l border-border' : ''}
          style={{ flex: 1, alignItems: 'center', justifyContent: 'center' }}
        >
          <IconButton
            icon={key === 'textColor' ? HUE_DOT[hue] : icon}
            {...FORMAT_LETTERS[key]}
            label={label}
            surface="none"
            circle={ROW_HEIGHT - 7}
            selected={key === 'textColor' ? huesOpen : active[key] === true}
            disabled={unavailable(key)}
            disabledReason={
              isSupported(key) ? 'Not available where the cursor is' : 'Not available in this editor yet'
            }
            onPress={() => (key === 'textColor' ? setHuesOpen((v) => !v) : onRun(key))}
          />
        </View>
      ))}
    </Breathe>
  );

  return (
    <View style={{ gap }}>
      <ScrollView
        ref={pills}
        horizontal
        showsHorizontalScrollIndicator={false}
        keyboardShouldPersistTaps="always"
        contentContainerStyle={{ gap: 4 }}
      >
        {STYLES.map((s) => {
          const on = style === s.key;
          const off = unavailable(s.key);
          return (
            <Pressable
              key={s.key}
              disabled={off}
              onPress={() => onRun(s.key)}
              onLayout={on ? (e) => showPill(e.nativeEvent.layout.x) : undefined}
              className={`px-3.5 rounded-full justify-center ${on ? 'bg-tint-fill/35' : 'active:bg-foreground/10 web:hover:bg-foreground/5'}`}
              style={{ height: ROW_HEIGHT }}
              accessibilityState={{ checked: on, disabled: off }}
              {...MENU_RADIO}
              aria-checked={on}
            >
              <RNText
                maxFontSizeMultiplier={1.3}
                className={`${s.className} ${off ? 'text-muted-foreground opacity-60' : 'text-foreground'}`}
              >
                {s.label}
              </RNText>
            </Pressable>
          );
        })}
      </ScrollView>

      <View style={{ flexDirection: 'row', gap: 8 }}>
        {capsule(INLINE)}
        {capsule(MARKS)}
      </View>

      {huesOpen ? (
        <View className="bg-foreground/10 items-center" style={{ borderRadius: 22 }}>
          <HueSwatches
            current={hue}
            onPick={(key) => {
              onPickHue(key);
              setHuesOpen(false);
            }}
          />
        </View>
      ) : null}

      <View style={{ flexDirection: 'row', gap: 8 }}>
        {capsule(LISTS)}
        {capsule(NESTING)}
        {capsule(QUOTE)}
      </View>
    </View>
  );
}

/**
 * The panel hanging under the Aa button, on iPad and web.
 *
 * Everything is placed in window coordinates. The backdrop measures where it
 * starts, because that isn't always the window's corner on Android.
 */
export function FormatPopover({
  anchor,
  onClose,
  ...controls
}: FormatControls & { anchor: Rect; onClose: () => void }) {
  const { width, height } = useWindowDimensions();
  const backdrop = useRef<View>(null);
  const [origin, setOrigin] = useState<{ x: number; y: number } | null>(null);
  const place = placeUnder(anchor, { width, height });

  const closeRef = useRef(onClose);
  useEffect(() => {
    closeRef.current = onClose;
  });

  // The button moves when the window is resized or turned, so the panel goes.
  const size = useRef({ width, height });
  useEffect(() => {
    if (size.current.width !== width || size.current.height !== height) closeRef.current();
  }, [width, height]);

  useEscape(true, onClose);

  return (
    <PagePortal>
      <View
        ref={backdrop}
        onLayout={() => backdrop.current?.measureInWindow((x, y) => setOrigin({ x, y }))}
        style={{
          position: Platform.OS === 'web' ? ('fixed' as 'absolute') : 'absolute',
          top: 0,
          left: 0,
          right: 0,
          bottom: 0,
          zIndex: 40,
        }}
      >
        <Pressable
          onPress={onClose}
          style={{ position: 'absolute', top: 0, left: 0, right: 0, bottom: 0 }}
          className="web:cursor-default"
          accessibilityLabel="Close text styles"
        />
        {origin ? (
          <View
            className="bg-popover border border-border"
            style={{
              position: 'absolute',
              left: place.left - origin.x,
              top: place.top - origin.y,
              width: place.width,
              maxHeight: place.maxHeight,
              borderRadius: 24,
              shadowColor: '#000',
              shadowOpacity: 0.18,
              shadowRadius: 24,
              shadowOffset: { width: 0, height: 8 },
              elevation: 12,
            }}
          >
            <ScrollView
              keyboardShouldPersistTaps="always"
              contentContainerStyle={{ padding: 12 }}
              bounces={false}
            >
              <FormatPanel {...controls} gap={8} />
            </ScrollView>
          </View>
        ) : null}
      </View>
    </PagePortal>
  );
}

/** The bars' Aa button. It hands over where it is, for the panel to hang from. */
export function FormatButton({
  onPress,
  disabled,
}: {
  onPress?: (anchor: Rect) => void;
  disabled?: boolean;
}) {
  const ref = useRef<View>(null);
  return (
    <IconButton
      ref={ref}
      glyph="Aa"
      label="Text styles"
      disabled={disabled}
      disabledReason="Not available in this editor yet"
      onPress={() =>
        ref.current?.measureInWindow((x, y, width, height) => onPress?.({ x, y, width, height }))
      }
    />
  );
}
