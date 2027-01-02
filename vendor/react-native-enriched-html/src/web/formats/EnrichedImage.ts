import type { CommandProps } from '@tiptap/core';
import Image from '@tiptap/extension-image';
import { ReactNodeViewRenderer } from '@tiptap/react';

import { EnrichedImageNodeView } from './EnrichedImageNodeView';
import { isImageBlocked } from './formatRules';

export const EnrichedImage = Image.extend({
  addOptions() {
    const parent = this.parent?.();
    return {
      ...parent,
      inline: true,
      allowBase64: false,
      resize: false,
      HTMLAttributes: parent?.HTMLAttributes ?? {},
    };
  },

  parseHTML() {
    return [
      { tag: 'img[data-notes-src]', getAttrs: el => {
        const src = el.getAttribute('data-notes-src') ?? '';
        return /^notes-image:[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(src) ? { src } : false;
      } },
      { tag: 'img[src]:not([data-notes-src])', getAttrs: el => /^https?:\/\//i.test(el.getAttribute('src') ?? '') ? {} : false },
    ];
  },

  addAttributes() {
    return {
      ...this.parent?.(),
      src: { default: null, parseHTML: el => el.getAttribute('data-notes-src') ?? el.getAttribute('src') },
    };
  },

  renderHTML({ node }) {
    return [
      'img',
      {
        [/^notes-image:/i.test(node.attrs.src) ? 'data-notes-src' : 'src']: node.attrs.src,
        alt: node.attrs.alt,
        width: node.attrs.width,
        height: node.attrs.height,
      },
    ];
  },

  addNodeView() {
    return ReactNodeViewRenderer(EnrichedImageNodeView, { as: 'span' });
  },

  addInputRules() {
    return [];
  },

  addCommands() {
    return {
      ...this.parent?.(),
      setImage:
        (options: { src: string; width?: number; height?: number }) =>
        ({ editor, commands }: CommandProps) => {
          if (isImageBlocked(editor)) {
            return false;
          }
          return commands.insertContent({
            type: this.name,
            attrs: {
              src: options.src,
              width: options.width ?? null,
              height: options.height ?? null,
            },
          });
        },
    };
  },
});
