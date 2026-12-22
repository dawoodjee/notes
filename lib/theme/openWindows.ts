import { requireOptionalNativeModule } from 'expo';

interface OpenWindows {
  setDarkIcons(dark: boolean): Promise<void>;
}

/** Recolours the clock and battery over sheets that are already open. Android
 *  only (modules/open-windows); everywhere else there is nothing to do. */
export function matchOpenWindows(scheme: 'light' | 'dark'): void {
  const native = requireOptionalNativeModule<OpenWindows>('OpenWindows');
  void native?.setDarkIcons(scheme === 'light').catch(() => {});
}
