import { existsSync, readdirSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from './harness';
import { DOWNLOAD_FAILED, downloadAll } from '../lib/powersync/download';
import { ENGINE_FILES } from '../lib/powersync/engineFiles';

const wait = (ms: number) => new Promise((done) => setTimeout(done, ms));

/** A file that arrives in pieces, one every `gap` ms. It never ends if `stopsAfter` is reached. */
function arriving(pieces: number, gap: number, stopsAfter = Infinity) {
  let sent = 0;
  return new Response(
    new ReadableStream({
      async pull(stream) {
        if (sent >= stopsAfter) return new Promise(() => {});
        if (sent === pieces) return stream.close();
        await wait(gap);
        sent += 1;
        stream.enqueue(new Uint8Array(10));
      },
    })
  );
}

const outcome = (work: Promise<void>) => work.then(() => 'done', (err: Error) => err.message);

describe('downloading the database engine', () => {
  it('waits for a slow download, far past the silence limit', async () => {
    expect(await outcome(downloadAll(['a'], 100, async () => arriving(10, 30)))).toBe('done');
  });
  it('gives up when nothing more arrives', async () => {
    const said = await outcome(downloadAll(['a'], 60, async () => arriving(10, 5, 3)));
    expect(said.startsWith(`${DOWNLOAD_FAILED}: nothing arrived`)).toBe(true);
  });
  it('one stuck file is not a failure while another still arrives', async () => {
    let letGo = () => {};
    const held = new Promise<void>((resolve) => (letGo = resolve));
    const get = async (url: string) => {
      if (url === 'late') await held;
      return arriving(url === 'late' ? 1 : 10, 20);
    };
    setTimeout(letGo, 180);
    expect(await outcome(downloadAll(['late', 'steady'], 120, get))).toBe('done');
  });
  it('no connection is a failed download', async () => {
    const said = await outcome(downloadAll(['a'], 100, async () => { throw new TypeError('Load failed'); }));
    expect(said).toBe(`${DOWNLOAD_FAILED}: Load failed`);
    expect(await outcome(downloadAll(['a'], 100, async () => new Response('', { status: 504 })))).toBe(`${DOWNLOAD_FAILED}: offline`);
  });
  it('a missing file is left for the database to report', async () => {
    expect(await outcome(downloadAll(['a'], 100, async () => new Response('', { status: 404 })))).toBe('done');
  });
  it('the listed files are the ones this version of the database has', () => {
    const folder = join(__dirname, '../public/@powersync');
    expect(ENGINE_FILES.filter((file) => !existsSync(join(folder, file)))).toEqual([]);
    const wasm = readdirSync(join(folder, 'assets')).map((name) => `assets/${name}`);
    expect(wasm).toEqual(ENGINE_FILES.filter((file) => file.endsWith('.wasm')));
  });
});
