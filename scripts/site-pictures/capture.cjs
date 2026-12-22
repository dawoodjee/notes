/**
 * Takes the app pictures for notes.casa: desktop and phone, light and dark,
 * plus the share image. See README.md beside this file.
 *
 *   node scripts/site-pictures/capture.cjs <output folder> [app address]
 *
 * It drives a throwaway Chrome profile, signed out, so no real note, account
 * or browser setting is involved. The made-up notes in notes/ are imported
 * through the app's own Import screen.
 */
const fs = require('fs');
const os = require('os');
const path = require('path');
const { createRequire } = require('module');

const OUT = path.resolve(process.argv[2] ?? '.');
const APP = process.argv[3] ?? 'http://localhost:8102/';
const CHROME = process.env.CHROME ?? '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
// puppeteer-core is not one of the app's dependencies: PUPPETEER_FROM names a
// folder it was installed into (README.md).
const puppeteer = createRequire(path.join(process.env.PUPPETEER_FROM ?? __dirname, 'x.js'))('puppeteer-core');
const { zipSync, strToU8 } = require('fflate');

const HOUR = 3600e3;
const DAY = 24 * HOUR;
/** Newest last: how long ago each note was written. Spread over the list's date groups. */
const NOTES = [
  ['Home/Gift ideas', 5 * DAY + 3 * HOUR],
  ['Home/Books to read next', 4 * DAY + 1 * HOUR],
  ['Home/Balcony garden', 3 * DAY + 6 * HOUR],
  ['Recipes/Sunday pancakes', DAY + 5 * HOUR],
  ['Work/Talk outline', DAY + 2 * HOUR],
  ['Travel/Weekend away', 1.3 * HOUR],
  ['Travel/Lisbon in spring', 0],
];
/** Import drops empty lines (Markdown's own rule), so they are typed in, one
 *  after each of these lines. A list needs a second Enter, to end the list. */
const GAPS = {
  'Weekend away': [['Two nights by', 1], ['Pack the good', 2], ['Find the', 2]],
  'Lisbon in spring': [['Four days', 1], ['That tiny place', 2], ["Maya's tile", 2]],
};

/** The pictures are always taken at 9:41, whatever the time really is. */
const CLOCK_BEHIND = Date.now() - new Date().setHours(9, 41, 0, 0);
const FOLDERS = [...new Set(NOTES.map(([note]) => note.split('/')[0]))];

const wait = (ms) => new Promise((r) => setTimeout(r, ms));

async function main() {
  fs.mkdirSync(OUT, { recursive: true });
  const work = fs.mkdtempSync(path.join(os.tmpdir(), 'site-pictures-'));
  const browser = await puppeteer.launch({
    executablePath: CHROME, headless: true, userDataDir: path.join(work, 'profile'),
  });
  try {
    const page = await browser.newPage();
    page.on('pageerror', (e) => console.log('page error:', e.message));
    // The page's clock runs `ago` behind the real one, so a note can be
    // "written" yesterday. localStorage keeps it across reloads.
    await page.evaluateOnNewDocument(() => {
      const RealDate = Date;
      const now = () => RealDate.now() - Number(localStorage.getItem('pictures-ago') ?? 0);
      window.Date = new Proxy(RealDate, {
        construct: (T, args) => (args.length ? new T(...args) : new T(now())),
        apply: () => new RealDate(now()).toString(),
        get: (T, key) => (key === 'now' ? now : Reflect.get(T, key)),
      });
    });

    const setAgo = (ms) => page.evaluate((v) => localStorage.setItem('pictures-ago', String(v)), CLOCK_BEHIND + ms);
    const size = (width, height) => page.setViewport({ width, height, deviceScaleFactor: 2, hasTouch: false });
    const open = async () => {
      await page.goto(APP, { waitUntil: 'load', timeout: 60000 });
      await page.waitForFunction(() => document.querySelector('[aria-label="More options"], [aria-label="Back to list"]'), { timeout: 60000 });
      await wait(1200);
    };
    /** Click the last visible element with this label (by its start) or exact text. */
    const click = async (what) => {
      const handle = await page.evaluateHandle((t) => {
        const seen = [...document.querySelectorAll('*')].filter((e) => e.getBoundingClientRect().width
          && ((e.getAttribute('aria-label') ?? '').startsWith(t) || (!e.children.length && e.textContent.trim() === t)));
        return seen[seen.length - 1];
      }, what);
      const el = handle.asElement();
      if (!el) throw new Error(`nothing on screen called "${what}"`);
      await el.click();
      await wait(600);
    };

    await size(1280, 740);
    await open();
    for (const step of ['More options', 'Settings', 'Data', 'Import']) await click(step);
    for (const [note, ago] of NOTES) {
      const zip = path.join(work, `${note.split('/')[1]}.zip`);
      // Every folder goes in every zip: a zip with a single folder in it is
      // treated as a wrapper, and its notes land outside any folder.
      const files = Object.fromEntries(FOLDERS.map((f) => [`${f}/`, new Uint8Array()]));
      files[`${note}.md`] = strToU8(fs.readFileSync(path.join(__dirname, 'notes', `${note}.md`), 'utf8'));
      fs.writeFileSync(zip, zipSync(files));
      await setAgo(ago);
      const [chooser] = await Promise.all([page.waitForFileChooser({ timeout: 8000 }), click('Choose a .zip…')]);
      await chooser.accept([zip]);
      await wait(1200);
    }
    for (const [note, ago] of NOTES) {
      const title = note.split('/')[1];
      if (GAPS[title]) {
        await setAgo(ago);
        await open();
        await click(title);
        await wait(800);
        for (const [line, enters] of GAPS[title]) {
          // A real click at the end of the line, so the editor places its own caret.
          const at = await lineEnd(page, line);
          await page.mouse.click(at.x, at.y);
          await page.keyboard.press('End');
          for (let i = 0; i < enters; i++) await page.keyboard.press('Enter');
          await wait(200);
        }
        await wait(1500); // the editor saves shortly after typing stops
      }
    }
    await setAgo(0);

    for (const mode of ['light', 'dark']) {
      await page.emulateMediaFeatures([{ name: 'prefers-color-scheme', value: mode }]);

      await size(1280, 740);
      await open();
      await click('Show folders').catch(() => {}); // already showing after the first time
      await click('Lisbon in spring');
      // The caret decides which format buttons are lit or greyed: in plain
      // text, none are.
      const plain = await lineEnd(page, 'Four days');
      await page.mouse.click(plain.x, plain.y);
      await settle(page, wait);
      await page.screenshot({ path: path.join(OUT, `desktop-${mode}.png`) });

      await size(390, 844);
      await open();
      await click('Back to list').catch(() => {});
      await click('Weekend away');
      await wait(800);
      // On web the format bar comes up with a selection: drag across the bold words.
      const words = await page.evaluate(() => {
        const bold = [...document.querySelectorAll('[contenteditable="true"] :is(b, strong)')]
          .find((e) => e.textContent === 'old mill');
        const { left, right, top, height } = bold.getBoundingClientRect();
        return { left, right, y: top + height / 2 };
      });
      await page.mouse.move(words.left + 1, words.y);
      await page.mouse.down();
      await page.mouse.move(words.right, words.y, { steps: 6 });
      await page.mouse.up();
      await page.mouse.move(370, 640);
      await wait(900);
      await page.screenshot({ path: path.join(OUT, `phone-${mode}.png`) });
      console.log(mode, 'done');
    }

    await page.emulateMediaFeatures([]);
    await page.setViewport({ width: 1200, height: 630, deviceScaleFactor: 1 });
    const share = fs.readFileSync(path.join(__dirname, 'share.html'), 'utf8')
      .replace('SMILE', asData(path.join(__dirname, '../../assets/images/smile-dark.png')))
      .replace('PICTURE', asData(path.join(OUT, 'desktop-dark.png')));
    await page.goto('about:blank');
    await page.setContent(share, { waitUntil: 'load' });
    await page.screenshot({ path: path.join(OUT, 'share.png') });
  } finally {
    await browser.close();
    fs.rmSync(work, { recursive: true, force: true });
  }
}

/** Where the line starting with these words ends, in the open note. */
const lineEnd = (page, words) => page.evaluate((start) => {
  const editor = document.querySelector('[contenteditable="true"]');
  const block = [...editor.querySelectorAll('p, li')].filter((e) => e.textContent.trim().startsWith(start)).pop();
  const range = document.createRange();
  range.selectNodeContents(block);
  const r = [...range.getClientRects()].pop();
  return { x: r.right - 1, y: r.top + r.height / 2 };
}, words);

/** No blinking cursor and no hover colour in a picture. */
async function settle(page, pause) {
  await page.evaluate(() => document.activeElement?.blur());
  const { width, height } = page.viewport();
  await page.mouse.move(width - 20, height - 120);
  await pause(800);
}

const asData = (file) => `data:image/png;base64,${fs.readFileSync(file).toString('base64')}`;

main().catch((e) => { console.error(e); process.exit(1); });
