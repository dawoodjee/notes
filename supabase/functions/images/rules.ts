// What the image function allows, apart from how it talks to the database and
// the store, so tests can run it in Node (tests/images.test.ts).
//
// `user` always comes from the verified sign-in token, never from the request.

export const MAX_IMAGE = 5 * 1024 * 1024;

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

export interface ImageServer {
  /** False when no store has been set up: apps then keep images to themselves. */
  ready: boolean;
  /** The image's row, or null when it isn't this user's or hasn't synced yet. */
  row(user: string, id: string): Promise<{ sent_at: string | null } | null>;
  /** Set room aside, all or nothing, even with two requests at once. */
  reserve(user: string, id: string, size: number): Promise<'ok' | 'account full' | 'store full'>;
  /** The size set aside for this image, or null. */
  reserved(user: string, id: string): Promise<number | null>;
  markSent(user: string, id: string, size: number): Promise<void>;
  link(method: 'GET' | 'PUT', path: string, size?: number): Promise<string>;
  /** The stored file's size, or null when there is none. */
  sizeOf(path: string): Promise<number | null>;
  remove(path: string): Promise<void>;
}

export interface Answer {
  status: number;
  body: Record<string, unknown>;
}

const no = (status: number, error: string): Answer => ({ status, body: { error } });

export async function handleImage(server: ImageServer, user: string, body: unknown): Promise<Answer> {
  const { action, id, size } = (body ?? {}) as { action?: unknown; id?: unknown; size?: unknown };
  if (action !== 'send' && action !== 'sent' && action !== 'fetch') return no(400, 'unknown action');
  if (typeof id !== 'string' || !UUID.test(id)) return no(400, 'expected an image id');
  if (!server.ready) return no(503, 'not set up');

  const path = `${user}/${id}`;

  if (action === 'send') {
    if (typeof size !== 'number' || !Number.isInteger(size) || size < 1 || size > MAX_IMAGE) return no(400, 'too big');
    if (!(await server.row(user, id))) return no(404, 'not found');
    const room = await server.reserve(user, id, size);
    if (room !== 'ok') return no(507, room);
    return { status: 200, body: { url: await server.link('PUT', path, size) } };
  }

  const row = await server.row(user, id);
  if (!row) return no(404, 'not found');

  if (action === 'fetch') {
    if (!row.sent_at) return no(404, 'not waiting');
    return { status: 200, body: { url: await server.link('GET', path) } };
  }

  // 'sent': every other device will act on this, so the store is asked.
  const [expected, actual] = await Promise.all([server.reserved(user, id), server.sizeOf(path)]);
  if (expected === null || actual === null) return no(409, 'not there');
  if (actual !== expected) {
    await server.remove(path);
    return no(409, 'wrong size');
  }
  await server.markSent(user, id, actual);
  return { status: 200, body: { ok: true } };
}
