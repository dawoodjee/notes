# Dev15 editor comparison

## Decision

Keep the single native editor in the signed Dev15 build. Move undo history JSON encoding off the UI thread and skip repeated writes of an already saved revision. The editor captures its current index and immutable snapshots before handing them to the worker. A later edit, undo, redo, reset or restore invalidates that revision.

The prototypes and library dependencies live in Android instrumentation tests. They use generated content in an empty test activity. They have no path to save a user's notes.

## Method

Galaxy S21 (SM-G991B), devDebug. Use the same generated 5,000-line mixed-format document, two warm-ups and five measured passes. Rotate both candidate order and insertion order. Each pass starts fresh, then accumulates three edits. The targets are prose lines 19, 2,499 and 4,999. Each burst makes 14 separate single-character insertions on the main thread. The clock excludes cursor placement, scrolling, later frames, keyboard composition and disk I/O. Library calls go through RichTextState.addTextAtIndex with BasicRichTextEditor mounted. Native calls go through Editable.insert. These timings measure synchronous editing work. They cannot predict touch-to-screen latency.

The current editor uses one NotesEditText. RecyclerView prototypes reuse that widget in rows of 50 or 10 logical lines. They keep DocLine lists outside the holders and rebuild full HTML after updating the edited row. The 50-line candidate uses the ordinary short-note AppCompat configuration. The 10-line candidate uses platform emoji and the standard editable factory. Controls vary both settings. All three main targets fall on the last line of a 10-line row. A second control uses the second line of a 10-line row.

The library candidate is [Compose Rich Editor 1.0.0-rc11](https://repo.maven.apache.org/maven2/com/mohamedrejeb/richeditor/richeditor-compose-android/1.0.0-rc11/). It imports the existing HTML directly. Reopen each export through the app's HtmlCodec and compare the complete canonical document with the expected edit. Any import failure disqualifies a direct replacement. The library can still produce timing samples in this case. The native prototypes start from parsed lines, so opening times include different conversion steps and should be excluded from direct comparisons.

## S21 results

Milliseconds, median of five measured runs. Values in parentheses give the minimum and maximum. The export column measures the full document after the top edit. This excludes saving to disk.

| Candidate | Top | Middle | End | Export | Full document checks |
| --- | ---: | ---: | ---: | ---: | ---: |
| Current native | 662 (622–876) | 541 (472–646) | 340 (281–376) | 78 (68–88) | 15/15 |
| 50-line native | 356 (342–392) | 200 (169–209) | 233 (192–285) | 153 (152–156) | 15/15 |
| 10-line platform | 24 (20–32) | 21 (20–28) | 28 (20–37) | 165 (161–176) | 15/15 |
| Compose Rich Editor | 925 (863–1034) | 1060 (1042–1144) | 1249 (1099–1287) | 305 (301–320) | 0/20 |

The library also had one pre-edit check per run. The existing reader rejected all 20 measured exports. A 100-line diagnostic showed the title as a styled paragraph and the checked task as a plain unordered list item with its checked state missing. An adapter would need to preserve that data before conversion. Library timings apply only to this version, its public state mutation API and this fixture.

The Dev14 standalone test used an unattached editor. Compare candidates within this mounted run only. No sample here measures the latency of the signed APK.

## Controls

Median milliseconds per burst at the three positions, five measured passes after two warm-ups. Each variant preserved all 15 measured exports in each control.

| Block and configuration | 1,000 lines at 19 / 499 / 999 | 500 lines at 11 / 241 / 491 |
| --- | ---: | ---: |
| 50 AppCompat | 479 / 192 / 166 | 430 / 215 / 286 |
| 50 platform | 294 / 27 / 22 | 260 / 80 / 75 |
| 10 AppCompat | 56 / 50 / 52 | 115 / 133 / 147 |
| 10 platform | 20 / 17 / 24 | 74 / 69 / 83 |

Both smaller rows and switching from the AppCompat emoji watcher to the platform editable helped at line 19. The platform configuration changes both EmojiCompat and the editable factory, so this test cannot attribute the entire difference to emoji rendering. The 500-line control inserts at the start of mixed-format paragraphs. Its 10-line results show why a final-line test alone is optimistic. At the middle and end of the 500-line control the two platform configurations were close. Both had eight following lines within the row at those positions.

Next, test limiting formatting work to nearby paragraphs while keeping one continuous selection. For a block editor, cache unchanged rows during export and validate the complete document across boundaries before using it with real notes.

## Reproduction

Build with JDK 17 from android-native. Install the devDebug and devDebugAndroidTest APKs on an isolated test device. Capture only the Compare15 tag in a fresh log per invocation. The helper skips rounds 0 and 1 and prints medians, ranges and sample counts.

```sh
./gradlew :app:assembleDevDebug :app:assembleDevDebugAndroidTest
adb -s "$DEVICE" shell am instrument -w \
  -e class com.adawoodjee.notes.poc.editor.EditorComparisonTest \
  com.adawoodjee.notes.poc.dev.test/androidx.test.runner.AndroidJUnitRunner
python3 tools/editor_benchmark.py < compare.log
```

For controls, pass `-e editors blocks,blocksPlatform,smallCompat,small -e lines 1000` or `-e editors small,smallCompat,blocksPlatform,blocks -e lines 500 -e position early`. Use a multiple of 100 lines. For the first control, the block sizes are 50, 50, 10 and 10 respectively. Platform emoji is used by blocksPlatform and small.

## Remaining gates

Before adopting blocks, handle continuous lists, empty markers, row-boundary Return and Backspace, multi-row selection and paste, undo/redo across recycled rows, find/replace, remote changes and IME composition. Check full-note save latency and real typing with both Samsung Keyboard and Gboard on physical hardware. No Mobiwire results are available for this comparison.
