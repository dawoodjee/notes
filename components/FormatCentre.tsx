import React, { useRef } from 'react';
import { View } from 'react-native';

import { IconButton, IconButtonGroup, SURFACE } from './IconButton';
import { Mic } from 'lucide-react-native';
import { ListeningBar, type VoiceControls } from './ListeningBar';
import { useVoicePhase } from '@/lib/voice/useVoice';
import { FormatButton } from './FormatPanel';
import { FORMAT_LETTERS } from './formatLetters';
import { STYLES, TOOLS } from './formatTools';
import type { Rect } from '@/lib/layout/formatPanel';
import { besideAa, type LastUsed } from '@/lib/notes/formatUse';
import type { ToolKey } from '@/lib/notes/toolbarContext';

export interface FormatCentreProps {
  /** False when the editor behind the bar can't format at all. */
  canFormat: boolean;
  onTextStyles: (anchor: Rect) => void;
  /** What you last used, shown beside Aa: lib/notes/formatUse.ts. */
  last: LastUsed;
  active: Partial<Record<ToolKey, boolean>>;
  blocked: Partial<Record<ToolKey, boolean>>;
  onRun: (key: ToolKey) => void;
  /** Highlight was held: open the colours, under that button. */
  onHues?: (anchor: Rect) => void;
  /** Missing where the device can't turn speech into text by itself. */
  voice?: VoiceControls;
}

/** Headings as a light H with a small number, set like the Aa beside them. */
const HEADING_LEVEL: Partial<Record<ToolKey, string>> = {
  heading: '1',
  heading2: '2',
  heading3: '3',
};
const HEADING_LETTER = { fontSize: 16, lineHeight: 20, fontWeight: '400' } as const;
const styleLabel = (key: ToolKey) => STYLES.find((s) => s.key === key)?.label;

/**
 * The centre of the top bar on iPad and web: Aa, then the heading, list type
 * and tool you last used (Stage 8b). One component, so the two bars can't
 * drift apart. `shown` is how many of the three fit; the rightmost go first,
 * and each is still in the Aa panel.
 */
export function FormatCentre({
  canFormat,
  onTextStyles,
  last,
  active,
  blocked,
  onRun,
  onHues,
  voice,
  shown = 3,
}: FormatCentreProps & { shown?: number }) {
  const phase = useVoicePhase();
  if (voice && phase !== 'off') {
    return (
      <View className="bg-foreground/10" style={{ width: '100%', maxWidth: 340, height: SURFACE, borderRadius: SURFACE / 2 }}>
        <ListeningBar {...voice} />
      </View>
    );
  }
  return (
    <IconButtonGroup>
      <FormatButton onPress={onTextStyles} disabled={!canFormat} />
      {voice ? <IconButton icon={Mic} label="Dictate" disabled={!canFormat} onPress={voice.onStart} /> : null}
      {besideAa(last)
        .slice(0, shown)
        .map((key) => (
          <BesideAa
            key={key}
            tool={key}
            selected={active[key] === true}
            disabled={!canFormat || blocked[key] === true}
            onRun={onRun}
            onHues={key === 'highlight' ? onHues : undefined}
          />
        ))}
    </IconButtonGroup>
  );
}

function BesideAa({
  tool,
  selected,
  disabled,
  onRun,
  onHues,
}: {
  tool: ToolKey;
  selected: boolean;
  disabled: boolean;
  onRun: (key: ToolKey) => void;
  onHues?: (anchor: Rect) => void;
}) {
  const ref = useRef<View>(null);
  return (
    <IconButton
      ref={ref}
      icon={TOOLS[tool]?.icon}
      {...(HEADING_LEVEL[tool]
        ? { glyph: 'H', glyphNumber: HEADING_LEVEL[tool], letterStyle: HEADING_LETTER }
        : FORMAT_LETTERS[tool])}
      label={TOOLS[tool]?.label ?? styleLabel(tool) ?? tool}
      selected={selected}
      disabled={disabled}
      disabledReason="Not available where the cursor is"
      onPress={() => onRun(tool)}
      onLongPress={
        onHues
          ? () =>
              ref.current?.measureInWindow((x, y, width, height) =>
                onHues({ x, y, width, height })
              )
          : undefined
      }
      delayLongPress={400}
    />
  );
}
