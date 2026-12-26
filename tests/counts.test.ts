import { describe, expect, it } from './harness';
import { featureOfTool } from '../lib/counts/toolFeature';
import {
  FEATURES,
  addTime,
  cardFor,
  choose,
  due,
  firstOpening,
  markSent,
  markUsed,
  messageFor,
  opened,
  readDiary,
  secondsToCount,
  thisWeekHere,
  weekOf,
  whatThisBuildDoes,
  type Diary,
} from '../lib/counts/diary';

const at = (iso: string) => new Date(iso.length === 10 ? `${iso}T12:00:00Z` : iso);
const FACTS = { on: 'ios', version: '0.5.0', sync: false, notes: 3 } as const;

/** Said yes on Wednesday 6 January 2027, in the week they started. */
const joined = () => choose(firstOpening(at('2027-01-06'), false), 'yes', at('2027-01-06'));
/** Opens the app that day and sends if it is time to. Returns what went out. */
function visit(diary: Diary, day: string, facts: Parameters<typeof messageFor>[2] = FACTS) {
  let next = opened(diary, at(day));
  const message = due(next, at(day)) ? messageFor(next, at(day), facts) : null;
  if (message) next = markSent(next, at(day), message);
  return { diary: next, message };
}

describe('counts: weeks', () => {
  it('starts on Monday, in UTC', () => {
    expect(weekOf(at('2027-01-04'))).toBe('2027-01-04');
    expect(weekOf(at('2027-01-10T23:59:59Z'))).toBe('2027-01-04');
    expect(weekOf(at('2027-01-11T00:00:00Z'))).toBe('2027-01-11');
  });
  it('crosses the end of the year', () => {
    expect(weekOf(at('2027-01-01'))).toBe('2026-12-28');
  });
});

describe('counts: nothing without a yes', () => {
  it('is never due before a yes, or after a no', () => {
    const fresh = firstOpening(at('2027-01-06'), false);
    expect(due(fresh, at('2027-02-06'))).toBe(false);
    expect(due(choose(fresh, 'no', at('2027-01-06')), at('2027-02-06'))).toBe(false);
  });
  it('keeps no time, days or features before a yes', () => {
    const day = at('2027-01-06');
    const fresh = firstOpening(day, false);
    expect(markUsed(addTime(opened(fresh, day), day, 600), day, 'search')).toEqual(fresh);
  });
  it('a no keeps only the no', () => {
    const { diary } = visit(joined(), '2027-01-06');
    expect(choose(diary, 'no', at('2027-01-07'))).toEqual({ v: 1, choice: 'no' });
  });
  it('a yes after a no joins later, not as new', () => {
    const no = choose(joined(), 'no', at('2027-01-06'));
    const { message } = visit(choose(no, 'yes', at('2027-01-06')), '2027-01-06');
    expect(message?.started).toBe('joined later');
  });
});

describe('counts: one message a week', () => {
  it('the day of the yes is a day of use', () => {
    const day = at('2027-01-06');
    const sent = markSent(joined(), day, messageFor(joined(), day, FACTS));
    expect(visit(sent, '2027-01-11').message?.last_week?.days).toBe('1');
  });
  it('sends on the first opening of a week only', () => {
    let { diary, message } = visit(joined(), '2027-01-06');
    expect(message === null).toBe(false);
    ({ diary, message } = visit(diary, '2027-01-07'));
    expect(message).toBe(null);
    ({ diary, message } = visit(diary, '2027-01-11'));
    expect(message === null).toBe(false);
  });
  it('tries again at the next opening when it did not arrive', () => {
    const diary = opened(joined(), at('2027-01-06'));
    expect(due(diary, at('2027-01-06'))).toBe(true);
    expect(due(opened(diary, at('2027-01-07')), at('2027-01-07'))).toBe(true);
  });
  it('a clock set back a little sends nothing extra; one far ahead does not silence it', () => {
    const { diary } = visit(joined(), '2027-01-13');
    expect(due(diary, at('2027-01-06'))).toBe(false);
    const { diary: wrong } = visit(joined(), '2031-01-13');
    expect(due(wrong, at('2027-01-13'))).toBe(true);
  });
});

describe('counts: how long ago it started', () => {
  const later = (day: string) => visit(visit(joined(), '2027-01-06').diary, day).message?.started;
  it('says only the weeks we ask about', () => {
    expect(visit(joined(), '2027-01-06').message?.started).toBe('this week');
    expect(later('2027-01-11')).toBe('1 week ago');
    expect(later('2027-01-18')).toBe('another week');
    expect(later('2027-02-01')).toBe('4 weeks ago');
    expect(later('2027-03-01')).toBe('8 weeks ago');
    expect(later('2027-03-29')).toBe('12 weeks ago');
    expect(later('2028-03-29')).toBe('another week');
  });
  it('someone who was already here joins later', () => {
    const old = choose(firstOpening(at('2027-01-06'), true), 'yes', at('2027-01-06'));
    expect(visit(old, '2027-01-06').message?.started).toBe('joined later');
  });
  it('so does a yes in a later week: they had already stayed', () => {
    const late = choose(firstOpening(at('2027-01-06'), false), 'yes', at('2027-01-12'));
    expect(visit(late, '2027-01-12').message?.started).toBe('joined later');
  });
  it('and a device whose first message never arrived in time', () => {
    // Otherwise it would be among those who came back, but not those who started.
    const offline = opened(joined(), at('2027-01-06'));
    expect(visit(offline, '2027-01-11').message?.started).toBe('joined later');
  });
});

describe('counts: the message', () => {
  it('has these fields and no others', () => {
    let { diary } = visit(joined(), '2027-01-06');
    diary = markUsed(diary, at('2027-01-06'), 'search');
    const { message } = visit(diary, '2027-01-11');
    // A new field changes what people agreed to: the privacy page, Settings and
    // the card's words have to change first.
    expect(message).toEqual({
      on: 'ios',
      version: '0.5.0',
      sync: false,
      started: '1 week ago',
      first_this_month: false,
      back_after_a_break: false,
      notes: '1-4',
      last_week: { days: '1', time: 'under 5 min', used: ['search'] },
    });
  });
  it('the first one has no last week', () => {
    expect(visit(joined(), '2027-01-06').message?.last_week).toBe(null);
  });
  it('gives ranges, never figures', () => {
    const notes = (n: number) => visit(joined(), '2027-01-06', { ...FACTS, notes: n }).message?.notes;
    expect([0, 1, 4, 5, 19, 20, 99, 100, 5000].map(notes)).toEqual(
      ['0', '1-4', '1-4', '5-19', '5-19', '20-99', '20-99', '100+', '100+']
    );
    const time = (seconds: number) => {
      const diary = addTime(visit(joined(), '2027-01-06').diary, at('2027-01-06'), seconds);
      return visit(diary, '2027-01-11').message?.last_week?.time;
    };
    expect([0, 299, 300, 1799, 1800, 7199, 7200, 99999].map(time)).toEqual([
      'under 5 min', 'under 5 min', '5-30 min', '5-30 min', '30-120 min', '30-120 min', 'over 2 hours', 'over 2 hours',
    ]);
  });
  it('counts days, not openings', () => {
    const days = (list: string[]) => {
      let { diary } = visit(joined(), '2027-01-06');
      for (const day of list) diary = opened(opened(diary, at(day)), at(day));
      return visit(diary, '2027-01-18').message?.last_week?.days;
    };
    expect(days(['2027-01-11'])).toBe('1');
    expect(days(['2027-01-11', '2027-01-12', '2027-01-13'])).toBe('2-3');
    expect(days(['2027-01-11', '2027-01-12', '2027-01-13', '2027-01-14'])).toBe('4-5');
    expect(days(['11', '12', '13', '14', '15', '16', '17'].map((d) => `2027-01-${d}`))).toBe('6-7');
  });
  it('the first message of a month says so, by the month the week began in', () => {
    let { diary, message } = visit(joined(), '2027-01-06');
    expect(message?.first_this_month).toBe(true);
    ({ diary, message } = visit(diary, '2027-01-25'));
    expect(message?.first_this_month).toBe(false);
    ({ diary, message } = visit(diary, '2027-02-01'));
    expect(message?.first_this_month).toBe(true);
  });
  it('notices four whole weeks away', () => {
    const { diary } = visit(joined(), '2027-01-06');
    expect(visit(diary, '2027-02-01').message?.back_after_a_break).toBe(false);
    expect(visit(diary, '2027-02-08').message?.back_after_a_break).toBe(true);
  });
  it('lists features once, in a fixed order, and only known ones', () => {
    const day = at('2027-01-06');
    let { diary } = visit(joined(), '2027-01-06');
    for (const f of ['search', 'folders', 'search', 'my secret'] as any[]) diary = markUsed(diary, day, f);
    const used = visit(diary, '2027-01-11').message?.last_week?.used;
    expect(used).toEqual(FEATURES.filter((f) => f === 'search' || f === 'folders'));
  });
  it('does not repeat an old week after nothing happened since', () => {
    let { diary } = visit(joined(), '2027-01-06');
    ({ diary } = visit(diary, '2027-01-11'));
    const kept = JSON.stringify(diary);
    expect(kept.includes('2027-01-06')).toBe(false);
  });
});

describe('counts: what Settings shows', () => {
  it('is the message that went, word for word', () => {
    const { diary, message } = visit(joined(), '2027-01-06');
    expect(diary.last).toEqual(message);
  });
});

describe('counts: the card', () => {
  const shownOn = (days: string[], hasWritten = true) => {
    let diary = firstOpening(at('2027-01-01'), false);
    return days.filter((day) => {
      const card = cardFor(diary, at(day), hasWritten);
      diary = card.diary;
      return card.show;
    });
  };
  it('waits for a first note', () => {
    expect(shownOn(['2027-01-01', '2027-01-02'], false)).toEqual([]);
  });
  it('shows on three days, rests a month, and comes back', () => {
    const days = ['2027-01-01', '2027-01-01', '2027-01-05', '2027-01-09', '2027-01-10', '2027-01-30', '2027-01-31', '2027-02-02', '2027-02-05', '2027-02-06'];
    expect(shownOn(days)).toEqual([
      '2027-01-01', '2027-01-01', '2027-01-05', '2027-01-09', '2027-01-31', '2027-02-02', '2027-02-05',
    ]);
  });
  it('is gone for good after either choice', () => {
    for (const pick of ['yes', 'no'] as const) {
      const diary = choose(firstOpening(at('2027-01-01'), false), pick, at('2027-01-01'));
      expect(cardFor(diary, at('2027-01-01'), true).show).toBe(false);
      expect(cardFor(diary, at('2028-01-01'), true).show).toBe(false);
    }
  });
});

describe('counts: formatting buttons', () => {
  it('are counted as a kind, not one by one', () => {
    expect((['bulletList', 'dashedList', 'numberedList'] as const).map(featureOfTool)).toEqual(['lists', 'lists', 'lists']);
    expect(featureOfTool('checklist')).toBe('checklists');
    expect(featureOfTool('heading2')).toBe('headings');
    expect(featureOfTool('bold')).toBe(null);
  });
});

describe('counts: time in use', () => {
  it('counts only while in use, and never a long sleep', () => {
    expect(secondsToCount(0, 60_000, true)).toBe(60);
    expect(secondsToCount(0, 60_000, false)).toBe(0);
    expect(secondsToCount(0, 8 * 3600_000, true)).toBe(90);
    expect(secondsToCount(60_000, 0, true)).toBe(0);
  });
});

describe('counts: what was stored', () => {
  it('comes back as it was, and nonsense is treated as nothing', () => {
    const { diary } = visit(joined(), '2027-01-06');
    expect(readDiary(JSON.stringify(diary))).toEqual(diary);
    for (const bad of [null, '', '{', '[]', '{"v":2}', '{"v":1,"choice":"maybe"}']) expect(readDiary(bad)).toBe(null);
  });
});

describe('counts: this week on this device', () => {
  const day = at('2027-01-06');
  it('is exact, unlike the message', () => {
    let diary = markUsed(markUsed(addTime(joined(), day, 4_350), day, 'folders'), day, 'search');
    diary = opened(diary, at('2027-01-08'));
    expect(thisWeekHere(diary, at('2027-01-08'))).toEqual({
      days: '2 of 7',
      time: '1 h 12 min',
      used: 'Search, folders',
    });
  });
  it('starts again on Monday', () => {
    expect(thisWeekHere(addTime(joined(), day, 600), at('2027-01-11'))).toEqual({
      days: '0 of 7',
      time: 'Under a minute',
      used: 'Nothing yet',
    });
  });
  it('reads well for short and whole hours', () => {
    expect(thisWeekHere(addTime(joined(), day, 59), day)?.time).toBe('Under a minute');
    expect(thisWeekHere(addTime(joined(), day, 60), day)?.time).toBe('1 min');
    expect(thisWeekHere(addTime(joined(), day, 7_200), day)?.time).toBe('2 h');
  });
  it('has nothing to show without a yes', () => {
    expect(thisWeekHere(firstOpening(day, false), day)).toBe(null);
    expect(thisWeekHere(choose(joined(), 'no', day), day)).toBe(null);
  });
});

describe('which builds ask, and which ones send', () => {
  const url = 'https://example.test/count';
  it('a release asks and sends', () => {
    expect(whatThisBuildDoes(url, undefined)).toEqual({ asks: true, sendsTo: url });
  });
  it('a test build shows everything and sends nothing', () => {
    expect(whatThisBuildDoes(url, '1')).toEqual({ asks: true, sendsTo: null });
  });
  it('without an address, as in every self-hosted copy, nothing is asked', () => {
    expect(whatThisBuildDoes(undefined, undefined)).toEqual({ asks: false, sendsTo: null });
    expect(whatThisBuildDoes('', '1')).toEqual({ asks: false, sendsTo: null });
  });
});
