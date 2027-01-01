import { useEffect, useState, useSyncExternalStore } from 'react';

import { canDictate, onVoicePhase, voicePhase, type Phase } from './dictation';

export const useVoicePhase = (): Phase => useSyncExternalStore(onVoicePhase, voicePhase, () => 'off');

/** Whether this device can turn speech into text by itself. */
export function useCanDictate(): boolean {
  const [can, setCan] = useState(false);
  useEffect(() => {
    let here = true;
    void canDictate().then((yes) => here && setCan(yes));
    return () => {
      here = false;
    };
  }, []);
  return can;
}
