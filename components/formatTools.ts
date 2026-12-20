import type React from 'react';
import { Highlighter, Quote } from 'lucide-react-native';

import { BulletedList, CircleChecklist, DashedList, Indent, NumberedList, Outdent } from './icons';
import type { ToolKey } from '@/lib/notes/toolbarContext';

/**
 * Every format, its name and its icon, for the panel, the list and the top bar.
 * A file of their own because the panel and the list import each other's
 * neighbours, and a constant read across that circle is still undefined.
 */

export const STYLES: { key: ToolKey; label: string; className: string }[] = [
  { key: 'heading', label: 'Title', className: 'text-xl font-bold' },
  { key: 'heading2', label: 'Heading', className: 'text-lg font-bold' },
  { key: 'heading3', label: 'Subheading', className: 'text-base font-bold' },
  { key: 'body', label: 'Body', className: 'text-base' },
  { key: 'codeBlock', label: 'Monostyled', className: 'text-base font-mono' },
];

export type Tool = { key: ToolKey; icon?: React.ComponentType<any>; label: string };

export const INLINE: Tool[] = [
  { key: 'bold', label: 'Bold' },
  { key: 'italic', label: 'Italic' },
  { key: 'underline', label: 'Underline' },
  { key: 'strikethrough', label: 'Strikethrough' },
];
export const MARKS: Tool[] = [
  { key: 'highlight', icon: Highlighter, label: 'Highlight' },
  // Drawn as a dot in the current colour; opens the colours.
  { key: 'textColor', icon: Highlighter, label: 'Highlight colour' },
];
export const LISTS: Tool[] = [
  { key: 'bulletList', icon: BulletedList, label: 'Bulleted list' },
  { key: 'dashedList', icon: DashedList, label: 'Dashed list' },
  { key: 'numberedList', icon: NumberedList, label: 'Numbered list' },
  { key: 'checklist', icon: CircleChecklist, label: 'Checklist' },
];
export const NESTING: Tool[] = [
  { key: 'outdent', icon: Outdent, label: 'Outdent' },
  { key: 'indent', icon: Indent, label: 'Indent' },
];
export const QUOTE: Tool[] = [{ key: 'blockquote', icon: Quote, label: 'Block quote' }];

/** Every tool by key, for the top bar's two buttons. */
export const TOOLS: Partial<Record<ToolKey, Tool>> = Object.fromEntries(
  [...INLINE, ...MARKS, ...LISTS, ...NESTING, ...QUOTE].map((tool) => [tool.key, tool])
);
