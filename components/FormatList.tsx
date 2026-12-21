import React, { useEffect, useRef, useState } from 'react';
import { Pressable, Text as RNText, View } from 'react-native';
import { Check } from 'lucide-react-native';

import { Icon } from '@/components/ui/icon';
import { HUE_DOT, HueSwatches } from './HueSwatches';
import { IconButton } from './IconButton';
import { FORMAT_LETTERS } from './formatLetters';
import type { FormatControls } from './FormatPanel';
import { INLINE, LISTS, MARKS, NESTING, QUOTE, STYLES } from './formatTools';
import { APPLE } from '@/lib/keyboard/platform';
import { shortcutLabel } from '@/lib/keyboard/shortcuts';
import { activeParagraphStyle } from '@/lib/notes/paragraphStyle';
import { isSupported, type ToolKey } from '@/lib/notes/toolbarContext';

/**
 * What Aa opens with a mouse: a list, as a Mac menu is, with the shortcut beside
 * each row. Touch gets FormatPanel instead, whose buttons fit a finger.
 *
 * Choosing a row closes the list. The last line stays open, because bold and
 * italic are often wanted together.
 */

const ROW = 28;
const STYLE_TEXT: Partial<Record<ToolKey, string>> = {
  heading: 'text-lg font-bold',
  heading2: 'text-base font-bold',
  heading3: 'text-sm font-bold',
  codeBlock: 'text-sm font-mono',
};

const GROUPS = [STYLES, LISTS, [...NESTING].reverse(), QUOTE] as {
  key: ToolKey;
  label: string;
  icon?: React.ComponentType<any>;
}[][];
const ROWS = GROUPS.flat();

export function FormatList({
  active,
  blocked,
  onRun,
  hue,
  onPickHue,
  huesFirst = false,
  onClose,
}: FormatControls & { onClose: () => void }) {
  const current = activeParagraphStyle(active);
  const off = (key: ToolKey) => !isSupported(key) || blocked?.[key] === true;
  const [at, setAt] = useState<ToolKey | null>(null);
  const [huesOpen, setHuesOpen] = useState(huesFirst);

  const choose = (key: ToolKey) => {
    onRun(key);
    onClose();
  };

  // Ahead of the note's own listener, which would otherwise move its cursor.
  const onKey = (event: KeyboardEvent) => {
    const step = event.key === 'ArrowDown' ? 1 : event.key === 'ArrowUp' ? -1 : 0;
    if (step) {
      const usable = ROWS.filter((row) => !off(row.key));
      const from = usable.findIndex((row) => row.key === at);
      const next = from < 0 ? (step > 0 ? 0 : usable.length - 1) : from + step;
      setAt(usable[(next + usable.length) % usable.length].key);
    } else if (event.key === 'Enter' && at) {
      choose(at);
    } else {
      return;
    }
    event.preventDefault();
    event.stopPropagation();
  };
  const menuRef = useRef<View>(null);
  const keyRef = useRef(onKey);
  useEffect(() => {
    keyRef.current = onKey;
  });
  useEffect(() => {
    // So the Aa button behind doesn't keep the focus, and its ring.
    (menuRef.current as unknown as HTMLElement | null)?.focus({ preventScroll: true });
    const listener = (event: KeyboardEvent) => keyRef.current(event);
    window.addEventListener('keydown', listener, true);
    return () => window.removeEventListener('keydown', listener, true);
  }, []);

  return (
    <View
      ref={menuRef}
      role="menu"
      aria-label="Text styles"
      className="outline-none"
      {...({ tabIndex: -1 } as object)}
    >
      {GROUPS.map((rows, g) => (
        <View
          key={rows[0].key}
          className={g > 0 ? 'border-t border-border mt-1.5 pt-1.5' : ''}
        >
          {rows.map(({ key, label, icon }) => {
            const on = key === current;
            return (
              <Pressable
                key={key}
                disabled={off(key)}
                onPress={() => choose(key)}
                onHoverIn={() => setAt(key)}
                onHoverOut={() => setAt((now) => (now === key ? null : now))}
                className={`flex-row items-center rounded-lg px-2 ${at === key ? 'bg-foreground/10' : ''}`}
                style={{ height: ROW }}
                {...({ role: 'menuitemradio', tabIndex: -1 } as object)}
                aria-checked={on}
                aria-disabled={off(key)}
              >
                <View style={{ width: 20 }}>
                  {on ? <Icon as={Check} className="w-3.5 h-3.5 text-foreground" /> : null}
                </View>
                {icon ? (
                  <View style={{ width: 26 }}>
                    <Icon as={icon} className="w-[18px] h-[18px] text-muted-foreground" />
                  </View>
                ) : null}
                <RNText
                  className={`flex-1 ${STYLE_TEXT[key] ?? 'text-sm'} ${
                    off(key) ? 'text-muted-foreground opacity-60' : 'text-foreground'
                  }`}
                >
                  {label}
                </RNText>
                <RNText className="text-[13px] text-muted-foreground">
                  {shortcutLabel(key, APPLE)}
                </RNText>
              </Pressable>
            );
          })}
        </View>
      ))}

      <View className="border-t border-border mt-1.5 pt-1.5 flex-row justify-between">
        {[...INLINE, ...MARKS].map(({ key, icon, label }) => (
          <IconButton
            key={key}
            icon={key === 'textColor' ? HUE_DOT[hue] : icon}
            {...FORMAT_LETTERS[key]}
            label={label}
            surface="none"
            circle={32}
            selected={key === 'textColor' ? huesOpen : active[key] === true}
            disabled={off(key)}
            onPress={() => (key === 'textColor' ? setHuesOpen((v) => !v) : onRun(key))}
          />
        ))}
      </View>
      {huesOpen ? (
        <View className="items-center">
          <HueSwatches
            current={hue}
            onPick={(key) => {
              onPickHue(key);
              onClose();
            }}
          />
        </View>
      ) : null}
    </View>
  );
}
