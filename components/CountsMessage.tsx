import React, { useEffect, useState } from 'react';
import { Platform, Text as RNText } from 'react-native';

import type { Diary, Message } from '@/lib/counts/diary';
import { currentMessage } from '@/lib/counts/keep';

const MONO = Platform.select({ ios: 'Menlo', android: 'monospace', default: 'ui-monospace, Menlo, monospace' });

/** The message itself, not a description of it: the last one sent, or the one
 *  a yes would send. */
export function CountsMessage({ diary }: { diary: Diary }) {
  const [next, setNext] = useState<Message | null>(null);
  const last = diary.last ?? null;
  useEffect(() => {
    if (last) return;
    let gone = false;
    // As a yes would find it now: nothing is known about any week yet.
    void currentMessage({ v: 1, choice: 'yes', started: diary.started })
      .then((message) => !gone && setNext(message))
      .catch(() => {});
    return () => {
      gone = true;
    };
  }, [last, diary.started]);

  const shown = last ?? next;
  if (!shown) return null;
  return (
    <RNText selectable className="text-xs text-muted-foreground" style={{ fontFamily: MONO, lineHeight: 18 }}>
      {asLines(shown)}
    </RNText>
  );
}

const asLines = (message: object, indent = ''): string =>
  Object.entries(message)
    .map(([name, value]) =>
      value && typeof value === 'object' && !Array.isArray(value)
        ? `${indent}${name}:\n${asLines(value, `${indent}  `)}`
        : `${indent}${name}: ${say(value)}`
    )
    .join('\n');

const say = (value: unknown): string =>
  value === null ? 'nothing yet' : typeof value === 'boolean' ? (value ? 'yes' : 'no') : Array.isArray(value) ? value.join(', ') || 'none' : String(value);
