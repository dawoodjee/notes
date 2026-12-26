import { describe, it, expect } from './harness';
import { randomBytes } from '@noble/ciphers/utils.js';
import { decrypt, encrypt } from '../lib/crypto/envelope';
import { moveToKey, reEncryptLocalNotes } from '../lib/crypto/reEncrypt';
import { isStorageFull } from '../lib/errors/storageFull';
import { currentNotice, didNotHappen, dismissNotice, subscribeNotice } from '../lib/errors/notice';
import { groupIssues } from '../lib/errors/issueGroups';

describe('storage full', () => {
  it('knows the ways a phone and a browser say it', () => {
    for (const message of [
      'database or disk is full',
      '[op-sqlite] SQL execution error: database or disk is full',
      'SQLITE_FULL: 13',
      'QuotaExceededError: The quota has been exceeded.',
    ]) {
      expect(isStorageFull(new Error(message))).toBe(true);
    }
    const named = new Error('nope');
    named.name = 'QuotaExceededError';
    expect(isStorageFull(named)).toBe(true);
  });

  it('is not fooled by other failures', () => {
    expect(isStorageFull(new Error('database is locked'))).toBe(false);
    expect(isStorageFull(new Error('disk I/O error'))).toBe(false);
    expect(isStorageFull(undefined)).toBe(false);
  });
});

describe('the line that says something did not happen', () => {
  it('shows the sentence, tells listeners, and goes when dismissed', () => {
    dismissNotice();
    let told = 0;
    const stop = subscribeNotice(() => told++);
    didNotHappen('The note wasn’t moved.', new Error('database is locked'));
    expect(currentNotice()?.text).toBe('The note wasn’t moved.');
    dismissNotice();
    expect(currentNotice()).toBe(null);
    expect(told).toBe(2);
    stop();
  });

  it('says so when the storage is full', () => {
    didNotHappen('The note wasn’t moved.', new Error('database or disk is full'));
    expect(currentNotice()?.text).toBe('The note wasn’t moved. Your storage is full.');
    dismissNotice();
  });

  it('the same failure twice is a new notice, so it is announced again', () => {
    didNotHappen('The note wasn’t moved.');
    const first = currentNotice()!.id;
    didNotHappen('The note wasn’t moved.');
    expect(currentNotice()!.id === first).toBe(false);
    dismissNotice();
  });
});

describe('issues by kind', () => {
  const issue = (id: string, note_id: string) => ({ id, note_id, message: id, occurred_at: '' });

  it('sorts keys into kinds, in a fixed order, and leaves out empty kinds', () => {
    const groups = groupIssues([
      issue('a', 'app:unlock'),
      issue('b', 'app:sync'),
      issue('c', '3f0c8f2e-1111-4222-8333-444455556666'),
      issue('d', 'app:account'),
      issue('e', 'app:save-note'),
    ]);
    expect(groups.map((g) => `${g.title} ${g.issues.length}`)).toEqual([
      'Sync 2',
      'Account 1',
      'Security 1',
      'Editor 1',
    ]);
  });

  it('a kind nobody has listed yet still shows, under Other', () => {
    expect(groupIssues([issue('a', 'app:something-new')])[0].title).toBe('Other');
    expect(groupIssues([])).toEqual([]);
  });
});

describe('changing the key this device encrypts with', () => {
  const oldKey = randomBytes(32);
  const newKey = randomBytes(32);

  /** Rows with all-or-nothing writes, as SQLite gives. `failAt` = nth write fails. */
  function fakeDb(rows: { id: string; body: string; title: string }[], failAt = Infinity) {
    const db = {
      rows,
      async writeTransaction<T>(run: (tx: any) => Promise<T>): Promise<T> {
        const copy = db.rows.map((r) => ({ ...r }));
        let writes = 0;
        const result = await run({
          getAll: async (sql: string) => (sql.includes('FROM notes') ? copy.map((r) => ({ ...r })) : []),
          execute: async (_sql: string, [body, title, id]: string[]) => {
            if (++writes === failAt) throw new Error('database or disk is full');
            Object.assign(copy.find((r) => r.id === id)!, { body, title });
          },
        });
        db.rows = copy;
        return result;
      },
    };
    return db;
  }
  const note = (id: string, key = oldKey) => ({ id, body: encrypt(`body ${id}`, key), title: encrypt(id, key) });

  it('converts every note', async () => {
    const db = fakeDb([note('1'), note('2')]);
    expect(await reEncryptLocalNotes(db, oldKey, newKey)).toEqual({ converted: 2, skipped: 0 });
    expect(db.rows.map((r) => decrypt(r.body, newKey))).toEqual(['body 1', 'body 2']);
  });

  it('a failure halfway changes nothing and says so', async () => {
    const db = fakeDb([note('1'), note('2'), note('3')], 2);
    let failed = false;
    await reEncryptLocalNotes(db, oldKey, newKey).catch(() => (failed = true));
    expect(failed).toBe(true);
    expect(db.rows.map((r) => decrypt(r.body, oldKey))).toEqual(['body 1', 'body 2', 'body 3']);
  });

  it('a note neither key opens is left alone, and running twice is safe', async () => {
    const stranger = note('x', randomBytes(32));
    const db = fakeDb([note('1'), stranger]);
    await reEncryptLocalNotes(db, oldKey, newKey);
    expect(await reEncryptLocalNotes(db, oldKey, newKey)).toEqual({ converted: 0, skipped: 2 });
    expect(decrypt(db.rows[0].body, newKey)).toBe('body 1');
    expect(db.rows[1].body).toBe(stranger.body);
  });

  it('the stored key is only replaced once every note is converted', async () => {
    const db = fakeDb([note('1'), note('2')], 2);
    let replaced = false;
    const said = await moveToKey(db, oldKey, newKey, async () => (replaced = true)).then(() => 'done', (e) => e.message);
    expect(said).toBe('database or disk is full');
    expect(replaced).toBe(false);
    expect(db.rows.map((r) => decrypt(r.body, oldKey))).toEqual(['body 1', 'body 2']);
  });

  it('if the key cannot be replaced, the notes go back to the old one', async () => {
    const db = fakeDb([note('1')]);
    const said = await moveToKey(db, oldKey, newKey, async () => { throw new Error('keychain'); }).then(() => 'done', (e) => e.message);
    expect(said).toBe('keychain');
    expect(decrypt(db.rows[0].body, oldKey)).toBe('body 1');
  });

  it('a save that lands while the key is being replaced is converted too', async () => {
    const db = fakeDb([note('1')]);
    await moveToKey(db, oldKey, newKey, async () => void db.rows.push(note('late')));
    expect(db.rows.map((r) => decrypt(r.body, newKey))).toEqual(['body 1', 'body late']);
  });
});
