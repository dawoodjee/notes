export interface Midnight {
  auto: boolean;
  icon: boolean;
  active: boolean;
  overnight: boolean;
  dismissed: string | null;
}
export const defaults: Midnight = { auto: false, icon: true, active: false, overnight: false, dismissed: null };

export function nightKey(now: Date) {
  const hour = now.getHours();
  if (hour >= 6 && hour < 21) return null;
  const evening = new Date(now);
  if (hour < 6) evening.setDate(evening.getDate() - 1);
  return [evening.getFullYear(), evening.getMonth() + 1, evening.getDate()]
    .map(n => String(n).padStart(2, '0')).join('-');
}

export function evaluate(state: Midnight, key: string | null): Midnight {
  if (key && state.auto && !state.active && key !== state.dismissed)
    return { ...state, active: true, overnight: true, dismissed: null };
  if (!key && state.active && state.overnight)
    return { ...state, active: false, overnight: false };
  return state;
}

export const showMoon = (state: Midnight, key: string | null) =>
  state.icon && (key !== null || state.active);
