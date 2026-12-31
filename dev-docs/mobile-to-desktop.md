# Notes after Android 0.6.0

## 0.6.1 reliability

Save text before leaving the editor or moving the note to Trash. On a failed body write, retain the editor and offer Retry. Treat undo storage separately. Verify that edits on either side of an image survive save, reopen, undo and synchronization. Test an offline edit with two independent Room databases and run a separate physical reconnect test. Keep the installed production data intact. Use a disposable profile for fresh Expo upgrade and recovery tests.

## Voice input

### Android 0.6.2-dev1

Tap the microphone to start. Collapse the card to a pill or pause to edit. For up to 30 seconds and 400 Unicode code points, Insert waits for the final result and skips review. Longer drafts open review first. Leaving the foreground stops listening. Reopen the same note to recover the latest local transcript, check the last words and explicitly resume or insert.

This preview uses Android on-device recognition on API 31+ where a service and language model are installed. Notes stores no audio and has no cloud fallback. Each utterance has a 60-second stop timer and a four-second final-result timeout. The service can stop earlier. Between utterances, checkpointing and restarting the recognizer can miss speech. Treat this as dictation, not continuous meeting capture.

The encrypted Room database stores one local draft per note. Partial results and corrections are checkpointed at roughly 650 ms intervals, plus final results and interruptions. A sudden shutdown loses unreported speech and potentially the most recent changes since the last successful write. Below 16 MiB free, Notes blocks starting or pauses on a periodic check. If writing fails, keep the draft open and free space before leaving. At 30 minutes or 32,000 UTF-16 code units, insert the draft before continuing. Permanent deletion of a note also deletes its draft.

A changed document requires confirmation at the current cursor. The note update and draft removal share a transaction. Only the resulting note is synced. Before wider rollout, test real speech, missing language packs, calls, repeated service restarts, battery consumption and storage exhaustion on hardware.

### Next experiments

Reuse the existing microphone artwork. Start with a compact floating draft inside the editor. Anchor it to the note ID, document revision and selected range. Keep changing hypotheses out of the document. Show the final text, allow correction, then insert it in one undoable operation. Preserve surrounding inline marks, paragraph type, list depth and checkbox state. If the target changed locally or through sync, preserve the draft and ask for a new insertion point. Never overwrite a changed selection. Keep partial text recoverable in encrypted local storage, including after an interruption. Discard clears the draft. Keep audio in memory by default and never upload it silently.

Compare this with inline preview using the same draft buffer. Inline preview may draw provisional text but must never send it through save, undo or sync. Test partial revisions, late final results, a phone call, backgrounding, loss of microphone access, interruption during insert and duplicate delivery. An insertion must occur at most once.

Evaluate [Telegram TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) and its [runtime](https://github.com/dkaraush/tinyasr) first. The published INT4 models are about 30–38 MiB per download. Benchmark streaming and a final second pass on S21 and Mobiwire before selecting a model. Measure first text latency, finalization time, peak memory, battery, transcription error and punctuation across accents, languages, names, numbers and noise. Verify CPU ABI support, model availability per language and redistribution notices.

Start with built-in punctuation and paragraph splitting. Add explicit, localized commands for lists, headings and new lines with literal dictation available. Evaluate an optional second model for cleanup separately, following [FluidVoice](https://github.com/altic-dev/FluidVoice). Only process the transcript. Preserve the original, keep names, numbers and negations intact, preview transformations, and reject unknown structures. Map validated operations to editor commands. Never insert model-generated HTML directly.

## Shared editing and desktop

After voice, complete image handling. Verify web and iPad against Android before desktop. Use a shared round-trip corpus covering mixed marks, images, nested and empty lists, links, RTL, combining characters, emoji, paste, undo, voice commands and selections. Require no writes on open, no formatting drift on save, convergence of disjoint offline edits, and recoverable conflict handling for competing edits.

Deliver web first. Use Tauri with the web editor for macOS, then Windows, then Debian Linux. Test each system webview with the same corpus, including IME composition, clipboard, offline persistence, updates and keyboard shortcuts.

## Internationalization from now on

Use resources and plural rules for new strings. Avoid sentence fragments joined in code. Use locale-aware dates, numbers, sorting and speech commands. Keep dictation language independent of UI language. Use logical start and end layout, test RTL and long labels, and preserve Unicode selections. Schedule a final translation and accessibility pass after feature completion.
