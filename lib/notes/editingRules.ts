/**
 * The Apple Notes editing rules, as pure decisions.
 *
 * Iteration 3's reference for how the editor behaves is Apple Notes itself
 * (dev-docs/iteration-3-build-plan.md, Decisions Log 2026-12-02), and each rule
 * here was checked against it before it was written. The editor
 * (components/RichEditor.tsx) only EXECUTES what these return, through the same
 * toggles a toolbar button uses -- the same split as lib/notes/paragraphStyle.ts,
 * so every rule is testable without a device.
 *
 * Rules that change the document must stay rare and specific: anything this
 * module asks for goes through the editor like a keystroke, and on a phone that
 * is saved and synced.
 */
import { isBlankNote } from '@/types/note';

/**
 * Does this note need its first line made a Title?
 *
 * Asked at two moments, both Apple Notes behaviour (Phase 0, 2026-12-02):
 * when a note is opened (a new note's first line is a Title -- read back from
 * Notes as `<h1>Groceries</h1>`), and when its text has just been cleared
 * (select all, delete, type: the first line is a Title again).
 *
 * WHY THIS IS NEEDED AT ALL. New notes are seeded `<h1></h1>`
 * (lib/notes/htmlMigrate.ts), and on iOS and web that is enough. Android's
 * parser drops an EMPTY heading (it never anchors one -- see the plan's
 * "Android Title" entry), so a new note there starts as Body. Patching the
 * parser made the live view and the saved note disagree, so the rule lives here
 * instead and asks the editor for the heading the way a person tapping H1 would.
 *
 * True only when the document has NO visible text and NO heading. Text already
 * there means someone wrote it in whatever style they chose; a heading already
 * there means the seed survived (iOS, web) and toggling would turn it OFF --
 * the editor's toggles are their own inverse.
 */
export function needsTitle(html: string): boolean {
  // The editor anchors empty blocks on a zero-width space; it is not content.
  const visible = html.replace(/​/g, '');
  if (!isBlankNote(visible)) return false;
  return !/<h1[\s>]/i.test(visible);
}

/**
 * Backspace at the very start of a note just turned its Title into Body. Should
 * it go back to being a Title? (Adam, 2026-12-20)
 *
 * Yes, unless the title line is EMPTY and there is text below it: then the
 * person is deliberately removing the line. In a new note, or with words still
 * in the title, the Backspace had nothing to delete and only lost the style.
 *
 * `html` is the note as it is after the Backspace. False if the first line is
 * already a heading, since the editor's toggle would turn it off.
 */
export function restoresTitleAfterDelete(html: string): boolean {
  const inner = html.replace(/\u200B/g, '').replace(/<\/?html>/gi, '').trim();
  if (isBlankNote(inner)) return !/^<h[1-6][\s>]/i.test(inner);
  const first = /^<p(?:\s[^>]*)?>([\s\S]*?)<\/p>/i.exec(inner);
  return first !== null && first[1]!.replace(/<[^>]*>|&nbsp;|\s/g, '') !== '';
}

/**
 * Typed at the start of a line, these turn it into a list -- Apple Notes' set
 * (Phase 0, 2026-12-02): `* ` is a bulleted list, `1. ` a numbered list, `- ` a
 * DASHED list.
 *
 * Dashed lists arrived after nesting (vendored editor, patch 0005). Notes
 * whose `- ` lists were made before that stay bulleted -- they were stored as
 * plain `<ul>`, and nothing rewrites them.
 *
 * Passing this list REPLACES the editor's defaults (`- ` and `1. ` only), which
 * is why both of those are repeated.
 */
export const LIST_SHORTCUTS: {
  trigger: string;
  style: 'unordered_list' | 'dashed_list' | 'ordered_list';
}[] = [
  { trigger: '- ', style: 'dashed_list' },
  { trigger: '* ', style: 'unordered_list' },
  { trigger: '1. ', style: 'ordered_list' },
];
