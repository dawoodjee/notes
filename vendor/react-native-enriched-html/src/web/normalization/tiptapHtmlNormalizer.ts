import { sanitizeHtml } from '../sanitization/htmlSanitizer';
import type { SanitizationConfig } from '../../types';
import {
  checkboxHtmlForTiptap,
  checkboxHtmlFromTiptap,
} from './checkboxHtmlNormalizer';
import { normalizeColorToHex } from './colorNormalizer';
import { normalizeHtml, protectDividers, trimNestedListWhitespace } from './htmlNormalizer';

export function prepareHtmlForTiptap(
  html: string,
  useHtmlNormalizer: boolean | undefined,
  sanitizationConfig?: SanitizationConfig
): string {
  // Never let WebKit attempt to load a private address during DOM parsing.
  html = html.replace(/(<img\b[^>]*?\s)src=(["']notes-image:[a-f0-9-]+["'])/gi, '$1data-notes-src=$2');
  return sanitizeHtml(protectDividers(html), sanitizationConfig, (clean) =>
    prepareCleanHtml(clean, useHtmlNormalizer)
  );
}

function prepareCleanHtml(html: string, useHtmlNormalizer?: boolean) {
  if (useHtmlNormalizer) {
    html = normalizeHtml(html);
  }
  html = trimNestedListWhitespace(html);
  html = html.replace(/<hr\b[^>]*>/gi, '<p><notes-divider></notes-divider></p>');
  html = checkboxHtmlForTiptap(html);
  html = html.replace(/<br\s*\/?>/gi, '<p></p>');
  return html;
}

export function normalizeHtmlFromTiptap(
  html: string,
  getSanitizationConfig: () => SanitizationConfig | undefined
): string {
  const sanitizationConfig = getSanitizationConfig();
  return sanitizeHtml(protectDividers(html), sanitizationConfig, normalizeCleanHtml)
    .replace(/(<img\b[^>]*?\s)data-notes-src=/gi, '$1src=');
}

function normalizeCleanHtml(html: string) {
  html = checkboxHtmlFromTiptap(html);

  // Strip <p> wrappers inside <li> elements.
  // TipTap renders <li><p>text</p></li> but native expects <li>text</li>.
  // An item is one paragraph optionally followed by nested lists
  // (listNesting.ts), so its <p> is always the li's first child. The text is
  // matched as "anything but </p>" -- a plain lazy (.*?) can run on through
  // `</p></li><li><p>` into the NEXT item and merge two items into one.
  // Nested first -- <li><p>a</p><ul>…</ul></li> becomes <li>a<ul>…</ul></li>:
  html = html.replace(
    /<li([^>]*)>\s*<p[^>]*>((?:(?!<\/p>).)*)<\/p>\s*(?=<(?:ul|ol)[\s>])/gs,
    '<li$1>$2'
  );
  html = html.replace(
    /<li([^>]*)>\s*<p[^>]*>((?:(?!<\/p>).)*)<\/p>\s*<\/li>/gs,
    '<li$1>$2</li>'
  );

  // Convert remaining empty <p></p> to <br> (outside of lists)
  html = html.replace(/<p><\/p>/g, '<br>');

  // Convert <img> tags to self-closing tags
  html = html.replace(/<img\b([^>]*)>/gi, (_, attrs: string) => {
    if (attrs.trimEnd().endsWith('/')) {
      return `<img${attrs}>`;
    }
    return `<img${attrs}/>`;
  });

  // Find all style="..." attributes in the HTML
  html = html.replace(/ style="([^"]*)"/gi, (_, styleString: string) => {
    let updatedStyle = styleString;

    // Convert color: <value> to hex
    updatedStyle = updatedStyle.replace(
      /(?:^|;)\s*color\s*:\s*([^;]+)/gi,
      (match, colorValue) => {
        const hex = normalizeColorToHex(colorValue);
        return hex ? match.replace(colorValue, hex) : match;
      }
    );

    // Convert background-color: <value> to hex
    updatedStyle = updatedStyle.replace(
      /(?:^|;)\s*background-color\s*:\s*([^;]+)/gi,
      (match, bgColorValue) => {
        const hex = normalizeColorToHex(bgColorValue);
        return hex ? match.replace(bgColorValue, hex) : match;
      }
    );

    return ` style="${updatedStyle}"`;
  });

  html = html.replace(/<notes-divider><\/notes-divider>/g, '<hr>');
  return `<html>${html}</html>`;
}
