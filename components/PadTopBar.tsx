import React, { useState } from 'react';
import { View } from 'react-native';
import {
  MoreHorizontal,
  Search,
  Share as ShareIcon,
} from 'lucide-react-native';

import { IconButton } from './IconButton';
import { FormatCentre, type FormatCentreProps } from './FormatCentre';
import { PAD_PADDING, padBarLayout } from '@/lib/layout/padTopBar';
import { EditorLeftGroup, type HistoryControls } from './EditorLeftGroup';
import { ChromeScrim } from './ChromeScrim';
import { SLOT, TOP_BAR_HEIGHT } from '@/lib/layout/chromeMetrics';
import type { PaneChrome } from '@/lib/layout/paneChrome';

/**
 * The iPad editor's top bar.
 *
 * ── WHY THIS IS NOT `DesktopTopBar` ───────────────────────────────────────
 *
 *   left    ONE capsule: maximise, compose, and our undo and redo
 *   centre  Aa and your two most used formats, shared with web (Adam,
 *           2026-12-20)
 *   right   SEPARATE circles: Share, more, search
 *
 * No inline search field: search is a circle that opens the field, because a
 * permanently-expanded one would take most of a narrow iPad window.
 *
 * Two components rather than one with a `variant` prop: the zones differ, the
 * grouping differs, and the search affordance differs. A shared component would
 * be a `variant` switch wrapped around two layouts that have almost nothing in
 * common but their height.
 *
 * ── COLLAPSIBLE-FIRST ─────────────────────────────────────────────────────
 *
 * The maximise control is always present, unlike desktop's, where restore only
 * appears once something is hidden. On an iPad — especially in Split View —
 * hiding the panes is the ordinary way to get room to write, not a recovery
 * from having hidden them. So it toggles, and its glyph says which way it will
 * go.
 */

/** Bar height including its padding. Callers inset their content by this. */
export const PAD_BAR_HEIGHT = TOP_BAR_HEIGHT;

export interface PadTopBarProps {
  chrome: PaneChrome;
  /** Hides both panes, or brings them back. */
  onToggleMaximised: () => void;
  onNewNote: () => void;
  onShare?: () => void;
  /** Omitted where the list on screen has no search (Recently Deleted). */
  onSearch?: () => void;
  /** No note open: only the controls that don't need one -- in the same spots. */
  empty?: boolean;
  /** Aa and the two tools beside it. */
  format?: FormatCentreProps;
  history?: HistoryControls;
  /**
   * Safe-area top inset. Zero on web, which is why this was missed until the
   * bar reached an iPad: there the status bar runs across the top of the screen
   * and a bar pinned to `top: 0` sits directly under it, with its controls a
   * few points clear of the clock.
   */
  topInset?: number;
  /** Rendered as the overflow trigger so the caller keeps owning the menu. */
  menuTrigger?: React.ReactNode;
}

export function PadTopBar({
  chrome,
  onToggleMaximised,
  onNewNote,
  onShare,
  onSearch,
  format,
  history,
  menuTrigger,
  topInset = 0,
  empty = false,
}: PadTopBarProps) {
  // `editorShowsRestorePanes` means the list is hidden, which on iPad is the
  // maximised state. The matrix already knows this; the bar only renames it.
  const maximised = chrome.editorShowsRestorePanes;
  const [width, setWidth] = useState<number | null>(null);
  const { shown, gap } = padBarLayout(width !== null && format?.voice ? width - SLOT : width);

  return (
    <View
      onLayout={(event) => setWidth(event.nativeEvent.layout.width)}
      // `box-none` so the bar never eats a tap meant for the note underneath —
      // only its actual controls are hit-testable. See DesktopTopBar.
      pointerEvents="box-none"
      style={{
        position: 'absolute',
        top: 0,
        left: 0,
        right: 0,
        height: PAD_BAR_HEIGHT + topInset,
        paddingTop: topInset,
        overflow: 'visible',
        paddingHorizontal: PAD_PADDING,
        flexDirection: 'row',
        alignItems: 'center',
        zIndex: 10,
      }}
    >
      {/* Fades note text scrolling under the bar; with no note it is only a
          pale band across the empty pane. */}
      {empty ? null : <ChromeScrim height={PAD_BAR_HEIGHT + topInset} />}

      <EditorLeftGroup
        maximised={maximised}
        onToggleMaximised={onToggleMaximised}
        onNewNote={onNewNote}
        history={empty ? undefined : history}
      />

      <View style={{ flex: 1, alignItems: 'center' }} pointerEvents="box-none">
        {empty || !format ? null : <FormatCentre {...format} shown={shown} />}
      </View>

      {/* RIGHT: separate circles, not a capsule. The reference draws them with
          clear gaps, and they are three unrelated things — an export, an
          overflow and a search — so nothing here shares a surface. */}
      <View style={{ flexDirection: 'row', alignItems: 'center', gap }}>
        {empty ? (
          menuTrigger
        ) : (
          <>
            <IconButton icon={ShareIcon} label="Share this note" onPress={onShare} />
            {menuTrigger ?? <IconButton icon={MoreHorizontal} label="More options" />}
          </>
        )}
        {onSearch ? <IconButton icon={Search} label="Search notes" onPress={onSearch} /> : null}
      </View>
    </View>
  );
}
