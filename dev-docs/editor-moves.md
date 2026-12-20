# Editing moves: Apple Notes and ours

Checked by hand on 2026-12-20: Apple Notes on the Mac, our app on web, the iPad and iPhone simulators, and the Android emulator. The rules for web are in `listLines.ts` (vendored editor, patch `0011`) and tested by `tests/listLines.test.ts`.

**The idea behind all of it:** a list is plain lines, each with an indent level. A move changes the line you're on. It never moves the lines below.

## Lists

| Move | Apple Notes | Ours | 
|---|---|---|
| Enter at the end or middle of an item | New item at the same level; items below stay put | Same |
| Enter on an empty sub-item | Not checked (see below) | Comes out one level |
| Enter on an empty top item | Not checked (see below) | Becomes plain text |
| Delete at the start of an item | Joins the line above in one press and takes its kind and level | Same. It used to take two or three presses |
| Delete at the start of the list's first item | Becomes plain text; a second press joins the line above | Same |
| Delete on an empty item | The item goes; the cursor is at the end of the line above | Same |
| Forward Delete at the end of an item | Pulls the next line up | Same (web; on phones there is no such key) |
| Undo after any of these | One step back | Same |

Tried with bulleted, dashed, numbered and checklist items on web, and with dashed and checklist items on the devices. Joining onto a ticked item keeps the tick.

## Where we differ

- **Sub-items when their parent leaves the list.** Apple leaves them indented. Ours come up one level together. Notes are stored as nested HTML lists, where a line can be only one level deeper than the one above it.
- **Quote and monostyled blocks (web).** Forward Delete at the edge takes two presses, and Enter twice at the end doesn't leave the block. Not fixed.

## Not checked

- **Enter on an empty item in Apple Notes.** The Return key couldn't be sent to it in the background. Ours follows what Apple's app is known for; worth one look by hand.
- **Paste**, beyond what the existing tests cover.

## Tapping to place the cursor

Below the text, beside a short line, or in the side margins: the cursor goes to the nearest line. Checked on web (below, beside, both margins), iPad (below, beside), iPhone and Android (below).
