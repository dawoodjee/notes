import { useEffect, useState } from 'react';
import { AppState } from 'react-native';
import AsyncStorage from '@react-native-async-storage/async-storage';
import { defaults, evaluate, nightKey, showMoon, type Midnight } from './midnight';

const key = 'notes.midnight';

// The synced theme stays underneath this device's override.
export function useMidnight() {
  const [saved, set] = useState<Midnight>();
  const [night, setNight] = useState(() => nightKey(new Date()));
  useEffect(() => {
    void AsyncStorage.getItem(key).then(value => {
      const raw = JSON.parse(value || '{}');
      set(prev => prev ?? { auto: raw.auto === true, icon: raw.icon !== false, active: raw.active === true,
        overnight: raw.overnight === true, dismissed: typeof raw.dismissed === 'string' ? raw.dismissed : null });
    }).catch(() => set(prev => prev ?? defaults));
    const tick = () => setNight(nightKey(new Date()));
    const timer = setInterval(tick, 15000);
    const sub = AppState.addEventListener('change', tick);
    return () => { clearInterval(timer); sub.remove(); };
  }, []);
  useEffect(() => {
    if (!saved) return;
    const next = evaluate(saved, night);
    if (next !== saved) set(next);
    else void AsyncStorage.setItem(key, JSON.stringify(saved)).catch(() => {});
  }, [saved, night]);
  const state = saved ?? defaults;
  return { ...state, visible: showMoon(state, night), ready: !!saved,
    update: (change: Partial<Midnight>) => set(prev => ({ ...(prev ?? defaults), ...change })),
    toggle: () => set({ ...state, active: !state.active, overnight: !state.active && !!night,
      dismissed: state.active ? night : null }) };
}
