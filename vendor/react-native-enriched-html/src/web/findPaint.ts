import type { EditorView } from '@tiptap/pm/view';

/**
 * Paints a Find match on the web without moving focus (patch 0024).
 *
 * ProseMirror only shows its selection while the note has focus, and focusing
 * the note takes the keyboard away from the Find field: the next Return then
 * lands in the note. Safari and Apple Notes paint matches separately from the
 * selection, and the CSS Custom Highlight API does the same here: a Range is
 * registered under a name and styled with `::highlight(name)`, with no DOM
 * changes, so ProseMirror never sees it.
 *
 * Browsers without the API (Firefox before 140) fall back to nothing painted;
 * the selection is still set, so Done leaves the caret on the match.
 */
const NAME = 'enriched-find-match';
let styled = false;

type HighlightRegistry = { set: (name: string, h: unknown) => void; delete: (name: string) => void };

function registry(): HighlightRegistry | null {
  const css = (globalThis as { CSS?: { highlights?: HighlightRegistry } }).CSS;
  if (!css?.highlights || typeof (globalThis as { Highlight?: unknown }).Highlight !== 'function') return null;
  return css.highlights;
}

function ensureStyle() {
  if (styled || typeof document === 'undefined') return;
  styled = true;
  const style = document.createElement('style');
  // Apple's find yellow, with the text kept dark enough to read in both themes.
  style.textContent = `::highlight(${NAME}) { background-color: rgb(255, 214, 10); color: #1d1d1f; }`;
  document.head.appendChild(style);
}

export function paintFindMatch(view: EditorView, from: number, to: number) {
  try {
    const start = view.domAtPos(from);
    const end = view.domAtPos(to);
    const range = document.createRange();
    range.setStart(start.node, start.offset);
    range.setEnd(end.node, end.offset);

    const highlights = registry();
    if (highlights) {
      ensureStyle();
      const HighlightCtor = (globalThis as unknown as { Highlight: new (r: Range) => unknown }).Highlight;
      highlights.set(NAME, new HighlightCtor(range));
    }

    // Bring it into view, clear of the bars at the top and bottom.
    const el = start.node.nodeType === 1 ? (start.node as Element) : start.node.parentElement;
    document.querySelector('.link-found')?.classList.remove('link-found');
    el?.closest('.link-card')?.classList.add('link-found');
    el?.scrollIntoView({ block: 'center', inline: 'nearest' });
  } catch {
    // A position that no longer maps (the note changed underneath): skip the
    // paint rather than throw out of a key press.
  }
}

export function clearFindPaint() {
  document.querySelector('.link-found')?.classList.remove('link-found');
  registry()?.delete(NAME);
}
