import { logRender } from '@/lib/perf/keyTiming';
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  Text as RNText,
  PanResponder,
  Platform,
  Keyboard,
  // The API, not the lucide glyph of the same name imported below. Built into
  // React Native, so sharing needs no new dependency.
  Share as RNShare,
  View,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useKeyboardShown } from '@/hooks/useKeyboardShown';
import RichEditor, {
  EDITOR_SUPPORTS_FORMATTING,
  type RichEditorHandle,
  type ToolStates,
} from './RichEditor';
import { ChromeScrim } from './ChromeScrim';
import { BAR_HEIGHT, DesktopTopBar } from './DesktopTopBar';
import { PAD_BAR_HEIGHT, PadTopBar } from './PadTopBar';
import type { PaneChrome } from '@/lib/layout/paneChrome';
import { useEditorChrome } from '@/lib/layout/useEditorChrome';
import { findMatches, replaceInHtml, stepMatch } from '@/lib/notes/findMatches';
import { haptics } from '@/lib/theme/haptics';
import { AppMenu, menuRow } from './AppMenu';
import { FindBar, inlineFindBarHeight } from './FindBar';
import { useAccountMenu } from './useAccountMenu';
import { useOverlay } from '@/lib/layout/useOverlay';
import { SHORTCUTS } from '@/lib/keyboard/shortcuts';
import { useShortcuts } from '@/lib/keyboard/useShortcuts';
import type { ToolKey } from '@/lib/notes/toolbarContext';
import { useLastUsed } from '@/lib/notes/useFormatUse';
import type { Rect } from '@/lib/layout/formatPanel';
import { GROUP_GAP, IconButton, IconButtonGroup, SURFACE } from './IconButton';

// Gluestack UI Primitives
import { HStack } from '@/components/ui/hstack';
import { VStack } from '@/components/ui/vstack';
import { Box } from '@/components/ui/box';

import { MenuSeparator } from '@/components/ui/menu';

// Lucide Icons
import {
  Check,
  ChevronLeft,
  Eye,
  EyeOff,
  FolderInput,
  Menu,
  Search,
  MoreHorizontal,
  Share,
  Trash2,
  Undo2,
  Redo2,
} from 'lucide-react-native';

// Custom Types
import { Note, noteToPlainText, parseNoteContent } from '@/types/note';
import type { Folder } from '@/types/folder';
import { FolderPickerSheet } from './FolderPickerSheet';
import AvatarMenuTrigger from './AvatarMenuTrigger';
import { useApiGateOpen } from '@/lib/plaintext/useApiGate';
import { useAccountScreenShowing } from './AccountSuspendedOverlay';
import { guard } from '@/lib/errors/issueLog';
import { EDGE_RESERVED } from '@/lib/notes/swipeIndent';

/** The shortcuts that are simply a format button. */
const EDITOR_SHORTCUTS = SHORTCUTS.filter(
  ({ id, scope }) => scope === 'editor' && !['tick', 'moveUp', 'moveDown'].includes(id)
).map(({ id }) => id as ToolKey);

export interface NoteEditorPaneProps {
  selectedNote: Note | undefined;
  /** What to say when saving has been failing for a few seconds. The app keeps trying. */
  notSaved: string | null;
  selectedNoteId: string | null;
  isSidebarTucked: boolean;
  onToggleSidebar: () => void;
  onBackToList: () => void;
  onTrashNote: (id: string) => void;
  onSetHiddenFromApi: (id: string, hidden: boolean) => void;
  onNoteChange: (html: string) => void;
  /** See RichEditor: hands over typing that is still waiting to be saved. */
  handOverRef?: { current: (() => void) | null };
  /** The editor is now showing a stored version of this note -- see RichEditor. */
  onVersionAdopted?: (noteId: string, version: { raw: string; rendition: string }) => void;
  initialEditorScrollOffset?: number;
  onEditorScrollOffsetChange?: (offset: number) => void;
  /** For the overflow menu's Move Note. Stage 11's picker, not a second one. */
  folders: Folder[];
  onMoveNote: (id: string, folderId: string | null) => void;
  onCreateFolder: (parentId: string | null, name: string) => void | Promise<void>;
  /** Which pane controls the editor owns right now. From `paneChrome()`. */
  chrome: PaneChrome;
  onNewNote: () => void;
  /** iPad only: hide both panes, or bring them back. */
  onToggleMaximised?: () => void;
  /** iPad only: reveal the note list and put the caret in its search field. */
  onFocusSearch?: () => void;
  searchQuery: string;
  onSearchChange: (next: string) => void;
}

/**
 * A quiet line, never a pop-up (Decisions Log, 2026-12-25). It goes by itself
 * when the save works, so there is nothing to press.
 */
function NotSavedYet({ text }: { text: string }) {
  return (
    <RNText accessibilityLiveRegion="polite" className="text-xs text-foreground" numberOfLines={1}>
      {text}
    </RNText>
  );
}

export default function NoteEditorPane({
  selectedNote,
  notSaved,
  selectedNoteId,
  isSidebarTucked,
  onToggleSidebar,
  onBackToList,
  onTrashNote,
  onSetHiddenFromApi,
  onNoteChange,
  handOverRef,
  onVersionAdopted,
  initialEditorScrollOffset,
  onEditorScrollOffsetChange,
  folders,
  onMoveNote,
  onCreateFolder,
  chrome,
  onNewNote,
  onToggleMaximised,
  onFocusSearch,
  searchQuery,
  onSearchChange,
}: NoteEditorPaneProps) {
  logRender('NoteEditorPane');
  // Live, because the gate is toggled in a settings sheet with no component
  // ancestry to this menu -- see useApiGateOpen.
  const apiGateOpen = useApiGateOpen();

  // This pane runs edge to edge, so it pads its own chrome past the notch and
  // the home indicator. See the comment on NotesLayout's root view.
  const insets = useSafeAreaInsets();

  // The bottom inset is dropped while the keyboard is up, and that is not a
  // detail. The home indicator is only there to avoid when nothing else is:
  // once the keyboard covers that part of the screen, reserving space for the
  // indicator as well leaves a dead band sitting between the text and the keys.
  // iOS itself makes exactly this swap.
  const keyboardShown = useKeyboardShown();

  /**
   * The phone bar floats, so the document has to be told how much to leave
   * clear. Derived from the same numbers the bar is laid out with rather than
   * a second literal, so the two cannot drift.
   */
  /**
   * WHICH CHROME, decided in one place: lib/layout/editorChrome.ts.
   *
   * It is a module with tests rather than three ternaries here because of Split
   * View. `Platform.isPad` stays true in a Split View pane, so "iPad gets the
   * iPad bar" would hand a 507pt-wide pane a bar laid out for a full screen.
   * Width has to win, and the test says so -- which is how that requirement
   * gets checked at all, given that driving Split View from a script means a
   * drag out of the Dock on a multitasking model iPadOS 26 rebuilt.
   *
   * `useWindowDimensions` reports the WINDOW, not the screen, so this responds
   * to a Split View resize on its own.
   */
  const chromeKind = useEditorChrome();

  const useCompact = chromeKind === 'phone';
  const isDesktop = Platform.OS === 'web';
  const useDesktopBar = chromeKind === 'desktop';
  const usePadBar = chromeKind === 'pad';

  // Where the Aa button is while its panel is open.
  const [formatAnchor, setFormatAnchor] = useState<Rect | null>(null);
  const closeFormat = useCallback(() => setFormatAnchor(null), []);
  useOverlay(formatAnchor !== null, closeFormat);
  const toggleFormat = (anchor: Rect) => {
    setHuesFirst(false);
    setFormatAnchor((open) => (open ? null : anchor));
  };
  /** Highlight held on the top bar: the same panel, opened on its colours. */
  const [huesFirst, setHuesFirst] = useState(false);
  const openHues = (anchor: Rect) => {
    setHuesFirst(true);
    setFormatAnchor(anchor);
  };
  /** What is on and what is dimmed at the cursor, as the editor last said. */
  const [tools, setTools] = useState<ToolStates>({ active: {}, blocked: {} });
  const lastUsed = useLastUsed();
  const formatCentre = {
    canFormat: EDITOR_SUPPORTS_FORMATTING && !selectedNote?.isTrashed,
    onTextStyles: toggleFormat,
    last: lastUsed,
    ...tools,
    onRun: (key: ToolKey) => editorRef.current?.run(key),
    onHues: openHues,
  };
  /** Phone: the format panel is in the keyboard's place. */
  const [panelOpen, setPanelOpen] = useState(false);
  const editorRef = useRef<RichEditorHandle>(null);
  const stopEditing = useCallback(() => editorRef.current?.blur(), []);
  const account = useAccountMenu(stopEditing);
  const [movingNote, setMovingNote] = useState(false);

  /**
   * FIND AND REPLACE, owned here rather than in RichEditor.
   *
   * The bar is chrome — it sits with the top bar on desktop and takes the
   * formatting bar's slot on a phone — so it belongs to whatever owns the
   * chrome. The editor only lends it two capabilities through the handle:
   * select a range, and swap the document.
   */
  const [findOpen, setFindOpen] = useState(false);
  const [findQuery, setFindQuery] = useState('');
  const [replacement, setReplacement] = useState('');
  const [replaceOpen, setReplaceOpen] = useState(false);
  const [plainText, setPlainText] = useState('');
  /**
   * The note's words, for Find. Kept in a ref on every key and copied into
   * state only while Find is open: as state on every key, it re-rendered this
   * whole pane and the editor with it, which was most of the typing lag
   * measured in Stage 8.
   */
  const plainTextRef = useRef('');
  const findOpenRef = useRef(false);
  findOpenRef.current = findOpen;
  const handlePlainText = useCallback((text: string) => {
    plainTextRef.current = text;
    if (findOpenRef.current) setPlainText(text);
  }, []);
  useEffect(() => {
    if (findOpen) setPlainText(plainTextRef.current);
  }, [findOpen]);
  const [currentMatch, setCurrentMatch] = useState(-1);

  const matches = useMemo(() => findMatches(plainText, findQuery), [plainText, findQuery]);

  /**
   * REVEALING A MATCH IS DELIBERATE, NOT AUTOMATIC — and that is the whole
   * design of this, found on the phone.
   *
   * Selecting a range requires focusing the editor: an unfocused UITextView
   * does not draw a selection, so a match highlighted without focus is a match
   * nobody can see. But focusing the editor takes focus OFF the Find field, so
   * a version that revealed on every keystroke moved the keyboard to the note
   * after the first letter and the user could not finish typing their query.
   *
   * So typing updates the COUNT only — "1 of 3" appears as you type — and the
   * match is revealed when you ask for one: next, previous, or the return key.
   * That is also how iOS's own find bar behaves, and it means the two focus
   * states never fight.
   *
   * A counter rather than a boolean, for the reason the iPad's search circle
   * uses one: "reveal it" is an event, and pressing next twice on the same
   * match must reveal it twice.
   */
  const [revealSignal, setRevealSignal] = useState(0);
  const [findFocus, setFindFocus] = useState(0);

  useEffect(() => {
    if (revealSignal === 0 || !findOpen) return;
    const match = matches[currentMatch];
    if (!match) return;
    editorRef.current?.selectRange(match.start, match.end);
  }, [revealSignal]); // eslint-disable-line react-hooks/exhaustive-deps

  /**
   * A new query clears the current match rather than pointing at the first one.
   *
   * The two have to agree: nothing has been REVEALED yet, so claiming "1 of 4"
   * would say match one is highlighted when the note is untouched — and then
   * pressing next would jump to match two, skipping a match the user was told
   * they were on. With no current match the bar reads "4 matches" and next goes
   * to the first, which is what actually happens.
   */
  useEffect(() => {
    setCurrentMatch(-1);
    editorRef.current?.clearMatch();
  }, [findQuery, matches.length]);

  const step = useCallback(
    (direction: 1 | -1) => {
      setCurrentMatch((c) => stepMatch(c, matches.length, direction));
      setRevealSignal((n) => n + 1);
      // Moving through a set, which is what `selection` is for -- the same
      // feel a picker gives as it passes each row.
      haptics.step();
    },
    [matches.length]
  );

  const closeFind = useCallback(() => {
    editorRef.current?.clearMatch();
    setFindOpen(false);
    setReplaceOpen(false);
    setFindQuery('');
    setCurrentMatch(-1);
  }, []);

  const runReplace = useCallback(
    async (scope: number | 'all') => {
      const editor = editorRef.current;
      if (!editor || matches.length === 0) return;
      const html = await editor.getHtml();
      const result = replaceInHtml(html, findQuery, replacement, scope);
      if (result.count === 0) return;
      editor.setHtml(result.html);
      onNoteChange(result.html);
      // A commit, not a tap: replacing rewrites the note and pressing the
      // button again will not undo it.
      haptics.commit();
      // The document just changed, so every offset after the edit moved. The
      // match list recomputes from the new plain text on its own; resetting the
      // index is what stops "4 of 7" pointing into a note that now has 6.
      setCurrentMatch(-1);
    },
    [findQuery, matches.length, onNoteChange, replacement]
  );

  /**
   * The shortcuts that act on the open note (lib/keyboard/shortcuts.ts). Each
   * runs the same code as its button. Formatting needs the caret in the note.
   */
  const canEdit = !!selectedNote && !selectedNote.isTrashed;
  const inNote = (act: (editor: RichEditorHandle) => void) => () => {
    const editor = editorRef.current;
    if (!canEdit || !editor?.isFocused()) return false;
    act(editor);
  };
  useShortcuts({
    ...Object.fromEntries(
      EDITOR_SHORTCUTS.map((tool) => [tool, inNote((editor) => editor.run(tool))])
    ),
    tick: inNote((editor) => editor.toggleChecked()),
    moveUp: inNote((editor) => editor.moveListItem(-1)),
    moveDown: inNote((editor) => editor.moveListItem(1)),
    findInNote: () => {
      if (!selectedNoteId) return false;
      setFindOpen(true);
      setFindFocus((n) => n + 1);
    },
  });

  // Escape leaves Find, on the web.
  useEffect(() => {
    if (Platform.OS !== 'web' || !selectedNoteId) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') closeFind();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [closeFind, selectedNoteId]);


  // Closing when the note changes is not tidiness: the panel reports the
  // caret's styles, and the caret moved to a different document.
  useEffect(() => {
    setFormatAnchor(null);
    setPanelOpen(false);
  }, [selectedNoteId]);
  useOverlay(findOpen, closeFind);
  const navBarHeight = insets.top + 8 + SURFACE + 12;
  const editorBottomInset = keyboardShown || panelOpen ? 0 : insets.bottom;

  // Named here rather than inlined twice, because `textValue` (what a screen
  // reader and react-aria's typeahead use) and the visible label must not be
  // able to drift apart.
  const visibilityLabel = selectedNote?.isHiddenFromApi
    ? 'Invisible to Apps'
    : 'Visible to Apps';

  /**
   * Hand the note to the system share sheet as plain text.
   *
   * NOT routed through the plaintext broker or the API gate in lib/plaintext.
   * Those govern OTHER SOFTWARE reading notes on its own -- a background
   * request the user is not present for. This is the user exporting their own
   * note by hand, choosing the recipient in a system sheet they raised, which
   * is the same category as reading it on screen. Gating it would ask
   * permission for something already being done deliberately.
   *
   * Plain text rather than the stored HTML: the destination is Messages, Mail
   * or another notes app, and tags would arrive as literal angle brackets.
   *
   * Nothing is reported back. A share that fails is almost always the user
   * dismissing the sheet, and React Native does not reliably distinguish that
   * from a real error across platforms -- so an alert here would mostly fire
   * on "changed my mind", which is the one case that must stay silent.
   */
  async function handleShare() {
    if (!selectedNote) return;
    const body = noteToPlainText(selectedNote.body);
    if (!body) return;

    try {
      // `title` is Android-only (it names the chooser) and is ignored on iOS.
      // The text itself already opens with the note's first line, so nothing
      // is lost where it does not apply.
      await RNShare.share({ message: body }, { dialogTitle: 'Share note' });
    } catch {
      // See above.
    }
  }

  // Mobile edge-swipe-back, mirroring iOS's native interactive-pop gesture --
  // there's no real navigation stack here to provide that for free (list and
  // editor are conditionally-rendered panes in one screen, not routes).
  // Claimed only once an actual rightward drag starting near the left edge
  // is confirmed (onMoveShouldSetPanResponderCapture), not on touch-start --
  // otherwise every edge tap would be captured before it could reach
  // anything underneath, including this pane's own back button.
  // Its edge is EDGE_RESERVED, the same strip swipe-to-indent leaves alone:
  // with 32 here and 24 there, a swipe starting between the two was claimed by
  // both, and the same swipe indented a line one time and left the note the
  // next (Stage 8 item 3).
  // Per open note: RichEditor is keyed by note id, so a new note starts empty.
  const [history, setHistory] = useState({ canUndo: false, canRedo: false });
  const historyControls = {
    ...history,
    onUndo: () => editorRef.current?.undo(),
    onRedo: () => editorRef.current?.redo(),
  };

  /**
   * An account screen (scheduled for deletion / account deleted) covers the
   * whole app, and the editor underneath must not hold the keyboard. Two cases:
   * it never asks for focus while one is up (autoFocus below), and it lets go
   * when one APPEARS -- which on a cold start is after the editor has mounted,
   * because the "deleted" flag is read back from storage asynchronously.
   */
  const accountScreenShowing = useAccountScreenShowing();
  useEffect(() => {
    if (!accountScreenShowing) return;
    editorRef.current?.blur();
    Keyboard.dismiss();
  }, [accountScreenShowing]);

  const panResponder = useRef(
    PanResponder.create({
      onMoveShouldSetPanResponderCapture: (evt, gestureState) => {
        const startX = evt.nativeEvent.pageX - gestureState.dx;
        return startX < EDGE_RESERVED && gestureState.dx > 12 && Math.abs(gestureState.dy) < 24;
      },
      onPanResponderRelease: (_evt, gestureState) => {
        if (gestureState.dx > 80) {
          onBackToList();
        }
      },
    })
  ).current;

  /**
   * The overflow menu, built once and rendered in whichever chrome is on
   * screen. The phone bar puts it in a capsule with Share; the desktop bar
   * takes it as `menuTrigger` and puts it in that bar's own right-hand group.
   *
   * Extracted rather than duplicated because it is the one control whose
   * CONTENTS are non-trivial -- the API-visibility row's enabled state, its
   * state-not-action label, and Delete. Two copies of that would drift, and
   * the copy that drifted would be the one nobody was looking at.
   */
  const menuButton = ({ ...triggerProps }: any) => (
    <IconButton {...triggerProps} icon={MoreHorizontal} label="More options" />
  );
  // iPad and web keep these here, as Apple's Mac app does; the phone has
  // them on its badge menu.
  const accountRows = useCompact ? null : [account.syncRow, account.settingsRow, account.aboutRow];

  /** With no note open, or a deleted one, the same button stays with only what
   *  doesn't act on a note. */
  const emptyMenu = (
    <AppMenu placement="bottom right" trigger={menuButton}>
      {account.syncRow}
      {account.settingsRow}
      {account.aboutRow}
    </AppMenu>
  );

  const renderOverflowMenu = (note: Note) => (
    <AppMenu
      placement="bottom right"
      // A menu's rows can only be disabled from the menu itself.
      disabledKeys={apiGateOpen ? [] : ['api-visibility']}
      trigger={menuButton}
    >
      {accountRows}
      {accountRows ? <MenuSeparator key="sep-account" /> : null}

      {/* The label says what the note IS, not what a tap does. With the gate
          shut nothing can be read by apps, so the row is greyed but its label
          stays: that is a different fact about a different thing. */}
      {menuRow({
        key: 'api-visibility',
        label: visibilityLabel,
        icon: note.isHiddenFromApi ? EyeOff : Eye,
        tone: apiGateOpen ? 'plain' : 'disabled',
        onPress: () => onSetHiddenFromApi(note.id, !note.isHiddenFromApi),
      })}
      {menuRow({
        key: 'find',
        label: 'Find in Note',
        icon: Search,
        onPress: () => {
          setFindOpen(true);
          setReplaceOpen(false);
        },
      })}
      {/* Not on web: there, notes are filed from the list's right-click menu,
          whose picker opens beside the click. */}
      {isDesktop
        ? null
        : menuRow({
            key: 'move',
            label: 'Move Note',
            icon: FolderInput,
            onPress: () => {
              stopEditing();
              setMovingNote(true);
            },
          })}
      <MenuSeparator key="sep-delete" />
      {menuRow({
        key: 'trash',
        label: 'Delete',
        icon: Trash2,
        tone: 'destructive',
        onPress: () => onTrashNote(note.id),
      })}
    </AppMenu>
  );

  return (
    <VStack
      className={`
        flex-1 bg-background
        ${!selectedNoteId ? 'hidden md:flex' : 'w-full flex-1'}
      `}
    >
      {selectedNote ? (
        <>
          {usePadBar ? (
            /*
              iPAD: the same floating idea as desktop, a different arrangement.
              `ipad-collapsed-groups.jpeg` is the reference and it wins over the
              plan's prose, which said iPad would inherit desktop's three zones.
            */
            <PadTopBar
              chrome={chrome}
              onToggleMaximised={() => onToggleMaximised?.()}
              onNewNote={onNewNote}
              onShare={handleShare}
              onSearch={onFocusSearch}
              format={formatCentre}
              menuTrigger={selectedNote.isTrashed ? emptyMenu : renderOverflowMenu(selectedNote)}
              history={historyControls}
              topInset={insets.top}
            />
          ) : useDesktopBar ? (
            /*
              DESKTOP: the bar FLOATS over the note instead of sitting above it.

              This is the wiring Stage 12c built the bar for and could not
              finish -- web had no database, so a bar over a real document was
              unverifiable, and writing it blind is the "reads correct, does
              nothing" pattern that produced the dead force-swipe. 12g gave web
              real notes, so it lands now.

              The pane's controls are decided by `paneChrome()` upstream and
              arrive as `chrome`; this component only hands them over.
            */
            <DesktopTopBar
              chrome={chrome}
              onToggleMaximised={() => onToggleMaximised?.()}
              onNewNote={onNewNote}
              onShare={handleShare}
              searchQuery={searchQuery}
              onSearchChange={onSearchChange}
              menuTrigger={selectedNote.isTrashed ? emptyMenu : renderOverflowMenu(selectedNote)}
              format={formatCentre}
              topInset={insets.top}
            />
          ) : (
            <>
            {/*
              FLOATS on a phone, sits in a row on wide layouts.

              `mobile-navbar-default-aa-undo-redo.png` draws the phone bar over
              the note's own text, not in a strip above it, and Adam's call was
              that the screenshot wins over the prose here. So on a phone this is
              absolutely positioned with a scrim behind it and the document is
              inset to clear it; wide layouts keep the bordered row until 12e
              gives the iPad its own chrome.
            */}
            {useCompact ? <ChromeScrim height={navBarHeight} /> : null}
            <HStack
              className={
                useCompact
                  ? 'justify-between items-center px-4 pb-3'
                  : 'justify-between items-center px-4 py-3 border-b border-border'
              }
              style={
                useCompact
                  ? {
                      position: 'absolute',
                      top: 0,
                      left: 0,
                      right: 0,
                      zIndex: 10,
                      paddingTop: insets.top + 8,
                    }
                  : { paddingTop: insets.top + 12 }
              }
            >
              <HStack className="items-center" style={{ gap: GROUP_GAP }}>
                {/* Mobile Back Button */}
                <View className="md:hidden">
                  <IconButton icon={ChevronLeft} label="Back to list" onPress={onBackToList} />
                </View>

                {/*
                  UNDO beside Back, REDO only once something has been undone --
                  the reference's circle and the spec's contextual Redo.

                  Phones: our own history of whole-document versions, per note,
                  kept on the device across launches (lib/notes/undoHistory.ts,
                  undoStore.ts); another device's edit is a step that Undo can
                  go past and Redo brings back (Decisions Log, Stage 8). Web:
                  Tiptap's history through the editor handle. Undo is dimmed, not hidden, when
                  there is nothing to undo: it is a permanent fixture of the
                  bar, and a control that comes and goes would move Back's
                  neighbour.
                */}
                <View className="md:hidden">
                  <IconButton
                    icon={Undo2}
                    label="Undo"
                    disabled={!history.canUndo}
                    disabledReason="Nothing to undo"
                    onPress={() => editorRef.current?.undo()}
                  />
                </View>
                {history.canRedo ? (
                  <View className="md:hidden">
                    <IconButton
                      icon={Redo2}
                      label="Redo"
                      onPress={() => editorRef.current?.redo()}
                    />
                  </View>
                ) : null}

                {/* Desktop Sidebar Tuck/Untuck Toggle */}
                <View className="hidden md:flex">
                  <IconButton icon={Menu} label="Toggle folder sidebar" onPress={onToggleSidebar} />
                </View>
              </HStack>

              {notSaved && useCompact ? (
                <View className="flex-1 items-center px-1">
                  <NotSavedYet text={notSaved} />
                </View>
              ) : null}

              {/* Header Actions.
                  ONE capsule, not two adjacent circles. Share and the overflow
                  are both "act on this note", which is what merges controls --
                  and `icon-buttons-editor-accent.png` draws exactly this pair as
                  a single capsule beside a lone round Back. Both were
                  `hover:bg-muted` with NO press state before, so on a phone or an
                  iPad they had no visual feedback whatsoever. */}
              <HStack className="items-center" style={{ gap: GROUP_GAP }}>
              <IconButtonGroup>
                <IconButton icon={Share} label="Share this note" onPress={handleShare} />

                {/* More Options (...) Menu */}
                {renderOverflowMenu(selectedNote)}
              </IconButtonGroup>

              {/* Desktop Avatar -- OUTSIDE the capsule. It is identity, not an
                  action on this note, so it does not belong in a group whose
                  meaning is "act on this note". */}
              <AvatarMenuTrigger className="hidden md:flex" />

              {/*
                DONE -- the accent circle the reference puts at the right end.
                Only while the keyboard is up, because that is the only time
                there is anything to be done WITH: it dismisses the keyboard.
                Rendering it permanently would be a button that mostly does
                nothing, which is the dead-button case the spec rules out for
                Redo and applies just as well here.
              */}
              {useCompact && (keyboardShown || panelOpen) ? (
                <IconButton
                  icon={Check}
                  label="Done editing"
                  variant="accent"
                  onPress={() => {
                    // The editor's OWN blur, not Keyboard.dismiss(). The native
                    // editor is a UITextView behind a Fabric component and never
                    // sees RN's dismiss, so this button did nothing on iOS until
                    // 2026-08-22. Keyboard.dismiss() stays as a second call for
                    // anything else on screen that does answer to it -- a search
                    // field, a rename input -- and is harmless when nothing does.
                    editorRef.current?.blur();
                    Keyboard.dismiss();
                  }}
                />
              ) : null}
            </HStack>
            </HStack>
            </>
          )}

          {/* Editor Detail Pane */}
          <Box
            className="flex-1"
            style={{ paddingBottom: editorBottomInset }}
            // Native only: on web, Box is a plain <div>, which can't take React
            // Native's touch handlers and warned about all 12 of them on load.
            {...(Platform.OS === 'web' ? null : panResponder.panHandlers)}
          >
            <RichEditor
              ref={editorRef}
              key={selectedNote.id}
              initialContent={selectedNote.body}
              contentRev={selectedNote.bodyRev}
              onChange={onNoteChange}
              handOverRef={handOverRef}
              onVersionAdopted={(version) => onVersionAdopted?.(selectedNote.id, version)}
              noteId={selectedNote.id}
              onHistoryChange={setHistory}
              autoFocus={!accountScreenShowing && (!selectedNote.body || selectedNote.body === '')}
              initialScrollOffset={initialEditorScrollOffset}
              onScrollOffsetChange={onEditorScrollOffsetChange}
              onPlainTextChange={handlePlainText}
              // The formatting bar and the find bar want the same slot above
              // the keyboard. Find wins while it is open -- you are searching,
              // not formatting, and they are never both wanted at once. This is
              // the three-way contention the stage plan asked to be decided
              // rather than discovered.
              suppressFormatBar={findOpen}
              // iPad and web format from the Aa panel; only the phone has the bar.
              formatBar={useCompact}
              // Clears whichever bar is floating. A wide iPad still has a real
              // bordered row above the document and needs nothing.
              contentInsetTop={
                (useCompact
                  ? navBarHeight
                  : useDesktopBar
                    ? BAR_HEIGHT + insets.top
                    : usePadBar
                      ? PAD_BAR_HEIGHT + insets.top
                      : 0) +
                // The inline find bar sits over the note's top; start the note
                // below it, so matches on the first lines are not covered.
                (findOpen && !useCompact ? inlineFindBarHeight(replaceOpen) : 0)
              }
              formatAnchor={formatAnchor}
              formatHuesFirst={huesFirst}
              onCloseFormat={closeFormat}
              onToolsChange={setTools}
              onPanelChange={setPanelOpen}
            />
          </Box>

          {/* A phone has it in the header, clear of the title. */}
          {notSaved && !useCompact ? (
            <View
              pointerEvents="none"
              className="absolute right-4 px-2.5 py-1 rounded-full bg-muted"
              style={{
                top:
                  (usePadBar ? PAD_BAR_HEIGHT : BAR_HEIGHT) +
                  insets.top +
                  (findOpen ? inlineFindBarHeight(replaceOpen) : 0),
                zIndex: 10,
              }}
            >
              <NotSavedYet text={notSaved} />
            </View>
          ) : null}

          <FindBar
            visible={findOpen}
            query={findQuery}
            onQueryChange={setFindQuery}
            replacement={replacement}
            onReplacementChange={setReplacement}
            replaceOpen={replaceOpen}
            onToggleReplace={() => setReplaceOpen((v) => !v)}
            matchCount={matches.length}
            currentMatch={currentMatch}
            onStep={step}
            // Return goes to the next match, as on a Mac; after typing there is
            // no current match, so the first Return lands on the first.
            onSubmit={() => step(1)}
            focusSignal={findFocus}
            onReplaceOne={() =>
              void guard('app:replace', "Couldn't replace text", () => runReplace(currentMatch < 0 ? 0 : currentMatch))
            }
            onReplaceAll={() => void guard('app:replace', "Couldn't replace text", () => runReplace('all'))}
            onClose={closeFind}
            // Docked on a phone, a strip under the top bar everywhere else --
            // the same split the two reference screenshots draw.
            layout={useCompact ? 'docked' : 'inline'}
            top={(usePadBar ? PAD_BAR_HEIGHT : BAR_HEIGHT) + insets.top}
          />

          {movingNote ? (
            <FolderPickerSheet
              isOpen
              label={parseNoteContent(selectedNote.body).title}
              noteCount={1}
              folders={folders}
              currentFolderId={selectedNote.folderId}
              onClose={() => setMovingNote(false)}
              onSelect={(folderId) => {
                onMoveNote(selectedNote.id, folderId);
                setMovingNote(false);
              }}
              onCreateFolder={onCreateFolder}
            />
          ) : null}
        </>
      ) : (
        <VStack
          className="flex-1 items-center justify-center p-4 bg-background"
          style={{ paddingTop: insets.top, paddingBottom: insets.bottom }}
        >
          {usePadBar ? (
            <PadTopBar
              empty
              menuTrigger={emptyMenu}
              chrome={chrome}
              onToggleMaximised={() => onToggleMaximised?.()}
              onNewNote={onNewNote}
              onSearch={onFocusSearch}
              topInset={insets.top}
            />
          ) : useDesktopBar ? (
            <DesktopTopBar
              empty
              menuTrigger={emptyMenu}
              chrome={chrome}
              onToggleMaximised={() => onToggleMaximised?.()}
              onNewNote={onNewNote}
              searchQuery={searchQuery}
              onSearchChange={onSearchChange}
              topInset={insets.top}
            />
          ) : null}
          <RNText className="text-muted-foreground text-base font-medium">
            Select a note or create a new one.
          </RNText>
        </VStack>
      )}
      {account.dialogs}
    </VStack>
  );
}
