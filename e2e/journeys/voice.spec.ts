import type { Page } from '@playwright/test';
import { editor, expect, openNotes, row, test } from '../fixtures';

/**
 * Chrome's recogniser and microphone, played by the test: `say` is what the
 * recogniser would report. Everything after that is the real app.
 */
type Status = 'available' | 'downloadable' | 'unavailable';
async function withRecogniser(page: Page, status: Status = 'available', microphone = true) {
  await page.addInitScript(
    ({ status, microphone }) => {
      const w = window as any;
      w.voice = { started: 0, installed: 0, micOff: 0, local: null };
      class Recogniser extends EventTarget {
        static available = async (o: any) => {
          w.voice.asked = o;
          return w.voice.installed ? 'available' : status;
        };
        static install = async () => {
          w.voice.installed++;
          return true;
        };
        processLocally = false;
        start() {
          w.voice.started++;
          w.voice.local = this.processLocally;
          w.voice.now = this;
        }
        stop() {
          this.dispatchEvent(new Event('end'));
        }
        abort() {
          this.dispatchEvent(new Event('end'));
        }
      }
      w.SpeechRecognition = Recogniser;
      w.webkitSpeechRecognition = Recogniser;
      w.say = (text: string, final: boolean) => {
        const result: any = [{ transcript: text }];
        result.isFinal = final;
        w.voice.now.dispatchEvent(Object.assign(new Event('result'), { resultIndex: 0, results: [result] }));
      };
      const media = {
        getUserMedia: async () => {
          if (!microphone) throw new DOMException('no', 'NotAllowedError');
          const stream = new AudioContext().createMediaStreamDestination().stream;
          for (const track of stream.getTracks()) {
            const stop = track.stop.bind(track);
            track.stop = () => {
              w.voice.micOff++;
              stop();
            };
          }
          return stream;
        },
      };
      Object.defineProperty(navigator, 'mediaDevices', { value: media, configurable: true });
    },
    { status, microphone }
  );
}
const say = (page: Page, text: string, final = true) => page.evaluate(([t, f]) => (window as any).say(t, f), [text, final] as const);
const voice = (page: Page) => page.evaluate(() => (window as any).voice);
const dictate = (page: Page) => page.getByRole('button', { name: 'Dictate' });
const keep = (page: Page) => page.getByRole('button', { name: 'Keep what I said' });
const listening = async (page: Page) => {
  await dictate(page).click();
  await expect(keep(page)).toBeVisible();
  await expect.poll(async () => (await voice(page)).started).toBeGreaterThan(0);
};

async function withText(page: Page) {
  await openNotes(page);
  await editor(page).click();
  await page.keyboard.type('Shopping');
  await page.keyboard.press('Enter');
  await page.keyboard.type('We need');
}

test('speak, keep, reload: tidied words are in the note and stay', async ({ page }) => {
  await withRecogniser(page);
  await withText(page);
  await listening(page);
  expect((await voice(page)).local).toBe(true);
  await say(page, 'um a few', false);
  await expect(editor(page)).toContainText('We need a few');
  await say(page, 'Um, a few things.');
  await say(page, 'Bullet milk, next bread, scratch that, eggs.');
  await expect(editor(page).locator('li')).toHaveText(['Milk', 'Eggs']);
  await keep(page).click();
  await expect(dictate(page)).toBeVisible();
  expect((await voice(page)).micOff).toBeGreaterThan(0);
  await expect(editor(page)).toContainText('We need a few things.');
  await expect(row(page, 'Shopping')).toContainText('We need a few things.');
  await page.reload();
  await expect(editor(page).locator('li')).toHaveText(['Milk', 'Eggs'], { timeout: 30_000 });
  await expect(editor(page).locator('span[style*="color"]')).toHaveCount(0);
});

test('a guess is muted, a final word is not', async ({ page }) => {
  await withRecogniser(page);
  await withText(page);
  await listening(page);
  await expect(page.getByText('0:01')).toBeVisible();
  await say(page, 'more bread', false);
  await expect(editor(page).locator('span[style*="color"]')).toHaveText(/more bread/);
  await say(page, 'more bread');
  await expect(editor(page)).toContainText('We need more bread');
  await expect(editor(page).locator('span[style*="color"]')).toHaveCount(0);
});

test('cancel leaves the note as it was', async ({ page }) => {
  await withRecogniser(page);
  await withText(page);
  await listening(page);
  await say(page, 'nothing much.');
  await expect(editor(page)).toContainText('nothing much');
  await page.getByRole('button', { name: 'Throw away what I said' }).click();
  await expect(dictate(page)).toBeVisible();
  await expect(editor(page)).not.toContainText('nothing');
  await expect(editor(page)).toContainText('We need');
});

test('one Undo takes back the whole dictation, Redo brings it back', async ({ page }) => {
  await withRecogniser(page);
  await withText(page);
  await listening(page);
  await say(page, 'milk.');
  await say(page, 'New line. Call Sam.');
  await keep(page).click();
  await expect(editor(page)).toContainText('Call Sam.');
  await editor(page).click();
  await page.keyboard.press('ControlOrMeta+z');
  await expect(editor(page)).not.toContainText('milk');
  await expect(editor(page)).toContainText('We need');
  await page.keyboard.press('ControlOrMeta+Shift+z');
  await expect(editor(page)).toContainText('Call Sam.');
});

test('typing while it listens keeps the words and stops listening', async ({ page }) => {
  await withRecogniser(page);
  await withText(page);
  await listening(page);
  await say(page, 'some milk', false);
  await expect(editor(page)).toContainText('We need some milk');
  await page.keyboard.type(' now');
  await expect(dictate(page)).toBeVisible();
  await expect(editor(page)).toContainText('We need some milk now');
  await expect(editor(page).locator('span[style*="color"]')).toHaveCount(0);
  expect((await voice(page)).micOff).toBeGreaterThan(0);
});

test('the microphone refused: it says so, and the note is untouched', async ({ page }) => {
  await withRecogniser(page, 'available', false);
  await withText(page);
  await dictate(page).click();
  await expect(page.getByText('Notes can’t use the microphone')).toBeVisible();
  await page.getByRole('button', { name: 'Close' }).click();
  await expect(dictate(page)).toBeVisible();
  await expect(editor(page)).toContainText('We need');
});

test('the first time, Chrome fetches the language once', async ({ page }) => {
  await withRecogniser(page, 'downloadable');
  await withText(page);
  await listening(page);
  expect((await voice(page)).installed).toBe(1);
});

test('a browser that would send the sound away shows no microphone', async ({ page }) => {
  await withRecogniser(page, 'unavailable');
  await withText(page);
  await expect(page.getByRole('button', { name: 'Text styles' })).toBeVisible();
  await expect.poll(async () => (await voice(page)).asked?.processLocally).toBe(true);
  await expect(dictate(page)).toHaveCount(0);
});

test('leaving the note stops the microphone and keeps the words', async ({ page }) => {
  await withRecogniser(page);
  await withText(page);
  await listening(page);
  await say(page, 'some milk.');
  await page.getByRole('button', { name: 'New note', exact: true }).first().click();
  await expect.poll(async () => (await voice(page)).micOff).toBeGreaterThan(0);
  await expect(row(page, 'Shopping')).toContainText('We need some milk.');
});
