import { useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import type { EnrichedTextInputProps } from 'react-native-enriched-html';
import { useTheme } from '@/contexts/ThemeContext';
import { address } from '@/lib/notes/address';
import { saveEditor, styles, useEditorLocal } from '@/lib/settings/editorLocal';
import { DURATION } from '@/lib/theme/motion';

type WebLinks = NonNullable<EnrichedTextInputProps['webLinks']>;
type Link = Parameters<WebLinks['show']>[0];
const copy = { open: 'Open', edit: 'Edit', remove: 'Remove', copy: 'Copy', more: 'More',
  style: 'Style', words: 'Words', address: 'Address', save: 'Save', cancel: 'Cancel', link: 'Link' };

function open(raw: string) {
  const url = address(raw);
  if (url) window.open(url, '_blank', 'noopener,noreferrer');
}

export function useLinkPopup() {
  const [link, set] = useState<Link>();
  const { style } = useEditorLocal();
  const webLinks: WebLinks = { style, address, show(next) {
    if (next.action === 'open') {
      set(undefined);
      open(next.url);
    } else set(next);
  } };
  return { webLinks, popup: link && createPortal(
    <Popup key={link.from + link.action} link={link} dismiss={() => set(undefined)} />, document.body) };
}

function Popup({ link, dismiss }: { link: Link; dismiss: () => void }) {
  const { colors } = useTheme();
  const box = useRef<HTMLDivElement>(null);
  const [mode, setMode] = useState<string>(link.action);
  const [url, setUrl] = useState(link.url || (address(link.words) ? link.words : ''));
  const [words, setWords] = useState(link.words);
  const safe = address(link.url);
  const close = () => { dismiss(); link.focus(); };
  useLayoutEffect(() => {
    const el = box.current!;
    const { rect } = link;
    const place = () => {
      const x = Math.min(rect.left, innerWidth - el.offsetWidth - 8);
      const y = rect.bottom + 8 + el.offsetHeight <= innerHeight ? rect.bottom + 8 : rect.top - el.offsetHeight - 8;
      el.style.left = Math.max(8, x) + 'px';
      el.style.top = Math.max(8, y) + 'px';
    };
    place();
    const observer = new ResizeObserver(place);
    observer.observe(el);
    const outside = (e: Event) => { if (!el.contains(e.target as Node)) dismiss(); };
    const key = (e: KeyboardEvent) => {
      if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(); }
      else if (!el.contains(e.target as Node)) {
        if (e.key === 'Tab') { e.preventDefault(); el.querySelector('button')?.focus(); }
        else if (!['Meta','Control','Shift'].includes(e.key)) dismiss();
      }
    };
    document.addEventListener('pointerdown', outside, true);
    document.addEventListener('keydown', key, true);
    window.addEventListener('resize', place);
    return () => {
      observer.disconnect();
      document.removeEventListener('pointerdown', outside, true);
      document.removeEventListener('keydown', key, true);
      window.removeEventListener('resize', place);
    };
  });
  useLayoutEffect(() => {
    const el = box.current!;
    if (mode !== 'popup') el.querySelector<HTMLElement>('input,button:not(:disabled)')?.focus();
    if (!matchMedia('(prefers-reduced-motion: reduce)').matches)
      el.animate([{ opacity: 0 }, { opacity: 1 }], { duration: DURATION.fast });
  }, [mode]);
  const button = (label: string, action: () => void, disabled = false) =>
    <button key={label} type="button" disabled={disabled} onClick={action}>{label}</button>;
  const menu = mode === 'menu';
  return <div ref={box} role="dialog" aria-label={copy.link} className="link-popup" style={{
    position: 'fixed', zIndex: 10000, display: 'flex', flexWrap: 'wrap', alignItems: 'stretch',
    flexDirection: mode === 'popup' ? 'row' : 'column', padding: 5, borderRadius: 14,
    maxWidth: 'calc(100vw - 16px)', maxHeight: 'calc(100dvh - 16px)', overflow: 'auto',
    background: colors.popover, color: colors.popoverForeground, border: '1px solid ' + colors.border,
    boxShadow: '0 5px 24px #0002', font: '14px system-ui', boxSizing: 'border-box',
  }}>
    <style>{`
      .link-popup button { cursor:pointer; font:inherit; color:inherit; background:none; border:0; padding:10px; border-radius:9px; text-align:start; max-width:160px; overflow:hidden; text-overflow:ellipsis; white-space:nowrap }
      .link-popup button:hover { background:${colors.border} }
      .link-popup button:disabled { opacity:.45 }
      .link-popup input { display:block; width:100%; border-radius:8px; padding:9px; margin:4px 0 12px; border:1px solid ${colors.border}; color:inherit; background:${colors.background}; font:inherit; box-sizing:border-box }
    `}</style>
    {mode === 'edit' ? <form style={{ padding: 10, width: 'min(290px, 78vw)' }} onSubmit={e => {
      e.preventDefault();
      if (address(url)) { link.apply({ words: words.trim() || url.trim(), url, style: link.style }); close(); }
    }}>
      <label>{copy.address}<input dir="auto" value={url} onChange={e => setUrl(e.target.value)} /></label>
      <label>{copy.words}<input dir="auto" value={words} onChange={e => setWords(e.target.value)} /></label>
      {button(copy.cancel, close)}<button disabled={!address(url)} style={{ color: colors.tint }}>{copy.save}</button>
    </form> : mode === 'style' ? Object.entries(styles).map(([style, label]) =>
      button(label, () => { link.apply({ style }); saveEditor({ style }); close(); })) : <>
      {mode !== 'more' && <>
        {button(menu || !safe ? copy.open : new URL(safe).hostname.replace(/^www\./, ''), () => { open(link.url); close(); }, !safe)}
        {button(copy.copy, () => { void navigator.clipboard.writeText(link.url); close(); })}
      </>}
      {link.editable && <>
        {mode !== 'popup' && button(copy.edit, () => setMode('edit'))}
        {mode !== 'more' && button(menu ? copy.style : styles[link.style as keyof typeof styles] || copy.style, () => setMode('style'))}
        {mode === 'popup' ? button(copy.more, () => setMode('more')) : button(copy.remove, () => { link.apply(null); close(); })}
      </>}
    </>}
  </div>;
}
