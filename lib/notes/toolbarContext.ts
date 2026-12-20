/**
 * The names of every formatting action, which of them the editor can do, and
 * the order of the phone's bar.
 */

/**
 * Every formatting action the app can NAME, which is deliberately more than
 * any one surface shows.
 *
 * The phone's bar shows `BAR_ORDER`; the format panel shows a different,
 * overlapping set. One vocabulary means `isSupported` and the editor's RUN map
 * are shared, so a control that gains support gains it everywhere at once.
 */
export type ToolKey =
  | 'bold'
  | 'italic'
  | 'underline'
  | 'strikethrough'
  | 'heading'
  /** h2 and h3, named by the reference's own labels: Heading and Subheading. */
  | 'heading2'
  | 'heading3'
  /** The absence of any block style. Not a format the editor reports -- the
   *  desktop panel derives it, and running it clears whatever is active. */
  | 'body'
  | 'bulletList'
  /** A bulleted list drawn with dashes -- Apple's "Dashed List", its own list
   *  kind in the vendored editor (`<ul data-type="dash">`). */
  | 'dashedList'
  | 'numberedList'
  | 'checklist'
  | 'blockquote'
  | 'code'
  /** A monospaced BLOCK -- the reference's "Monostyled" row. Distinct from
   *  `code`, which is the inline mark. */
  | 'codeBlock'
  | 'link'
  | 'image'
  | 'indent'
  | 'outdent'
  | 'highlight'
  | 'textColor'
  | 'table';

/**
 * Present in the bar, permanently disabled, because
 * `react-native-enriched-html` cannot perform them. Rendered rather than
 * hidden so the bar's layout is final now and does not shift the day the
 * native editor gains them -- Adam's call, 2026-08-22. See the Decisions Log.
 *
 * `indent`/`outdent` left this list in Stage 20, when the vendored editor
 * (vendor/react-native-enriched-html) gained nested lists, and `dashedList`
 * after it, when the same editor gained a dashed list kind.
 */
export const UNSUPPORTED: readonly ToolKey[] = ['table'] as const;

export function isSupported(key: ToolKey): boolean {
  return !UNSUPPORTED.includes(key);
}

/**
 * The phone's bar, after its Aa button: Apple Notes' order (Adam's recording,
 * 2026-12-20). Fixed, so a button is always where it was last time.
 *
 * Only what the editor can do today. Apple also has table, attach and link;
 * they join when they work. `code` is ours, kept at the end.
 */
export const BAR_ORDER = [
  'checklist',
  'bold',
  'italic',
  'underline',
  'strikethrough',
  'highlight',
  'textColor',
  'outdent',
  'indent',
  'blockquote',
  'bulletList',
  'dashedList',
  'numberedList',
  'code',
] as const satisfies readonly ToolKey[];

export type BarTool = (typeof BAR_ORDER)[number];
