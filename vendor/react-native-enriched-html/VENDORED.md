# Vendored: react-native-enriched-html

This is the editor library the notes app uses, copied into the repo so it can carry **nested lists** before upstream ships them. The decision and its tradeoff are in `dev-docs/iteration-3-build-plan.md`, Decisions Log, 2026-12-02.

## What it is

| Layer | Source |
|---|---|
| Base | upstream tag `v1.3.0` (`a49b8e7ab43772f03bbb572a4930041910ea89e8`) |
| iOS nesting | PR #814, head `dd32d6b90d82e262d421494e31df766c237b3461` |
| Android nesting | PR #836 (draft, stacked on #814), head `e72d6de8eca70fb6ab800d705e8432b6af114c69` |
| Ours | the patches in `../react-native-enriched-html.patches/` |

Ours, in order:

- `0000`: how the merge's 7 conflicting files were resolved. The rule was to keep 1.3.0's behaviour and take the PR only where it's about list depth. In particular, 1.3's Enter-on-an-empty-item-exits-the-list (#859) and colour (custom style) state both survive.
- `0001`: Android `getEventDispatcher(reactContext, UIManagerType.FABRIC)`. 1.3.0 doesn't compile on React Native 0.83 without it. This was `patches/react-native-enriched-html+1.3.0.patch`.
- `0002`: **web nesting**, which upstream doesn't have:
  - the list item schema is `paragraph (list)?`;
  - `indentList` and `outdentList`;
  - Tab and Shift-Tab;
  - `depth` in `onChangeState`;
  - HTML conversion in and out;
  - the JS normaliser keeps a list inside its `<li>`.
- `0003`: the same normaliser fix in C (`cpp/parser/GumboNormalizer.c`), used by iOS and Android.

  Upstream's normaliser, on by default (`useHtmlNormalizer`), pours a nested list's items into the parent list. That flattens every nested list on load, on all three platforms. The PRs say they don't cover the normaliser.
- `0004`: **web reads native nesting cleanly**:
  - the nested list wraps below its item's text instead of beside it (CSS);
  - `trimNestedListWhitespace` stops pretty-printed `<li>a\n<ul>` reading as "a ".
- `0005`: **dashed lists**, Apple Notes' "Dashed List", on every platform. A fourth list kind beside bulleted, numbered and checklist (not a flag on the bulleted list), so Enter, merging, toggling, conflicts and nesting all keep the kind. The stored form is `<ul data-type="dash">`.
- `0006`: **web undo/redo** (app Stage 21). The instance gains `undo`, `redo`, `canUndo` and `canRedo`, which drive Tiptap's history on web and are no-ops on iOS and Android. Content set from outside (the note as it opens, and `setValue`) is kept out of that history, so ⌘Z can never revert another device's edit or empty a note just opened.
  - **Spec:** `toggleDashedList`, `dashedList` in the state event, and the `dashed_list` shortcut style.
  - **iOS:** `DashedListStyle` (marker `EnrichedDashedList`), drawn as a bar by `drawDash`.
  - **Android:** `EnrichedDashedListSpan` and its Input/Text variants. It is deliberately not a subclass of the unordered span, because `getSpans(clazz)` returns subclasses.
  - **Web:** `EnrichedDashedList` and its CSS marker.
  - **C normaliser:** keeps `data-type="dash"`.
- `0007`: **`setValueIfText`**, check-then-replace (app Decisions Log, 2026-12-05). `setValue` from JS lands on the native side asynchronously and overwrote anything typed in between (measured 0.86 s on Android). The new command replaces only if the editor's plain text, as `onChangeText` reports it, still equals the text the caller expected. The check and the replace run as one step on the UI thread.
  - **The answer:** `onSetValueResult { requestId, applied }`, sent before the replace's change events. The JS wrapper calls the caller's `onResult` directly from that event, not through a Promise, so the caller's bookkeeping is in place when the change events are handled.
  - **Android:** drops the IME's composing spans before replacing, and restarts input after, so Gboard doesn't re-apply a stale word.
  - **iOS:** `unmarkText` first.
  - **Web:** answers `true`, then replaces. Tiptap runs on the caller's thread, so there's no race.
- `0008`: **swipe-to-indent** (app branch `lists-swipe-and-account`, 2026-12-10). It nests or un-nests the list item **under a point**, not the one with the caret. A point that isn't on a list item's line does nothing. The selection is put back and the input isn't focused, so a swipe while reading doesn't raise the keyboard.
  - **`nestListAt(x, y, increasing)`:** a command, in the input's own coordinates.
    - **iOS:** `closestPositionToPoint:` after converting the point into the text view, which adds its scroll offset. A line check against `caretRectForPosition:` follows, then the existing `modifyListNestingInRange:`.
    - **Android:** `getOffsetForPosition` after a dp-to-px conversion and a line check. `modifyListNesting` gains an optional paragraph range in place of the selection's.
    - **Web:** `posAtCoords` and `coordsAtPos` from the component's top-left, then `sinkListItem` or `liftListItem` at that position, with the old selection mapped through the change. No `focus()`.
  - **`listSwipeNesting` prop (iOS and Android):** the native view recognises the swipe itself and calls the same code.
    - Why native: the Android text field calls `requestDisallowInterceptTouchEvent(true)` on every touch-down, so a gesture handler above it is cancelled before it can recognise anything.
    - **iOS:** two `UISwipeGestureRecognizer`s on the text view, recognising alongside its own. The point used is where the finger came down.
    - **Android:** judged at `ACTION_UP` by distance and time (≥ 48dp sideways, ≥ 2× the vertical, ≤ 500 ms), not by velocity. The text field then gets an `ACTION_CANCEL` instead of the lift, so it doesn't focus, raise the keyboard or move the caret. When it's already focused, the selection from touch-down is put back.
    - **Both:** a swipe starting within 24pt/dp of the left edge is left to the system's back gesture.
  - **Tests:** `src/web/__tests__/nestListAt.test.tsx`, 7 tests. jsdom has no layout, so the two coordinate calls are stubbed. The native halves were checked on the Android emulator and the iOS simulator; see the app's iteration-3 plan.

- `0009`: **no events while replacing the whole document (iOS)** (app branch `merge-guard`, 2026-12-10).
  - **What upstream did:** `InputHtmlParser replaceWholeFromHtml:` sets the plain text first and applies the styles afterwards. Setting the text moves the selection, and the selection handler emitted `onChangeHtml` straight away, so for a moment the whole note was reported with no formatting.
  - **What it caused:** the app saved that plain copy of a note it had only been handed from another device, which flattened a note on live.
  - **The fix:** `blockEmitting` is held for the duration of the replace, the same flag the library's own style reload uses, and the finished document is emitted once at the end.
  - **Verified:** on the iOS simulator, a nested version arriving from Android now produces a single formatted `onChangeHtml`, where it used to produce a plain one followed by the formatted one.

- `0010`: **`softKeyboardHidden`, a prop that puts the keyboard away but keeps the note focused** (app branch `i4-menus`, 2026-12-20).
  - **Why:** the phone's format panel takes the keyboard's place. Blurring would drop the selection the panel is there to format.
  - **iOS:** an empty `inputView`, which iOS shows instead of the keyboard, then `reloadInputViews`.
  - **Android:** `showSoftInputOnFocus` off, and the keyboard hidden or shown by hand.
  - **Web:** no effect. A phone's browser keeps its keyboard up.
  - **Verified:** iOS simulator: selection kept, bold and highlight applied, keyboard back on close. Android not run yet (iteration 4, Stage 4).

- `0011`: **round checkboxes, Apple's list moves, and clicks beside the text** (app branch `i4-editor-polish`, 2026-12-20).
  - **Round checkboxes (all three):** a circle. The tick is cut out of it, so whatever is behind shows through in both themes. iOS `generateCheckboxImage` (clear blend), Android `CheckboxDrawable.kt` (`PorterDuff.Mode.CLEAR`), web `EnrichedText.css` (a mask). On web the tap area reaches 6px past the circle.
  - **List moves (web):** `src/web/formats/listLines.ts` handles Backspace at the start of a line, Delete at the end, and Enter on an empty line. It reads the list as lines with an indent level, changes one, and writes the tree back, because ProseMirror's own commands move whole branches and shifted the bullets below. iOS and Android already store a list as lines.
  - **List moves (iOS, Android):** Backspace at the start of an item joins the item above in one press, and an empty item is removed; upstream turned it into plain text first. Enter on an empty nested item comes out one level. iOS `ZeroWidthSpaceUtils.mm` and `ParagraphAttributesUtils.mm`, Android `ListStyles.kt` (`joinPreviousItem`).
    - iOS keeps headings, quotes and code blocks in `textLists` too, so "is this a list item" has to ask the list styles, not count `textLists`.
  - **The rules** were read off Apple Notes on the Mac: the app's `dev-docs/editor-moves.md`.
    - **Limit of the stored form:** a line can be only one level deeper than the one above. `0012` lifts this for a list's first line.
  - **Side padding (web):** `paddingLeft` and `paddingRight` go on the typing area instead of around it. Around it they were a dead strip that took the focus away.
  - **Tests:** the app's own `tests/listLines.test.ts` (`npm test`), including random lists.

- `0012`: **a list can start indented** (app branch `i4-pre-release`, 2026-12-20).
  - **Stored form:** `data-indent="1"` to `"8"` on a top-level `<ul>` or `<ol>`, always the first attribute. Nested lists never carry it. Missing or nonsense values mean 0; larger ones are capped at 8.
  - **iOS, Android:** the levels above an indented first item are held as "missing levels", always written internally as plain bullets, so two lines at one level compare equal. The repair pass keeps a first item's depth instead of pulling it to the edge. iOS `TextListsUtils missingAncestors:`, Android `ListIntegrityUtils.kt`.
    - iOS counted headings and quotes as list lines, so a title could become the parent of the bullet below it. `isListFormat:` now asks.
  - **Indent and outdent** take the line's sub-items along, on all three. Web `shiftLines`, iOS `ListStyleBase.mm`, Android `ListStyles.kt`.
  - **Changing a line's kind (web)** goes through `setKind` in `listLines.ts`. The old path threw `RangeError: Invalid content for node type` on a parent with sub-items.
  - **C++ normaliser:** keeps `data-indent`.
  - **Tests:** the app's `tests/listLines.test.ts`. Reading and writing checked by hand: web byte for byte, and one note synced Android to iOS and back.
  - **Not run:** the library's own jest and C++ suites; there was no clone at hand.

- `0013`: **long list lines wrap beside their marker (web)** (app branch `i4-wrapping-bullets`, 2026-12-20). CSS only. `0002` made items wrap so a nested list could sit on its own row, which also dropped any long line under its bullet.

**Stored form, on every platform:** `<ul><li>a<ul><li>b</li></ul></li></ul>`. It's standard HTML, and the form both PRs write. Checklists nest as `<ul data-type="checkbox">`.

## What differs from the npm package

- `0014`: **Apple Notes' list lines, ticking and moving** (app branch `i4-apple-feel`, 2026-12-20).
  - **Markers:** dots, dashes, numbers and circles share one centre line, and all text starts in one column. Long numbers grow to the left.
  - **Web, mixed sub-lists:** an item now holds several sub-lists, one per run of the same kind, as native stores them. It held one, and pulled the second out to the parent's level.
  - **`toggleChecked`:** ticks the caret's checklist item, on every platform. New in the spec, so the codegen output was regenerated.
  - **`moveListItem(by)`:** web only; the caret's item and its sub-items swap places with a neighbour.
  - **The tick grows in,** web only: a CSS transition, so opening a note doesn't replay it.

- `0015`: **The tick on iOS and Android, and how a note looks** (app branch `i4-note-look`, 2026-12-20).
  - **The tick grows in or out** over 0.18 s after a tap or `toggleChecked`, redrawing only its own line. iOS `TickAnimation` in `LayoutManagerExtension.mm`, Android `TickAnimation.kt`. It's called from those two places and not from `toggleCheckedAt`, which loading a note also uses.
    - Off with Reduce Motion (iOS) and with animations turned off (Android).
    - Typing cost: 3 of 1,763 samples were spent drawing checkboxes while typing in an 82-line checklist. 1,683 went to turning the whole note into HTML on every keystroke, which was there before.
  - **Monospace text sits 10 in from its block's edge,** on every platform.
  - **Numbered lists (Android):** the margin is used as given. Upstream added half the font size, which put a number's text to the right of every other list's.
  - **Formatting at the end of a note (iOS):** after loading, a caret at the end of the last line was reported as plain Body until it moved once. `InputAttributesManager.mm` now takes the line's kind from the line.

- `0016`: **Struck text steps back** (app branch `i4-format-reach`, 2026-12-20).
  - The letters are drawn at 68% of the text colour and the line fainter still. On Android the platform draws the line in the letters' colour.
  - **Drawn only, never saved.** Text with a colour of its own (a highlight, a quote, a link) keeps it.
  - 68% is the floor: below about 65% the light themes fall under 4.5:1. `tests/palette.test.ts` in the app checks it.

- `0017`: **Typing keeps up in long lists (Android)** (app branch `i4-writing-feel`, 2026-12-21).
  - **Why:** the list, checkbox and quote spans, and the whole-note line-height span, extended `MetricAffectingSpan` with empty measure hooks, only so Android re-lays out their lines when they're added. Android re-lays out *every* such span after the cursor on each key, twice. On a Galaxy that was about 130 re-layouts and 0.5 s a key in a long checklist; now a key's frame is about 50 ms.
  - **Now:** they're plain paragraph spans (the quote a `CharacterStyle`, for its text colour). Adding or removing one sets and removes a `ForceRedrawSpan` over its range, the trick upstream already uses for images: one re-layout, only then. `EnrichedSpanWatcher.relayoutParagraphSpan` and `applyLineSpacing` do it.
  - Upstream `main` still has the old spans, so any Android app with long lists is affected. Worth sending upstream.

- `0018`: **A click below the last line puts the caret at the end, at once (web)** (app branch `i4-writing-feel`, 2026-12-21).
  - The typing area runs to the bottom of the pane. On a click in that blank space the browser moved the caret a moment later, so a key pressed in the same instant went to the editor's old caret: the top of a note just clicked into.
  - `src/web/utils/clickBelowText.ts`, called from the editor's `mousedown`. Clicks on text, Shift-clicks and other modifiers are left to the browser.

- `0019`: **A line only moves when you act on it: lists can have gaps** (app branch `i4-writing-feel`, 2026-12-21).
  - **Why:** Apple Notes leaves sub-items where they are when you outdent, delete or join their parent. Doing that can leave a line two or more levels under the one above it, which a nested `<ul>` couldn't say.
  - **Stored as:** `data-indent` on a nested list too, the levels it skips from the item it's in: `<li>b<ul data-indent="1"><li>c</li></ul></li>` puts c two levels under b. 0012 already did this for a list that starts indented. Older readers ignore it on a nested list, so they show c one level under b.
  - **Web (`listLines.ts`, `EnrichedListIndent.ts`):** the reader adds each list's skip to its level; the writer gives a nested list the skip down to its first line. `liftBranch` is gone: Enter on an empty line, Backspace and Delete leave sub-items put. Indent and outdent move only the selected lines. Moving a line up or down still carries its sub-items.
  - **iOS (`HtmlParser.mm`, `ListIntegrityUtils.mm`, `ListStyleBase.mm`) and Android (`EnrichedParser.java`, `ListIntegrityUtils.kt`, `ListStyles.kt`):** the reader turns a skip on any list into placeholder levels; the writer writes one list with `data-indent` wherever a line sits more than one level under the open item; the integrity pass pads a line's parent chain with placeholders instead of pulling the line up; indent and outdent no longer take sub-items along.
  - **The C normalizer** already kept `data-indent` on any list; only its comment changed.

- `0020`: **Swipe and tap along the whole line** (app branch `i4-writing-feel`, 2026-12-21).
  - **Swipe on a wrapped line:** a swipe that started right of a wrapped item's first line did nothing, on iOS and web. At the wrap, one position both ends that line and starts the next, and the check used the next line's box. iOS now checks the line the finger is on (`characterIndexOnLineAtPoint:`, from the layout manager's line fragment). Web checks both sides of the position (`listNesting.ts`).
  - **The margin (iOS):** React Native lays the text view out inside the component's padding, the note's 24-point margin, so touches there never reached it. A tap there now puts the caret on the line beside it (`onMarginTap:`). A second pair of swipe recognizers, on the component itself, covers swipes that start there. The text view's own pair stays on the text view: moved up to the component, they lost to the app's back swipe.
  - **Which touches a swipe looks at (iOS):** only touches on a list line, and not in the screen's outer 24 points. Before, every horizontal swipe on the text view went through the recognizer.
  - **The edge is measured from the screen:** the iOS window and Android's `rawX`, not the editor's own left edge, so an editor that doesn't start at the screen edge (iPad, beside the list) swipes along its whole width.
  - **Android** needed no tap change: its padding belongs to the text field, which already places the caret from it. Android's own back gesture covers 30 dp from each edge on the test emulator, and it takes any swipe that starts there.

- `0021`: **removed by `0028`.** **Heading spacing on web** (app branch `i4-writing-feel`, 2026-12-21). `EnrichedHeading.ts` gets an Enter shortcut: at the end of a heading, if each of the two headings before it is followed by an empty line, Enter adds an empty line and then the cursor line, in one transaction, so one Undo takes both back. iOS and Android do the same from the app (`lib/notes/headingSpacing.ts`, `RichEditor.tsx`), since their editors have no insert command.
- `0022`: **Copy and paste keep the formatting the app can show** (app branch `i4-writing-feel`, 2026-12-21).
  - **Paste filter:** a paste keeps a styled span's colours only when they are the app's highlight (text colour over the same colour, see-through); other apps' fonts, sizes and colours go. `src/web/normalization/pastedStyles.ts` for web, `filter_pasted_styles` / `normalize_pasted_html` in `GumboNormalizer.c` for iOS and Android, reached through `GumboParser::normalizePastedHtml`, `HtmlParser initiallyProcessHtml:…pasted:` and the JNI `normalizePastedHtml`. Loading a note is unchanged.
  - **Apple's class styles:** HTML from Apple's apps ("Cocoa HTML Writer") keeps its formatting in a `<style>` block of class rules. The normalizer copies simple `tag.class` rules onto the tags first (`inline_class_rules`; `inlineClassRules` on web), so bold, italic, underline and strikethrough survive.
  - **Whole documents are not the editor's own HTML:** on paste, `<html>`-wrapped HTML with a head, body, doctype or meta goes through the normalizer (iOS `HtmlParser`, Android `isInternalPastedHtml`); before, it was parsed as the editor's own format.
  - **iOS lines after the first** take only the pasted style (`clearParagraphStylesAfterFirstLineOf`), as ProseMirror does; before, a paste into a Title made every pasted line a Title, and lists came in indented.
- `0023`: **A floating format bar, smart keys and momentum on Android** (app branch `i4-feel-fixes`, 2026-12-21).
  - **`scrollInsetBottom`** (iOS, Android): room under the last line for a bar floating over the input, so the caret stays above it. iOS sets the text view's `contentInset` and scroll-indicator inset, and the text scrolls on under the bar. Android adds it to the bottom padding; TextView hides text in its bottom padding until scrolled to the end, so there the text shows around the bar only at the end of the note. New spec prop, so the checked-in codegen files (`Props.h/.cpp` on both platforms, the Android delegate and interface) are edited to match.
  - **Wrapping a selection:** a quote or bracket typed over a selection within one line wraps it in the pair and keeps it selected. Straight and curly quotes, `()`, `[]`, `{}`, either half. Web: `src/web/formats/wrapPairs.ts` (the rule, tested in the app's `tests/wrapPairs.test.ts`) and `EnrichedTypingExtras.ts` (`handleTextInput`). iOS: `wrapSelectionInRange:` first in `shouldChangeTextInRange`. Android: `wrapSelectionWith`, from the input connection's `commitText` (soft keyboards) and `onKeyDown` (hardware keyboards).
  - **Tab / Shift+Tab from a hardware keyboard** nest every list line the selection touches, keeping the selection; off a list, Tab types a tab as before. Web already did this (`listTabShortcuts`). iOS: Tab in `shouldChangeTextInRange`, Shift+Tab as a key command on `EnrichedInputTextView` (it never arrives as text); both call `shiftSelectedListLines:`. Android: `onKeyDown` with `ListStyles.selectionHasListLine`.
  - **Shift+Return on web** does what Return does (`EnrichedTypingExtras.ts`); with no hard-break node it did nothing. iOS and Android already made a new line.
  - **Android momentum:** the text field had no fling, so a flick stopped dead on the lift (measured on the emulator: 900 px of finger moved the note ~830 px). `trackFling` measures the finger with a `VelocityTracker` and an `OverScroller` carries the scroll on (`computeScroll`). A touch stops it; a drag starting after the long-press delay (a selection drag) gets none. The lift that ends a vertical drag is handed to TextView as a CANCEL: at the top or end of a note, where the drag can't move the text, it used to land as a tap that raised the keyboard.
  - **Android:** Cut puts formatted text on the clipboard like Copy (it was plain), and a paste starting with a styled line replaces an empty line (a new note's Title) instead of leaving it above.
- `0024`: **Find on the web paints its match** (app branch `i4-finding`, 2026-12-22).
  - `showFindMatch(start, end)` sets the selection without focusing the note and paints the range with the CSS Custom Highlight API (`src/web/findPaint.ts`), so typing stays in the Find field. Focusing the note to show a selection made the next Return type into it. `clearFindMatch()` removes the paint. Both are optional on the instance type and web only.
- `0025`: **Find on iOS paints its match** (app branch `i4-finding`, 2026-12-22).
  - New commands `showFindMatch(start, end)` and `clearFindMatch()` (spec and declarations updated by hand). iOS sets the selection without taking the keyboard and draws a rounded yellow view per line of the match behind the text, inside the text view, so it scrolls with the words; then centres it. Any edit clears it. iOS has no layout "temporary attributes" (macOS only), hence a view.
  - Android has no handler: the JS side only exposes the methods on iOS, and the checked-in Android codegen was not changed. Regenerating codegen would need Android stubs.
- `0026`: **Find paints its match on Android, and solid everywhere** (app branch `i4-finding`, 2026-12-22).
  - Android handles `showFindMatch` and `clearFindMatch` (the checked-in codegen delegate and interface edited by hand to match the spec). It sets the selection without focusing and, after the text is drawn, paints the layout's selection outline solid yellow and draws the same text again inside it, drawn with its own paint borrowed in dark ink (plus a `SRC_IN` pass for span colours). Any text change clears it. The JS side now exposes the methods on every platform.
  - iOS replaces 0025's translucent views with the same idea in the layout manager: `findMatchRange` on `NSLayoutManager` (LayoutManagerExtension) and a swizzled `drawGlyphsForGlyphRange:atPoint:` that fills the match yellow and redraws its glyphs in a source-in transparency layer as dark ink.
  - Web: the highlight is solid `rgb(255, 214, 10)` with `#1d1d1f` text.
- `0028`: **Space drawn under headings and lists, and clearer checkboxes** (app branch `i4-last-polish`, 2026-12-23).
  - **New prop `blockSpacing`** (points, 0 by default): room under every heading and under the last item of a run of list items. It is drawn, never typed, so it isn't in the note, the copied text or the undo history. The note's last line gets none.
  - **Web:** a CSS variable and bottom padding. **iOS:** the layout manager's paragraph spacing. **Android:** the line height span adds it to the line's descent.
  - A list item's space depends on the line after it, so both phones lay out the line before an edit again.
  - iOS and Android draw the cursor as tall as its line. Both take the added space off again.
  - **Checkboxes:** a solid grey ring (`#888B7F`, 10% of the size), and a larger, heavier tick (13%). The same numbers in `EnrichedText.css`, `EnrichedConfig.mm` and `CheckboxDrawable.kt`.
  - `0021`'s Enter shortcut in `EnrichedHeading.ts` is gone.
- **`0029-ios-keep-place`** (ours): on iOS, new content no longer moves the view or the caret. Used for another device's edit, undo, redo and Replace. The place is found by comparing the visible text before and after. `setSelection` then scrolls only as far as needed to show the caret. UIKit scrolls to the caret again in a later layout pass, so for half a second any scroll that isn't the person's is put back.
- `0030`: **Web: one Undo step for text drawn in many versions** (app branch `i5-voice`, 2026-12-27). `replaceAsStep(before, value)` puts `before` back outside the history, then sets `value` as one step. Dictation ends with it.
- **`0031-android-keep-place`** (ours, app branch `i5-voice`, 2026-12-27): the same as `0029`, on Android. Upstream puts the caret at the end of new content and `TextView` scrolls to it before drawing. Now the caret and the top line are carried into the new text, and a one-time `OnPreDrawListener` puts the view back before anything is on screen. `setSelection` then scrolls only as far as needed. Pasting works as before.
- **`0032-web-scroll-inset`** (ours, app branch `i5-voice`, 2026-12-27): `scrollInsetBottom` on the web. It only worked on iOS and Android; now the caret stays above what floats over the note's end there too. Only `src/web` changes, so nothing is regenerated.

- **`0033-link-styles-and-dividers`** (ours). Editing on web or iOS keeps the link styles and dividers another device saved.
  - Links keep every `data-notes-*` field through cleanup, paste and link edits. The fields belong to the link, so neighbours with the same address can look different.
  - Links read from a note or a paste count as manual, even when their label is their address. Automatic linking only looks after addresses typed since the note opened, so it can't swallow a comma after a saved link or join two neighbours.
  - Web hides `data-notes-*` values from DOMPurify while it cleans, because it drops a value containing `-->` or `]>`. iOS keeps attachment attributes off text pasted over a divider or image, and places links that wrap one correctly.
  - A divider takes one character, like an image. Web protects inline rules before the browser can close their paragraph. Gumbo does the same on paste. iOS draws an attachment sized to the line. A paragraph holding just the rule outside a quote or code block saves as `<hr>`.
  - Typing beside a standalone divider gets a new line. Backspace from below or Delete from above removes the divider line. Web Find counts both images and rules.

- **`0034-typed-dividers`** (ours). On web and iOS, typing four hyphens or underscores alone, or three followed by Space or Enter, makes a divider with a plain line below it. Backspace or Undo restores the literal line. iOS counts smart dashes without changing punctuation elsewhere. WebKit gets the empty heading before focus so the title stays a heading.
- **`0035-web-links`** (ours). Web link gestures and undoable commands, presentation-only mark views for Title, URL, Pill and Wide, card navigation, scoped automatic linking and code panel spacing. Web and iOS keep image descriptions. Public web link options also appear in the checked-in TypeScript declarations.

- **`0036-ios-pill-card`** (ours, trial on `parity-4-trial-card`). The iOS input draws a Pill as one attachment. Its attribute keeps the label, address, Notes fields and validated original anchor, including inline marks. Copy and save use that anchor. Plain text and JS selections use the expanded label in UTF-16. A partial Find match selects the whole card. In code the link stays text. No preview images are fetched. The app's macOS harness is `tests/iosLinkCard.mm`.
- **`0037-ios-close-blocks-before-lists`** (ours). On iOS, a quote or code block directly above a list was saved as `<blockquote>…<ol></blockquote><li>`. The block now closes before the list opens.

- **`0038-ios-link-labels`** (ours). Wide (`square`) joins Pill as an attachment. Title and URL are ordinary editable runs. When the displayed text differs from the stored label, a literal match lets the HTML writer reuse the validated original anchor and its marks.
- **`0039-ios-link-pictures`** (ours). LinkPreview checks HTTPS, public addresses and DNS at each hop, streams bounded data and uses Gumbo and ImageIO off the main thread. Pictures are cached under Caches with iOS file protection. The attachment invalidates layout and drawing only. Wide uses Pill geometry until a picture decodes.
- **`0040-ios-link-commands`** (ours). NotesLinks passes visible ranges, fields and window coordinates through a Fabric event. The app owns the menu. Commands use a per-popup ticket and check the selected run again. Only explicit actions and typed addresses followed by Space initiate page lookup. A transient occurrence object guards the reply. The HTML event distinguishes a link action from a preview completing it for the app's undo history. The Android manager implements the shared command as a no-op.
- **`0041-ios-code-panel`** (ours). The input and its measurement snapshot use the same TextKit line fragment geometry for 13-point code, 1.42 line height, 12-point side insets and 13 points above the capitals and below the baseline.
- **`0042-ios-link-selection`** (ours). Emit selection once after a complete link command, keep a preview's caret on a composed character boundary and match Android's finger swipe timing, distance and angle. Swiping a list item still nests it.
- **`0043-ios-link-touch`** (ours). Found on the simulator. A swipe across a card makes iPadOS's swipe back wait, or it left the note too, and is measured from where the finger landed. A double-tap opens a link without also selecting it. A picture already in memory shows from the first layout. Borders are grey, not the last colour used. Only 192.0.0.0/24 and 192.0.2.0/24 are private, not all of 192.0: WordPress hosts pictures there.

- **`0044-web-note-images`** (ours). Web keeps private image addresses inert during DOM parsing. The app stores files before insertion and renders a temporary URL through the node view. The editor inserts whole paragraphs, maps the caret across decoding, and separates undo steps. The shared sample for a pill in code exposed a lost link on any edit elsewhere, so the code-block plugin preserves the destination.

- **`0045-ios-note-images`** (ours). A note's picture is one U+FFFC that holds only its id, size and description, drawn by `NotePictureAttachment`. `NotesPictures` picks (Apple's picker, so no access to the library), pastes, drops and opens; `NoteImageCodec` makes smaller and strips location and other metadata; `NotePictureViewer` is the full-screen view. **JavaScript never sees a picture**: it gives ids and keys and writes the row, while `NoteImageFile` encrypts with the OpenSSL that SQLCipher brings, because the same work in JavaScript takes a second for each megabyte with the app standing still. Pasted pictures are no longer written to temporary files. `tests/iosPictures.mm` runs on a Mac.

- **Code:** `package.json` points `main` and `exports` at `src/`, so Metro compiles the TypeScript like the app's own code, with no JS build step.
- **Types:** they come from `lib/typescript/`, declaration files generated in the clone with `npx tsc -p tsconfig.build.json --noEmit false --declaration --emitDeclarationOnly --outDir <dir>`.
  - Why not from `src/`: the app's `tsc` would then typecheck the library's source against the app's React Native types. NativeWind widens `style.cursor` to `string` there, which fails three library files that are correct on their own terms.
  - Regenerate the declarations whenever `src/` changes.
- **Native glue:** `android/generated` and `ios/generated` are React Native's codegen output for the component spec (`src/spec`). Upstream generates them at publish time (`includesGeneratedCode: true`), so they aren't in git.
  - Here they come from the app's own React Native: `node node_modules/react-native/scripts/generate-codegen-artifacts.js -p vendor/react-native-enriched-html -t all -s library`.
  - Regenerate whenever `src/spec` changes. The PRs changed it, adding `indentList`, `outdentList` and `depth`.
- **Kept for the podspec:** `author` and `homepage`, which `ReactNativeEnrichedHtml.podspec` reads.
- **Left out:** scripts, dev dependencies, example apps and docs.

## Tests (run in a clone, not here)

- The library's jest suite: 508 tests, including `src/web/__tests__/nestedLists.test.tsx`, `dashedLists.test.tsx`, `undoRedo.test.tsx` and `nestListAt.test.tsx`.
- `yarn typecheck:lib`.
- `cpp/tests/GumboParserTest.cpp`: 214 checks, including `NestedListsStayInsideTheirItem` and `DashedListsKeepTheirKind`.

## Taking a later upstream fix

1. Clone upstream and check out the new tag.
2. `git fetch origin pull/836/head:pr836 && git merge pr836`. Resolve conflicts with `0000` as the guide.
3. `git am ../react-native-enriched-html.patches/000[1-6]*.patch`, then `git apply` the plain diffs `0007` to `0045` in order.
4. Run the tests above, then copy `src android ios cpp Package.swift *.podspec react-native.config.js package.json LICENSE README.md` over this folder. Regenerate `lib/typescript` and the codegen output, and re-apply the `package.json` edits described above.

## Going back to npm

When upstream ships nested lists on all three platforms (check that the stored form is still `<li>a<ul>…</ul></li>`):

1. Set `"react-native-enriched-html": "<version>"` in the app's `package.json`.
2. Delete this folder and the `.patches` folder.
3. Re-check whether `0001` is still needed.
