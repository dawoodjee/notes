import React from 'react';
import { Maximize2, Minimize2, Redo2, SquarePen, Undo2 } from 'lucide-react-native';

import { IconButton, IconButtonGroup } from './IconButton';

export interface HistoryControls {
  canUndo: boolean;
  canRedo: boolean;
  onUndo: () => void;
  onRedo: () => void;
}

/**
 * The left end of the editor's bar on iPad and web: maximise, New note, undo,
 * redo. One component, so the two bars can't drift apart.
 *
 * Undo and redo are dimmed rather than hidden when there is nothing to do, so
 * nothing in the bar moves while you type.
 */
export function EditorLeftGroup({
  maximised,
  onToggleMaximised,
  onNewNote,
  history,
}: {
  maximised: boolean;
  onToggleMaximised: () => void;
  onNewNote: () => void;
  /** Omitted with no note open. */
  history?: HistoryControls;
}) {
  return (
    <IconButtonGroup>
      <IconButton
        icon={maximised ? Minimize2 : Maximize2}
        label={maximised ? 'Show the note list' : 'Maximise the note'}
        onPress={onToggleMaximised}
      />
      <IconButton icon={SquarePen} label="New note" onPress={onNewNote} />
      {history ? (
        <IconButton
          icon={Undo2}
          label="Undo"
          disabled={!history.canUndo}
          disabledReason="Nothing to undo"
          onPress={history.onUndo}
        />
      ) : null}
      {history ? (
        <IconButton
          icon={Redo2}
          label="Redo"
          disabled={!history.canRedo}
          disabledReason="Nothing to redo"
          onPress={history.onRedo}
        />
      ) : null}
    </IconButtonGroup>
  );
}
