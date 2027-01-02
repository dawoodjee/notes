import DOMPurify from 'dompurify';
import { escapeText } from '../normalization/htmlNormalizer';
import type { SanitizationConfig } from '../../types';

const MENTION_ATTRS = ['text', 'indicator'];

// Non-URL <img> attributes we emit. They must be listed as "URI safe" because
// DOMPurify validates every attribute value that isn't in its built-in
// URI_SAFE_ATTRIBUTES set against ALLOWED_URI_REGEXP.
const IMG_DIMENSION_ATTRS = ['width', 'height'];

// Attributes DOMPurify keeps by default and are commonly used, so we don't emit an unnecessary warning
const COMMONLY_ALLOWED_ATTRS = ['id', 'class', 'style'];

export function sanitizeHtml(
  html: string,
  config?: SanitizationConfig,
  normalize?: (clean: string) => string
) {
  // DOMPurify trims values and drops XML delimiters. Protect only inert
  // link metadata, leaving attribute names and URLs subject to every check.
  // Keep tokens through DOM serialization (older engines emit raw < and >).
  const values: string[] = [];
  const prefix = /data-notes-|<img\b/i.test(html) ? crypto.randomUUID() : '';
  const purifier = prefix ? DOMPurify(window) : DOMPurify;
  if (prefix) {
    purifier.addHook('uponSanitizeAttribute', (node, attr) => {
      if (node.nodeName === 'IMG') {
        if (attr.attrName === 'src' && !/^https?:\/\//i.test(attr.attrValue)) attr.keepAttr = false;
        if (attr.attrName === 'alt') {
          attr.attrValue = prefix + values.length;
          values.push(escapeText(node.getAttribute('alt') ?? ''));
        }
        return;
      }
      if (node.nodeName !== 'A' || !/^data-notes-[a-z0-9-]+$/.test(attr.attrName)) return;
      const raw = node.getAttribute(attr.attrName);
      if (raw !== null) {
        attr.attrValue = prefix + values.length;
        values.push(escapeText(raw));
      }
    });
  }
  const clean = purifier.sanitize(html, {
    ADD_TAGS: ['mention', 'codeblock', 'notes-divider'],
    ADD_ATTR: MENTION_ATTRS,
    ADD_URI_SAFE_ATTR: [...MENTION_ATTRS, ...IMG_DIMENSION_ATTRS],
    // if not supplied, fall back to DOMPurify's built-in default.
    ...(config?.linkRegex ? { ALLOWED_URI_REGEXP: config.linkRegex } : {}),
  });
  const result = normalize ? normalize(clean) : clean;
  return values.length
    ? result.replace(new RegExp(prefix + '(\\d+)', 'g'), (_, i) => values[Number(i)]!)
    : result;
}

export function sanitizeMentionAttributes(
  attributes?: Record<string, string>
): Record<string, string> {
  if (!attributes) return {};

  const el = document.createElement('mention');
  for (const [name, value] of Object.entries(attributes)) {
    try {
      el.setAttribute(name, value);
    } catch {
      // Ignore invalid attribute names.
    }
  }

  const cleaned = new DOMParser()
    .parseFromString(sanitizeHtml(el.outerHTML), 'text/html')
    .querySelector('mention');

  const out: Record<string, string> = {};
  if (!cleaned) return out;

  for (const attr of Array.from(cleaned.attributes)) {
    if (MENTION_ATTRS.includes(attr.name.toLowerCase())) continue;
    out[attr.name] = attr.value;
  }
  return out;
}

// Runtime warning: custom attributes without a "data-" prefix may be
// removed by sanitization. This is a heuristic (it does not run DOMPurify).
export function checkMentionAttributes(attributes?: Record<string, string>) {
  if (!attributes) return;

  Object.keys(attributes).forEach((attrName) => {
    const lower = attrName.toLowerCase();
    if (
      lower.startsWith('data-') ||
      MENTION_ATTRS.includes(lower) ||
      COMMONLY_ALLOWED_ATTRS.includes(lower)
    ) {
      return;
    }
    console.warn(
      `[EnrichedMention] Attribute "${attrName}" on the <mention> tag may be removed during sanitization. ` +
        `Consider using the "data-" prefix for custom data attributes.`
    );
  });
}
