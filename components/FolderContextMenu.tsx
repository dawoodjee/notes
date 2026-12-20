import React from 'react';
import { View } from 'react-native';

import { MenuSeparator } from '@/components/ui/menu';
import { AppMenu, menuRow } from './AppMenu';
import { Icon } from '@/components/ui/icon';
import {
  Calendar,
  Check,
  Eye,
  EyeOff,
  FolderPlus,
  Pencil,
  Trash2,
  Radio,
} from 'lucide-react-native';
import { MAX_FOLDER_DEPTH } from '@/types/folder';
import type { SubtreeApiVisibility } from '@/lib/powersync/folders';

/**
 * The folder context menu -- long-press on touch, right-click on web/desktop.
 *
 * Controlled (`isOpen` + `onClose`) rather than using Gluestack's own press
 * trigger, because the opening gesture is a LONG press and a right-click,
 * neither of which the built-in trigger knows about. The trigger below is
 * therefore a zero-size anchor positioned where the gesture happened, so the
 * menu appears under the finger or the cursor instead of pinned to the row.
 *
 * WHICH ITEMS EXIST DEPENDS ON THE FOLDER, and the two rules are not the same:
 *
 *   Include in Notes  absent for Recently Deleted -- there is no sense in
 *                     which trash could be "included in Notes".
 *   Rename            hidden for all three default surfaces. Their names are
 *                     identity, not user content: All Notes and Recently
 *                     Deleted are not rows at all, and Skills is found by its
 *                     `kind` flag precisely so a rename could never orphan it.
 */

export interface FolderMenuTarget {
  folderId: string | null;
  label: string;
  /** Which default surface this is, if any. Drives what the menu offers. */
  variant: 'all' | 'trash' | 'skills' | 'user';
  depth: number;
  includeInNotes: boolean;
  groupByDate: boolean;
  /** Skills only: whether the notes underneath are visible to apps, as one
   *  answer. 'mixed' when they disagree -- see subtreeApiVisibility(). */
  apiVisibility?: SubtreeApiVisibility;
  anchor: { x: number; y: number };
}

export interface FolderContextMenuProps {
  target: FolderMenuTarget | null;
  onClose: () => void;
  onToggleIncludeInNotes: (target: FolderMenuTarget) => void;
  onRename: (target: FolderMenuTarget) => void;
  onNewFolder: (target: FolderMenuTarget) => void;
  onToggleGroupByDate: (target: FolderMenuTarget) => void;
  onDelete: (target: FolderMenuTarget) => void;
  /** Skills only. Bulk-writes every note underneath -- see the item below. */
  onSetSubtreeApiVisibility: (target: FolderMenuTarget, visible: boolean) => void;
}

export function FolderContextMenu({
  target,
  onClose,
  onToggleIncludeInNotes,
  onRename,
  onNewFolder,
  onToggleGroupByDate,
  onDelete,
  onSetSubtreeApiVisibility,
}: FolderContextMenuProps) {
  if (!target) return null;

  const isTrash = target.variant === 'trash';
  const isDefault = target.variant !== 'user';
  const isRealFolder = target.folderId !== null;

  // A sixth level cannot exist, so the item that would create one is disabled
  // rather than hidden -- a missing item reads as a bug, a disabled one
  // explains the limit.
  const canNest = !isRealFolder || target.depth < MAX_FOLDER_DEPTH;

  // `run` closes first, then acts. Acting first leaves the menu open over a
  // dialog it just spawned, and on the delete path the modal ends up behind it.
  const run = (fn: (t: FolderMenuTarget) => void) => () => {
    onClose();
    fn(target);
  };

  return (
    <AppMenu
      isOpen
      onClose={onClose}
      placement="bottom left"
      trigger={({ ...triggerProps }) => (
        // A zero-size anchor at the gesture's coordinates. The menu positions
        // itself against this, which is how a context menu ends up under the
        // pointer rather than under the row.
        <View
          {...triggerProps}
          style={{
            position: 'absolute',
            left: target.anchor.x,
            top: target.anchor.y,
            width: 1,
            height: 1,
          }}
        />
      )}
    >
      {/* Real folders only: the two built-in surfaces aren't rows, so there is
          nothing to include or exclude. */}
      {isRealFolder
        ? menuRow({
            key: 'include',
            label: target.includeInNotes ? 'Include in Notes' : 'Excluded from Notes',
            icon: target.includeInNotes ? Eye : EyeOff,
            onPress: run(onToggleIncludeInNotes),
          })
        : null}

      {/* Skills only, and unlike every other row it writes to EVERY note
          underneath, replacing what each was set to. So the label leads with the
          state about to be replaced, and says "All". */}
      {target.variant === 'skills'
        ? menuRow({
            key: 'api-visibility',
            label: apiVisibilityLabel(target.apiVisibility),
            icon: Radio,
            iconClassName:
              target.apiVisibility === 'all-visible' ? 'text-foreground' : 'text-muted-foreground',
            onPress: () => {
              onClose();
              onSetSubtreeApiVisibility(target, target.apiVisibility !== 'all-visible');
            },
          })
        : null}

      {isDefault
        ? null
        : menuRow({ key: 'rename', label: 'Rename', icon: Pencil, onPress: run(onRename) })}

      {isRealFolder ? <MenuSeparator key="sep-1" /> : null}

      {menuRow({
        key: 'new-folder',
        label: canNest ? 'New Folder' : `New Folder (${MAX_FOLDER_DEPTH + 1} levels max)`,
        icon: FolderPlus,
        tone: canNest ? 'plain' : 'disabled',
        onPress: run(onNewFolder),
      })}

      {isTrash
        ? null
        : menuRow({
            key: 'group-by-date',
            label: 'Group By Date',
            icon: Calendar,
            onPress: run(onToggleGroupByDate),
            trailing: target.groupByDate ? (
              <Icon as={Check} className="text-foreground w-4 h-4" />
            ) : undefined,
          })}

      {isDefault ? null : <MenuSeparator key="sep-2" />}
      {isDefault
        ? null
        : menuRow({
            key: 'delete',
            label: 'Delete Folder',
            icon: Trash2,
            tone: 'destructive',
            onPress: run(onDelete),
          })}
    </AppMenu>
  );
}

/** What the bulk item says, given what the notes underneath currently are. */
function apiVisibilityLabel(state: SubtreeApiVisibility | undefined): string {
  switch (state) {
    case 'all-visible':
      return 'Hide All from Apps';
    case 'all-hidden':
      return 'Show All to Apps';
    case 'mixed':
      // Names the destruction rather than hiding it behind a tidy toggle.
      return 'Show All to Apps (some hidden)';
    default:
      // No notes to act on. Kept rather than removed so the folder's
      // capabilities don't appear and disappear as it fills and empties.
      return 'Show All to Apps';
  }
}
