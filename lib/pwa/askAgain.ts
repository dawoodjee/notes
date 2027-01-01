/**
 * Waits between tries, just over two seconds in all. By then it isn't a
 * passing refusal, and saying so beats a longer spinner.
 */
const WAITS_MS = [150, 600, 1500];

/**
 * Safari now and then refuses its own storage and is fine a moment later: "The
 * operation failed for an unknown transient reason (e.g. out of memory)". Ask
 * again, or one refusal becomes "Notes couldn't start".
 *
 * Only for that error. Every other one means something, and repeating it would
 * only hide it for longer. `ask` has to be safe to run twice.
 */
export async function askAgain<T>(ask: () => Promise<T>): Promise<T> {
  for (const wait of WAITS_MS) {
    try {
      return await ask();
    } catch (err) {
      if ((err as DOMException | null)?.name !== 'UnknownError') throw err;
      await new Promise((done) => setTimeout(done, wait));
    }
  }
  return ask();
}
