import { useEffect, type RefObject } from 'react';
import type { EnrichedTextInputInstance, EnrichedTextInputProps } from 'react-native-enriched-html';

export const webImages: EnrichedTextInputProps['webImages'] = undefined;
type Editor = RefObject<EnrichedTextInputInstance | null>;
let active: Editor | undefined;

export function ImageNotice({ editor }: { editor: Editor }) {
  useEffect(() => {
    active = editor;
    return () => { if (active === editor) active = undefined; };
  }, [editor]);
  return null;
}
export function pickImage() { active?.current?.pickImages?.(); }
