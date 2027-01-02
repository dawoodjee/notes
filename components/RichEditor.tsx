import { webImages, ImageNotice } from './NotePictures';
import { useEditorLocal } from '@/lib/settings/editorLocal';
import { editorCopy } from '@/lib/settings/editorCopy';
import { useLinkPopup } from './LinkPopup';
import { clock } from '@/types/note';
import React, {
  forwardRef,
  useCallback,
  useEffect,
  useImperativeHandle,
  useLayoutEffect,
  useMemo,
  useRef,
  useState,
} from 'react';
import { AppState, Platform, View } from 'react-native';
import {
  EnrichedTextInput,
  type EnrichedTextInputInstance,
  type OnChangeStateEvent,
} from 'react-native-enriched-html';

import { Box } from '@/components/ui/box';

import { useTheme } from '@/contexts/ThemeContext';
import { useKeyboardHeight } from '@/lib/layout/useKeyboardHeight';
import { markUsed } from '@/lib/counts/store';
import { toEnrichedHtml } from '@/lib/notes/htmlMigrate';
import {
  INTERACTION_EVENTS,
  RENDITION_WINDOW_MS,
  isEdit,
  isOpeningRendition,
  isOwnEcho,
  isRemoteRendition,
  sameDocument,
  sameWords,
} from '@/lib/notes/editGate';
import { wasWrittenHere } from '@/lib/notes/writtenHere';
import { FormatBar } from './FormatBar';
import type { VoiceControls } from './ListeningBar';
import { VoiceDock, VOICE_DOCK_ROOM } from './VoiceDock';
import { Dictation } from '@/lib/voice/dictation';
import { unmute } from '@/lib/voice/unmute';
import { voiceDock } from '@/lib/voice/dock';
import { useCanDictate, useVoicePhase } from '@/lib/voice/useVoice';
import { FormatPopover } from './FormatPanel';
import type { Rect } from '@/lib/layout/formatPanel';
import { useOverlay } from '@/lib/layout/useOverlay';
import { lastHue, rememberHue } from '@/lib/notes/lastHue';
import { BLOCK_STYLES, paragraphStyleToggles } from '@/lib/notes/paragraphStyle';
import { LIST_SHORTCUTS, needsTitle, restoresTitleAfterDelete } from '@/lib/notes/editingRules';
import {
  adoptRendition,
  canRedo,
  canUndo,
  markBoundary,
  recordEdit,
  recordLinkChange,
  recordSelection,
  redo as redoStep,
  resumeOrReset,
  takeVersion,
  undo as undoStep,
  type Snapshot,
  type UndoHistory,
} from '@/lib/notes/undoHistory';
import { getStoredHistory, loadSavedHistory, storeHistory } from '@/lib/notes/undoStore';
import { installUndoTable } from '@/lib/notes/undoTable';
import Animated, { useAnimatedStyle, useSharedValue } from 'react-native-reanimated';
import { Directions, Gesture, GestureDetector } from 'react-native-gesture-handler';
import { EDGE_RESERVED, hasCoarsePointer, swipeIndentEnabled } from '@/lib/notes/swipeIndent';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import {
  highlightStyle,
  highlighterAction,
  hueOf,
  type HueKey,
} from '@/lib/notes/colourPalette';
import { useKeyboardShown } from '@/hooks/useKeyboardShown';
import type { ToolKey } from '@/lib/notes/toolbarContext';
import { noteFormatUse } from '@/lib/notes/useFormatUse';
import { guard, logIssue } from '@/lib/errors/issueLog';
import { useEditorChrome } from '@/lib/layout/useEditorChrome';
import { useTypeScale } from '@/lib/theme/useTypeScale';
import { blockSpace } from '@/lib/settings/writing';
import { useWriting } from '@/lib/settings/useWriting';
import { listMetrics } from '@/lib/layout/listMetrics';
import { KEY_TIMING, logRender } from '@/lib/perf/keyTiming';
import { NOTE_MARGIN } from '@/lib/layout/noteMargin';

/**
 * The note editor. Native, no WebView.
 *
 * ONE FILE FOR BOTH PLATFORMS. There used to be three: a TenTap `.native`, a
 * Tiptap `.web`, and a `.tsx` that Metro never resolved because the other two
 * always won -- dead code that still had to be maintained. The replacement
 * library ships its own web implementation, so the platform split has nothing
 * left to do. Web itself is still blocked on the Stage 13 boot failure; this
 * does not fix that and does not pretend to.
 *
 * Replaced @10play/tentap-editor, which was a ProseMirror instance inside a
 * WebView -- slow to start, slow to type in, and a bridge between two
 * JavaScript worlds for every keystroke. This is
 * `react-native-enriched-html`'s `EnrichedTextInput`, which is a real
 * UITextView/EditText underneath.
 *
 * WHAT CARRIED OVER UNCHANGED, and matters more than the editor swap: the echo
 * ledger and the remote-edit hold below. Those solve a sync problem, not an
 * editor problem -- two devices editing one note used to trade the document
 * back and forth forever -- and they are reproduced here exactly, with only the
 * two lines that actually touch the editor changed.
 *
 * STORED FORMAT. Bodies are the editor's own dialect, wrapped in
 * `<html>…</html>`. `toEnrichedHtml` migrates a legacy TenTap body on the way
 * in and is idempotent, so this runs on every open without the document
 * drifting. See lib/notes/htmlMigrate.ts for the two undocumented parser rules
 * it exists to satisfy.
 */

/** How soon after Backspace a lost Title must be that Backspace's doing. */
const TITLE_DELETE_MS = 400;

export interface RichEditorProps {
  updatedAt?: string;
  readOnly?: boolean;
  initialContent?: string;
  /**
   * Which write produced `initialContent` (Note.bodyRev): lets the echo check
   * tell this editor's own save coming back from another device's write of
   * the same text. See isOwnEcho in lib/notes/editGate.ts.
   */
  contentRev?: string | null;
  onChange?: (html: string, immediate?: boolean) => void;
  /** Filled in with "hand over unsaved typing now", for whoever is about to leave the note. */
  handOverRef?: { current: (() => void) | null };
  autoFocus?: boolean;
  initialScrollOffset?: number;
  /**
   * Space to leave clear at the top of the document.
   *
   * The phone's nav bar FLOATS over the note, so the first line has to start
   * below it or the title is hidden behind the controls before you have typed
   * a character. Content then scrolls UNDER the bar, which is the behaviour the
   * reference shows -- same rule as the desktop bar's own inset.
   */
  contentInsetTop?: number;
  onScrollOffsetChange?: (offset: number) => void;
  /**
   * The document as PLAIN TEXT, whenever it changes.
   *
   * Find searches this rather than the HTML, because it is the string the user
   * can see and — importantly — the one `setSelection` counts in. Searching the
   * HTML would count tags as characters and put every highlight in the wrong
   * place.
   */
  onPlainTextChange?: (text: string) => void;
  /** Hide the formatting bar. The find bar wants the same slot, and while it is
   *  open it wins -- see NoteEditorPane. */
  suppressFormatBar?: boolean;
  /**
   * iPad and web: where the bar's Aa button is while its panel is open, else
   * null. The bar owns the button, so its owner holds this; the editor owns
   * everything the panel shows.
   */
  formatAnchor?: Rect | null;
  /** The Aa panel opens on its colours (Highlight was held on the top bar). */
  formatHuesFirst?: boolean;
  onCloseFormat?: () => void;
  /** What is on and what is dimmed at the cursor, for the top bar's buttons. */
  onToolsChange?: (tools: ToolStates) => void;
  /** Phone: the format panel took the keyboard's place, or gave it back. */
  onPanelChange?: (open: boolean) => void;
  /** Not a deleted note: words may be added, so there is a voice button. */
  canWrite?: boolean;
  /** Draw the keyboard-docked format bar. Phones only. */
  formatBar?: boolean;
  /** Whether Undo and Redo have anything to do, whenever that changes. */
  onHistoryChange?: (state: { canUndo: boolean; canRedo: boolean }) => void;
  /**
   * The editor is now showing a stored version of the note (on opening, or
   * after another device's edit was applied): `raw` as stored, `rendition` as
   * this editor writes it. The save path merges against it so the editor's
   * typing never overwrites an edit that reached the database while it was
   * held back -- see lib/notes/editorWrite.ts.
   */
  onVersionAdopted?: (version: { raw: string; rendition: string }) => void;
  /** Which note this is: its undo history is kept per note, on the device,
   *  across launches (lib/notes/undoStore.ts). */
  noteId?: string;
}

/**
 * How long the user must have stopped typing before a remote edit is allowed
 * to replace the document.
 *
 * Long enough to sit clear of the 200ms save debounce and ordinary pauses
 * between words, short enough that putting the phone down for a moment is all
 * it takes for the other device's text to appear.
 */
const REMOTE_APPLY_IDLE_MS = 1500;

/** How many of this editor's own document versions to remember. */
const MAX_ECHO_HISTORY = 50;

/**
 * Debounce before a keystroke becomes a save: a pause, not every key.
 *
 * Each save reaches well past this editor: the database write, the notes-list
 * query that re-reads every note, the upload, and a redraw of the whole
 * screen when each of those lands. At 200 ms a phone saved on nearly every
 * key, and each save held the next key back (Stage 8, measured on a Galaxy).
 * Leaving the note, or the app going to the background, saves at once.
 */
const CHANGE_DEBOUNCE_MS = 1000;

/** How long after an undo the editor's change events are its rendering of the
 *  restored version, not new typing. Generous: a person cannot type that fast
 *  after tapping Undo, and a miss here would silently clear Redo. */
const RESTORE_ADOPT_MS = 400;

/** How long after opening a note its change events may still be the editor
 *  rendering it, if no one has touched it yet. See `openedAtRef`. */
const OPENING_ADOPT_MS = 1000;

const IS_WEB = Platform.OS === 'web';
// Phones and the iPad keep undo history in the device's database; web keeps
// its editor's own (Decisions Log, 2026-12-04 and Stage 8).
if (!IS_WEB) installUndoTable();

/** The editor shows a version nobody typed here: a redraw of the same words
 *  replaces the current version, different words become a step. */
function takeShown(h: UndoHistory, html: string): UndoHistory {
  return takeVersion(h, html, h.current !== null && sameWords(html, h.current.html));
}

function applySnapshot(editor: EnrichedTextInputInstance, snap: Snapshot) {
  editor.setValue(snap.html);
  editor.setSelection(snap.start, snap.end);
}

/**
 * Only the keys whose value is a {isActive} record. OnChangeStateEvent also
 * carries at least one plain string member, so `keyof` alone is not safe to
 * index with -- TypeScript is right to object.
 */
type ToggleState = { isActive: boolean; isConflicting: boolean; isBlocking: boolean };
type StyleKey = {
  [K in keyof OnChangeStateEvent]: OnChangeStateEvent[K] extends ToggleState ? K : never;
}[keyof OnChangeStateEvent];

function isActive(state: OnChangeStateEvent | null, key: StyleKey): boolean {
  const entry = state?.[key] as ToggleState | undefined;
  return entry?.isActive === true;
}

/**
 * ToolKey -> what the editor actually does for it.
 *
 * Only the supported keys appear. `lib/notes/toolbarContext.ts` owns which
 * keys EXIST and in what order; this owns what pressing one does, and a key
 * missing from here is a key the editor cannot perform -- which is the same
 * list `isSupported` reports, kept honest by the test that pins it.
 */
const RUN: Partial<Record<ToolKey, (r: EnrichedTextInputInstance) => void>> = {
  bold: (r) => r.toggleBold(),
  italic: (r) => r.toggleItalic(),
  underline: (r) => r.toggleUnderline(),
  strikethrough: (r) => r.toggleStrikeThrough(),
  heading: (r) => r.toggleH1(),
  heading2: (r) => r.toggleH2(),
  heading3: (r) => r.toggleH3(),
  // Body is the ABSENCE of a block style, so there is nothing to "turn on".
  // Running it turns OFF whichever block style is currently active -- the
  // library's toggles are their own inverse, so re-toggling the active one is
  // the whole implementation. Which one that is comes from the caller's state,
  // so this needs the caret's state and is handled in `runTool`, not here.
  bulletList: (r) => r.toggleUnorderedList(),
  // Apple's "Dashed List": its own list kind, stored as <ul data-type="dash">.
  dashedList: (r) => r.toggleDashedList(),
  numberedList: (r) => r.toggleOrderedList(),
  // `checked` is required, and false is the only sensible default: a fresh
  // checklist whose items arrive pre-ticked is a to-do list already done.
  checklist: (r) => r.toggleCheckboxList(false),
  blockquote: (r) => r.toggleBlockQuote(),
  code: (r) => r.toggleInlineCode(),
  codeBlock: (r) => r.toggleCodeBlock(),
  // Nested lists (Stage 20, the vendored editor -- vendor/react-native-enriched-html).
  indent: (r) => r.indentList(),
  outdent: (r) => r.outdentList(),
};

/** ToolKey -> the editor's own state key, for the selected/blocked flags. */
const STATE_KEY: Partial<Record<ToolKey, StyleKey>> = {
  bold: 'bold',
  italic: 'italic',
  underline: 'underline',
  strikethrough: 'strikeThrough',
  heading: 'h1',
  heading2: 'h2',
  heading3: 'h3',
  bulletList: 'unorderedList',
  dashedList: 'dashedList',
  numberedList: 'orderedList',
  checklist: 'checkboxList',
  blockquote: 'blockQuote',
  code: 'inlineCode',
  codeBlock: 'codeBlock',
  link: 'link',
  image: 'image',
};

/**
 * What a parent can ask the editor to do.
 *
 * Exactly one thing so far, and it exists because `Keyboard.dismiss()` does not
 * work here. That RN helper blurs the focused *RN* TextInput; this editor is a
 * real UITextView behind a Fabric component and never sees it, so the phone's
 * Done button was inert on iOS from the moment it shipped -- it rendered, it
 * pressed, and the keyboard stayed up. The library exposes `blur()` on its own
 * instance for precisely this, so the parent needs a way to reach it.
 */
/**
 * Whether the editor this platform got can apply formatting at all.
 *
 * A module constant rather than a prop or a handle method, because it is a
 * build-time fact: Metro resolves `RichEditor.web.tsx` on web, where the editor
 * is plain text and this is `false`. Chrome around the editor reads it to
 * decide whether its formatting controls are live or dimmed -- the same
 * standing rule that dims Table and Attach, applied to a whole editor.
 */
export const EDITOR_SUPPORTS_FORMATTING = true;

export interface ToolStates {
  active: Partial<Record<ToolKey, boolean>>;
  blocked: Partial<Record<ToolKey, boolean>>;
}

export interface RichEditorHandle {
  /** Removes focus and dismisses the software keyboard. */
  blur: () => void;
  /** Apply a formatting action. Used by the desktop bar, whose Checklist
   *  button sits outside this component. */
  run: (key: ToolKey) => void;
  /**
   * Select a range of the document, in the same plain-text offsets
   * `onPlainTextChange` reports.
   *
   * This is how Find highlights a match: there is no highlight API, but a
   * native selection already draws the right thing, scrolls it into view and
   * survives the keyboard moving. Reusing it is better than painting our own
   * overlay that would have to track the editor's layout.
   */
  selectRange: (start: number, end: number) => void;
  /** Remove the painted Find match (web, iOS and Android). */
  clearMatch: () => void;
  /** The document's current HTML, for Replace to rewrite. */
  getHtml: () => Promise<string>;
  /** Replace the whole document. Used by Replace, which rewrites text nodes in
   *  the HTML and hands the result back. */
  setHtml: (html: string) => void;
  /** Tick or untick the checklist item at the caret. */
  toggleChecked: () => void;
  /** Move the caret's list item up (-1) or down (1). Web only. */
  moveListItem: (by: 1 | -1) => void;
  isFocused: () => boolean;
  /** Step back / forward through this session's edits. See lib/notes/undoHistory.ts. */
  undo: () => void;
  redo: () => void;
}


/**
 * Stage 8 measuring: how long JavaScript spends on one change event, and how
 * long until the next frame (which includes the re-render it causes). On only
 * when the build sets EXPO_PUBLIC_KEY_TIMING=1; logs go to the device log
 * with a KEYTIME tag.
 */
// One line per editor event: which event, how long its handler ran.
function timed<A extends unknown[]>(name: string, fn: (...args: A) => void) {
  return (...args: A) => {
    const start = performance.now();
    fn(...args);
    const ms = performance.now() - start;
    console.log(`KEYTIME js ${name} ${ms.toFixed(1)} ms`);
  };
}

const RichEditor = forwardRef<RichEditorHandle, RichEditorProps>(function RichEditor(
  {
    updatedAt,
    readOnly,
    initialContent = '',
    contentRev = null,
    onChange,
    handOverRef,
    autoFocus = false,
    contentInsetTop = 0,
    formatAnchor = null,
    formatHuesFirst = false,
    onCloseFormat,
    onToolsChange,
    onPanelChange,
    canWrite = true,
    formatBar = true,
    onPlainTextChange,
    suppressFormatBar = false,
    onHistoryChange,
    onVersionAdopted,
    noteId,
  },
  handle
) {
  logRender('RichEditor');
  const { webLinks, iosLinks, popup } = useLinkPopup();
  const ref = useRef<EnrichedTextInputInstance>(null);

  /**
   * UNDO HISTORY (Stage 21 spike, route 2): whole-document snapshots.
   *
   * `restoringUntilRef` covers the change event(s) the editor emits after an
   * undo's `setValue`: that output is the restored version in the editor's
   * own serialisation, so it is adopted as current rather than recorded as a
   * new step -- recording it would wipe the redo stack on every undo.
   */
  // Reopening a note picks its history back up. If another device changed
  // it while you were away, their version is the newest step (takeVersion).
  // Read before anything below stores this visit's history in memory.
  const [openedFromMemory] = useState(() => !!noteId && !!getStoredHistory(noteId));
  const [openingHistory] = useState(() =>
    resumeOrReset(
      noteId ? getStoredHistory(noteId) : undefined,
      [initialContent, toEnrichedHtml(initialContent)],
      sameWords
    )
  );
  const historyRef = useRef<UndoHistory>(openingHistory);
  const restoringUntilRef = useRef(0);
  /**
   * THE OPENING WINDOW. Until a person does something, change events are the
   * editor rendering the note it was handed, not edits. Native has no armed
   * gate to say so (see editGate.ts), and Android emits the note once on
   * mount -- which the spike recorded as a phantom undo step that re-applied
   * the opening version.
   */
  const openedAtRef = useRef(Date.now());
  const personActedRef = useRef(false);
  /** Change events seen so far -- the opening rendition is only ever the first. */
  const changeEventsRef = useRef(0);
  const onHistoryChangeRef = useRef(onHistoryChange);
  onHistoryChangeRef.current = onHistoryChange;
  const noteIdRef = useRef(noteId);
  const lastHistoryFlagsRef = useRef('');
  /** Every history write goes through here: kept in the per-note store, and
   *  the buttons told when Undo/Redo availability changes. */
  const reportFlags = useCallback((flags: { canUndo: boolean; canRedo: boolean }) => {
    const key = `${flags.canUndo}|${flags.canRedo}`;
    if (key === lastHistoryFlagsRef.current) return;
    lastHistoryFlagsRef.current = key;
    onHistoryChangeRef.current?.(flags);
  }, []);
  const setHistory = useCallback(
    (next: UndoHistory) => {
      historyRef.current = next;
      // Web uses Tiptap's own history instead (Decisions Log, 2026-12-04):
      // the snapshot stack is phones only, so it neither stores nor reports.
      if (IS_WEB) return;
      if (noteIdRef.current) storeHistory(noteIdRef.current, next);
      reportFlags({ canUndo: canUndo(next), canRedo: canRedo(next) });
    },
    [reportFlags]
  );
  /** Web: Undo/Redo availability is Tiptap's, read after anything changes. */
  const reportWebFlags = useCallback(() => {
    if (!IS_WEB || !ref.current) return;
    reportFlags({ canUndo: ref.current.canUndo(), canRedo: ref.current.canRedo() });
  }, [reportFlags]);
  // A reopened note may already have something to undo: tell the buttons.
  useEffect(() => {
    setHistory(historyRef.current);
  }, [setHistory]);
  // First visit since launch: the history kept on the device, if any. It
  // arrives a moment after the note opens; if the person has already done
  // something by then, what they did wins and the kept history is skipped
  // (stitching the two together could undo to a version that never existed).
  useEffect(() => {
    if (IS_WEB || !noteId || openedFromMemory) return;
    let cancelled = false;
    void loadSavedHistory(noteId).then((saved) => {
      if (cancelled || !saved || personActedRef.current) return;
      const shown = historyRef.current.current?.html;
      const bodies = [initialContent, toEnrichedHtml(initialContent)];
      let next = resumeOrReset(saved, shown ? [shown, ...bodies] : bodies, sameWords);
      // Whatever matched, the current version is what the editor shows.
      if (shown) next = adoptRendition(next, shown);
      setHistory(next);
    });
    return () => {
      cancelled = true;
    };
    // Once per note: the editor is keyed by note id.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /**
   * Has a PERSON done anything since content was last set? See
   * lib/notes/editGate.ts for why the editor's change events cannot be trusted
   * to mean that on their own.
   *
   * `gateArmedRef` is the fail-safe: it is true only on web and only once the
   * listeners below are really attached. Until then -- and always on native --
   * every change is treated as an edit, exactly as before this existed.
   */
  const userActedRef = useRef(false);
  const gateArmedRef = useRef(false);
  /**
   * Until when change events are the editor DISPLAYING a version another
   * device wrote (set by `applyRemote`, closed early by a key press). The
   * native counterpart of the web gate -- see `isRemoteRendition`.
   */
  const renditionUntilRef = useRef(0);
  /**
   * The document this editor last sent to be saved or adopted as shown -- what
   * a re-emission is compared with (sameDocument). Starts as the note opened.
   */
  const lastHandledRef = useRef<string | null>(null);
  if (lastHandledRef.current === null) lastHandledRef.current = toEnrichedHtml(initialContent);
  const editorWrapRef = useRef<View>(null);

  // A LAYOUT effect, and it has to be. React runs a child's passive effects
  // before its parent's, and the library fires its mount-time change event from
  // one -- so a plain useEffect here would arm the gate just AFTER the very
  // event it exists to catch. Layout effects all run before any passive effect.
  useLayoutEffect(() => {
    if (Platform.OS !== 'web') return;
    // On web a View's ref IS its DOM element.
    const element = editorWrapRef.current as unknown as HTMLElement | null;
    if (!element || typeof element.addEventListener !== 'function') return;

    const markActed = () => {
      userActedRef.current = true;
    };
    // CAPTURE phase: this has to run before the editor turns the same key press
    // into a change event, or the first keystroke would be judged a rendition.
    for (const name of INTERACTION_EVENTS) element.addEventListener(name, markActed, true);
    gateArmedRef.current = true;
    return () => {
      gateArmedRef.current = false;
      for (const name of INTERACTION_EVENTS) element.removeEventListener(name, markActed, true);
    };
  }, []);

  useImperativeHandle(
    handle,
    () => ({
      blur: () => ref.current?.blur(),
      run: (key: ToolKey) => runToolRef.current(key),
      toggleChecked: () => {
        beginActionRef.current();
        ref.current?.toggleChecked();
      },
      moveListItem: (by: 1 | -1) => {
        beginActionRef.current();
        ref.current?.moveListItem(by);
      },
      // The web's listener has already looked at the page's focus.
      isFocused: () => IS_WEB || focusedRef.current,
      selectRange: (start: number, end: number) => {
        // Every editor now paints the match and leaves focus in the Find
        // field, so Return keeps stepping instead of typing into the note.
        if (ref.current?.showFindMatch) {
          ref.current.showFindMatch(start, end);
          return;
        }
        // Fallback for an editor without the paint: focus first. A selection
        // set on an unfocused editor is not shown, so Find would report
        // "3 of 7" while the note looked untouched.
        ref.current?.focus();
        ref.current?.setSelection(start, end);
      },
      clearMatch: () => ref.current?.clearFindMatch?.(),
      getHtml: async () => (await ref.current?.getHTML()) ?? '',
      setHtml: (html: string) => {
        // Find & Replace: the person asked for this, so what the editor emits
        // next is an edit. Its button is outside the editor element, where the
        // interaction listeners cannot see it.
        userActedRef.current = true;
        personActedRef.current = true;
        renditionUntilRef.current = 0;
        ref.current?.setValue(html);
      },
      undo: () => applyHistoryStepRef.current('undo'),
      redo: () => applyHistoryStepRef.current('redo'),
    }),
    []
  );

  /**
   * `run` is reached through a ref rather than closed over directly.
   *
   * `runTool` depends on `styleState` (Body needs it), so it is a NEW function
   * on every keystroke. Listing it in the handle's deps would rebuild the
   * handle just as often, and a parent holding `editorRef.current` would be
   * holding a stale object between renders. The ref is stable; what it points
   * at is current.
   */
  const runToolRef = useRef<(key: ToolKey) => void>(() => {});
  const beginActionRef = useRef<() => void>(() => {});
  const focusedRef = useRef(false);
  const { colors } = useTheme();

  const migrated = useMemo(() => toEnrichedHtml(initialContent), [initialContent]);

  /**
   * The seed document, FROZEN AT MOUNT. Do not pass `migrated` here directly.
   *
   * ── WHY, AND IT IS A WEB-ONLY CRASH WITH A NATIVE-LOOKING CAUSE ───────────
   *
   * `defaultValue` reads like a default, and on native it behaves like one --
   * the native view takes it at mount and later changes are inert. The WEB
   * build is a tiptap editor created with
   * `useEditor({...}, [tiptapContent, extensions])`, so a change to this prop
   * DESTROYS AND RECREATES the whole editor.
   *
   * That turns every keystroke into a teardown. Typing saves, the save
   * round-trips through SQLite and the watch, `initialContent` comes back
   * changed, this prop changes, tiptap rebuilds -- and `ref.current` is left
   * pointing at a destroyed instance whose `commandManager` is null. The next
   * `setValue` from the echo ledger throws
   * `Cannot read properties of null (reading 'commands')` and takes the app
   * down. Observed on the first keystroke, every time.
   *
   * Freezing is not a workaround, it is what the prop already means. The parent
   * mounts this component with `key={selectedNote.id}` (see NoteEditorPane), so
   * a different note is a different mount and gets a fresh seed; within one
   * note, genuine remote edits arrive through `applyRemote` -> `setValue`,
   * which is the path built for exactly that and which does not tear anything
   * down.
   *
   * Native is unaffected: it ignored later changes to this prop anyway.
   */
  const seedRef = useRef(migrated);

  const onChangeRef = useRef(onChange);
  useEffect(() => {
    onChangeRef.current = onChange;
  }, [onChange]);
  const onVersionAdoptedRef = useRef(onVersionAdopted);
  useEffect(() => {
    onVersionAdoptedRef.current = onVersionAdopted;
  }, [onVersionAdopted]);
  /** The stored body this editor was last handed (at mount, or by applyRemote). */
  const handedRawRef = useRef(initialContent);
  // The version shown at mount, reported immediately for the same reason
  // applyRemote reports its own (see there). Once per mount, enforced: a Fast
  // Refresh re-runs this effect with the refs it had at mount, and reporting
  // the opening version again rolled the layout's base back to it -- the next
  // save then typed everything since in twice (2026-12-21).
  const mountReportedRef = useRef(false);
  useEffect(() => {
    if (mountReportedRef.current) return;
    mountReportedRef.current = true;
    onVersionAdoptedRef.current?.({ raw: handedRawRef.current, rendition: seedRef.current });
  }, []);

  const timerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  /**
   * Every document version this editor has produced.
   *
   * WHY A LEDGER AND NOT "THE LAST ONE". A save round-trips through SQLite and
   * the watch, so our own text comes back to us. If that echo is mistaken for
   * a remote edit the editor resets its own document, which fires onChange,
   * which saves, which comes back -- and two versions trade places forever
   * until the app locks up. Anything we have said before is our echo, however
   * stale and in whatever order it returns.
   *
   * A Map, not a Set, because Maps keep insertion order and that makes
   * evicting the oldest a one-liner.
   */
  const echoesRef = useRef<Map<string, true>>(new Map([[initialContent, true], [migrated, true]]));

  const rememberEcho = useCallback((html: string) => {
    const ledger = echoesRef.current;
    // Delete-then-set moves an existing entry to the newest position, so a
    // version we keep re-emitting never ages out while it is still live.
    ledger.delete(html);
    ledger.set(html, true);
    if (ledger.size > MAX_ECHO_HISTORY) {
      ledger.delete(ledger.keys().next().value as string);
    }
  }, []);

  /**
   * The writes this editor has handled (shown at mount or applied), by rev.
   * With writtenHere, what makes an echo OURS: the ledger alone matches text,
   * and another device's revert is text we have seen (isOwnEcho).
   */
  const seenRevsRef = useRef<Set<string>>(new Set(contentRev ? [contentRev] : []));
  /** The rev of the live body, beside latestContentRef. */
  const latestRevRef = useRef(contentRev);
  latestRevRef.current = contentRev;
  const isEcho = useCallback(
    (text: string, rev: string | null | undefined) =>
      isOwnEcho({ text, rev }, echoesRef.current, seenRevsRef.current, wasWrittenHere),
    []
  );

  const lastTypedAtRef = useRef<number>(0);

  /**
   * Where the person's caret is, and the text it is counted in: where
   * dictated words go, and what Undo returns to.
   */
  const selectionRef = useRef({ start: 0, end: 0 });
  /** False until the person has put the cursor somewhere. */
  const placedRef = useRef(false);
  const plainTextRef = useRef<string | null>(null);

  const pendingRemoteRef = useRef<string | null>(null);
  const pendingRevRef = useRef<string | null | undefined>(null);
  const pendingTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  /** The live body of the open note, for re-queuing a refused apply. */
  const latestContentRef = useRef(initialContent);
  latestContentRef.current = initialContent;
  /** applyPendingRemote, reachable from applyRemote (defined after it). */
  const applyPendingRemoteRef = useRef<() => void>(() => {});
  /** adoptApplied (below), current every render -- applyRemote is memoised once. */
  const adoptAppliedRef = useRef<
    (rawHtml: string, rev: string | null | undefined, next: string, replace?: () => void) => void
  >(() => {});

  const applyRemote = useCallback((rawHtml: string, rev: string | null | undefined) => {
    pendingRemoteRef.current = null;
    if (pendingTimerRef.current) {
      clearTimeout(pendingTimerRef.current);
      pendingTimerRef.current = null;
    }
    const next = toEnrichedHtml(rawHtml);

    // CHECK-THEN-REPLACE on phones (Decisions Log, 2026-12-05). A plain
    // setValue reaches the native editor asynchronously -- measured 0.86 s
    // later on Android -- and overwrote anything typed meanwhile. Here the
    // native side replaces only if its text is still what we last saw, in one
    // step on the UI thread. Refused means the person typed: hold the note's
    // latest version and try again at the next pause; their typing saves and
    // merges with it (resolveEditorWrite) in the meantime. Bookkeeping runs
    // only once the replace is certain -- the answer arrives before the
    // replace's change events, so it is in place for them.
    const expected = plainTextRef.current;
    if (!IS_WEB && expected !== null && ref.current) {
      ref.current.setValueIfText(next, expected, (applied) => {
        if (applied) {
          adoptAppliedRef.current(rawHtml, rev, next);
          return;
        }
        const latest = latestContentRef.current;
        // Our own write already contains the remote edit (merged at save).
        if (isEcho(latest, latestRevRef.current)) return;
        pendingRemoteRef.current = latest;
        pendingRevRef.current = latestRevRef.current;
        if (pendingTimerRef.current) clearTimeout(pendingTimerRef.current);
        pendingTimerRef.current = setTimeout(
          () => applyPendingRemoteRef.current(),
          REMOTE_APPLY_IDLE_MS
        );
      });
      return;
    }
    adoptAppliedRef.current(rawHtml, rev, next, () => ref.current?.setValue(next));
  }, [isEcho]);

  /**
   * The bookkeeping for a version the editor now shows (or is about to, via
   * `replace`). Order matters: the window and echoes must be in place before
   * the editor's change events for it are handled.
   */
  function adoptApplied(
    rawHtml: string,
    rev: string | null | undefined,
    next: string,
    replace?: () => void
  ) {
    // Applied content counts as ours too: the save it triggers will come back
    // through the watch, and without this that echo reads as another remote
    // edit.
    rememberEcho(rawHtml);
    if (rev) seenRevsRef.current.add(rev);
    handedRawRef.current = rawHtml;
    rememberEcho(next);
    // Another device's edit, not this person's: what the editor emits for it
    // is a rendition, and saving that back would re-upload their note in this
    // platform's serialisation. The next key press re-opens the gate before
    // its own change event (capture-phase listener).
    userActedRef.current = false;
    renditionUntilRef.current = Date.now() + RENDITION_WINDOW_MS;
    // Their version is a step: Undo goes back past it, Redo brings it back
    // (Decisions Log, Stage 8). Compared exactly, so a change of formatting
    // alone is a step too.
    setHistory(takeVersion(historyRef.current, next, false));
    replace?.();
    // Report the version shown NOW, not when its rendition arrives: a
    // keystroke before the rendition turns it into an edit and the report
    // never comes -- the save then merged from a stale base and replayed
    // the other device's words ("e4 e5" twice on Android;
    // typedBeforeRendition in tests/syncSim.test.ts). The rendition, if it
    // is caught, refines `rendition` to the editor's exact serialisation.
    onVersionAdoptedRef.current?.({ raw: rawHtml, rendition: next });
    // The editor itself keeps the caret and the scroll position (patches 0029
    // and 0031). Setting the caret from here would scroll to it.
  }
  adoptAppliedRef.current = adoptApplied;

  /**
   * Apply a held remote edit once typing has actually stopped.
   *
   * Re-checks rather than trusting the delay it was scheduled with: the user
   * may have carried on typing since, and a timer that fired regardless would
   * reset the document mid-sentence -- the exact thing the hold prevents.
   */
  const applyPendingRemote = useCallback(() => {
    const pending = pendingRemoteRef.current;
    if (pending === null) return;

    if (dictationRef.current?.active) lastTypedAtRef.current = Date.now();
    const sinceTyping = Date.now() - lastTypedAtRef.current;
    if (sinceTyping >= REMOTE_APPLY_IDLE_MS) {
      if (IS_WEB) {
        applyRemote(pending, pendingRevRef.current);
        return;
      }
      // Phones: apply the note as it is NOW, not `pending` -- the copy held
      // when the other device's edit arrived. That copy predates this
      // person's own saves since, so applying it reverted their last letters
      // until the next apply, and the caret restore, diffing old against
      // new, then jumped to the other device's insert (measured on Android,
      // 2026-12-05). The live row already merges both (resolveEditorWrite at
      // each save). One this editor produced itself is not news.
      pendingRemoteRef.current = null;
      const latest = latestContentRef.current;
      if (!isEcho(latest, latestRevRef.current)) applyRemote(latest, latestRevRef.current);
      return;
    }
    pendingTimerRef.current = setTimeout(applyPendingRemote, REMOTE_APPLY_IDLE_MS - sinceTyping);
  }, [applyRemote, isEcho]);
  applyPendingRemoteRef.current = applyPendingRemote;

  /**
   * React to a changed `initialContent` -- which, despite the name, is the live
   * body of the open note. A remote edit does not change the note id, so
   * nothing remounts and this is the only thing that pushes new text in.
   */
  useEffect(() => {
    // Compared RAW, against every version this editor has produced, because
    // what it emitted is what got stored and what got stored is what comes
    // back.
    // And the write must be ours too, or another device's revert to text we
    // have shown before is mistaken for our echo (isOwnEcho). The rev is read
    // from its ref: a new rev with the same text has nothing to show.
    const rev = latestRevRef.current;
    if (isEcho(initialContent, rev)) return;

    if (dictationRef.current?.active) lastTypedAtRef.current = Date.now();
    const sinceTyping = Date.now() - lastTypedAtRef.current;
    if (sinceTyping > REMOTE_APPLY_IDLE_MS) {
      applyRemote(initialContent, rev);
      return;
    }

    // Held with its OWN timer, not the onChange debounce: onChange only fires
    // on a keystroke, so an edit arriving just as the user stopped typing would
    // sit here until they typed again -- and that pause is exactly when the
    // other device's text should appear.
    pendingRemoteRef.current = initialContent;
    pendingRevRef.current = rev;
    if (pendingTimerRef.current) clearTimeout(pendingTimerRef.current);
    pendingTimerRef.current = setTimeout(applyPendingRemote, REMOTE_APPLY_IDLE_MS - sinceTyping);
  }, [initialContent, applyRemote, applyPendingRemote, isEcho]);

  /** Typing still inside the save debounce, saved at once if the editor goes. */
  const unsavedHtmlRef = useRef<string | null>(null);
  /** Give the layout whatever is still waiting, now. Nothing waiting: nothing happens. */
  const handOver = useCallback((leaving = true) => {
    // Leaving the note ends a dictation, with what was said so far.
    if (leaving) dictationRef.current?.finish();
    if (timerRef.current) clearTimeout(timerRef.current);
    timerRef.current = null;
    const unsaved = unsavedHtmlRef.current;
    unsavedHtmlRef.current = null;
    if (unsaved !== null) onChangeRef.current?.(unsaved);
  }, []);
  useEffect(() => {
    if (!handOverRef) return;
    const now = () => handOver();
    handOverRef.current = now;
    return () => {
      if (handOverRef.current === now) handOverRef.current = null;
    };
  }, [handOverRef, handOver]);
  // Switching apps saves straight away: timers may not run in the background,
  // and the system can end the app there without warning.
  useEffect(() => {
    const sub = AppState.addEventListener('change', (next) => {
      if (next === 'active') dictationRef.current?.back();
      if (next !== 'background' && next !== 'inactive') return;
      // 'inactive' alone is also iOS's own microphone question: keep listening.
      if (next === 'background') dictationRef.current?.away();
      handOver(false);
    });
    return () => sub.remove();
  }, [handOver]);
  useEffect(() => {
    return () => {
      if (pendingTimerRef.current) clearTimeout(pendingTimerRef.current);
      // Leaving the note (or the app tearing the editor down) used to drop
      // the last CHANGE_DEBOUNCE_MS of typing. Found in Stage 8.
      handOver();
    };
  }, [handOver]);

  const saveSoon = useCallback((html: string) => {
    if (timerRef.current) clearTimeout(timerRef.current);
    unsavedHtmlRef.current = html;
    timerRef.current = setTimeout(() => {
      timerRef.current = null;
      unsavedHtmlRef.current = null;
      onChangeRef.current?.(html);
    }, CHANGE_DEBOUNCE_MS);
  }, []);

  /**
   * DICTATION (lib/voice/dictation.ts). It draws the note many times while
   * someone speaks. Those drawings are not edits: the end is one edit, one
   * Undo step, like putting back a version from the history.
   */
  const dictationRef = useRef<Dictation | null>(null);
  /** Someone typed over a guess: its colour is still in the editor. */
  const mutedRef = useRef<string | null>(null);
  const settleTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const settleSoon = useCallback(() => {
    if (settleTimerRef.current) clearTimeout(settleTimerRef.current);
    settleTimerRef.current = setTimeout(async () => {
      const colour = mutedRef.current;
      const text = plainTextRef.current;
      const html = await ref.current?.getHTML();
      if (!colour || !html || text === null) return;
      ref.current?.setValueIfText(unmute(html, colour), text, (done) => {
        if (!done) return settleSoon();
        mutedRef.current = null;
        restoringUntilRef.current = Date.now() + RESTORE_ADOPT_MS;
      });
    }, CHANGE_DEBOUNCE_MS);
  }, []);
  useEffect(() => () => {
    if (settleTimerRef.current) clearTimeout(settleTimerRef.current);
  }, []);
  const mutedColour = colors.mutedForeground;
  const mutedColourRef = useRef(mutedColour);
  mutedColourRef.current = mutedColour;
  const setHistoryRef = useRef(setHistory);
  setHistoryRef.current = setHistory;
  /** The end of a dictation is the person's own edit. */
  const asEdit = (html: string) => {
    userActedRef.current = true;
    personActedRef.current = true;
    renditionUntilRef.current = 0;
    restoringUntilRef.current = Date.now() + RESTORE_ADOPT_MS;
    lastTypedAtRef.current = Date.now();
    rememberEcho(html);
    saveSoon(html);
  };
  if (!dictationRef.current) {
    dictationRef.current = new Dictation({
      place: async () => {
        const html = await ref.current?.getHTML();
        if (html === undefined) return null;
        // Web: the click on Dictate took the focus, and typing must still land here.
        if (IS_WEB && placedRef.current) ref.current?.focus();
        // No cursor yet: after everything, on a line of its own.
        const { start, end } = placedRef.current ? selectionRef.current : { start: Infinity, end: Infinity };
        return { html, text: plainTextRef.current ?? '', start, end };
      },
      show: (spoken) => {
        userActedRef.current = true;
        personActedRef.current = true;
        rememberEcho(spoken.html);
        saveSoon(spoken.html);
        ref.current?.setValue(spoken.shown);
        ref.current?.setSelection(spoken.caret, spoken.caret);
      },
      keep: (before, spoken) => {
        asEdit(spoken.html);
        recordSpoken(before.html, spoken.html, spoken.caret);
        if (ref.current?.replaceAsStep) ref.current.replaceAsStep(before.html, spoken.html);
        else ref.current?.setValue(spoken.html);
        ref.current?.setSelection(spoken.caret, spoken.caret);
        selectionRef.current = { start: spoken.caret, end: spoken.caret };
      },
      putBack: (before) => {
        asEdit(before.html);
        ref.current?.setValue(before.html);
        if (Number.isFinite(before.start)) ref.current?.setSelection(before.start, before.end);
      },
      typedOver: (before, spoken) => {
        asEdit(spoken.html);
        restoringUntilRef.current = 0;
        recordSpoken(before.html, spoken.html, spoken.caret);
        selectionRef.current = { start: spoken.caret, end: spoken.caret };
        // Web: nothing can come between this and the key, so it is settled now.
        if (ref.current?.replaceAsStep) {
          ref.current.replaceAsStep(before.html, spoken.html);
          ref.current.setSelection(spoken.caret, spoken.caret);
        } else mutedRef.current = mutedColourRef.current;
      },
      mutedColour: () => mutedColourRef.current,
    });
  }
  /** Phones: the whole dictation as one step of our own history. */
  function recordSpoken(before: string, html: string, caret: number) {
    if (html === before) return;
    const h = recordEdit(markBoundary(historyRef.current), html, Date.now());
    setHistoryRef.current(markBoundary(h.current ? { ...h, current: { ...h.current, start: caret, end: caret } } : h));
  }

  const canDictate = useCanDictate();
  const voicePhase = useVoicePhase();
  const voice = useMemo<VoiceControls | null>(
    () =>
      canDictate
        ? {
            onStart: () => void dictationRef.current?.start(),
            onKeep: () => dictationRef.current?.keep(),
            onCancel: () => dictationRef.current?.cancel(),
          }
        : null,
    [canDictate]
  );

  const handleChangeHtml = useCallback(
    (event: { nativeEvent: { value: string; notesChange?: string } }) => {
      const kind = event.nativeEvent.notesChange;
      if (kind === 'link' || kind === 'image') {
        personActedRef.current = userActedRef.current = true;
        renditionUntilRef.current = restoringUntilRef.current = 0;
      }
      let html = event.nativeEvent.value;
      const eventsSoFar = changeEventsRef.current++;
      reportWebFlags();
      // Drawn for the dictation, muted words and all. It saves for itself.
      if (dictationRef.current?.active) {
        rememberEcho(html);
        lastHandledRef.current = html;
        dictationRef.current.drawn();
        return;
      }
      if (mutedRef.current) html = unmute(html, mutedRef.current);
      // Remembered either way: a rendition is still a version this editor
      // produced, and must not later be mistaken for a remote edit.
      rememberEcho(html);

      // Not an edit: the editor showing what it was handed (at mount, or after
      // a remote edit was applied). Saving it rewrote every note just by
      // opening it -- see lib/notes/editGate.ts.
      // For undo, what the editor was handed is the floor: nothing before it.
      if (!isEdit({ armed: gateArmedRef.current, userActed: userActedRef.current })) {
        setHistory(takeShown(historyRef.current, html));
        onVersionAdoptedRef.current?.({ raw: handedRawRef.current, rendition: html });
        lastHandledRef.current = html;
        return;
      }
      // Native has no armed gate, so without this every remote version the
      // editor displays was saved back as this device's own edit.
      // The words are compared only while the window is open: toPlainText on
      // every keystroke of a long note would be wasted work.
      const inRemoteWindow = Date.now() < renditionUntilRef.current;
      if (
        isRemoteRendition({
          now: Date.now(),
          renditionUntil: renditionUntilRef.current,
          sameText: inRemoteWindow && sameWords(html, handedRawRef.current),
        })
      ) {
        setHistory(takeShown(historyRef.current, html));
        onVersionAdoptedRef.current?.({ raw: handedRawRef.current, rendition: html });
        lastHandledRef.current = html;
        return;
      }

      // Android rendering the note it was opened with: not an edit. Saving it
      // rewrote iPhone-written notes on every open -- see isOpeningRendition.
      if (
        !IS_WEB &&
        isOpeningRendition({
          personActed: personActedRef.current,
          eventsSoFar,
          sameText: eventsSoFar === 0 && sameWords(html, handedRawRef.current),
        })
      ) {
        setHistory(takeShown(historyRef.current, html));
        onVersionAdoptedRef.current?.({ raw: handedRawRef.current, rendition: html });
        lastHandledRef.current = html;
        return;
      }

      // The document this editor last saved or showed, re-emitted in another
      // spelling of its characters (Android, when Gboard's spelling popup opens
      // on a tapped word): nothing to save -- see sameDocument. Compared with
      // what this editor last handled, not the stored row: typing still in the
      // save debounce must not be mistaken for a change back, and the pending
      // save, if any, holds this same content. Not the undo history either: an
      // undo sets that BEFORE the editor emits the restored version, which
      // must still be saved.
      if (sameDocument(html, lastHandledRef.current ?? undefined)) {
        setHistory(adoptRendition(historyRef.current, html));
        lastHandledRef.current = html;
        return;
      }

      // An undo/redo just replaced the document: adopt the editor's rendering
      // of it, but still SAVE it below -- undoing is an edit to the note.
      const now = Date.now();
      const opening = !personActedRef.current && now - openedAtRef.current < OPENING_ADOPT_MS;
      const pictures = (body: string) => body.match(/<img\b[^>]*notes-image:[^>]*>/gi)?.join('');
      const changed = (IS_WEB || Platform.OS === 'ios') && pictures(html) !== pictures(lastHandledRef.current ?? '');
      setHistory(
        kind === 'image' || (changed && now >= restoringUntilRef.current)
          ? markBoundary(recordEdit(markBoundary(historyRef.current), html, now))
          : kind === 'link' || kind === 'preview'
          ? recordLinkChange(historyRef.current, html, now, kind)
          : now < restoringUntilRef.current || opening
          ? adoptRendition(historyRef.current, html)
          : recordEdit(historyRef.current, html, now)
      );

      lastTypedAtRef.current = Date.now();
      // An image edit is discrete. Hand it to the save queue immediately,
      // even if the user closes the viewer and reloads straight away.
      lastHandledRef.current = html;
      if (changed) {
        if (timerRef.current) clearTimeout(timerRef.current);
        timerRef.current = null;
        unsavedHtmlRef.current = null;
        onChangeRef.current?.(html, true);
      } else saveSoon(html);
      if (mutedRef.current) settleSoon();
    },
    [rememberEcho, setHistory, reportWebFlags, saveSoon, settleSoon]
  );

  /**
   * Undo / redo: put a stored version back with `setValue`, then the caret.
   *
   * Counts as the person editing (so the result is saved and syncs), and opens
   * a short window in which the editor's re-emission of that version is
   * adopted rather than recorded -- see `restoringUntilRef`.
   */
  const applyHistoryStepRef = useRef<(dir: 'undo' | 'redo') => void>(() => {});
  applyHistoryStepRef.current = (dir) => {
    if (IS_WEB) {
      // Tiptap's history: exact, step-based, keeps the selection. The change
      // it makes is the person's edit, so it is saved like typing.
      if (!ref.current) return;
      userActedRef.current = true;
      personActedRef.current = true;
      renditionUntilRef.current = 0;
      if (dir === 'undo') ref.current.undo();
      else ref.current.redo();
      reportWebFlags();
      return;
    }
    const step = dir === 'undo' ? undoStep(historyRef.current) : redoStep(historyRef.current);
    if (!step || !ref.current) return;
    userActedRef.current = true;
    personActedRef.current = true;
    renditionUntilRef.current = 0;
    restoringUntilRef.current = Date.now() + RESTORE_ADOPT_MS;
    setHistory(step.history);
    applySnapshot(ref.current, step.apply);
  };

  /** When Backspace was last pressed with the caret at the very start of the note. */
  const deleteAtStartRef = useRef(0);
  const handleKeyPress = useCallback((event: { nativeEvent: { key: string } }) => {
    dictationRef.current?.typed();
    renditionUntilRef.current = 0;
    personActedRef.current = true;
    const { start, end } = selectionRef.current;
    deleteAtStartRef.current =
      event.nativeEvent.key === 'Backspace' && start === 0 && end === 0 ? Date.now() : 0;
  }, []);

  const [styleState, setStyleState] = useState<OnChangeStateEvent | null>(null);
  const handleChangeState = useCallback(
    (event: { nativeEvent: OnChangeStateEvent }) => {
      const next = event.nativeEvent;
      setStyleState(next);
      // The Title rule for Backspace (lib/notes/editingRules.ts). Only right
      // after that key, so choosing Body from the toolbar is left alone.
      if (Date.now() - deleteAtStartRef.current > TITLE_DELETE_MS || isActive(next, 'h1')) return;
      deleteAtStartRef.current = 0;
      void guard('app:editor-title', "Couldn't check the note's title line", async () => {
        const html = await ref.current?.getHTML();
        if (html && restoresTitleAfterDelete(html) && ref.current) RUN.heading?.(ref.current);
      });
    },
    []
  );

  const onListItem =
    isActive(styleState, 'unorderedList') ||
    isActive(styleState, 'dashedList') ||
    isActive(styleState, 'orderedList') ||
    isActive(styleState, 'checkboxList');

  /** Which palette hue the selection is highlighted in, from the editor's own report. */
  const selectionHue = hueOf(styleState?.customStyle?.foregroundColor);
  const [hue, setHue] = useState<HueKey>(lastHue);

  const activeTools = useMemo(() => {
    const out: Partial<Record<ToolKey, boolean>> = {};
    for (const [tool, key] of Object.entries(STATE_KEY) as [ToolKey, StyleKey][]) {
      out[tool] = isActive(styleState, key);
    }
    // Highlight is not a toggle in the editor's state -- it is a custom style
    // whose colour happens to be one of ours.
    out.highlight = selectionHue !== null;
    return out;
  }, [styleState, selectionHue]);

  /** How deep the caret's list item is nested: 0 is top level. */
  const listDepth = Math.max(
    styleState?.unorderedList?.depth ?? 0,
    styleState?.dashedList?.depth ?? 0,
    styleState?.orderedList?.depth ?? 0,
    styleState?.checkboxList?.depth ?? 0
  );

  const blockedTools = useMemo(() => {
    const out: Partial<Record<ToolKey, boolean>> = {};
    for (const [tool, key] of Object.entries(STATE_KEY) as [ToolKey, StyleKey][]) {
      const entry = styleState?.[key] as ToggleState | undefined;
      out[tool] = entry?.isBlocking === true;
    }
    // Indent and outdent only mean something on a list item, and a top-level
    // item has nowhere further out to go -- Backspace is how it leaves the list.
    out.indent = !onListItem;
    out.outdent = !onListItem || listDepth === 0;
    return out;
  }, [styleState, onListItem, listDepth]);

  // Only when something really changed: the editor reports its state on every
  // key press, and each report here redraws the whole pane.
  const toolsKeyRef = useRef('');
  useEffect(() => {
    const key = JSON.stringify([activeTools, blockedTools]);
    if (key === toolsKeyRef.current) return;
    toolsKeyRef.current = key;
    onToolsChange?.({ active: activeTools, blocked: blockedTools });
  }, [activeTools, blockedTools, onToolsChange]);

  /**
   * Whether any text is actually SELECTED, as opposed to the caret merely
   * sitting somewhere.
   *
   * This is the second half of when the formatting bar is allowed on screen.
   * The keyboard covers the ordinary case -- you are typing, so you may want to
   * format -- but not the one where the keyboard is down and a range is
   * highlighted, which is exactly when someone reaches for bold. That happens
   * with an external keyboard, and on iPad after a long-press selection
   * dismisses the software keyboard.
   */
  const [hasSelection, setHasSelection] = useState(false);
  const handleChangeSelection = useCallback(
    (event: { nativeEvent: { start: number; end: number } }) => {
      const { start, end } = event.nativeEvent;
      setHasSelection(end > start);
      // While listening, the caret follows the words, not the person.
      if (dictationRef.current?.active) return;
      selectionRef.current = { start, end };
      // During a restore the editor reports the caret at the end of the new
      // text before our setSelection lands; that is not where the person is.
      if (Date.now() < restoringUntilRef.current) return;
      setHistory(recordSelection(historyRef.current, start, end, Date.now()));
    },
    [setHistory]
  );

  const keyboardShown = useKeyboardShown();

  const beginAction = useCallback(() => {
    // A toolbar button or shortcut is the person acting, and the bar sits
    // outside the editor element where the listeners cannot see the press.
    userActedRef.current = true;
    renditionUntilRef.current = 0;
    // One undo step per toolbar action, not merged into the typing before it.
    personActedRef.current = true;
    setHistory(markBoundary(historyRef.current));
  }, [setHistory]);
  beginActionRef.current = beginAction;

  /** Web, with a mouse: put the cursor back in the note after using a button or
   *  the Aa list. Not for touch, where it would raise the keyboard. */
  const refocusForMouse = useCallback(() => {
    if (IS_WEB && !hasCoarsePointer()) ref.current?.focus();
  }, []);

  const runTool = useCallback(
    (key: ToolKey) => {
      const instance = ref.current;
      if (!instance) return;
      beginAction();
      // What you last used sits beside Aa (iPad, web) and in the phone bar.
      noteFormatUse(key);
      // The button that was clicked has the focus now. Hand it back.
      refocusForMouse();

      /**
       * BODY IS NOT A FORMAT, it is the absence of one, and the editor has no
       * "make this a paragraph" call. So it is implemented as: turn off
       * whatever block style is on. The library's toggles are their own
       * inverse, so re-running the active one clears it.
       *
       * This is why Body lives in `runTool` and not in the RUN map -- it is the
       * one action that needs to know the caret's current state, which a static
       * map of `(instance) => void` cannot see.
       */
      if (BLOCK_STYLES.includes(key) || key === 'body') {
        // Which toggles to fire is decided by lib/notes/paragraphStyle.ts, and
        // tested there. It matters that this is not written inline: "make this
        // Body" is "toggle off whatever is on", and the naive version -- toggle
        // every block style -- would turn six of them ON, because the editor's
        // block toggles are their own inverse.
        for (const style of paragraphStyleToggles(activeTools, key)) {
          RUN[style]?.(instance);
        }
        return;
      }

      /**
       * The highlighter, Apple's rule (lib/notes/colourPalette.ts): on text in
       * the current hue it removes the highlight, on anything else it applies
       * the current hue. `setStyle` with nulls is the editor's "remove".
       */
      if (key === 'highlight') {
        const action = highlighterAction(hue, selectionHue);
        instance.setStyle(
          action.kind === 'clear'
            ? { foregroundColor: null, backgroundColor: null }
            : highlightStyle(action.hue)
        );
        return;
      }

      const run = RUN[key];
      // Unsupported keys reach here only if a disabled button were ever
      // pressable. Ignored rather than thrown: a formatting bar is not the
      // place to crash an editor holding unsaved text.
      if (run) run(instance);
    },
    [activeTools, beginAction, hue, refocusForMouse, selectionHue]
  );

  runToolRef.current = runTool;

  /** Picking a hue applies it straight away and makes it current, as Apple does. */
  const pickHue = useCallback((key: HueKey) => {
    markUsed('colours');
    rememberHue(key);
    setHue(key);
    const instance = ref.current;
    if (!instance) return;
    userActedRef.current = true;
    instance.setStyle(highlightStyle(key));
  }, []);

  /**
   * A note's first line is a Title, as in Apple Notes: in a new note, and again
   * after the note is cleared.
   *
   * The decision is lib/notes/editingRules.ts's; this only reads the document
   * and, when told to, presses H1 the way the toolbar does. On iOS and web a new
   * note's `<h1></h1>` seed survives and the check finds nothing to do; on
   * Android the parser drops an empty heading, and this puts it back.
   */
  const ensureTitle = useCallback(async () => {
    const instance = ref.current;
    if (!instance) return;
    // Called fire-and-forget; a native read that fails (the view already
    // gone) just means no title fix this time.
    try {
      const html = await instance.getHTML();
      if (needsTitle(html)) RUN.heading?.(instance);
    } catch (err) {
      logIssue('app:editor-title', "Couldn't check the note's title line", err);
    }
  }, []);

  /** Once per opened note, on its first focus -- the moment someone is about to type. */
  const titleCheckedRef = useRef(false);
  const handleFocus = useCallback(() => {
    focusedRef.current = true;
    // Now there is a cursor. The editor also reports one while it loads, which
    // nobody put there.
    placedRef.current = true;
    if (titleCheckedRef.current) return;
    titleCheckedRef.current = true;
    // Safari focuses the web editor in the same breath as it is made, just
    // BEFORE its content goes in. Asked right then, the note looks untitled,
    // and the toggle lands on the real title and turns it off. So ask a moment
    // later, once that step has finished.
    void Promise.resolve().then(ensureTitle);
  }, [ensureTitle]);

  /**
   * And when the text goes from something to nothing (select all, delete).
   * Only on that transition: an empty note someone deliberately set to Body is
   * left alone until they type and clear it again.
   */
  const hadTextRef = useRef(false);
  const handleChangeText = useCallback(
    (event: { nativeEvent: { value: string } }) => {
      const value = event.nativeEvent.value;
      onPlainTextChange?.(value);
      plainTextRef.current = value;

      const hasText = value.replace(/[\u200B\s]/g, '').length > 0;
      if (hadTextRef.current && !hasText) void ensureTitle();
      hadTextRef.current = hasText;
    },
    [onPlainTextChange, ensureTitle]
  );

  /**
   * THE EDITOR ENDS WHERE THE FORMAT BAR BEGINS.
   *
   * The bar floats over the bottom of the screen, riding the keyboard. A text
   * view keeps the caret inside its OWN frame and knows nothing about views
   * floating over it, so with the editor running full height a new line typed
   * just above the bar went underneath it. This spacer takes the keyboard's
   * height plus the bar's out of the column, so `flex: 1` shrinks the editor
   * to end at the bar's top edge. It reads the same `useKeyboardHeight`
   * value the bar rides, so the edge moves with the keyboard instead of
   * snapping after it.
   *
   * With the keyboard down the bar sits on the home indicator, which
   * NoteEditorPane already pads out -- hence subtracting the inset then. That
   * is decided by `keyboardShown`, the same signal NoteEditorPane pads by,
   * NOT by the keyboard's height: a floating Android keyboard is "shown" with
   * a height of 0, and keying off the height left the editor running under
   * the bar there.
   */
  const [panelOpen, setPanelOpen] = useState(false);
  const showPanel = useCallback(
    (open: boolean) => {
      setPanelOpen(open);
      onPanelChange?.(open);
    },
    [onPanelChange]
  );
  useOverlay(panelOpen, () => showPanel(false));
  const barVisible =
    formatBar && !suppressFormatBar && styleState !== null && (keyboardShown || hasSelection) && voicePhase === 'off';
  const dock = voiceDock({
    can: canDictate,
    canWrite,
    listening: voicePhase !== 'off',
    keyboardShown,
    barShown: barVisible || panelOpen || suppressFormatBar,
  });
  const [barHeight, setBarHeight] = useState(0);
  const [panelHeight, setPanelHeight] = useState(0);
  const keyboardHeight = useKeyboardHeight();
  const insets = useSafeAreaInsets();
  const barSpacer = useAnimatedStyle(() => {
    const kb = keyboardHeight.value;
    // No bar (iPad): the editor still has to end above the keyboard.
    if (!formatBar) return { height: keyboardShown ? kb : 0 };
    // The panel stands where the keyboard was; whichever is taller while they
    // change places is the edge, so the note doesn't jump.
    if (panelOpen) return { height: Math.max(kb, panelHeight) };
    if (!barVisible) return { height: 0 };
    // iOS and Android: the bar FLOATS (Stage 8b). The note runs on under it to
    // the keyboard, and `scrollInsetBottom` below keeps the caret and the last
    // line clear of it. Web has no such inset, so the note still ends above.
    if (!IS_WEB) return { height: keyboardShown ? kb : 0 };
    return { height: Math.max(0, kb + barHeight - (keyboardShown ? 0 : insets.bottom)) };
  });
  // Room at the note's end for whichever is floating there.
  const floatingBarInset = panelOpen
    ? 0
    : formatBar && barVisible
      ? IS_WEB
        ? 0
        : Math.max(0, barHeight - (keyboardShown ? 0 : insets.bottom))
      : dock
        ? VOICE_DOCK_ROOM
        : 0;

  // Swipe to indent (lib/notes/swipeIndent.ts). On iOS and Android the
  // editor recognises it itself (`listSwipeNesting` below): a gesture handler
  // up here never gets the touches on Android, where the text field claims
  // every touch and cancels gestures above it. On web the editor is a plain
  // DOM tree, so a gesture handler here is the way: two flings, one per
  // direction, each asking the editor to nest the item at the point the flick
  // started. runOnJS: the editor ref lives on the JS thread.
  const swipeIndent = useMemo(() => {
    const enabled = Platform.OS === 'web' && swipeIndentEnabled(Platform.OS, hasCoarsePointer());
    const fling = (direction: number, increasing: boolean) =>
      Gesture.Fling()
        .direction(direction)
        .enabled(enabled)
        .hitSlop({ left: -EDGE_RESERVED })
        .runOnJS(true)
        .onStart((e) => ref.current?.nestListAt(e.x, e.y, increasing));
    return Gesture.Race(fling(Directions.RIGHT, true), fling(Directions.LEFT, false));
  }, []);

  const type = useTypeScale();
  const { blockSpacing } = useWriting();
  const { date } = useEditorLocal();
  const edited = useMemo(() => {
    if (!date || !updatedAt) return '';
    const when = new Date(updatedAt);
    if (!Number.isFinite(when.getTime())) return '';
    const day = when.toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
    return day + ' · ' + clock(when);
  }, [date, updatedAt]);
  const dateScroll = useSharedValue(0);
  const datePosition = useAnimatedStyle(() => ({ transform: [{ translateY: -dateScroll.value }] }));
  const chrome = useEditorChrome();
  const lists = listMetrics(type.bodyLineHeight, Platform.OS);
  // Not quite opaque, on purpose: the native editor thins any fully opaque
  // block colour to 40%, which left monospace hard to see.
  const codeFill = `${colors.code}fe`;
  const text = colors.foreground;
  const muted = colors.mutedForeground;

  return (
    <Box className="flex-1 bg-background flex flex-col">
      {popup}
      <ImageNotice editor={ref} />
      {/* touchAction / userSelect are web-only. RNGH's defaults ('none' for
          both) would stop a finger scrolling the note and stop text selection
          in a phone browser; vertical panning stays the browser's, and a
          sideways flick still reaches the gesture. */}
      <GestureDetector gesture={swipeIndent} touchAction="pan-y" userSelect="auto">
      <View
        ref={editorWrapRef}
        style={{ flex: 1 }}
      >
        <EnrichedTextInput
          ref={ref}
          onScroll={event => { dateScroll.value = event.nativeEvent.contentOffset.y; }}
          editable={!readOnly}
          {...(webImages && { webImages: {
            ...webImages,
            active: () => noteIdRef.current === noteId,
            edited: () => {
              personActedRef.current = userActedRef.current = true;
              renditionUntilRef.current = restoringUntilRef.current = 0;
            },
          } })}
          {...(iosLinks && { iosLinks, linkRegex: null })}
          {...(webLinks && { webLinks, linkRegex: /^https?:\/\/[a-z0-9.-]+\.[a-z]{2,63}(?:[/?#]\S*)?$/i })}
          defaultValue={seedRef.current}
          autoFocus={autoFocus}
          onFocus={handleFocus}
          // Done, or anything else that ends editing, takes the panel with it.
          onBlur={() => {
            focusedRef.current = false;
            if (panelOpen) showPanel(false);
          }}
          textShortcuts={LIST_SHORTCUTS}
          listSwipeNesting={Platform.OS !== 'web'}
          softKeyboardHidden={panelOpen}
          scrollInsetBottom={floatingBarInset}
          blockSpacing={blockSpace(blockSpacing, chrome)}
          onChangeHtml={KEY_TIMING ? timed('onChangeHtml', handleChangeHtml) : handleChangeHtml}
          // A key press is a person: it ends the remote-rendition window at
          // once, so the first keystroke after a remote apply still saves.
          onKeyPress={KEY_TIMING ? timed('onKeyPress', handleKeyPress) : handleKeyPress}
          onChangeState={KEY_TIMING ? timed('onChangeState', handleChangeState) : handleChangeState}
          onChangeSelection={KEY_TIMING ? timed('onChangeSelection', handleChangeSelection) : handleChangeSelection}
          onChangeText={KEY_TIMING ? timed('onChangeText', handleChangeText) : handleChangeText}
          // color MUST be set explicitly. The input is a real UITextView and
          // defaults to black, so in dark mode the note rendered as black text
          // on a black background -- invisible, and it looked like the editor
          // had failed to load rather than like a styling bug.
          style={{
            flex: 1,
            paddingHorizontal: NOTE_MARGIN,
            paddingTop: 12 + contentInsetTop + (edited ? 20 : 0),
            ...(IS_WEB ? { paddingBottom: floatingBarInset } : null),
            color: text,
            fontSize: type.body,
            lineHeight: type.bodyLineHeight,
          }}
          // OFF (Stage 20). With synchronous events Android delivered the
          // editor's state events out of order: the library dispatched
          // "list inactive" then "list active" 21 ms apart and JS kept the
          // first, so on a list item the bar showed plain-text controls (no
          // indent/outdent). Measured with logs on both sides. The library
          // only offers it against flicker when the input RESIZES, and this
          // editor is flex:1 -- it never resizes as you type.
          androidExperimentalSynchronousEvents={false}
          cursorColor={colors.tint}
          selectionColor={`${colors.tintFill}55`}
          placeholderTextColor={muted}
          placeholder=""
          htmlStyle={{
            h1: { fontSize: type.title, bold: true },
            h2: { fontSize: type.heading, bold: true },
            h3: { fontSize: type.subheading, bold: true },
            blockquote: { borderColor: muted, borderWidth: 3, gapWidth: 12, color: muted },
            code: { color: text, backgroundColor: codeFill },
            codeblock: { color: text, backgroundColor: codeFill, borderRadius: 8 },
            a: { color: colors.tint, textDecorationLine: 'underline' },
            // Positions: lib/layout/listMetrics.ts.
            ul: { bulletColor: text, ...lists.ul },
            ol: { markerColor: text, ...lists.ol },
            ulCheckbox: { boxColor: colors.tint, ...lists.ulCheckbox },
          }}
        />
        {edited ? (
          <Animated.Text pointerEvents="none" accessibilityLabel={editorCopy.date} numberOfLines={1}
            style={[{ position: 'absolute', top: contentInsetTop + 12, start: 0, end: 0,
              color: muted, fontSize: 12, lineHeight: 20, textAlign: 'center' }, datePosition]}>
            {edited}
          </Animated.Text>
        ) : null}
      </View>
      </GestureDetector>
      <Animated.View style={barSpacer} pointerEvents="none" />

      {/* ON SCREEN ONLY WHEN THERE IS SOMETHING TO FORMAT, and it rides the
          keyboard the whole way (Adam, 2026-08-22).

          It used to stay put when the keyboard went down, sitting on the home
          indicator. The reasoning was that it is the only formatting affordance
          on a phone -- but the consequence was a bar permanently occupying the
          bottom of the screen while you were only READING a note, which is most
          of what anybody does with one. Dismissing the keyboard is how you say
          "I am done editing"; the bar has to hear that.

          `styleState !== null` is still required: before the editor has reported
          any state the bar would render every control in its resting, unselected
          look, which is a lie about a document it has not read yet. */}
      {formatAnchor ? (
        <FormatPopover
          anchor={formatAnchor}
          huesFirst={formatHuesFirst}
          onClose={() => {
            onCloseFormat?.();
            refocusForMouse();
          }}
          active={activeTools}
          blocked={blockedTools}
          onRun={runTool}
          hue={hue}
          onPickHue={pickHue}
        />
      ) : null}

      {formatBar ? (
        <FormatBar
          active={activeTools}
          blocked={blockedTools}
          onRun={runTool}
          hue={hue}
          onPickHue={pickHue}
          visible={barVisible}
          panelOpen={panelOpen}
          onOpenPanel={() => showPanel(true)}
          onClosePanel={() => showPanel(false)}
          onBarHeight={setBarHeight}
          onPanelHeight={setPanelHeight}
        />
      ) : null}
      {voice ? <VoiceDock show={dock} {...voice} /> : null}
    </Box>
  );
});

export default RichEditor;
