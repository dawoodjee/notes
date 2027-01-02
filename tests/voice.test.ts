import { describe, it, expect } from './harness';
import { nothingHeard, hear } from '../lib/voice/heard';
import { insertSpoken } from '../lib/voice/insertSpoken';
import { tidy } from '../lib/voice/tidy';
import { voiceDock } from '../lib/voice/dock';
import { onDeviceOnly, realTrouble } from '../lib/voice/onDevice';
import { Dictation, voicePhase } from '../lib/voice/dictation';
import { recogniser } from '../lib/voice/recogniser';
import type { Ears } from '../lib/voice/ears';

describe('heard: guesses and final words', () => {
  const run = (...events: [string, boolean][]) =>
    events.reduce((h, [text, final]) => hear(h, text, final), nothingHeard);
  it('a guess is replaced by the next, and by the final words', () => {
    expect(run(['by', false], ['buy milk', false])).toEqual({ sure: [], guess: 'buy milk' });
    expect(run(['by', false], ['Buy milk.', true], ['and', false])).toEqual({ sure: ['Buy milk.'], guess: 'and' });
  });
  it('iPhone starts over after a pause without a final result: nothing is lost', () => {
    expect(run(['Buy milk and bread', false], ['Call', false])).toEqual({ sure: ['Buy milk and bread'], guess: 'Call' });
  });
  it('a guess that is only reworded is not a new start', () => {
    expect(run(['by milk and', false], ['Buy milk and bred', false]).sure).toEqual([]);
    expect(run(['ice cream', false], ['I scream', false]).sure).toEqual([]);
  });
  it('an error after ✓ or ✕ is only the recogniser closing', () => {
    // Google's recogniser answers a stop after silence with "client".
    expect(realTrouble('client', true)).toBe(null);
    expect(realTrouble('client', false)).toBe('failed');
    expect(realTrouble('no-speech', false)).toBe(null);
    expect(realTrouble('not-allowed', false)).toBe('not-allowed');
  });

  it('final words repeated by the recogniser count once', () => {
    expect(run(['Buy milk.', true], ['Buy milk.', false]).guess).toBe('');
    expect(run(['Buy milk.', true], ['Buy milk.', true]).sure).toEqual(['Buy milk.']);
  });
  it('one last guess with nothing final after it is kept', () => {
    expect(run(['Buy milk', false], ['', true])).toEqual({ sure: ['Buy milk'], guess: '' });
  });
});

describe('insertSpoken', () => {
  const doc = (inner: string) => `<html>\n${inner}\n</html>`;
  const put = (inner: string, text: string, at: number, spoken: [string, string][], to = at) => {
    const r = insertSpoken({ html: doc(inner), text, start: at, end: to }, spoken.map(([kind, t]) => ({ kind, text: t }) as any));
    return [r.html.replace(/^<html>\n|\n?<\/html>$/g, ''), r.caret] as const;
  };
  it('between words, with the spaces it needs', () => {
    expect(put('<p>Call Sam today</p>', 'Call Sam today', 8, [['p', 'And Kim']])).toEqual(['<p>Call Sam and Kim today</p>', 16]);
  });
  it('beside a divider, the words get a line of their own', () => {
    const note = '<p>a</p>\n<hr>\n<p>b</p>';
    const text = 'a\n\uFFFC\nb';
    expect(put(note, text, 3, [['p', 'Buy milk']])).toEqual(['<p>a</p>\n<hr>\n<p>Buy milk</p>\n<p>b</p>', 12]);
    expect(put(note, text, 2, [['p', 'Buy milk']])).toEqual(['<p>a</p>\n<p>Buy milk</p>\n<hr>\n<p>b</p>', 10]);
    expect(put(note, text, 1, [['p', 'Buy milk']])).toEqual(['<p>a Buy milk</p>\n<hr>\n<p>b</p>', 10]);
  });
  it('keeps dictated words and spaces outside a pill at either edge', () => {
    const card = '<a href="https://a.b/" data-notes-layout="pill"><b>Map</b>🚲</a>';
    const inner = `<p>x${card}y</p>`;
    expect(put(inner, 'xMap🚲y', 1, [['p', 'Sam']])).toEqual([`<p>x Sam ${card}y</p>`, 5]);
    expect(put(inner, 'xMap🚲y', 6, [['p', 'Sam']])).toEqual([`<p>x${card} Sam y</p>`, 10]);
  });
  it('a styled link elsewhere in the note is left alone', () => {
    const link = '<p><a href="https://a.b/" data-notes-layout="pill" data-notes-title="A &gt; B">A</a>, c</p>';
    expect(put(`<p>x</p>\n${link}`, 'x\nA, c', 1, [['p', 'Sam']])[0]).toBe(`<p>x Sam</p>\n${link}`);
  });
  it('after a full stop it keeps its capital, and names always do', () => {
    expect(put('<p>Done.</p>', 'Done.', 5, [['p', 'Call Sam.']])[0]).toBe('<p>Done. Call Sam.</p>');
    expect(put('<p>Call</p>', 'Call', 4, [['p', 'Sam']])[0]).toBe('<p>Call Sam</p>');
  });
  it('a capital we added ourselves goes again mid-sentence', () => {
    const r = insertSpoken({ html: doc('<p>Buy</p>'), text: 'Buy', start: 3, end: 3 }, tidy(['three eggs']));
    expect(r.html).toBe(doc('<p>Buy three eggs</p>'));
  });
  it('a cursor inside a word: the words go after it, never through it', () => {
    expect(put('<p>A few words</p>', 'A few words', 4, [['p', 'And more']])[0]).toBe('<p>A few and more words</p>');
  });
  it('takes the place of selected words', () => {
    expect(put('<p>Call Sam today</p>', 'Call Sam today', 5, [['p', 'Kim']], 8)[0]).toBe('<p>Call Kim today</p>');
    expect(put('<p>One two</p>\n<p>three four</p>', 'One two\nthree four', 4, [['p', 'And']], 13)[0]).toBe('<p>One and four</p>');
  });
  it('keeps the style of the words before it, but not their link', () => {
    expect(put('<p><b>Call</b></p>', 'Call', 4, [['p', 'Sam']])[0]).toBe('<p><b>Call Sam</b></p>');
    expect(put('<p><a href="https://x.test">Call</a></p>', 'Call', 4, [['p', 'Sam']])[0]).toBe('<p><a href="https://x.test">Call</a> Sam</p>');
  });
  it('a list starts on its own line, and takes over an empty one', () => {
    expect(put('<p>Shop</p>', 'Shop', 4, [['ul', 'Milk'], ['ul', 'Bread']])).toEqual(['<p>Shop</p>\n<ul>\n<li>Milk</li>\n<li>Bread</li>\n</ul>', 15]);
    expect(put('<p>Shop</p>\n<br>', 'Shop\n', 5, [['checkbox', 'Milk']])[0]).toBe('<p>Shop</p>\n<ul data-type="checkbox">\n<li>Milk</li>\n</ul>');
  });
  it('inside a list, a new line is a new item', () => {
    expect(put('<ul>\n<li>Milk</li>\n</ul>', 'Milk', 4, [['p', 'And eggs'], ['p', 'Bread']])[0]).toBe('<ul>\n<li>Milk and eggs</li>\n<li>Bread</li>\n</ul>');
  });
  it('words after the cursor follow the last line', () => {
    expect(put('<p>One two</p>', 'One two', 4, [['p', 'And three'], ['p', 'Four']])[0]).toBe('<p>One and three</p>\n<p>Four two</p>');
  });
  it('an empty title gets the first sentence, the rest goes under it', () => {
    expect(put('<h1></h1>', '', 0, [['p', 'Trip to Rome. We need 2.5 days. And a map.']])[0]).toBe('<h1>Trip to Rome</h1>\n<p>We need 2.5 days. And a map.</p>');
    expect(put('<h1>Trip</h1>', 'Trip', 4, [['p', 'To Rome'], ['p', 'Pack.']])[0]).toBe('<h1>Trip to Rome</h1>\n<p>Pack.</p>');
  });
  it('nothing said changes nothing', () => {
    expect(put('<p>One</p>', 'One', 3, [])).toEqual(['<p>One</p>', 3]);
  });
  it('a note it cannot read gets the words at its end, untouched otherwise', () => {
    const r = insertSpoken({ html: '<html>\n<table>x</table>\n</html>', text: 'x', start: 0, end: 0 }, [{ kind: 'p', text: 'A < b' }]);
    expect(r.html).toBe('<html>\n<table>x</table>\n<p>A &lt; b</p>\n</html>');
  });
  it('a guess is muted, and the same words unmuted are what gets saved', () => {
    const at = { html: doc('<p>Call</p>'), text: 'Call', start: 4, end: 4 };
    const r = insertSpoken(at, [{ kind: 'p', text: 'Sam and Kim' }], { sure: [{ kind: 'p', text: 'Sam and' }], colour: '#888888' });
    expect(r.html).toBe(doc('<p>Call Sam and Kim</p>'));
    expect(r.shown).toBe(doc('<p>Call Sam and<span style="color: #888888"> Kim</span></p>'));
  });
});

describe('voiceDock: the button in the corner', () => {
  const reading = { can: true, canWrite: true, listening: false, keyboardShown: false, barShown: false };
  it('is there while reading, before the note is ever touched', () => {
    expect(voiceDock(reading)).toBe('button');
  });
  it('goes away with the keyboard up, and never sits on the format bar', () => {
    expect(voiceDock({ ...reading, keyboardShown: true })).toBe(null);
    expect(voiceDock({ ...reading, barShown: true })).toBe(null);
  });
  it('listening stays on screen, whatever else opens', () => {
    expect(voiceDock({ ...reading, listening: true, keyboardShown: true, barShown: true })).toBe('listening');
  });
  it('a deleted note, or a device that would send the sound away, has none', () => {
    expect(voiceDock({ ...reading, canWrite: false })).toBe(null);
    expect(voiceDock({ ...reading, can: false })).toBe(null);
  });
});

describe('onDeviceOnly: sound never leaves', () => {
  it('iPhone: only when Apple says the language is on the device', () => {
    expect(onDeviceOnly({ os: 'ios', supportsOnDevice: true })).toBe(true);
    expect(onDeviceOnly({ os: 'ios', supportsOnDevice: false })).toBe(false);
  });
  it('Android: only 13 and newer, where the online one is never used instead', () => {
    expect(onDeviceOnly({ os: 'android', version: 33, supportsOnDevice: true })).toBe(true);
    expect(onDeviceOnly({ os: 'android', version: 32, supportsOnDevice: true })).toBe(false);
    expect(onDeviceOnly({ os: 'android', version: 34, supportsOnDevice: false })).toBe(false);
  });
});

describe('Dictation: leaving the app', () => {
  const place = { html: '<p>We need</p>', text: 'We need', start: 7, end: 7 };
  /** A recogniser that answers when told to, as after the microphone question. */
  function setUp() {
    let allow = () => {};
    const log: string[] = [];
    Object.assign(recogniser, {
      readiness: async () => 'ready',
      listen: (_lang: string, ears: Ears) =>
        new Promise((resolve) => {
          allow = () => resolve({ stop: () => ears.onEnd('done'), abort: () => log.push('microphone off') });
        }),
    });
    const page = { place: async () => place, show() {}, keep: () => log.push('kept'), putBack() {}, typedOver() {}, mutedColour: () => '#888' };
    const dictation = new Dictation(page);
    return { dictation, log, allow: () => allow() };
  }
  const settle = () => new Promise((r) => setTimeout(r, 5));

  it("Android's own microphone question is not leaving: it listens after yes", async () => {
    const { dictation, allow, log } = setUp();
    void dictation.start();
    await settle();
    dictation.away();
    allow();
    await settle();
    dictation.back();
    await settle();
    expect(voicePhase()).toBe('listening');
    expect(log.length).toBe(0);
    dictation.cancel();
  });
  it('really gone while it was starting: the microphone goes off', async () => {
    const { dictation, allow, log } = setUp();
    void dictation.start();
    await settle();
    dictation.away();
    allow();
    await new Promise((r) => setTimeout(r, 1100));
    expect(voicePhase()).toBe('off');
    expect(log).toEqual(['microphone off']);
  });
  it('leaving while it listens keeps the words', async () => {
    const { dictation, allow, log } = setUp();
    void dictation.start();
    await settle();
    allow();
    await settle();
    dictation.away();
    expect(voicePhase()).toBe('off');
    expect(log).toEqual(['microphone off', 'kept']);
  });
});
