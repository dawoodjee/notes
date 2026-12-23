import type { TextStyle } from 'react-native';
import type { ToolKey } from '@/lib/notes/toolbarContext';

/**
 * Bold, italic, underline and strikethrough as letters in the system font, each
 * wearing its own format, the way Apple Notes draws them. Drawn icons of
 * letters never match the "Aa" beside them, because they aren't the same font.
 */
export type Letter = { glyph: string; letterStyle: TextStyle };

export const FORMAT_LETTERS: Partial<Record<ToolKey, Letter>> = {
  bold: { glyph: 'B', letterStyle: { fontWeight: '600' } },
  italic: { glyph: 'I', letterStyle: { fontWeight: '500', fontStyle: 'italic' } },
  underline: { glyph: 'U', letterStyle: { fontWeight: '500', textDecorationLine: 'underline' } },
  strikethrough: {
    glyph: 'S',
    // The line is fainter than the letter, as in the note. Mid grey, so it
    // works on light and dark. Android draws it in the letter's colour.
    letterStyle: {
      fontWeight: '500',
      textDecorationLine: 'line-through',
      textDecorationColor: 'rgba(128, 128, 128, 0.9)',
    },
  },
};
