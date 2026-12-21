/**
 * Vendored (patch 0022): what a paste may keep of the text's own styling.
 *
 * The normalizer turns any `<span style>` it understands into a canonical
 * `<span style="color: …; background-color: …; font-size: …; font-family: …">`.
 * That is right for notes, which only ever hold the app's highlight, but a
 * paste from a web page or Google Docs brings its fonts, sizes and text colours
 * along (`color: #000000; font-size: 11pt; font-family: Arial` on every run),
 * and those would be stored in the note for good.
 *
 * So, on paste only: a styled span survives when its colours are a highlight
 * pair -- background is the text colour at partial opacity, which is what the
 * app's highlighter writes (`#00817B` over `#00817B33`). It keeps those two
 * colours and nothing else. Every other styled span is unwrapped: its text and
 * inner tags stay, the span goes. Spans without a style are left alone.
 *
 * `keepOnlyHighlights` is plain string work, no DOM, so it runs the same in
 * tests as in the browser.
 * cpp/parser/GumboNormalizer.c `filter_pasted_styles` is the same rule for
 * iOS and Android; keep the two in step.
 */

/**
 * Apple's apps (Notes, Mail, Pages, TextEdit -- "Cocoa HTML Writer") put the
 * formatting in a `<style>` block as class rules, `span.s2 {font-weight:
 * bold}`, with only `class="s2"` on the text, and the normalizer reads style
 * attributes. This copies each simple `tag.class` / `.class` rule onto the
 * matching elements first, before the element's own style so that one still
 * wins. Other selectors are ignored. GumboNormalizer.c `inline_class_rules`
 * does the same for iOS and Android.
 */
export function inlineClassRules(html: string): string {
  if (!/<style[\s>]/i.test(html) || typeof DOMParser === 'undefined') return html;
  const doc = new DOMParser().parseFromString(html, 'text/html');
  const css = Array.from(doc.querySelectorAll('style')).map((s) => s.textContent ?? '').join('\n');
  const rules = classRules(css);
  if (rules.length === 0) return html;
  for (const el of Array.from(doc.body.querySelectorAll<HTMLElement>('[class]'))) {
    const tag = el.tagName.toLowerCase();
    const classes = el.className.toString().split(/\s+/).filter(Boolean);
    const decls = rules
      .filter((r) => classes.includes(r.cls) && (!r.tag || r.tag === tag))
      .map((r) => r.decls);
    if (decls.length === 0) continue;
    const own = el.getAttribute('style');
    el.setAttribute('style', [...decls, own ?? ''].join(';'));
  }
  return doc.body.innerHTML;
}

type ClassRule = { tag: string; cls: string; decls: string };

/** Simple `tag.class` and `.class` rules; @-blocks and anything fancier skipped. */
export function classRules(css: string): ClassRule[] {
  const rules: ClassRule[] = [];
  const withoutAtBlocks = css.replace(/@[^{]*\{(?:[^{}]*\{[^{}]*\})*[^{}]*\}/g, '');
  for (const m of withoutAtBlocks.matchAll(/([^{}]+)\{([^{}]*)\}/g)) {
    for (const sel of m[1]!.split(',')) {
      const parts = /^\s*([a-z0-9]*)\.([\w-]+)\s*$/i.exec(sel);
      if (parts) rules.push({ tag: parts[1]!.toLowerCase(), cls: parts[2]!, decls: m[2]!.trim() });
    }
  }
  return rules;
}

type Rgba = { r: number; g: number; b: number; a: number };

function parseColour(value: string | undefined): Rgba | null {
  if (!value) return null;
  const v = value.trim().toLowerCase();

  const hex = /^#([0-9a-f]{3,8})$/.exec(v);
  if (hex) {
    let h = hex[1]!;
    if (h.length === 3 || h.length === 4) h = [...h].map((c) => c + c).join('');
    if (h.length !== 6 && h.length !== 8) return null;
    const n = (i: number) => parseInt(h.slice(i, i + 2), 16);
    return { r: n(0), g: n(2), b: n(4), a: h.length === 8 ? n(6) / 255 : 1 };
  }

  const fn = /^rgba?\(([^)]*)\)$/.exec(v);
  if (fn) {
    const parts = fn[1]!.split(/[\s,/]+/).filter(Boolean);
    if (parts.length < 3 || parts.length > 4) return null;
    const [r, g, b] = parts.slice(0, 3).map(Number);
    let a = 1;
    if (parts[3] !== undefined) {
      a = parts[3].endsWith('%') ? parseFloat(parts[3]) / 100 : Number(parts[3]);
    }
    if ([r, g, b, a].some((x) => x === undefined || Number.isNaN(x))) return null;
    return { r: r!, g: g!, b: b!, a };
  }

  return null;
}

/** The app's highlight: opaque text over a see-through tint of the same colour. */
export function isHighlightPair(foreground: string | undefined, background: string | undefined): boolean {
  const fg = parseColour(foreground);
  const bg = parseColour(background);
  if (!fg || !bg) return false;
  return (
    fg.r === bg.r && fg.g === bg.g && fg.b === bg.b &&
    fg.a === 1 && bg.a > 0 && bg.a < 1
  );
}

function styleProps(style: string): Map<string, string> {
  const props = new Map<string, string>();
  for (const decl of style.split(';')) {
    const colon = decl.indexOf(':');
    if (colon < 0) continue;
    const name = decl.slice(0, colon).trim().toLowerCase();
    const value = decl.slice(colon + 1).trim();
    if (name && value) props.set(name, value);
  }
  return props;
}

const SPAN_TAG = /<span\b[^>]*>|<\/span\s*>/gi;
const STYLE_ATTR = /\sstyle\s*=\s*(?:"([^"]*)"|'([^']*)')/i;

export function keepOnlyHighlights(html: string): string {
  const kept: boolean[] = [];
  return html.replace(SPAN_TAG, (tag) => {
    if (tag[1] === '/') {
      // An unmatched close tag (shouldn't happen after the normalizer) is kept.
      return kept.pop() === false ? '' : tag;
    }
    const style = STYLE_ATTR.exec(tag);
    if (!style) {
      kept.push(true);
      return tag;
    }
    const props = styleProps(style[1] ?? style[2] ?? '');
    const fg = props.get('color');
    const bg = props.get('background-color');
    if (isHighlightPair(fg, bg)) {
      kept.push(true);
      return `<span style="color: ${fg}; background-color: ${bg}">`;
    }
    kept.push(false);
    return '';
  });
}
