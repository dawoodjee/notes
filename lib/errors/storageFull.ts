/**
 * Did this fail because the device or browser has no room left? SQLite, the
 * phones and the browsers each say it their own way.
 */
export function isStorageFull(err: unknown): boolean {
  if (!err) return false;
  const { name = '', message = '' } = err as { name?: string; message?: string };
  return /disk is full|SQLITE_FULL|QuotaExceeded|quota has been exceeded|no space left/i.test(
    `${name} ${message || String(err)}`
  );
}
