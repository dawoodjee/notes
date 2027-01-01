import AsyncStorage from '@react-native-async-storage/async-storage';
import { useSyncExternalStore } from 'react';

export const styles = { title: 'Title', url: 'URL', pill: 'Pill', square: 'Wide' };
const key = 'notes.editor.local';
let current = { style: 'title', date: false };
const listeners = new Set<() => void>();
function subscribe(fn: () => void) {
  listeners.add(fn);
  return () => { listeners.delete(fn); };
}
function publish(change: Partial<typeof current>) {
  current = { ...current, ...change };
  listeners.forEach(fn => fn());
}
const initial = current;
void AsyncStorage.getItem(key).then(value => {
  if (!value || current !== initial) return;
  const saved = JSON.parse(value);
  publish({ date: saved.date === true, style: Object.hasOwn(styles, saved.style) ? saved.style : 'title' });
}).catch(() => {});
export function saveEditor(change: Partial<typeof current>) {
  publish(change);
  void AsyncStorage.setItem(key, JSON.stringify(current)).catch(() => {});
}
export function useEditorLocal() {
  return useSyncExternalStore(subscribe, () => current, () => initial);
}
