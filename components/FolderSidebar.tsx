import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { StyleSheet, Text as RNText, View } from 'react-native';
/**
 * Gesture-handler's ScrollView, not React Native's, and only because of the
 * drag: `blocksExternalGesture` needs a scrollable whose recogniser
 * gesture-handler actually owns, otherwise there is nothing for the folder pan
 * to outrank and iOS's scroll view cancels the drag mid-flight. It behaves
 * identically to RN's in every other respect.
 */
import { ScrollView } from 'react-native-gesture-handler';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { Pressable } from '@/components/ui/pressable';
import { MenuSeparator } from '@/components/ui/menu';
import { useOverlay } from '@/lib/layout/useOverlay';
import { AppMenu, menuRow } from './AppMenu';
import { FolderPlus, MoreHorizontal, Scroll } from 'lucide-react-native';

import { usePauseShortcuts } from '@/lib/keyboard/useShortcuts';
import { Collapsible } from './Collapsible';
import { FolderRow } from './FolderRow';
import { PartFailed } from './Boundary';
import { PaneFade } from './PaneFade';
import { ReorderableFolderList } from './ReorderableFolderList';
import { HeaderCircleButton } from './HeaderCircleButton';
import { FolderContextMenu, FolderMenuTarget } from './FolderContextMenu';
import { DeleteFolderDialog, FolderNameDialog } from './DeleteFolderDialog';
import {
  FolderNode,
  FolderSelection,
  MAX_FOLDER_DEPTH,
  findNode,
  isSameSelection,
} from '@/types/folder';
import { useTheme } from '@/contexts/ThemeContext';
import { useTypeScale } from '@/lib/theme/useTypeScale';
import { PaneHeader } from './PaneHeader';

/**
 * The folder pane.
 *
 * COMPOSITION, which is the whole layout rule: All Notes is always first,
 * Recently Deleted is always last and is never reorderable, and everything the
 * user actually owns sits between them in sort_order. Neither bookend is a
 * folder row -- they are views over state that already exists (every note;
 * every trashed note), so there is nothing in the database to reorder them
 * against and nothing that could drift out of step with the notes table.
 *
 * Skills IS a row, and is therefore movable like any other. It simply starts
 * at sort_order 0, which puts it first among the real folders.
 */

export interface FolderSidebarProps {
  /** The folders couldn't be read: say so, rather than show none. */
  readFailed: boolean;
  onReadAgain: () => void;
  tree: FolderNode[];
  selection: FolderSelection;
  /** Both undefined until the notes have been read. */
  allNotesCount: number | undefined;
  trashCount: number | undefined;
  expandedIds: Set<string>;
  isVisible: boolean;
  /**
   * True when this pane sits BESIDE the list rather than replacing it.
   *
   * Drives the width, and the two cases are genuinely different rather than
   * one being a smaller version of the other: beside the list it is a fixed
   * column, and replacing it it is the whole screen. Without the second case
   * the pane renders at its content width and the editor keeps the rest, so
   * the sidebar appears as a half-width strip.
   */
  isPersistent: boolean;
  /** Wide but not persistent -- the iPad-portrait case, where the panel floats
   *  over the content rather than pushing it aside. */
  isOverlay: boolean;
  /** Overlay only: tapping the scrim behind the panel closes it. */
  onDismiss?: () => void;
  /** Web/desktop only: the pane's pixel width. */
  width?: number;
  onSelect: (selection: FolderSelection) => void;
  onToggleExpanded: (folderId: string) => void;
  onCreateFolder: (parentId: string | null, name: string) => void;
  /** The New Folder shortcut: show its dialog, then say it's showing. */
  newFolderRequested: boolean;
  onNewFolderShown: () => void;
  onRenameFolder: (folderId: string, name: string) => void;
  onDeleteFolder: (folderId: string) => void;
  onToggleIncludeInNotes: (folderId: string, next: boolean) => void;
  onToggleGroupByDate: (folderId: string, next: boolean) => void;
  onMoveFolder: (folderId: string, direction: -1 | 1) => void;
  /** Where a drag ends. Distinct from onMoveFolder because a drop lands on an
   *  arbitrary slot, which is a different database write -- see
   *  moveTopLevelFolderToIndex. */
  onMoveFolderToIndex: (folderId: string, toIndex: number) => void;
  onSetFolderEnabled: (folderId: string, enabled: boolean) => void;
  onSetSubtreeApiVisibility: (folderId: string, visible: boolean) => void;
  /** Resolved by the parent, which owns the note data the aggregate reads. */
  skillsApiVisibility?: import('@/lib/powersync/folders').SubtreeApiVisibility;
  /** Phones stack the controls above the large title; wide layouts put them
   *  inline with it. See the note on the header below. */
  useCompactHeader: boolean;
}

/** Minimal's folder panel stands this far in from the pane's edges. */
const PANEL_GAP = 6;

type PendingDialog =
  | { kind: 'create'; parentId: string | null; parentLabel: string }
  | { kind: 'rename'; folderId: string; current: string }
  | { kind: 'delete'; folderId: string; label: string; noteCount: number; subfolderCount: number }
  | null;

export function FolderSidebar({
  readFailed,
  onReadAgain,
  tree,
  selection,
  allNotesCount,
  trashCount,
  expandedIds,
  isVisible,
  isPersistent,
  isOverlay,
  onDismiss,
  width,
  onSelect,
  onToggleExpanded,
  onCreateFolder,
  newFolderRequested,
  onNewFolderShown,
  onRenameFolder,
  onDeleteFolder,
  onToggleIncludeInNotes,
  onToggleGroupByDate,
  onMoveFolder,
  onMoveFolderToIndex,
  onSetFolderEnabled,
  onSetSubtreeApiVisibility,
  skillsApiVisibility,
  useCompactHeader,
}: FolderSidebarProps) {
  const insets = useSafeAreaInsets();
  const type = useTypeScale();
  const plain = useTheme().theme === 'minimal';
  const [menuTarget, setMenuTarget] = useState<FolderMenuTarget | null>(null);
  const [dialog, setDialog] = useState<PendingDialog>(null);
  useOverlay(dialog !== null, () => setDialog(null));
  usePauseShortcuts(dialog !== null);
  useEffect(() => {
    if (!newFolderRequested) return;
    setDialog({ kind: 'create', parentId: null, parentLabel: 'Folders' });
    onNewFolderShown();
  }, [newFolderRequested, onNewFolderShown]);
  const [isEditing, setIsEditing] = useState(false);

  /** Frozen while a folder is being dragged -- see ReorderableFolderList. */
  const [isDragging, setIsDragging] = useState(false);
  const scrollRef = useRef(null);

  /**
   * Skills is pinned; everything else is the reorderable list.
   *
   * Split here rather than sorted, because "pinned" and "sorted first" are not
   * the same claim: a sort puts it first until a user folder's sort_order
   * happens to beat it, and this must hold regardless of what is in the column.
   * Recently Deleted is pinned the same way -- outside the list entirely rather
   * than by a sort_order the user could edit past.
   *
   * A DISABLED folder drops out of the sidebar here. Its notes are untouched;
   * only the row goes.
   */
  const visibleTree = useMemo(() => tree.filter((n) => n.folder.isEnabled), [tree]);
  const skillsNode = useMemo(
    () => visibleTree.find((n) => n.folder.kind === 'skills') ?? null,
    [visibleTree]
  );
  const reorderable = useMemo(
    () => visibleTree.filter((n) => n.folder.kind !== 'skills'),
    [visibleTree]
  );

  const skillsFolder = useMemo(
    () => tree.find((n) => n.folder.kind === 'skills')?.folder ?? null,
    [tree]
  );

  const openMenuFor = useCallback(
    (target: FolderMenuTarget) => setMenuTarget(target),
    []
  );

  const handleDeleteRequest = useCallback(
    (target: FolderMenuTarget) => {
      if (!target.folderId) return;
      const node = findNode(tree, target.folderId);
      if (!node) return;

      const subfolderCount = countDescendants(node);
      const noteCount = sumNotes(node);

      // Silent when there is genuinely nothing to lose. A confirmation for an
      // empty folder is how people learn to dismiss confirmations unread.
      if (noteCount === 0 && subfolderCount === 0) {
        onDeleteFolder(target.folderId);
        return;
      }

      setDialog({
        kind: 'delete',
        folderId: target.folderId,
        label: target.label,
        noteCount,
        subfolderCount,
      });
    },
    [tree, onDeleteFolder]
  );

  if (!isVisible) return null;

  /**
   * New Folder plus the Skills switch.
   *
   * Enable/Disable is here rather than in the Skills row's own context menu on
   * purpose: it is a statement about whether the FEATURE is in use, not about
   * that folder's properties -- and once disabled the row is gone, so a control
   * living on the row would have no way back.
   */
  const overflowMenu = (
    <AppMenu
      /**
       * PHONES right-align this menu under its trigger, which sits at the far
       * right of a full-width header -- correct there, and wrong the moment the
       * sidebar is a column. On a landscape iPad the trigger is only ~215pt from
       * the left edge, so right-aligning a 260pt-wide menu under it put the
       * menu's left edge at roughly -20 and clipped its corner off the display.
       * Left-aligning under the trigger keeps it on screen at every width,
       * because the trigger is near the LEFT edge in exactly the layouts where
       * the sidebar is narrow.
       */
      placement={useCompactHeader ? 'bottom right' : 'bottom left'}
      trigger={({ ...triggerProps }) => (
        <HeaderCircleButton
          {...triggerProps}
          icon={MoreHorizontal}
          accessibilityLabel="Folder options"
        />
      )}
    >
      {menuRow({
        key: 'new-folder',
        label: 'New Folder',
        icon: FolderPlus,
        onPress: () => {
          setDialog({ kind: 'create', parentId: null, parentLabel: 'Folders' });
        },
      })}
      <MenuSeparator key="sep" />
      {menuRow({
        key: 'skills-enabled',
        label: skillsFolder?.isEnabled ? 'Disable Skills Folder' : 'Enable Skills Folder',
        icon: Scroll,
        onPress: () => {
          if (skillsFolder) onSetFolderEnabled(skillsFolder.id, !skillsFolder.isEnabled);
        },
      })}
    </AppMenu>
  );

  // A phone's folders fill the screen and an overlay is already a panel.
  const panel = plain && isPersistent && !isOverlay;

  const reserveArrow = tree.some((node) => node.children.length > 0);

  const body = (
    <View
      style={{
        paddingTop: useCompactHeader ? insets.top : 0,
        ...(width ? { width } : {}),
      }}
      className={`${plain && !isOverlay ? 'bg-background' : 'bg-secondary'} ${
        isOverlay
          ? 'flex-1 rounded-2xl overflow-hidden'
          : isPersistent
            ? `h-full shrink-0 md:w-72 ${plain ? '' : 'border-r border-border/60 dark:border-border/50'}`
            : 'h-full w-full flex-1'
      }`}
    >
      {plain ? (
        // Minimal: a raised, rounded panel behind the pane's contents, instead
        // of a fade. Behind, not around, so the header's icons stay level with
        // the bars beside it.
        panel ? (
          <View
            pointerEvents="none"
            className="bg-secondary"
            style={{ position: 'absolute', inset: PANEL_GAP, borderRadius: 22 }}
          />
        ) : null
      ) : (
        <PaneFade />
      )}
      {/*
        ONE HEADER AT EVERY WIDTH: large left title, Edit and overflow trailing
        it on the same row. New Folder lives inside the overflow rather than
        beside it -- a header with one action in it and one action next to it
        invites the question of why, and there is no answer.

        Wide layouts used to put Edit on the FAR LEFT with a small centred
        title, following Apple Notes' own iPad header
        (`ipad-landscape-folder-view.jpeg`). Adam's call, 2026-08-22: match the
        phone instead. Apple's version has no title at all, so copying its Edit
        placement while also keeping a title produced a third arrangement that
        was neither -- and it meant the same control moved across the screen
        depending on how you were holding the device.
      */}
      {useCompactHeader ? (
        <View className="flex-row items-center justify-between px-4 pt-4 pb-2 gap-2">
          {/* Truncates rather than clipping. At Android font_scale 1.6 both this
              title and the Edit button were hard-clipped mid-word ("Folder",
              "E") because nothing told either one how to yield. */}
          <RNText
            className="font-bold text-foreground flex-1 min-w-0"
            style={{ fontSize: type.paneTitle }}
            numberOfLines={1}
            ellipsizeMode="tail"
          >
            Folders
          </RNText>
          <EditButton isEditing={isEditing} onPress={() => setIsEditing((v) => !v)} />
          {overflowMenu}
        </View>
      ) : (
        // In a panel the title moves in, level with the folder icons below it.
        <View style={{ paddingLeft: panel ? PANEL_GAP + 2 : 0 }}>
          <PaneHeader title="Folders" topInset={isOverlay ? 0 : insets.top}>
            <EditButton isEditing={isEditing} onPress={() => setIsEditing((v) => !v)} />
            {overflowMenu}
          </PaneHeader>
        </View>
      )}

      <ScrollView
        ref={scrollRef}
        scrollEnabled={!isDragging}
        contentContainerStyle={{
          paddingHorizontal: panel ? PANEL_GAP + 6 : 8,
          paddingBottom: insets.bottom + 16,
        }}
      >
        {/* All Notes -- always first, never reorderable, never renameable. */}
        <FolderRow
          label="All Notes"
          depth={0}
          noteCount={allNotesCount}
          isSelected={selection.kind === 'all'}
          hasChildren={false}
          reserveArrow={reserveArrow}
          variant="all"
          onPress={() => onSelect({ kind: 'all' })}
          onRequestMenu={(anchor) =>
            openMenuFor({
              folderId: null,
              label: 'All Notes',
              variant: 'all',
              depth: 0,
              includeInNotes: true,
              groupByDate: false,
              anchor,
            })
          }
        />

        {readFailed ? (
          <PartFailed
            title="Your folders couldn’t be read"
            actions={[{ label: 'Try again', onPress: onReadAgain }]}
          />
        ) : null}

        {/* Pinned: never reorderable, always directly under All Notes. */}
        {skillsNode ? (
          <FolderSubtree
            reserveArrow={reserveArrow}
            key={skillsNode.folder.id}
            node={skillsNode}
            selection={selection}
            expandedIds={expandedIds}
            isEditing={false}
            canMoveUp={false}
            canMoveDown={false}
            skillsApiVisibility={skillsApiVisibility}
            onSelect={onSelect}
            onToggleExpanded={onToggleExpanded}
            onRequestMenu={openMenuFor}
            onMove={onMoveFolder}
          />
        ) : null}

        {/*
          EDIT MODE IS A DIFFERENT LIST, not the same list with extra buttons.

          Children are not rendered while editing, and that is load-bearing
          rather than tidiness: the drag maths assumes every row in the list is
          one row tall (see lib/notes/reorder.ts), and an expanded parent is as
          tall as its subtree. Reordering has always been top-level-only -- the
          old arrow path already passed isEditing={false} down to children -- so
          hiding what cannot be moved also stops the list offering rows that
          would refuse to be dragged.
        */}
        {isEditing ? (
          <ReorderableFolderList
            ids={reorderable.map((n) => n.folder.id)}
            onMove={onMoveFolderToIndex}
            onDragActiveChange={setIsDragging}
            scrollRef={scrollRef}
            renderRow={(index, handle) => {
              const node = reorderable[index];
              if (!node) return null;
              const { folder } = node;
              return (
                <FolderRow
                  label={folder.decryptFailed ? 'Unreadable folder' : folder.name || 'New Folder'}
                  depth={0}
                  noteCount={node.noteCount}
                  isSelected={isSameSelection(selection, { kind: 'folder', id: folder.id })}
                  hasChildren={node.children.length > 0}
                  reserveArrow={reserveArrow}
                  variant={folder.kind === 'skills' ? 'skills' : 'user'}
                  isEditing
                  dragHandle={handle}
                  canMoveUp={index > 0}
                  canMoveDown={index < reorderable.length - 1}
                  onPress={() => onSelect({ kind: 'folder', id: folder.id })}
                  onMove={(direction) => onMoveFolder(folder.id, direction)}
                />
              );
            }}
          />
        ) : (
          reorderable.map((node, index) => (
            <FolderSubtree
              reserveArrow={reserveArrow}
              key={node.folder.id}
              node={node}
              selection={selection}
              expandedIds={expandedIds}
              isEditing={false}
              canMoveUp={index > 0}
              canMoveDown={index < reorderable.length - 1}
              onSelect={onSelect}
              onToggleExpanded={onToggleExpanded}
              onRequestMenu={openMenuFor}
              onMove={onMoveFolder}
            />
          ))
        )}

        {/* Recently Deleted -- always last, and deliberately outside the
            reorderable list rather than pinned by a sort_order the user could
            edit their way past. */}
        <FolderRow
          label="Recently Deleted"
          depth={0}
          noteCount={trashCount}
          isSelected={selection.kind === 'trash'}
          hasChildren={false}
          reserveArrow={reserveArrow}
          variant="trash"
          onPress={() => onSelect({ kind: 'trash' })}
          onRequestMenu={(anchor) =>
            openMenuFor({
              folderId: null,
              label: 'Recently Deleted',
              variant: 'trash',
              depth: 0,
              includeInNotes: true,
              groupByDate: false,
              anchor,
            })
          }
        />
      </ScrollView>

      <FolderContextMenu
        target={menuTarget}
        onClose={() => setMenuTarget(null)}
        onToggleIncludeInNotes={(t) =>
          t.folderId && onToggleIncludeInNotes(t.folderId, !t.includeInNotes)
        }
        onToggleGroupByDate={(t) => t.folderId && onToggleGroupByDate(t.folderId, !t.groupByDate)}
        onRename={(t) =>
          t.folderId && setDialog({ kind: 'rename', folderId: t.folderId, current: t.label })
        }
        onNewFolder={(t) =>
          setDialog({ kind: 'create', parentId: t.folderId, parentLabel: t.label })
        }
        onDelete={handleDeleteRequest}
        onSetSubtreeApiVisibility={(t, visible) =>
          t.folderId && onSetSubtreeApiVisibility(t.folderId, visible)
        }
      />

      {dialog?.kind === 'create' ? (
        <FolderNameDialog
          title={dialog.parentId ? `New Folder in “${dialog.parentLabel}”` : 'New Folder'}
          initialValue=""
          confirmLabel="Create"
          onCancel={() => setDialog(null)}
          onConfirm={(name) => {
            setDialog(null);
            onCreateFolder(dialog.parentId, name);
          }}
        />
      ) : null}

      {dialog?.kind === 'rename' ? (
        <FolderNameDialog
          title="Rename Folder"
          initialValue={dialog.current}
          confirmLabel="Rename"
          onCancel={() => setDialog(null)}
          onConfirm={(name) => {
            setDialog(null);
            onRenameFolder(dialog.folderId, name);
          }}
        />
      ) : null}

      {dialog?.kind === 'delete' ? (
        <DeleteFolderDialog
          folderName={dialog.label}
          noteCount={dialog.noteCount}
          subfolderCount={dialog.subfolderCount}
          onCancel={() => setDialog(null)}
          onConfirm={() => {
            setDialog(null);
            onDeleteFolder(dialog.folderId);
          }}
        />
      ) : null}
    </View>
  );

  if (!isOverlay) return body;

  /**
   * iPad portrait: a floating panel, not a takeover.
   *
   * Inset on every side with the content still visible behind it, matching
   * ipad-portrait-folder-view.jpeg. The scrim is deliberately light -- the
   * point of this presentation is that you can still see where you were, which
   * a heavy dim would defeat. Tapping it dismisses, since a floating panel with
   * no way out but the control that opened it is a trap.
   */
  return (
    <View
      style={{ ...StyleSheet.absoluteFillObject, zIndex: 20 }}
      pointerEvents="box-none"
    >
      <Pressable
        style={StyleSheet.absoluteFill}
        onPress={onDismiss}
        accessibilityRole="button"
        accessibilityLabel="Close folders"
        className="bg-foreground/10"
      />
      <View
        style={{
          position: 'absolute',
          top: insets.top + 8,
          bottom: insets.bottom + 8,
          left: 8,
          width: 320,
          maxWidth: '85%',
          shadowColor: '#000',
          shadowOpacity: 0.25,
          shadowRadius: 24,
          shadowOffset: { width: 0, height: 8 },
          elevation: 12,
        }}
        className="rounded-2xl overflow-hidden"
      >
        {body}
      </View>
    </View>
  );
}

/**
 * One folder and, if it is open, everything under it.
 *
 * Recursion rather than a flattened list because the tree is at most five deep
 * by construction -- the depth limit is what makes this safe, and it is
 * enforced in two places (see lib/powersync/folders.ts and the migration).
 */
function FolderSubtree({
  node,
  selection,
  expandedIds,
  isEditing,
  canMoveUp,
  canMoveDown,
  skillsApiVisibility,
  onSelect,
  onToggleExpanded,
  onRequestMenu,
  onMove,
  reserveArrow,
}: {
  node: FolderNode;
  selection: FolderSelection;
  expandedIds: Set<string>;
  isEditing: boolean;
  canMoveUp: boolean;
  canMoveDown: boolean;
  skillsApiVisibility?: import('@/lib/powersync/folders').SubtreeApiVisibility;
  onSelect: (selection: FolderSelection) => void;
  onToggleExpanded: (folderId: string) => void;
  onRequestMenu: (target: FolderMenuTarget) => void;
  onMove: (folderId: string, direction: -1 | 1) => void;
  reserveArrow: boolean;
}) {
  const { folder, noteCount, children } = node;
  const isExpanded = expandedIds.has(folder.id);
  const hasChildren = children.length > 0;

  return (
    <>
      <FolderRow
        label={folder.decryptFailed ? 'Unreadable folder' : folder.name || 'New Folder'}
        depth={folder.depth}
        noteCount={noteCount}
        isSelected={isSameSelection(selection, { kind: 'folder', id: folder.id })}
        isExpanded={isExpanded}
        hasChildren={hasChildren}
        reserveArrow={reserveArrow}
        variant={folder.kind === 'skills' ? 'skills' : 'user'}
        // Reordering is top-level only this stage, so the controls only appear
        // on depth 0. A nested folder in edit mode simply behaves normally.
        isEditing={isEditing && folder.depth === 0}
        canMoveUp={canMoveUp}
        canMoveDown={canMoveDown}
        onPress={() => onSelect({ kind: 'folder', id: folder.id })}
        onToggleExpanded={() => onToggleExpanded(folder.id)}
        onMove={(direction) => onMove(folder.id, direction)}
        onRequestMenu={(anchor) =>
          onRequestMenu({
            folderId: folder.id,
            label: folder.name || 'New Folder',
            variant: folder.kind === 'skills' ? 'skills' : 'user',
            depth: folder.depth,
            includeInNotes: folder.includeInNotes,
            groupByDate: folder.groupByDate,
            apiVisibility: skillsApiVisibility,
            anchor,
          })
        }
      />

      {hasChildren ? (
        <Collapsible open={isExpanded}>
          {children.map((child) => (
            <FolderSubtree
              key={child.folder.id}
              node={child}
              selection={selection}
              expandedIds={expandedIds}
              // Nested rows are never reorderable this stage.
              isEditing={false}
              canMoveUp={false}
              canMoveDown={false}
              onSelect={onSelect}
              onToggleExpanded={onToggleExpanded}
              onRequestMenu={onRequestMenu}
              onMove={onMove}
              reserveArrow={reserveArrow}
            />
          ))}
        </Collapsible>
      ) : null}
    </>
  );
}

function countDescendants(node: FolderNode): number {
  return node.children.reduce((sum, child) => sum + 1 + countDescendants(child), 0);
}

/** Notes in this folder AND everything under it -- what deleting would sweep
 *  into the trash. Deliberately different from the row's displayed count,
 *  which is own-notes-only: the warning has to describe the real blast radius. */
function sumNotes(node: FolderNode): number {
  return node.children.reduce((sum, child) => sum + sumNotes(child), node.noteCount);
}

export { MAX_FOLDER_DEPTH };

/** Shared so the two header layouts cannot drift in label or hit area. */
function EditButton({ isEditing, onPress }: { isEditing: boolean; onPress: () => void }) {
  return (
    <Pressable
      onPress={onPress}
      hitSlop={8}
      style={{ minHeight: 44, minWidth: 44, justifyContent: 'center' }}
      accessibilityRole="button"
      accessibilityLabel={isEditing ? 'Done reordering folders' : 'Reorder folders'}
    >
      <RNText
        className="text-base text-tint font-medium"
        numberOfLines={1}
      >
        {isEditing ? 'Done' : 'Edit'}
      </RNText>
    </Pressable>
  );
}
