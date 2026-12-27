import { describe, it, expect } from './harness';
import { tidy } from '../lib/voice/tidy';

/** "kind: text" per line, "p" left out. */
const said = (...heard: string[]) =>
  tidy(heard).map((l) => (l.kind === 'p' ? l.text : `${l.kind}: ${l.text}`));

describe('tidy: what goes', () => {
  it('fillers go, with the commas around them', () => {
    expect(said('Um, so I, uh, called the dentist.')).toEqual(['So I called the dentist.']);
    expect(said('we need erm two chairs')).toEqual(['We need two chairs']);
  });
  it('a small word said twice is said once', () => {
    expect(said('put the the keys on on the table')).toEqual(['Put the keys on the table']);
    expect(said('I, I think it works')).toEqual(['I think it works']);
  });
  it('words that mean something said twice stay', () => {
    for (const s of ['He had had enough.', 'I know that that works.', 'It was very very good.', 'Bye bye.']) expect(said(s)).toEqual([s]);
  });
  it('"scratch that" takes back the last sentence, however it was punctuated', () => {
    expect(said('buy milk, scratch that, buy bread')).toEqual(['Buy bread']);
    expect(said('Buy milk. Scratch that. Buy bread.')).toEqual(['Buy bread.']);
    expect(said('Call Sam. Buy milk. Scratch that, buy bread.')).toEqual(['Call Sam. Buy bread.']);
    expect(said('call Sam', 'buy milk scratch that buy bread')).toEqual(['Call Sam buy bread']);
  });
  it('"scratch that" with nothing after it', () => {
    expect(said('buy milk scratch that')).toEqual([]);
  });
});

describe('tidy: lines and lists', () => {
  it('new line and new paragraph', () => {
    expect(said('call Sam new line call Kim')).toEqual(['Call Sam', 'Call Kim']);
    expect(said('Call Sam. New paragraph. Call Kim.')).toEqual(['Call Sam.', '', 'Call Kim.']);
  });
  it('a heading ends with its sentence', () => {
    expect(said('Heading shopping. We need a few things.')).toEqual(['h1: Shopping', 'We need a few things.']);
    expect(said('heading shopping new line we need things')).toEqual(['h1: Shopping', 'We need things']);
  });
  it('lists of each kind', () => {
    expect(said('bullet milk, next bread, next eggs')).toEqual(['ul: Milk', 'ul: Bread', 'ul: Eggs']);
    expect(said('Bullet point milk. Next, bread. Bullet eggs.')).toEqual(['ul: Milk', 'ul: Bread', 'ul: Eggs']);
    expect(said('checklist pack bags next book taxi')).toEqual(['checkbox: Pack bags', 'checkbox: Book taxi']);
    expect(said('Numbered list. Boil water. Next, add rice.')).toEqual(['ol: Boil water', 'ol: Add rice']);
  });
  it('a list ends when asked', () => {
    expect(said('bullet milk next bread end list that is all')).toEqual(['ul: Milk', 'ul: Bread', 'That is all']);
    expect(said('bullet milk new paragraph that is all')).toEqual(['ul: Milk', 'That is all']);
  });
  it('"next" inside an item can mean something', () => {
    expect(said('bullet call Sam next week next book the taxi')).toEqual(['ul: Call Sam next week', 'ul: Book the taxi']);
  });
});

describe('tidy: what must stay exactly as said', () => {
  const same = [
    'I like it, you know, as well as the other one.',
    'We launched a new line of shoes.',
    'She drew the new line on the map.',
    'We are heading home.',
    'Heading to the shops now.',
    'He bit the bullet and paid.',
    'My checklist is on the fridge.',
    'What is next?',
    'Next week I am away.',
    'He could scratch that itch.',
    'The ER was busy.',
    'Version 2.0 costs 3.50 today.',
  ];
  for (const s of same) it(s, () => expect(said(s)).toEqual([s]));
});

describe('tidy: other languages and empty speech', () => {
  it('only spaces are tidied', () => {
    expect(tidy(['um haus  heading', 'neu'], 'de-DE').map((l) => l.text)).toEqual(['um haus heading neu']);
  });
  it('nothing said is nothing', () => {
    expect(said('')).toEqual([]);
    expect(said('um')).toEqual([]);
  });
});
