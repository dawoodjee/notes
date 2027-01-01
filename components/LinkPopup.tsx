import type { EnrichedTextInputProps } from 'react-native-enriched-html';

export type WebLinks = NonNullable<EnrichedTextInputProps['webLinks']>;
export function useLinkPopup(): { webLinks?: WebLinks; popup: React.ReactNode } {
  return { popup: null };
}
