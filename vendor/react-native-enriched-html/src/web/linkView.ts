import type { Mark } from '@tiptap/pm/model';
import type { EnrichedTextInputProps } from '../types';

// Keep the editable text in contentDOM. The other elements are presentation
// only, so ProseMirror copies and serialises the original label and marks.
export function linkView(mark: Mark, options: EnrichedTextInputProps['webLinks']) {
  const dom = document.createElement('a');
  const { href, notes } = mark.attrs;
  if (!options || options.address(href)) dom.setAttribute('href', href);
  else dom.setAttribute('role', 'link');
  dom.title = href;
  for (const [name, value] of Object.entries(notes)) dom.setAttribute(name, String(value));
  const style = notes['data-notes-layout'];
  if (!options || !['title','url','pill','square'].includes(style)) return { dom, contentDOM: dom };
  const contentDOM = document.createElement('span');
  contentDOM.className = 'link-words';
  dom.append(contentDOM);
  const safe = options.address(href);
  // An email address or phone number has no host: show it without its scheme.
  const host = (safe && new URL(safe).hostname.replace(/^www\./, '')) || href.replace(/^(mailto|tel):/i, '');
  const card = style === 'pill' || style === 'square';
  if (card) {
    dom.className = 'link-card';
    dom.draggable = true;
    const art = document.createElement('span');
    art.className = 'link-picture';
    art.contentEditable = 'false';
    art.dataset.initial = Array.from(host)[0]?.toLocaleUpperCase() ?? '';
    const src = safe && options.address(notes['data-notes-image'] ?? '', true);
    if (src) {
      const img = document.createElement('img');
      img.alt = '';
      img.referrerPolicy = 'no-referrer';
      img.loading = 'lazy';
      img.decoding = 'async';
      img.onerror = () => { img.style.visibility = 'hidden'; };
      img.src = src;
      art.append(img);
    }
    dom.append(art);
    dom.dataset.host = host;
  }
  const paint = () => {
    const text = contentDOM.textContent;
    const custom = text && text !== href && text !== href.replace(/^https?:\/\//i, '');
    const label = style === 'url' ? href : custom ? text : notes['data-notes-title'] || host;
    dom.classList.toggle('link-replaced', card || label !== text);
    dom.dataset.caption = label;
  };
  const observer = new MutationObserver(paint);
  observer.observe(contentDOM, { childList: true, subtree: true, characterData: true });
  return { dom, contentDOM, destroy: () => observer.disconnect(),
    ignoreMutation: (m: { type: string; target: Node }) => m.type !== 'selection' && !contentDOM.contains(m.target) };
}
