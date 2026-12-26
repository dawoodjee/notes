/**
 * Download files to the end, however long that takes, and give up only when
 * nothing arrives any more.
 *
 * A limit on the total time can't tell a slow connection from a dead one. A
 * limit on the silence can: every piece that arrives starts the wait again.
 *
 * The bytes are thrown away. The browser keeps the file, so whoever asks next
 * gets it from there.
 */

/** In the error's text, so the failure screen can tell this from other causes. */
export const DOWNLOAD_FAILED = 'Part of Notes didn’t download';

export async function downloadAll(
  urls: string[],
  silenceMs: number,
  get: (url: string, options: { signal: AbortSignal }) => Promise<Response> = (url, options) => fetch(url, options)
): Promise<void> {
  const stop = new AbortController();
  let timer: ReturnType<typeof setTimeout> | undefined;
  let giveUp = (_: Error) => {};
  const silence = new Promise<never>((_, reject) => (giveUp = reject));
  const heard = () => {
    clearTimeout(timer);
    timer = setTimeout(
      () => giveUp(new Error(`${DOWNLOAD_FAILED}: nothing arrived for ${silenceMs / 1000} seconds`)),
      silenceMs
    );
  };

  const one = async (url: string) => {
    const response = await get(url, { signal: stop.signal });
    heard();
    // The offline copy's way of saying "no connection, and I don't have it" (public/sw.js).
    if (response.status === 504) throw new Error(`${DOWNLOAD_FAILED}: offline`);
    // Any other answer is not about the connection. Opening the database will
    // show what is really wrong, if anything is.
    if (!response.ok || !response.body) return;
    const reader = response.body.getReader();
    while (!(await reader.read()).done) heard();
  };

  heard();
  try {
    await Promise.race([Promise.all(urls.map(one)), silence]);
  } catch (err) {
    if (err instanceof Error && err.message.startsWith(DOWNLOAD_FAILED)) throw err;
    throw new Error(`${DOWNLOAD_FAILED}: ${err instanceof Error ? err.message : String(err)}`);
  } finally {
    clearTimeout(timer);
    stop.abort();
  }
}
