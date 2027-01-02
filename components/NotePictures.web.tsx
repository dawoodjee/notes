import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import type { EnrichedTextInputProps } from 'react-native-enriched-html';
import { useTheme } from '@/contexts/ThemeContext';
import { addPicture, changes, notify, onlyInBrowsers, picture } from '@/lib/images/pictures.web';
import { imageIdOf } from '@/lib/images/imageTag';
import { imageText as copy } from '@/lib/images/strings';

type Options = NonNullable<EnrichedTextInputProps['webImages']>;
type Props = Parameters<Options['render']>[0];
type Source = { url: string; type: string; onlyHere: boolean };

export function pickImage() {
  document.querySelector('.ProseMirror[contenteditable=true]')?.dispatchEvent(new Event('notes-pick-image'));
}

export const webImages: Pick<Options, 'add' | 'render'> = {
  async add(files) {
    const result = [];
    for (const file of files) {
      try {
        const { id, width, height } = await addPicture(file);
        result.push({ src: 'notes-image:' + id, width, height, alt: '' });
      } catch (e) { notify(e instanceof Error && e.message === copy.unsupported ? copy.unsupported : copy.failed); }
    }
    return result;
  },
  render: props => <Picture key={props.src} {...props} />,
};

export function ImageNotice(_props: { editor: unknown }) {
  const [message, set] = useState('');
  const { colors } = useTheme();
  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>;
    const show = (event: Event) => {
      set((event as CustomEvent).detail);
      clearTimeout(timer);
      timer = setTimeout(() => set(''), 12000);
    };
    changes.addEventListener('message', show);
    return () => { changes.removeEventListener('message', show); clearTimeout(timer); };
  }, []);
  return message ? createPortal(<div role="status" style={{
    position: 'fixed', bottom: 30, insetInline: 12, margin: 'auto', maxWidth: 420, zIndex: 10000,
    background: colors.popover, color: colors.popoverForeground, padding: 16, borderRadius: 16,
    boxShadow: '0 4px 20px #0002', font: '14px/1.45 system-ui', display: 'flex', alignItems: 'center',
  }}>{message}<button aria-label={copy.close} style={{ color: 'inherit', border: 0, background: 'none',
    fontSize: 22, cursor: 'pointer' }} onClick={() => set('')}>×</button></div>, document.body) : null;
}

function Picture(props: Props) {
  const { src, width, height, alt, selected } = props;
  const [source, set] = useState<Source>();
  const [open, show] = useState(false);
  useEffect(() => {
    const id = imageIdOf(src);
    if (!id) return;
    let disposed = false;
    let url = '';
    let type = '';
    const load = async () => {
      const blob = url ? null : await picture(id).catch(() => null);
      const onlyHere = await onlyInBrowsers(id).catch(() => true);
      if (disposed) return;
      if (blob && !url) {
        url = URL.createObjectURL(blob);
        type = blob.type;
      }
      if (!url) return;
      set(now => now?.onlyHere === onlyHere ? now : { url, type, onlyHere });
      // Keep listening until a phone or tablet has it, which takes the label away.
      if (!onlyHere) changes.removeEventListener('refresh', load);
    };
    changes.addEventListener('refresh', load);
    void load();
    return () => {
      disposed = true;
      changes.removeEventListener('refresh', load);
      if (url) URL.revokeObjectURL(url);
    };
  }, [src]);
  return <span style={{ display: 'inline-block', width: Math.min(480, width), maxWidth: '100%',
    verticalAlign: 'middle', font: '13px/1.4 system-ui', textAlign: 'start' }}>
    <span role={source ? 'button' : 'img'} aria-label={source ? alt || copy.open : copy.waiting}
      tabIndex={source ? 0 : undefined}
      onClick={() => source && show(true)}
      onKeyDown={e => {
        if (source && (e.key === 'Enter' || e.key === ' ')) { e.preventDefault(); e.stopPropagation(); show(true); }
      }}
      style={{ display: 'grid', placeItems: 'center', background: '#8882', borderRadius: 16, overflow: 'hidden',
        aspectRatio: width + '/' + height, width: '100%', cursor: source ? 'zoom-in' : 'default',
        outline: selected ? '2px solid Highlight' : undefined }}>
      {source ? <img src={source.url} draggable={false} alt={alt}
        style={{ width: '100%', height: '100%', objectFit: 'contain' }}/> : copy.waiting}
    </span>
    {source?.onlyHere && <span style={{ display: 'block', opacity: .72, marginTop: 4 }}>{copy.local}</span>}
    {source && open && createPortal(<Viewer {...props} source={source} close={() => show(false)}/>, document.body)}
  </span>;
}

function Viewer({ source, alt, editable, apply, close }: Props & { source: Source; close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const [description, set] = useState(alt);
  const [zoom, setZoom] = useState(1);
  const pinch = useRef(0);
  const scale = (size: number) => setZoom(Math.max(1, Math.min(6, size)));
  useEffect(() => {
    const el = dialog.current!;
    el.showModal();
    return () => el.close();
  }, []);
  function finish(remove = false) {
    close();
    if (editable && (remove || description !== alt)) apply(remove ? null : description);
  }
  return <dialog ref={dialog} aria-label={copy.image} className="note-picture"
    onCancel={event => { event.preventDefault(); finish(); }}
    onKeyDown={event => event.stopPropagation()} onClick={event => event.stopPropagation()}>
    <style>{`
      .note-picture { margin:0; border:0; padding:0; width:100%; height:100%; max-width:none; max-height:none;
        background:#141416; color:#fafafa; font:15px system-ui; }
      .note-picture[open] { display:flex; flex-direction:column }
      .note-picture header, .note-picture footer { display:flex; flex-wrap:wrap; gap:8px; align-items:center; padding:16px }
      .note-picture button,.note-picture a,.note-picture input { cursor:pointer; background:#ffffff18; color:inherit;
        border:0; border-radius:20px; font:inherit; padding:10px 16px; text-decoration:none }
      .note-picture input { flex:1; min-width:100px; cursor:text }
      .note-picture button:hover,.note-picture a:hover { background:#ffffff30 }
    `}</style>
    <header>
      <button onClick={() => finish()}>{copy.close}</button>
      <button aria-label={copy.smaller} onClick={() => scale(zoom / 1.5)}>−</button>
      <button aria-label={copy.larger} onClick={() => scale(zoom * 1.5)}>+</button>
      <a style={{ marginInlineStart: 'auto' }} download={copy.image + '.' + source.type.split('/')[1]} href={source.url}>{copy.save}</a>
    </header>
    <div style={{ overflow: 'auto', flex: 1, touchAction: 'pan-x pan-y' }}
      onTouchMove={e => {
        if (e.touches.length !== 2) return;
        const [a,b] = Array.from(e.touches);
        const d = Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY);
        if (pinch.current) scale(zoom * d / pinch.current);
        pinch.current = d;
      }} onTouchEnd={() => { pinch.current = 0; }}>
      <img src={source.url} alt={alt} style={{ display: 'block', width: zoom * 100 + '%', height: zoom * 100 + '%', objectFit: 'contain' }}/>
    </div>
    <footer>
      <input dir="auto" aria-label={copy.description} placeholder={copy.description} readOnly={!editable}
        value={description} onChange={e => set(e.target.value)} onKeyDown={e => {
          if (e.key === 'Enter' && !e.nativeEvent.isComposing) finish();
        }}/>
      {editable && <button style={{ color: '#ffaca8' }} onClick={() => finish(true)}>{copy.remove}</button>}
    </footer>
  </dialog>;
}
