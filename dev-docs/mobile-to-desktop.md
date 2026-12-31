# Notes after Android 0.6.0

## 0.6.1 reliability

Save text before leaving the editor or moving the note to Trash. On a failed body write, retain the editor and offer Retry. Treat undo storage separately. Verify that edits on either side of an image survive save, reopen, undo and synchronization. Test an offline edit with two independent Room databases and run a separate physical reconnect test. Keep the installed production data intact. Use a disposable profile for fresh Expo upgrade and recovery tests.

## Voice input

Reuse the existing microphone artwork. Start with a compact floating draft inside the editor. Anchor it to the note ID, document revision and selected range. Keep changing hypotheses out of the document. Show the final text, allow correction, then insert it in one undoable operation. Preserve surrounding inline marks, paragraph type, list depth and checkbox state. If the target changed locally or through sync, preserve the draft and ask for a new insertion point. Never overwrite a changed selection. Keep partial text recoverable in encrypted local storage, including after an interruption. Discard clears the draft. Keep audio in memory by default and never upload it silently.

Compare this with inline preview using the same draft buffer. Inline preview may draw provisional text but must never send it through save, undo or sync. Test partial revisions, late final results, a phone call, backgrounding, loss of microphone access, interruption during insert and duplicate delivery. An insertion must occur at most once.

Evaluate [Telegram TinyASR](https://huggingface.co/TelegramMessenger/TinyASR) and its [runtime](https://github.com/dkaraush/tinyasr) first. The published INT4 models are about 30–38 MiB per download. Benchmark streaming and a final second pass on S21 and Mobiwire before selecting a model. Measure first text latency, finalization time, peak memory, battery, transcription error and punctuation across accents, languages, names, numbers and noise. Verify CPU ABI support, model availability per language and redistribution notices.

Start with built-in punctuation and paragraph splitting. Add explicit, localized commands for lists, headings and new lines with literal dictation available. Evaluate an optional second model for cleanup separately, following [FluidVoice](https://github.com/altic-dev/FluidVoice). Only process the transcript. Preserve the original, keep names, numbers and negations intact, preview transformations, and reject unknown structures. Map validated operations to editor commands. Never insert model-generated HTML directly.

## Shared editing and desktop

After voice, complete image handling. Verify web and iPad against Android before desktop. Use a shared round-trip corpus covering mixed marks, images, nested and empty lists, links, RTL, combining characters, emoji, paste, undo, voice commands and selections. Require no writes on open, no formatting drift on save, convergence of disjoint offline edits, and recoverable conflict handling for competing edits.

Deliver web first. Use Tauri with the web editor for macOS, then Windows, then Debian Linux. Test each system webview with the same corpus, including IME composition, clipboard, offline persistence, updates and keyboard shortcuts.

## Internationalization from now on

Use resources and plural rules for new strings. Avoid sentence fragments joined in code. Use locale-aware dates, numbers, sorting and speech commands. Keep dictation language independent of UI language. Use logical start and end layout, test RTL and long labels, and preserve Unicode selections. Schedule a final translation and accessibility pass after feature completion.
