import { watchImages } from '@/lib/images/sync';
import * as Clipboard from 'expo-clipboard';
import { logRender, logSpan } from '@/lib/perf/keyTiming';
import React, { useReducer, useState, useRef, useEffect, useCallback, useMemo, useSyncExternalStore } from 'react';
import {
  Platform,
  AppState,
  BackHandler,
  Share as RNShare,
  View,
  useWindowDimensions,
} from 'react-native';
import Animated from 'react-native-reanimated';
import NoteListPane from './NoteListPane';
import NoteEditorPane from './NoteEditorPane';
import DesktopResizeHandle from './DesktopResizeHandle';
import { FolderSidebar } from './FolderSidebar';
import { RecentlyDeletedPane } from './RecentlyDeletedPane';

// Gluestack UI Primitives
import { HStack } from '@/components/ui/hstack';

// Custom Store & Types
import { canRestoreLastOpened, initialNotesState, notesReducer } from '@/types/notesStore';
import { useAuth } from '@/contexts/AuthContext';
import {
  getPowerSync,
  initPowerSync,
  mapRowToNote,
  createNoteInDB,
  permanentDeleteNoteInDB,
  setNoteHiddenFromApi,
  trashNoteInDB,
  trashNotesInDB,
  setNotePinned,
  setNotesFolder,
  duplicateNoteInDB,
  restoreNoteInDB,
  emptyTrashInDB,
  getUiState,
  saveUiState,
  isPowerSyncReady,
} from '@/lib/powersync/db';
import { noteSaves } from '@/lib/notes/noteSaves';
import { shownBody, type Shown, type Unsaved } from '@/lib/notes/saveQueue';
import { Boundary, PartFailed } from './Boundary';
import { NoticeLine } from './NoticeLine';
import {
  createFolderInDB,
  deleteFolderInDB,
  mapRowToFolder,
  moveTopLevelFolder,
  moveTopLevelFolderToIndex,
  renameFolderInDB,
  seedSkillsFolderIfSettled,
  setFolderGroupByDate,
  setFolderIncludeInNotes,
  setFolderEnabled,
  setSubtreeApiVisibility,
  subtreeApiVisibility,
  FOLDER_COLUMNS,
} from '@/lib/powersync/folders';
import type { SubtreeApiVisibility } from '@/lib/powersync/folders';
import {
  ALL_NOTES_SELECTION,
  Folder,
  FolderSelection,
  buildFolderTree,
  collectSubtreeIds,
  findNode,
} from '@/types/folder';
import { isBlankNote, noteToPlainText, parseNoteContent, type Note } from '@/types/note';
import { BootSpinner } from '@/components/BootSpinner';
import { useTheme } from '@/contexts/ThemeContext';
import { paneChrome, toggleMaximised } from '@/lib/layout/paneChrome';
import { usePaneSlide } from '@/lib/layout/usePaneSlide';
import { FOLDER_PANE_WIDTH, PANE_BORDERS, folderPanePresentation } from '@/lib/layout/folderPane';
import { MIN_BAR_WIDTH } from '@/lib/layout/desktopTopBar';
// The same constant the editor's chrome decision uses. Two literals meaning
// almost the same thing would drift the first time one was tuned.
import { WIDE_LAYOUT_MIN_WIDTH,  } from '@/lib/layout/editorChrome';
import { useEditorChrome } from '@/lib/layout/useEditorChrome';
import { useAccountScreenShowing } from './AccountSuspendedOverlay';
import { usePauseShortcuts, useShortcuts } from '@/lib/keyboard/useShortcuts';
import { Behind } from './Behind';
import { WindowPane } from '@/lib/layout/WindowPane';
import { clearIssue, guard, logIssue } from '@/lib/errors/issueLog';
import { didNotHappen } from '@/lib/errors/notice';

// How long the launch gate below will wait before giving up and painting
// whatever it has. Deliberately generous -- it is a failsafe for a path that
// should never be taken, not a budget for the normal one, which finishes in a
// couple of local SQLite reads.
const LAUNCH_GATE_TIMEOUT_MS = 3000;

// =============================================================================
// MAIN COMPONENT
// =============================================================================

/**
 * The boxes the panes slide in. On a phone, where one pane fills the screen, and
 * around the floating folder panel, the box steps aside (`contents`).
 */
const CONTENTS = { display: 'contents' } as const;
const IN_PLACE = { flexShrink: 0, height: '100%', flexDirection: 'row' } as const;
const SLIDING = { position: 'absolute', top: 0, bottom: 0, flexDirection: 'row', zIndex: 1 } as const;
const EDITOR = { flex: 1, minWidth: 0 } as const;

type ReadState = 'waiting' | 'read' | 'failed';

/** What to say about a note whose saves have been failing for a while. */
const notSavedReason = (unsaved: Unsaved | undefined) =>
  !unsaved?.late ? null : unsaved.full ? 'Storage full, not saved' : 'Not saved yet';

/** Everything a notes row holds, as one string: equal keys, equal Note. */
function rowKey(row: Record<string, unknown>): string {
  return Object.keys(row)
    .sort()
    .map((k) => `${k}=${String(row[k])}`)
    .join('\u0000');
}

export default function NotesLayout() {
  logRender('NotesLayout');
  const { session, isLoading: authLoading } = useAuth();
  const { colors } = useTheme();
  const [state, dispatch] = useReducer(notesReducer, initialNotesState);
  const { selectedNoteId, searchQuery } = state;

  /** Notes with words that couldn't be saved yet. Changes only on a failure and
   *  when it is over, never on normal typing. */
  const failingSaves = useSyncExternalStore(noteSaves.subscribe, noteSaves.failing);
  // The list shows those words too, or leaving the note would look like losing them.
  const notes = useMemo(
    () =>
      failingSaves.size === 0
        ? state.notes
        : state.notes.map((note) => {
            const unsaved = failingSaves.get(note.id);
            return unsaved
              ? { ...note, body: unsaved.html, title: parseNoteContent(unsaved.html).title }
              : note;
          }),
    [state.notes, failingSaves]
  );

  /** Whether each list has been read. Not yet, or not at all, is not "empty". */
  const [notesRead, setNotesRead] = useState<ReadState>('waiting');
  const [foldersRead, setFoldersRead] = useState<ReadState>('waiting');
  /** Bumped by Try again: opens the database and reads the lists afresh. */
  const [readAttempt, setReadAttempt] = useState(0);
  const readAgain = useCallback(() => {
    setNotesRead((was) => (was === 'failed' ? 'waiting' : was));
    setFoldersRead((was) => (was === 'failed' ? 'waiting' : was));
    setReadAttempt((n) => n + 1);
  }, []);

  const [isSidebarTucked, setIsSidebarTucked] = useState<boolean>(false);
  /** Bumped to move focus into the list's search field. See NoteListPane. */
  const [focusSearchSignal, setFocusSearchSignal] = useState(0);

  // --- Folders -------------------------------------------------------------
  const [folders, setFolders] = useState<Folder[]>([]);
  const [selection, setSelection] = useState<FolderSelection>(ALL_NOTES_SELECTION);
  const [expandedIds, setExpandedIds] = useState<Set<string>>(new Set());
  // Mobile only: the folder pane is a separate screen rather than a third
  // column, so it needs its own visibility. Desktop/tablet ignore this.
  const [isFolderPaneOpen, setIsFolderPaneOpen] = useState<boolean>(false);
  // Wide layouts only: the persistent folder pane can be tucked away, the same
  // way the note list already can. Separate state from isFolderPaneOpen, which
  // is the narrow-layout "am I on the folders screen" flag -- one is a
  // collapse, the other is navigation.
  const [isFolderSidebarCollapsed, setIsFolderSidebarCollapsed] = useState(Platform.OS === 'web');
  // What the folders were when the note was maximised, to put back after.
  const foldersBeforeMaximise = useRef(!isFolderSidebarCollapsed);

  const { width: windowWidth, height: windowHeight } = useWindowDimensions();
  // 768 is the `md:` breakpoint the rest of the app already uses. Above it,
  // both the folder pane and the list are on screen together.
  const isWideLayout = windowWidth >= WIDE_LAYOUT_MIN_WIDTH;

  // The editor's maximise button, and a double tap on a note in the list.
  const toggleMaximisedPanes = () => {
    const { next, foldersBefore } = toggleMaximised(
      { foldersVisible: !isFolderSidebarCollapsed, listVisible: !isSidebarTucked },
      foldersBeforeMaximise.current
    );
    foldersBeforeMaximise.current = foldersBefore;
    setIsSidebarTucked(!next.listVisible);
    setIsFolderSidebarCollapsed(!next.foldersVisible);
  };

  /**
   * TWO QUESTIONS, NOT ONE. These used to be a single flag, and that was the
   * bug: it forced the header shape and the folder pane's presentation to
   * agree, when the iPad needs them to disagree.
   *
   *   useCompactHeader   is this a PHONE? Drives the header -- circular back
   *                      button stacked above the large title, versus a reveal
   *                      icon inline with it.
   *   foldersArePersistent  does the folder pane PUSH content, or float over
   *                      it? True on desktop and a landscape iPad.
   *
   * iPad portrait therefore lands where the reference puts it: the wide header,
   * with the folder panel floating over the content rather than replacing it.
   *
   * Both derive from the window rather than a device check -- an iPad in Split
   * View is genuinely narrow and should behave like one, which asking "is this
   * an iPad" gets wrong.
   */
  const useCompactHeader = !isWideLayout;

  /**
   * Which pane owns which control, for the two collapsible panes.
   *
   * Decided in one place, by `lib/layout/paneChrome.ts`, with the invariants
   * under test -- chiefly *never two ways to restore a pane, and never none*.
   * The two booleans are the app's existing collapse flags and are deliberately
   * NOT renamed: `isFolderSidebarCollapsed` hides the folder tree,
   * `isSidebarTucked` hides the note LIST, which is confusing enough that
   * translating them here, once, is the whole reason this line exists.
   */
  const chrome = paneChrome({
    foldersVisible: !isFolderSidebarCollapsed,
    listVisible: !isSidebarTucked,
  });
  /**
   * Decided by lib/layout/folderPane.ts rather than inline, so the iPad
   * landscape/portrait rule is stated in one place and asserted in tests.
   * It had been an inline expression and the project's longest-standing
   * unverified claim -- simctl cannot rotate a simulator, so it was never
   * confirmed on a device. It never needed one: it is a pure function of the
   * window and the platform.
   */
  const folderPane = folderPanePresentation({
    width: windowWidth,
    height: windowHeight,
    platform: Platform.OS,
    // Which top bar the editor will draw -- the same call NoteEditorPane makes.
    // The desktop bar needs a minimum width, and below it the Folders pane must
    // not be pinned (see DESKTOP_PINNED_FOLDERS_MIN_WIDTH).
    chrome: useEditorChrome(),
  });
  const foldersArePersistent = folderPane === 'persistent';
  const panesOpen = {
    folders: foldersArePersistent && !isFolderSidebarCollapsed,
    list: !isSidebarTucked,
  };
  const panes = usePaneSlide(
    panesOpen,
    foldersArePersistent,
    { folders: Platform.OS === 'web' ? FOLDER_PANE_WIDTH : 288, list: 320 }
  );
  // A closing pane is drawn over the note it is uncovering, so it takes no room.
  const slot = (pane: 'folders' | 'list') =>
    useCompactHeader || (pane === 'folders' && !foldersArePersistent)
      ? CONTENTS
      : panes.closing[pane]
        ? { ...SLIDING, left: pane === 'list' && panes.closing.folders ? panes.foldersWidth() : 0 }
        : IN_PLACE;
  /** Wide but not persistent: the floating-panel case (iPad portrait). */
  const foldersOverlay = folderPane === 'overlay';

  // Desktop Resizable Panel Logic
  const [sidebarWidth, setSidebarWidth] = useState<number>(320);
  const isResizing = useRef<boolean>(false);

  const startResizing = () => {
    isResizing.current = true;
  };

  const stopResizing = () => {
    isResizing.current = false;
  };

  const resize = (e: React.MouseEvent<HTMLDivElement>) => {
    if (!isResizing.current) return;
    // From the list's own left edge, not the window's: with folders showing the
    // list starts after them. And never so wide that the editor's bar can't fit.
    const listLeft = foldersArePersistent && !isFolderSidebarCollapsed ? FOLDER_PANE_WIDTH : 0;
    const widest = Math.min(480, windowWidth - listLeft - PANE_BORDERS - MIN_BAR_WIDTH);
    setSidebarWidth(Math.max(240, Math.min(widest, e.clientX - listLeft)));
  };

  const storedNote = state.notes.find((n) => n.id === selectedNoteId);
  /** The last open note that was really there. See `openNoteId`. */
  const [seenId, setSeenId] = useState<string | null>(null);
  if (storedNote && seenId !== storedNote.id) setSeenId(storedNote.id);
  // What the editor is handed: the stored note, unless it has unsaved words.
  const shownRef = useRef<Shown | null>(null);
  shownRef.current = storedNote
    ? shownBody(
        shownRef.current,
        storedNote,
        failingSaves.has(storedNote.id) ? noteSaves.unsaved(storedNote.id) : undefined
      )
    : null;
  const shown = shownRef.current;
  const selectedNote =
    storedNote && shown && shown.body !== storedNote.body
      ? { ...storedNote, body: shown.body, bodyRev: shown.rev }
      : storedNote;

  // Restored editor scroll offset, read once at startup. Held in a ref (not
  // state) so later scrolling doesn't re-render or re-trigger the restore.
  const restoredEditorScrollRef = useRef<number>(0);

  // Whether the empty-database fallback has already fired this launch.
  const hasAutoCreatedRef = useRef<boolean>(false);
  /** Last watch result's notes, by id, with the row they were made from. */
  const noteRowCacheRef = useRef(new Map<string, { key: string; note: Note }>());

  // The auth state, mirrored where a callback can read it. The watch callback
  // is registered once and would otherwise capture the first render's values
  // forever -- the same reason createNoteRef exists below.
  const authRef = useRef({ isLoading: true, signedIn: false });
  authRef.current = { isLoading: authLoading, signedIn: session !== null };

  // Same problem, same fix: handleCreateNote is held in a ref by the watch
  // callback, so reading `selection` from its closure would pin it to whatever
  // was selected on the first render -- and new notes would file themselves
  // into a folder the user left ten minutes ago.
  const selectionRef = useRef<FolderSelection>(ALL_NOTES_SELECTION);
  selectionRef.current = selection;

  /**
   * False until this launch has decided what to show, which is not the same as
   * "the database has answered".
   *
   * Restoring the last-opened note takes two awaits (read ui_state, then check
   * the note still exists) and the watch query only starts after them, so the
   * panes used to paint twice before landing: once as an empty list reading
   * "0 Notes", and once as "Select a note or create a new one." -- the window
   * where selectedNoteId is set but no note has arrived to match it. Both are
   * artefacts of that ordering, not states the user has any use for.
   *
   * Local state rather than reducer state on purpose: the reducer's contract
   * is to mirror whatever SQLite reports (see types/notesStore.ts), and this is
   * a question about the launch, not about the notes.
   */
  const [launchSettled, setLaunchSettled] = useState(false);

  // Whether initPowerSync() has finished. State, not a ref, because the
  // auto-create effect below has to re-run the moment it flips -- getPowerSync()
  // throws until then, and the effect can otherwise land on either side of it.
  const [dbReady, setDbReady] = useState(false);
  useEffect(() => {
    if (dbReady && !authLoading) return watchImages(session?.user.id ?? null);
  }, [dbReady, authLoading, session?.user.id]);

  /** `asked` is false when the app makes the first note by itself. */
  const handleCreateNote = useCallback(async (asked = false) => {
    try {
      // A new note is filed where you are. From All Notes or Recently Deleted
      // -- neither of which is a container -- it is unfiled, which is exactly
      // what All Notes then shows.
      const newNote = await createNoteInDB(
        selectionRef.current.kind === 'folder' ? selectionRef.current.id : null
      );
      dispatch({ type: 'SELECT_NOTE', payload: { id: newNote.id } });
      clearIssue('app:create-note');
      return newNote;
    } catch (err) {
      logIssue('app:create-note', "Couldn't create a note", err);
      if (asked) didNotHappen('A new note couldn’t be made.', err);
      return null;
    }
  }, []);

  // Read by the watch callback, which is registered once and would otherwise
  // capture the very first handleCreateNote forever.
  const createNoteRef = useRef(handleCreateNote);
  createNoteRef.current = handleCreateNote;

  /**
   * Does an empty notes table actually mean "this user has no notes"?
   *
   * It very often does not, and assuming otherwise is what manufactured blank
   * notes. initPowerSync() only opens the local file; connect() happens later
   * and elsewhere (AuthContext's claimAndConnect). So on any launch where local
   * storage starts empty -- a fresh install, or the first launch after a
   * sign-out cleared it -- the watch below necessarily fires on an empty table
   * BEFORE a single row has come down from the server. Treating that as "no
   * notes" created a note, and sync then uploaded it: one permanent blank note
   * per such launch, on every device the account touches.
   *
   * Three states, and only the last two can be trusted:
   *   auth still resolving -> answer nothing yet. Session restore is async, so
   *                           a signed-in user looks signed out for a moment.
   *   signed out           -> local SQLite IS the whole truth. Nothing is
   *                           coming, so an empty table is real.
   *   signed in            -> wait for the first sync to complete. hasSynced
   *                           is PowerSync's own "I have caught up" flag.
   */
  const emptyDatabaseIsTrustworthy = useCallback((): boolean => {
    if (!isPowerSyncReady()) return false;
    if (authRef.current.isLoading) return false;
    if (!authRef.current.signedIn) return true;
    return getPowerSync().currentStatus.hasSynced === true;
  }, []);

  /**
   * Land the user in a note when there is genuinely nothing to show.
   *
   * Called from three places, because the question "is the database really
   * empty?" can become answerable at three different moments: when notes
   * arrive (the watch), when auth resolves, and when the first sync completes.
   * Whichever gets there first wins; hasAutoCreatedRef makes the other two
   * no-ops.
   *
   * That ref never resets, and it is not optional: discardIfEmpty deletes the
   * note you leave, so without it every return to the list would delete this
   * note, observe an empty database, and create another one -- forever. Once
   * per launch means the user can still genuinely reach an empty list by
   * trashing their last note by hand.
   */
  const autoCreateIfTrulyEmpty = useCallback(async () => {
    if (hasAutoCreatedRef.current) return;
    if (!emptyDatabaseIsTrustworthy()) return;

    // CLAIMED BEFORE THE FIRST AWAIT, and that ordering is the whole point.
    //
    // This used to be set after the count query below. Three callers race to
    // get here, and an await between "have we done this?" and "mark it done"
    // means all three can pass the check before any of them sets the flag --
    // so all three create a note. Found on a fresh iPad: two empty "New Note"
    // rows, created in the same minute, on a device that had never been used.
    // The comment above already claimed the ref made the other callers no-ops;
    // it only does now.
    //
    // Consuming the claim even when the count turns out to be non-zero is
    // deliberate: at that point we have established the database is not empty,
    // so this launch should never auto-create regardless.
    hasAutoCreatedRef.current = true;

    // Re-read from SQLite rather than trusting a count passed in from a
    // caller: the async callers can arrive long after their snapshot was
    // taken, and the whole point of this function is not to act on a stale
    // reading of "empty".
    const row = await getPowerSync().get<{ count: number }>(
      'SELECT count(*) as count FROM notes WHERE is_trashed = 0'
    );
    if (row.count > 0) {
      setLaunchSettled(true);
      return;
    }

    // Stay gated across the insert: the note this creates is what the user is
    // meant to land in, and it only reaches `notes` on a later tick. Releasing
    // here would paint the empty list for exactly one INSERT round-trip. If the
    // insert fails there is nothing left to wait for, so release.
    const created = await createNoteRef.current();
    if (!created) setLaunchSettled(true);
  }, [emptyDatabaseIsTrustworthy]);

  // Re-ask once auth has resolved, and again once the first sync lands. Both
  // are moments the watch cannot observe on its own: an account that genuinely
  // has no notes produces no rows, so no further watch tick ever arrives, and
  // without this the launch would sit on the gate until the failsafe fires.
  useEffect(() => {
    // dbReady rather than isPowerSyncReady() alone: this effect has to RE-RUN
    // when the database finishes opening, and only a state value does that.
    if (!dbReady || authLoading) return;
    void autoCreateIfTrulyEmpty().catch((err) =>
      logIssue('app:auto-create', "Couldn't check for an empty notes list", err)
    );
    // Same three-state question as autoCreateIfTrulyEmpty, and answered in the
    // same place for the same reason: an empty folders table only means "this
    // account has no Skills folder" once nothing is still in flight. Seeding
    // early produces a duplicate that then syncs.
    void seedSkillsFolderIfSettled({
      authLoading,
      signedIn: session !== null,
      hasSynced: getPowerSync().currentStatus.hasSynced === true,
    }).catch((err) => logIssue('app:skills-seed', "Couldn't set up the Skills folder", err));

    if (!session) return;
    const ac = new AbortController();
    void getPowerSync()
      .waitForFirstSync(ac.signal)
      .then(() => {
        if (ac.signal.aborted) return;
        void seedSkillsFolderIfSettled({
          authLoading: false,
          signedIn: true,
          hasSynced: true,
        }).catch((err) => logIssue('app:skills-seed', "Couldn't set up the Skills folder", err));
        return autoCreateIfTrulyEmpty();
      })
      .catch(() => {
        // A sync that never completes -- offline, or blocked -- must not hold
        // the launch gate. Showing an honest empty list beats inventing a note.
        setLaunchSettled(true);
      });
    return () => ac.abort();
  }, [dbReady, authLoading, session, autoCreateIfTrulyEmpty]);

  // PowerSync local SQLite init + live watch query.
  // The watch callback is the *only* place notes state gets set — the reducer
  // just mirrors whatever SQLite currently reports, it doesn't own the data.
  useEffect(() => {
    const abortController = new AbortController();

    async function setupDatabase() {
      try {
        await initPowerSync();
        setDbReady(true);

        // Restore last session's open note before notes arrive -- but only
        // after confirming it still exists AND is not in Recently Deleted
        // (canRestoreLastOpened). A logout (or any
        // disconnectAndClear) wipes the notes table, and ui_state can outlive
        // it; restoring a dangling id would open the editor pane on a note
        // that isn't there, which on mobile hides the list pane entirely and
        // leaves no way back to create the first note.
        const uiState = await getUiState();
        restoredEditorScrollRef.current = uiState.editorScrollOffset;
        if (uiState.lastOpenedNoteId) {
          const remembered = await getPowerSync().getOptional<{ is_trashed: number | null }>(
            'SELECT is_trashed FROM notes WHERE id = ?',
            [uiState.lastOpenedNoteId]
          );
          if (canRestoreLastOpened(remembered)) {
            dispatch({ type: 'SELECT_NOTE', payload: { id: uiState.lastOpenedNoteId } });
          }
        }

        // Folders get their own watch rather than being read once: a folder
        // created on another device has to appear here without a relaunch,
        // exactly as a note does.
        getPowerSync().watch(
          `SELECT ${FOLDER_COLUMNS} FROM folders ORDER BY sort_order ASC, created_at ASC`,
          [],
          {
            onResult: (result) => {
              setFolders(result.array.map(mapRowToFolder));
              setFoldersRead('read');
              clearIssue('app:folder-watch');
            },
            onError: (err) => {
              logIssue('app:folder-watch', "Couldn't read the folder list", err);
              // Folders already on screen are better than a message.
              setFoldersRead((was) => (was === 'read' ? was : 'failed'));
            },
          },
          { signal: abortController.signal }
        );

        getPowerSync().watch(
          'SELECT * FROM notes ORDER BY updated_at DESC',
          [],
          {
            onResult: (result) => {
              // Every save re-reads the whole list. Rows that did not change
              // keep their Note object, so only the edited note's row redraws.
              const watchStart = performance.now();
              const previous = noteRowCacheRef.current;
              const next = new Map<string, { key: string; note: Note }>();
              const notes = result.array.map((row) => {
                const key = rowKey(row);
                const id = String(row.id);
                const seen = previous.get(id);
                const note = seen && seen.key === key ? seen.note : mapRowToNote(row);
                next.set(id, { key, note });
                return note;
              });
              noteRowCacheRef.current = next;
              logSpan('watch', watchStart, `${notes.length} notes`);
              dispatch({ type: 'SET_NOTES', payload: { notes } });
              setNotesRead('read');
              clearIssue('app:notes-watch');

              // Landing on an empty database means landing on a blank list
              // with nothing to read and nothing to do. Open a note instead,
              // the way Apple Notes does -- but only once it is clear the
              // database really is empty. See autoCreateIfTrulyEmpty.
              const activeCount = notes.filter((n) => !n.isTrashed).length;

              if (activeCount > 0 || hasAutoCreatedRef.current) {
                // Either a note is on screen, or the one auto-create this
                // launch gets has already been spent -- nothing further is
                // coming either way.
                setLaunchSettled(true);
                return;
              }

              // Empty, and nothing created yet. This either creates the
              // landing note or declines because the server hasn't been heard
              // from; declining deliberately leaves the gate held, and the
              // failsafe below covers a sync that never lands.
              void autoCreateIfTrulyEmpty().catch((err) =>
                logIssue('app:auto-create', "Couldn't check for an empty notes list", err)
              );
            },
            onError: (err) => {
              logIssue('app:notes-watch', "Couldn't read the notes list", err);
              setNotesRead((was) => (was === 'read' ? was : 'failed'));
              setLaunchSettled(true);
            },
          },
          { signal: abortController.signal }
        );
      } catch (err) {
        logIssue('app:database', "Couldn't open the notes database", err);
        setNotesRead((was) => (was === 'read' ? was : 'failed'));
        setFoldersRead((was) => (was === 'read' ? was : 'failed'));
        setLaunchSettled(true);
      }
    }

    setupDatabase();

    // Last resort. Everything above releases the gate on both its success and
    // its failure paths, but the gate sits in front of the entire app, so a
    // path nobody anticipated must not be able to leave the user staring at a
    // spinner forever. Better to show an empty list than nothing at all.
    const failsafe = setTimeout(() => setLaunchSettled(true), LAUNCH_GATE_TIMEOUT_MS);

    return () => {
      clearTimeout(failsafe);
      abortController.abort();
    };
  }, [autoCreateIfTrulyEmpty, readAttempt]);

  /** The open editor's "hand over what you haven't passed on yet". */
  const handOverRef = useRef<(() => void) | null>(null);

  // Which stored version the text is built on, and everything about saving it,
  // is lib/notes/saveQueue.ts.
  const openId = selectedNote?.id;
  const handleNoteChange = useCallback(
    (html: string, immediate = false) => {
      if (openId) noteSaves.put(openId, html);
      if (immediate) void noteSaves.flush();
    },
    [openId]
  );

  // Web: the browser's own "Leave this page?", only while words would be lost.
  const wordsAtRisk = failingSaves.size > 0;
  useEffect(() => {
    if (Platform.OS !== 'web' || !wordsAtRisk) return;
    const ask = (event: BeforeUnloadEvent) => event.preventDefault();
    window.addEventListener('beforeunload', ask);
    return () => window.removeEventListener('beforeunload', ask);
  }, [wordsAtRisk]);

  /**
   * Delete the note being left behind, if there is nothing in it.
   *
   * Apple Notes' behaviour, with a deliberately narrow blast radius: this only
   * ever looks at the ONE note you are navigating away from. It is not a sweep
   * of every empty note in the database, so it cannot cascade.
   *
   * Five guards, each preventing a distinct way this could destroy real data:
   *
   *   decryptFailed  An unreadable note reads as empty. Deleting it would turn
   *                  a temporary key problem into permanent data loss -- the
   *                  same reasoning updateNoteInDB uses to refuse writes.
   *   unsaved words  Its save failed, so the stored copy is out of date and may
   *                  read as empty when the note is not.
   *   isTrashed      Already handled by the trash flow; nothing to do.
   *   last note      Never leave the database empty. Otherwise this and the
   *                  auto-create below ping-pong forever: create, leave,
   *                  delete, create.
   *   re-read from   React state is a snapshot from the last watch tick. The
   *   the database   authority on whether the note is empty is SQLite, after
   *                  the flush above.
   *
   * NOTE this is the app's first and only caller of permanentDeleteNoteInDB,
   * which becomes an UpdateType.DELETE on the server. The dev log below exists
   * so that if a note ever disappears unexpectedly again, this path can be
   * ruled in or out immediately instead of by inference.
   */
  const discardIfEmpty = useCallback(
    async (noteId: string) => {
      // The editor holds a second of typing of its own. Without asking for it,
      // a new note left straight after typing still reads as empty here, and
      // was deleted (2026-12-24).
      handOverRef.current?.();
      await noteSaves.flush();
      if (noteSaves.holds(noteId)) return;

      try {
        const row = await getPowerSync().getOptional<any>(
          'SELECT * FROM notes WHERE id = ?',
          [noteId]
        );
        if (!row) return;

        const note = mapRowToNote(row);
        if (note.decryptFailed || note.isTrashed) return;
        if (!isBlankNote(note.body)) return;

        const remaining = await getPowerSync().get<{ count: number }>(
          'SELECT count(*) as count FROM notes WHERE is_trashed = 0 AND id != ?',
          [noteId]
        );
        if (remaining.count === 0) return;

        if (__DEV__) {
          console.warn(`[notes] discarding empty note ${noteId} on blur`);
        }
        await permanentDeleteNoteInDB(noteId);
        clearIssue('app:discard-empty');
      } catch (err) {
        logIssue('app:discard-empty', "Couldn't remove an empty note", err);
      }
    },
    []
  );

  /** Leave the current note, discarding it if it was never written in. */
  const leaveNote = useCallback(
    (nextId: string | null) => {
      const leaving = selectedNoteId;
      dispatch({ type: 'SELECT_NOTE', payload: { id: nextId } });
      if (leaving && leaving !== nextId) void discardIfEmpty(leaving);
    },
    [selectedNoteId, discardIfEmpty]
  );

  /**
   * The "+" button. Distinct from handleCreateNote because tapping it is also
   * a way of leaving the note you were in -- without this, "+" from an
   * untouched new note leaves that one behind and starts another.
   */
  const handleCreateNotePressed = useCallback(async () => {
    const leaving = selectedNoteId;
    const created = await handleCreateNote(true);
    if (leaving && created && leaving !== created.id) void discardIfEmpty(leaving);
  }, [selectedNoteId, handleCreateNote, discardIfEmpty]);

  /** The New Folder shortcut: the folder pane shows its dialog once it's open. */
  const [newFolderRequested, setNewFolderRequested] = useState(false);
  const handleNewFolderShown = useCallback(() => setNewFolderRequested(false), []);
  const accountScreenShowing = useAccountScreenShowing();
  usePauseShortcuts(accountScreenShowing);

  // --- Derived folder state -------------------------------------------------

  const activeNotes = useMemo(() => notes.filter((n) => !n.isTrashed), [notes]);
  const trashedNotes = useMemo(
    () =>
      notes
        .filter((n) => n.isTrashed)
        // Most recently deleted first: this list is read newest-down, and it
        // is also the order the 30-day clock runs out in, from the bottom up.
        .sort((a, b) => (b.trashedAt ?? '').localeCompare(a.trashedAt ?? '')),
    [notes]
  );

  const folderCounts = useMemo(() => {
    const counts = new Map<string, number>();
    for (const note of activeNotes) {
      if (!note.folderId) continue;
      counts.set(note.folderId, (counts.get(note.folderId) ?? 0) + 1);
    }
    return counts;
  }, [activeNotes]);

  const folderTree = useMemo(
    () => buildFolderTree(folders, folderCounts),
    [folders, folderCounts]
  );

  const excludedFolderIds = useMemo(
    () => new Set(folders.filter((f) => !f.includeInNotes).map((f) => f.id)),
    [folders]
  );

  /** The selected folder AND its descendants -- selecting a parent shows
   *  everything underneath it. Null when a virtual view is selected. */
  const visibleFolderIds = useMemo(() => {
    if (selection.kind !== 'folder') return null;
    return new Set(collectSubtreeIds(folderTree, selection.id));
  }, [selection, folderTree]);

  const allNotesCount = useMemo(
    () =>
      activeNotes.filter((n) => n.folderId === null || !excludedFolderIds.has(n.folderId))
        .length,
    [activeNotes, excludedFolderIds]
  );

  const folderTitle = useMemo(() => {
    if (selection.kind === 'all') return 'All Notes';
    if (selection.kind === 'trash') return 'Recently Deleted';
    const node = findNode(folderTree, selection.id);
    if (!node) return 'Folder';
    return node.folder.decryptFailed ? 'Unreadable folder' : node.folder.name || 'New Folder';
  }, [selection, folderTree]);

  /**
   * Whether the list groups by date, resolved for whatever is selected.
   *
   * Stage 10 made this a per-folder synced setting, and Stage 11 is the first
   * thing to read it. ALL NOTES ALWAYS GROUPS: it is not a folder row, so it
   * has nowhere to put the toggle, and every reference shot of All Notes is
   * grouped. Giving it a second, global setting to answer the same question is
   * how a folder and All Notes end up disagreeing about one note.
   */
  const listGroupByDate = useMemo(() => {
    if (selection.kind !== 'folder') return true;
    return findNode(folderTree, selection.id)?.folder.groupByDate ?? true;
  }, [selection, folderTree]);

  const handleTogglePin = useCallback(async (id: string, pinned: boolean) => {
    try {
      await setNotePinned(id, pinned);
      clearIssue('app:pin');
    } catch (err) {
      logIssue('app:pin', "Couldn't pin or unpin a note", err);
      didNotHappen(pinned ? 'The note wasn’t pinned.' : 'The note wasn’t unpinned.', err);
    }
  }, []);

  // folderId null is a real destination, not a missing one: it files the notes
  // under no folder at all, which is what "All Notes" means as a Move target.
  // setNotesFolder already writes NULL correctly -- notes.folder_id is nullable
  // by design (Stage 10's migration, `on delete set null`).
  const handleMoveNotes = useCallback(async (ids: string[], folderId: string | null) => {
    try {
      await setNotesFolder(ids, folderId);
      clearIssue('app:move');
    } catch (err) {
      logIssue('app:move', "Couldn't move notes", err);
      didNotHappen(ids.length === 1 ? 'The note wasn’t moved.' : 'The notes weren’t moved.', err);
    }
  }, []);

  const handleTrashNotes = useCallback(
    async (ids: string[]) => {
      try {
        await trashNotesInDB(ids);
        clearIssue('app:trash');
        // Trashing the note that is currently open has to close it too, or the
        // editor keeps editing a note that is no longer in the list.
        //
        // Dispatched directly rather than through leaveNote, deliberately:
        // leaveNote runs discardIfEmpty, which PERMANENTLY deletes a blank
        // note. Trashing a blank note would then hard-delete it instead of
        // putting it in Recently Deleted -- so the one note you could not get
        // back would be the one you deleted by mistake. Delete means trash
        // here, whatever the note contains.
        if (selectedNoteId && ids.includes(selectedNoteId)) {
          dispatch({ type: 'SELECT_NOTE', payload: { id: null } });
        }
      } catch (err) {
        logIssue('app:trash', "Couldn't delete notes", err);
        didNotHappen(ids.length === 1 ? 'The note wasn’t deleted.' : 'The notes weren’t deleted.', err);
      }
    },
    [selectedNoteId]
  );

  const handleDuplicateNote = useCallback(
    async (id: string) => {
      const source = notes.find((n) => n.id === id);
      if (!source) return;
      try {
        await duplicateNoteInDB(source);
        clearIssue('app:duplicate');
      } catch (err) {
        logIssue('app:duplicate', "Couldn't duplicate a note", err);
        didNotHappen('The note wasn’t duplicated.', err);
      }
    },
    [notes]
  );

  const handleShareNote = useCallback(
    async (id: string) => {
      const note = notes.find((n) => n.id === id);
      if (!note) return;
      const body = noteToPlainText(note.body);
      if (!body) return;
      try {
        // Same call and the same silence as the editor's own Share button --
        // a rejected promise here is nearly always "changed my mind".
        await RNShare.share({ message: body }, { dialogTitle: 'Share note' });
      } catch {
        // Deliberately ignored. See NoteEditorPane.handleShare.
      }
    },
    [notes]
  );

  /**
   * A folder that disappears -- deleted here, or deleted on another device and
   * synced in -- must not leave the list pane pointing at nothing. Falling back
   * to All Notes is the only selection guaranteed to exist.
   *
   * Waits for `folders` to be non-empty before acting: at launch the watch
   * fires once with an empty array before any row arrives, and reacting to
   * that would reset a perfectly valid restored selection.
   */
  useEffect(() => {
    if (selection.kind !== 'folder' || folders.length === 0) return;
    if (!folders.some((f) => f.id === selection.id)) {
      setSelection(ALL_NOTES_SELECTION);
    }
  }, [folders, selection]);

  const handleSelectFolder = useCallback((next: FolderSelection) => {
    // Choosing the folder you are in keeps the same object, so nothing in the
    // list is worked out or drawn again: on the phone that tap only closes the pane.
    setSelection((now) =>
      now.kind === next.kind && (now.kind !== 'folder' || next.kind !== 'folder' || now.id === next.id) ? now : next
    );
    // On mobile the folder pane is a screen, so choosing something is also
    // leaving it. On desktop it stays put -- there is nothing to close.
    setIsFolderPaneOpen(false);
  }, []);

  const handleToggleExpanded = useCallback((folderId: string) => {
    setExpandedIds((prev) => {
      const next = new Set(prev);
      if (next.has(folderId)) next.delete(folderId);
      else next.add(folderId);
      return next;
    });
  }, []);

  const handleCreateFolder = useCallback(
    async (parentId: string | null, name: string) => {
      try {
        await createFolderInDB({ name, parentId });
        clearIssue('app:folder-create');
        // Open the parent so the new folder is visible rather than created
        // into a collapsed branch, where it looks like nothing happened.
        if (parentId) setExpandedIds((prev) => new Set(prev).add(parentId));
      } catch (err) {
        logIssue('app:folder-create', "Couldn't create a folder", err);
        didNotHappen('The folder wasn’t created.', err);
      }
    },
    []
  );

  const handleRenameFolder = useCallback(async (folderId: string, name: string) => {
    try {
      await renameFolderInDB(folderId, name);
      clearIssue('app:folder-rename');
    } catch (err) {
      logIssue('app:folder-rename', "Couldn't rename a folder", err);
      didNotHappen('The folder wasn’t renamed.', err);
    }
  }, []);

  const handleDeleteFolder = useCallback(
    async (folderId: string) => {
      try {
        await deleteFolderInDB(folderId);
        clearIssue('app:folder-delete');
        // The effect above would catch this once the watch ticks, but doing it
        // here too means the list pane never paints a frame showing a folder
        // that no longer exists.
        if (selection.kind === 'folder' && selection.id === folderId) {
          setSelection(ALL_NOTES_SELECTION);
        }
      } catch (err) {
        logIssue('app:folder-delete', "Couldn't delete a folder", err);
        didNotHappen('The folder wasn’t deleted.', err);
      }
    },
    [selection]
  );

  const handleToggleIncludeInNotes = useCallback(async (folderId: string, next: boolean) => {
    try {
      await setFolderIncludeInNotes(folderId, next);
      clearIssue('app:folder-settings');
    } catch (err) {
      logIssue('app:folder-settings', "Couldn't change a folder's settings", err);
      didNotHappen('That change wasn’t saved.', err);
    }
  }, []);

  const handleToggleGroupByDate = useCallback(async (folderId: string, next: boolean) => {
    try {
      await setFolderGroupByDate(folderId, next);
      clearIssue('app:folder-settings');
    } catch (err) {
      logIssue('app:folder-settings', "Couldn't change a folder's settings", err);
      didNotHappen('That change wasn’t saved.', err);
    }
  }, []);

  const [skillsApiVisibility, setSkillsApiVisibility] =
    useState<SubtreeApiVisibility | undefined>(undefined);

  const skillsFolderId = useMemo(
    () => folders.find((f) => f.kind === 'skills')?.id ?? null,
    [folders]
  );

  // Recomputed whenever the notes change, because the aggregate is a fact about
  // the notes and the context menu must not offer a bulk write based on a stale
  // reading of what it is about to overwrite.
  useEffect(() => {
    if (!dbReady || !skillsFolderId) return;
    let cancelled = false;
    void subtreeApiVisibility(skillsFolderId)
      .then((state) => {
        if (!cancelled) setSkillsApiVisibility(state);
      })
      .catch(() => {});
    return () => {
      cancelled = true;
    };
  }, [dbReady, skillsFolderId, notes]);

  const handleSetFolderEnabled = useCallback(
    async (folderId: string, enabled: boolean) => {
      try {
        await setFolderEnabled(folderId, enabled);
        clearIssue('app:folder-settings');
        // A disabled folder leaves the sidebar, so a selection pointing into it
        // would strand the list pane on a folder the user can no longer see.
        if (!enabled && selection.kind === 'folder') {
          const disabled = collectSubtreeIds(folderTree, folderId);
          if (disabled.includes(selection.id)) setSelection(ALL_NOTES_SELECTION);
        }
      } catch (err) {
        logIssue('app:folder-settings', "Couldn't change a folder's settings", err);
        didNotHappen('That change wasn’t saved.', err);
      }
    },
    [selection, folderTree]
  );

  const handleSetSubtreeApiVisibility = useCallback(
    async (folderId: string, visible: boolean) => {
      try {
        await setSubtreeApiVisibility(folderId, visible);
        clearIssue('app:folder-settings');
      } catch (err) {
        logIssue('app:folder-settings', "Couldn't change a folder's settings", err);
        didNotHappen('That change wasn’t saved.', err);
      }
    },
    []
  );

  const handleMoveFolder = useCallback(async (folderId: string, direction: -1 | 1) => {
    try {
      await moveTopLevelFolder(folderId, direction);
      clearIssue('app:folder-reorder');
    } catch (err) {
      logIssue('app:folder-reorder', "Couldn't reorder folders", err);
      didNotHappen('The folder wasn’t moved.', err);
    }
  }, []);

  const handleMoveFolderToIndex = useCallback(async (folderId: string, toIndex: number) => {
    try {
      await moveTopLevelFolderToIndex(folderId, toIndex);
      clearIssue('app:folder-reorder');
    } catch (err) {
      logIssue('app:folder-reorder', "Couldn't reorder folders", err);
      didNotHappen('The folder wasn’t moved.', err);
    }
  }, []);

  const handleRestoreNote = useCallback(async (id: string) => {
    try {
      await restoreNoteInDB(id);
      clearIssue('app:restore');
    } catch (err) {
      logIssue('app:restore', "Couldn't restore a note", err);
      didNotHappen('The note wasn’t restored.', err);
    }
  }, []);

  const handleEmptyTrash = useCallback(async () => {
    try {
      await emptyTrashInDB();
      clearIssue('app:empty-trash');
    } catch (err) {
      logIssue('app:empty-trash', "Couldn't empty Recently Deleted", err);
      didNotHappen('Recently Deleted wasn’t emptied.', err);
    }
  }, []);

  const handleSetHiddenFromApi = useCallback(async (id: string, hidden: boolean) => {
    try {
      await setNoteHiddenFromApi(id, hidden);
      clearIssue('app:hide-from-apps');
    } catch (err) {
      logIssue('app:hide-from-apps', "Couldn't change whether a note is visible to apps", err);
      didNotHappen('That change wasn’t saved.', err);
    }
  }, []);

  const handleTrashNote = useCallback(async (id: string) => {
    try {
      await trashNoteInDB(id);
      clearIssue('app:trash');
      dispatch({ type: 'SELECT_NOTE', payload: { id: null } });
    } catch (err) {
      logIssue('app:trash', "Couldn't delete a note", err);
      didNotHappen('The note wasn’t deleted.', err);
    }
  }, []);

  // Persist which note is open so the next launch reopens it
  useEffect(() => {
    if (!selectedNoteId) return;
    saveUiState({ lastOpenedNoteId: selectedNoteId }).catch((err) =>
      logIssue('app:remember-note', "Couldn't remember the last opened note", err)
    );
  }, [selectedNoteId]);

  // Logging out wipes local notes, but selectedNoteId lives in React state
  // and survives that wipe -- leaving the editor pane open on a note that no
  // longer exists. On mobile that pane covers the list entirely, so there's
  // no list, no "+" button, and no way out: the same lockout the boot-time
  // ui_state check fixes, arriving by a different route (that check only
  // runs at startup, and this happens mid-session).
  //
  // Keyed to the auth transition rather than to "notes went empty" on
  // purpose. An empty result from the watch query is ambiguous -- it also
  // happens for a moment right after creating the first note, and clearing
  // the selection on that would flash the editor open then shut. Signing out
  // is unambiguous.
  const wasSignedInRef = useRef(false);
  useEffect(() => {
    if (session) {
      wasSignedInRef.current = true;
      return;
    }
    if (wasSignedInRef.current) {
      wasSignedInRef.current = false;
      noteSaves.clear();
      dispatch({ type: 'SELECT_NOTE', payload: { id: null } });
    }
  }, [session]);

  // Android hardware back button: on mobile, with a note open, go back to
  // the list instead of the OS default (exiting the app) -- there's no real
  // navigation stack here (list/editor are conditionally-rendered panes in
  // one screen, not routes), so nothing handles this without an explicit
  // listener. Desktop/tablet shows both panes at once, so back has nothing
  // to "return to" there -- only intercept when a note is actually selected.
  useEffect(() => {
    const subscription = BackHandler.addEventListener('hardwareBackPress', () => {
      if (selectedNoteId) {
        leaveNote(null);
        return true;
      }
      // The folder pane is a screen on narrow layouts, so back has to leave it
      // -- otherwise opening folders and pressing back exits the app, which
      // reads as the app crashing.
      if (isFolderPaneOpen && !foldersArePersistent) {
        setIsFolderPaneOpen(false);
        return true;
      }
      return false;
    });
    return () => subscription.remove();
  }, [selectedNoteId, leaveNote, isFolderPaneOpen, foldersArePersistent]);

  // Switching apps is not leaving the note. An empty one used to be deleted here,
  // which left a phone on a blank screen with no way back. It is still tidied
  // away on leaving it for the list or another note.
  useEffect(() => {
    const subscription = AppState.addEventListener('change', (next) => {
      if (next !== 'background' && next !== 'inactive') return;
      // The editor hands over its unsaved typing as the app leaves; write it
      // now rather than after the usual pause, which may never come.
      void noteSaves.flush();
    });
    return () => subscription.remove();
  }, []);

  /** The way to your words when the note itself can't be drawn. */
  const copySelectedText = () => {
    if (!selectedNoteId) return;
    const body = noteSaves.unsaved(selectedNoteId) ?? selectedNote?.body ?? '';
    void Clipboard.setStringAsync(noteToPlainText(body)).then(
      () => clearIssue('app:clipboard'),
      (err) => {
        logIssue('app:clipboard', "Couldn't copy to the clipboard", err);
        didNotHappen('The text wasn’t copied.', err);
      }
    );
  };

  const scrollSaveTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  const handleEditorScrollChange = useCallback((offset: number) => {
    if (scrollSaveTimeoutRef.current) {
      clearTimeout(scrollSaveTimeoutRef.current);
    }

    scrollSaveTimeoutRef.current = setTimeout(() => {
      saveUiState({ editorScrollOffset: Math.round(offset) }).catch((err) =>
        logIssue('app:remember-scroll', "Couldn't remember the scroll position", err)
      );
    }, 300);
  }, []);

  useEffect(() => {
    return () => {
      if (scrollSaveTimeoutRef.current) {
        clearTimeout(scrollSaveTimeoutRef.current);
      }
    };
  }, []);

  useEffect(() => {
    return () => {
      // Save, don't cancel. The editor has just handed over its last second of
      // typing (its own cleanup runs first), and cancelling here threw it away.
      void noteSaves.flush();
    };
  }, [openId]);

  useShortcuts({
    newNote: () => void handleCreateNotePressed(),
    newFolder: () => {
      if (foldersArePersistent) setIsFolderSidebarCollapsed(false);
      else setIsFolderPaneOpen(true);
      setNewFolderRequested(true);
    },
    toggleFolders: () => {
      if (foldersArePersistent) setIsFolderSidebarCollapsed((hidden) => !hidden);
      else setIsFolderPaneOpen((open) => !open);
    },
    searchNotes: () => {
      // A wide web window has its search in the editor's bar (DesktopTopBar).
      if (Platform.OS === 'web' && !useCompactHeader) return false;
      if (selection.kind === 'trash') return false;
      setIsSidebarTucked(false);
      setFocusSearchSignal((n) => n + 1);
    },
  });

  // On a phone an open note hides the list. The note we remember can't be shown
  // before the notes are read, so until then show the list, which says what is
  // happening. Otherwise there is an empty note with no way back.
  // The same when the open note is gone, because another device deleted it for
  // good. A note just made isn't in the list yet either, so only one that WAS.
  const openNoteId = !selectedNote && (notesRead !== 'read' || seenId === selectedNoteId) ? null : selectedNoteId;

  // Every hook is above this line, and must stay there: the watch query, the
  // ui_state writes and the AppState handlers all have to keep running while
  // the gate is up. It is the panes that wait, not the work.
  if (!launchSettled) return <BootSpinner />;

  return (
    // Full-bleed, NOT a SafeAreaView, and that is the whole fix for the bands
    // at the top and bottom of the screen.
    //
    // SafeAreaView insets its children and paints the inset strips ITSELF, with
    // whatever colour it was given -- here the app background. But the content
    // inside is a different colour: the list pane is bg-secondary and the
    // bottom bar is its own near-white. So the notch got a white strip above a
    // grey list, and the home indicator a white strip below an off-white bar.
    // Two near-misses, which is why it read as an unfinished gap rather than an
    // obvious border.
    //
    // Instead the panes now run edge to edge and each piece of chrome pads
    // ITSELF by the inset (see NoteListPane and NoteEditorPane). Each
    // background therefore reaches the screen edge and there is nothing left to
    // mismatch -- which is also how iOS's own apps do it.
    <View style={{ flex: 1, backgroundColor: colors.background }}>
      <HStack
        className="flex-1 w-full bg-background select-none"
        {...(Platform.OS === 'web'
          ? {
              onMouseMove: (e: any) => resize(e),
              onMouseUp: stopResizing,
            }
          : {})}
      >
        {/* ========================================================= */}
        {/* FOLDER PANE                                               */}
        {/*                                                           */}
        {/* Wide layouts show it beside the list permanently. Narrow  */}
        {/* ones treat it as a screen you go to and come back from,   */}
        {/* which is how the mobile reference behaves -- and it is    */}
        {/* the same conditional-pane approach the list/editor split  */}
        {/* already uses, rather than introducing a router stack for  */}
        {/* one destination.                                          */}
        {/* ========================================================= */}
        {/*
          THE `!selectedNoteId` GUARD USED TO LIVE HERE AND WAS THE iPAD BUG.
          It is correct on a phone -- the folder list and an open note are the
          same screen there, so showing folders over a note is ambiguous. On an
          iPad the panes coexist and the editor ALWAYS has a note open, so that
          condition was never true and the reveal control did nothing at all.
          Gated on the compact layout now, which is what it always meant.
        */}
        <Animated.View
          style={[slot('folders'), panes.styles.folders]}
          onLayout={(event) => panes.measure('folders')(event.nativeEvent.layout.width)}
        >
        <WindowPane pane="folders" {...panesOpen}>
        <Boundary
          part="folder list"
          fallback={(retry) => (
            <View className="flex-1 bg-secondary" style={{ maxWidth: foldersArePersistent ? FOLDER_PANE_WIDTH : undefined }}>
              <PartFailed
                title="Your folders couldn’t be shown"
                actions={[
                  { label: 'Try again', onPress: retry },
                  ...(foldersArePersistent
                    ? []
                    : [{ label: 'Close', onPress: () => { setIsFolderPaneOpen(false); retry(); } }]),
                ]}
              />
            </View>
          )}
        >
        <FolderSidebar
          readFailed={foldersRead === 'failed'}
          onReadAgain={readAgain}
          tree={folderTree}
          selection={selection}
          allNotesCount={notesRead === 'read' ? allNotesCount : undefined}
          trashCount={notesRead === 'read' ? trashedNotes.length : undefined}
          expandedIds={expandedIds}
          isVisible={
            foldersArePersistent
              ? panes.render.folders
              : isFolderPaneOpen && (!useCompactHeader || !openNoteId)
          }
          isPersistent={foldersArePersistent}
          isOverlay={foldersOverlay}
          useCompactHeader={useCompactHeader}
          skillsApiVisibility={skillsApiVisibility}
          onSetFolderEnabled={handleSetFolderEnabled}
          onSetSubtreeApiVisibility={handleSetSubtreeApiVisibility}
          onDismiss={() => setIsFolderPaneOpen(false)}
          width={
            Platform.OS === 'web' && foldersArePersistent ? FOLDER_PANE_WIDTH : undefined
          }
          onSelect={handleSelectFolder}
          onToggleExpanded={handleToggleExpanded}
          onCreateFolder={handleCreateFolder}
          newFolderRequested={newFolderRequested}
          onNewFolderShown={handleNewFolderShown}
          onRenameFolder={handleRenameFolder}
          onDeleteFolder={handleDeleteFolder}
          onToggleIncludeInNotes={handleToggleIncludeInNotes}
          onToggleGroupByDate={handleToggleGroupByDate}
          onMoveFolder={handleMoveFolder}
          onMoveFolderToIndex={handleMoveFolderToIndex}
        />
        </Boundary>
        </WindowPane>
        </Animated.View>

        {/* ========================================================= */}
        {/* LEFT PANE: the note list, or Recently Deleted             */}
        {/* ========================================================= */}
        {/* A PHONE shows the folder screen in place of the list, an iPad over
            it. Either way the list stays mounted underneath: coming back
            finds it as it was, where it was scrolled to. */}
        <Animated.View
          style={[slot('list'), panes.styles.list]}
          onLayout={(event) => panes.measure('list')(event.nativeEvent.layout.width)}
        >
        <WindowPane pane="list" {...panesOpen}>
        <Boundary
          part="note list"
          resetKey={selection}
          fallback={(retry) =>
            useCompactHeader && openNoteId ? null : (
              <View className="h-full bg-secondary" style={{ width: useCompactHeader ? '100%' : sidebarWidth }}>
                <PartFailed
                  title="The list couldn’t be shown"
                  detail="Your notes are still on this device."
                  actions={[{ label: 'Try again', onPress: retry }]}
                />
              </View>
            )
          }
        >
        <Behind hidden={isFolderPaneOpen && useCompactHeader && !openNoteId}>
        {selection.kind === 'trash' ? (
          <View
            className={`border-r border-border/60 dark:border-border/50 shrink-0 ${
              openNoteId ? 'hidden md:flex' : 'w-full'
            } ${panes.render.list ? 'md:w-80' : 'md:hidden'}`}
          >
            <RecentlyDeletedPane
              notes={trashedNotes}
              selectedNoteId={openNoteId}
              readState={notesRead}
              onReadAgain={readAgain}
              onSelectNote={(id) => leaveNote(id)}
              onRestoreNote={handleRestoreNote}
              onEmptyTrash={handleEmptyTrash}
              onOpenFolders={
                foldersArePersistent ? undefined : () => setIsFolderPaneOpen(true)
              }
              onToggleSidebar={() => setIsFolderSidebarCollapsed((v) => !v)}
              foldersHidden={!foldersArePersistent || isFolderSidebarCollapsed}
              useCompactHeader={useCompactHeader}
            />
          </View>
        ) : (
          <NoteListPane
            notes={notes}
            readState={notesRead}
            onReadAgain={readAgain}
            // iPad and web: a second tap opens the note maximised. A phone's
            // note already fills the screen. Only from the panes view: the
            // list is hidden once maximised, so this never un-maximises.
            onMaximiseNote={isWideLayout ? () => { if (!isSidebarTucked) toggleMaximisedPanes(); } : undefined}
            selectedNoteId={openNoteId}
            searchQuery={searchQuery}
            isSidebarTucked={!panes.render.list}
            sidebarWidth={sidebarWidth}
            selection={selection}
            folderTitle={folderTitle}
            excludedFolderIds={excludedFolderIds}
            visibleFolderIds={visibleFolderIds}
            folders={folders}
            groupByDate={listGroupByDate}
            onSelectNote={(id) => leaveNote(id)}
            onCreateNote={handleCreateNotePressed}
            onTogglePin={handleTogglePin}
            onMoveNotes={handleMoveNotes}
            onTrashNotes={handleTrashNotes}
            onDuplicateNote={handleDuplicateNote}
            onShareNote={handleShareNote}
            onCreateFolder={handleCreateFolder}
            onSearchChange={(query) =>
              dispatch({ type: 'SET_SEARCH_QUERY', payload: { query } })
            }
            onOpenFolders={
              foldersArePersistent ? undefined : () => setIsFolderPaneOpen(true)
            }
            useCompactHeader={useCompactHeader}
            onToggleSidebar={() => setIsFolderSidebarCollapsed((v) => !v)}
            chrome={chrome}
            focusSearchSignal={focusSearchSignal}
          />
        )}
        </Behind>

        {/* ========================================================= */}
        {/* DESKTOP RESIZE HANDLE BAR                                 */}
        {/* ========================================================= */}
        <DesktopResizeHandle
          isSidebarTucked={isSidebarTucked}
          selectedNoteId={openNoteId}
          onStartResizing={startResizing}
        />
        </Boundary>
        </WindowPane>
        </Animated.View>

        {/* ========================================================= */}
        {/* RIGHT PANE: Editor Component                              */}
        {/* ========================================================= */}
        <Animated.View style={[useCompactHeader ? CONTENTS : EDITOR, panes.styles.editor]}>
        <WindowPane pane="editor" {...panesOpen}>
        <Boundary
          part="note"
          resetKey={openNoteId}
          fallback={(retry) => (
            <View className="flex-1 w-full bg-background">
              <PartFailed
                title="This note couldn’t be shown"
                detail={
                  openNoteId && failingSaves.has(openNoteId)
                    ? 'Copy its text to keep the last words. Your other notes still work.'
                    : 'It is still saved, and your other notes still work.'
                }
                actions={[
                  { label: 'Try again', onPress: retry },
                  { label: 'Copy text', onPress: copySelectedText },
                  ...(useCompactHeader
                    ? [{ label: 'Back to list', onPress: () => leaveNote(null) }]
                    : []),
                ]}
              />
            </View>
          )}
        >
        <NoteEditorPane
          notSaved={openNoteId ? notSavedReason(failingSaves.get(openNoteId)) : null}
          selectedNote={selectedNote}
          selectedNoteId={openNoteId}
          isSidebarTucked={isSidebarTucked}
          onToggleSidebar={() => setIsSidebarTucked(!isSidebarTucked)}
          onBackToList={() => leaveNote(null)}
          onTrashNote={handleTrashNote}
          onSetHiddenFromApi={handleSetHiddenFromApi}
          onNoteChange={handleNoteChange}
          handOverRef={handOverRef}
          onVersionAdopted={noteSaves.adopted}
          initialEditorScrollOffset={restoredEditorScrollRef.current}
          onEditorScrollOffsetChange={handleEditorScrollChange}
          folders={folders}
          onMoveNote={(id, folderId) => handleMoveNotes([id], folderId)}
          onCreateFolder={handleCreateFolder}
          chrome={chrome}
          onNewNote={handleCreateNotePressed}
          onToggleMaximised={toggleMaximisedPanes}
          // Recently Deleted has no search field, so no button that would do
          // nothing.
          onFocusSearch={
            selection.kind === 'trash'
              ? undefined
              : () => {
                  // Search lives in the list pane, so revealing it is part of
                  // the action -- the alternative is a button that does nothing
                  // whenever the panes happen to be hidden.
                  setIsSidebarTucked(false);
                  setFocusSearchSignal((n) => n + 1);
                }
          }
          searchQuery={searchQuery}
          onSearchChange={(query) =>
            dispatch({ type: 'SET_SEARCH_QUERY', payload: { query } })
          }
        />
        </Boundary>
        </WindowPane>
        </Animated.View>
      </HStack>
      <NoticeLine phone={useCompactHeader} />
    </View>
  );
}
