/** A browser on an Apple device, where shortcuts use Cmd. */
export const APPLE = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.platform ?? '');
