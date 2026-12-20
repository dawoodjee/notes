import React from 'react';

import { IconButton, IconButtonGroup } from './IconButton';
import { FormatButton } from './FormatPanel';
import { FORMAT_LETTERS } from './formatLetters';
import { TOOLS } from './formatTools';
import type { Rect } from '@/lib/layout/formatPanel';
import type { FormatPair } from '@/lib/notes/formatUse';
import type { ToolKey } from '@/lib/notes/toolbarContext';

export interface FormatCentreProps {
  /** False when the editor behind the bar can't format at all. */
  canFormat: boolean;
  onTextStyles: (anchor: Rect) => void;
  /** The two tools beside Aa: lib/notes/formatUse.ts. */
  pair: FormatPair;
  active: Partial<Record<ToolKey, boolean>>;
  blocked: Partial<Record<ToolKey, boolean>>;
  onRun: (key: ToolKey) => void;
}

/**
 * The centre of the top bar on iPad and web: Aa and the two tools you use most.
 * One component, so the two bars can't drift apart. `shown` is how many of the
 * two fit.
 */
export function FormatCentre({
  canFormat,
  onTextStyles,
  pair,
  active,
  blocked,
  onRun,
  shown = 2,
}: FormatCentreProps & { shown?: number }) {
  return (
    <IconButtonGroup>
      <FormatButton onPress={onTextStyles} disabled={!canFormat} />
      {pair.slice(0, shown).map((key) => (
        <IconButton
          key={key}
          icon={TOOLS[key]?.icon}
          {...FORMAT_LETTERS[key]}
          label={TOOLS[key]?.label ?? key}
          selected={active[key] === true}
          disabled={!canFormat || blocked[key] === true}
          disabledReason="Not available where the cursor is"
          onPress={() => onRun(key)}
        />
      ))}
    </IconButtonGroup>
  );
}
