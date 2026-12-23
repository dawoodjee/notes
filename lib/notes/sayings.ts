/**
 * The pull-down easter egg (Stage 9, Adam): pull the note list down far enough
 * on a phone and one of these appears. Nothing syncs; it is just a pause.
 *
 * In the spirit of zen and Buddhist teaching, written plainly for this app.
 * The attributed ones are paraphrases of anonymous traditional sayings or of
 * the Dhammapada (c. 3rd century BCE), never a modern translation's wording.
 * Every one names its source, or says "unknown author" (Adam, 2026-12-23).
 * One line each, short enough to read in the second a pull lasts.
 */
export type Saying = { text: string; from: string };

const DHAMMAPADA = 'after the Dhammapada';
const ZEN = 'zen saying';
const UNKNOWN = 'unknown author';

export const SAYINGS: readonly Saying[] = [
  { text: 'Chop wood, carry water.', from: 'after Layman Pang' },
  { text: 'When hungry, eat. When tired, sleep.', from: ZEN },
  { text: 'When you sit, just sit. When you walk, just walk.', from: 'after Yunmen' },
  { text: 'The mind leads; all things follow it.', from: DHAMMAPADA },
  { text: 'Hatred is not ended by hatred, only by love.', from: DHAMMAPADA },
  { text: 'One word of peace beats a thousand empty ones.', from: DHAMMAPADA },
  { text: 'Drop by drop, the water pot fills.', from: DHAMMAPADA },
  { text: 'Craving gets into an untrained mind like rain.', from: DHAMMAPADA },
  { text: 'Conquer yourself, and that victory stays won.', from: DHAMMAPADA },
  { text: 'Health is the best gift; contentment, the richest.', from: DHAMMAPADA },
  { text: 'Like a deep lake, a quiet mind is clear and still.', from: DHAMMAPADA },
  { text: 'Let go of what is behind, ahead, and between.', from: DHAMMAPADA },
  { text: 'The finger pointing at the moon is not the moon.', from: ZEN },
  { text: 'Fall down seven times, stand up eight.', from: 'Japanese proverb' },
  { text: 'No snowflake falls in the wrong place.', from: ZEN },
  { text: 'Empty your cup so it can be filled.', from: ZEN },
  { text: 'Sit quietly. Spring comes; the grass grows.', from: ZEN },
  { text: 'Every day is a good day.', from: 'Yunmen' },
  { text: 'The mountain was there before it had a name.', from: UNKNOWN },
  { text: 'This breath is enough to begin with.', from: UNKNOWN },
  { text: 'Nothing needs to be finished right now.', from: UNKNOWN },
  { text: 'The note can wait. So can you.', from: UNKNOWN },
  { text: 'Be where your feet are.', from: UNKNOWN },
  { text: 'A cluttered desk, a clear sky.', from: UNKNOWN },
  { text: 'You are allowed to put it down.', from: UNKNOWN },
  { text: 'The kettle boils when it boils.', from: UNKNOWN },
  { text: 'Write it down, then let it rest.', from: UNKNOWN },
  { text: 'One thing at a time is still a lot.', from: UNKNOWN },
  { text: 'Slow is also a speed.', from: UNKNOWN },
  { text: 'The river does not hurry, and still arrives.', from: UNKNOWN },
  { text: 'Notice the pause between thoughts.', from: UNKNOWN },
  { text: 'Even the moon is only half lit, always.', from: UNKNOWN },
  { text: 'What you resist, you carry.', from: UNKNOWN },
  { text: 'Let the list be a list, not a weight.', from: UNKNOWN },
  { text: 'Rest is part of the work.', from: UNKNOWN },
  { text: 'A small step is still a step.', from: UNKNOWN },
  { text: 'The present moment has no to-do list.', from: UNKNOWN },
  { text: 'Clouds pass. The sky stays.', from: UNKNOWN },
  { text: 'Breathe in. That was the whole task.', from: UNKNOWN },
  { text: 'Not knowing is a fine place to start.', from: UNKNOWN },
  { text: 'You have already arrived.', from: UNKNOWN },
  { text: 'An empty page is not a problem to solve.', from: UNKNOWN },
  { text: 'Tea first. Then everything else.', from: UNKNOWN },
  { text: 'The bell sounds; return to now.', from: UNKNOWN },
  { text: 'Wherever you go, the sky comes too.', from: UNKNOWN },
  { text: 'Leaves fall without being told.', from: UNKNOWN },
  { text: 'A quiet mind hears more.', from: UNKNOWN },
  { text: 'Hold your plans the way you hold a bird.', from: UNKNOWN },
  { text: 'Nothing is permanent, not even this worry.', from: UNKNOWN },
  { text: 'The path is made by walking.', from: 'after Antonio Machado' },
  { text: 'Kindness to yourself counts too.', from: UNKNOWN },
  { text: 'Sweep the floor; the floor is enough.', from: UNKNOWN },
  { text: 'The wave is never apart from the ocean.', from: UNKNOWN },
  { text: 'Simplicity is not less; it is clearer.', from: UNKNOWN },
  { text: 'Gentle effort, every day.', from: UNKNOWN },
  { text: 'Look up. The sky has been there all along.', from: UNKNOWN },
  { text: 'Thoughts are visitors. You need not feed them all.', from: UNKNOWN },
  { text: 'Even a long road is walked one breath at a time.', from: UNKNOWN },
  { text: 'The lotus grows from the mud, not despite it.', from: UNKNOWN },
  { text: 'Water takes the shape of what holds it.', from: UNKNOWN },
  { text: 'Listen to the silence between the notes.', from: UNKNOWN },
  { text: 'What is here now is enough to work with.', from: UNKNOWN },
  { text: 'You need not remember everything. Notes do that.', from: UNKNOWN },
  { text: 'Let today be a single, ordinary day.', from: UNKNOWN },
  { text: 'Unclench your jaw. Lower your shoulders.', from: UNKNOWN },
  { text: 'A full mind and a mindful one are different things.', from: UNKNOWN },
  { text: 'The mountain does not try to be tall.', from: UNKNOWN },
  { text: 'Peace is not somewhere else.', from: UNKNOWN },
  { text: 'Wash the bowl. Then rest.', from: ZEN },
  { text: 'The wise shape themselves, as carpenters shape wood.', from: DHAMMAPADA },
  { text: 'A single lamp can light a thousand more.', from: 'after the Vimalakirti Sutra' },
  { text: 'There is no hurry in the garden.', from: UNKNOWN },
  { text: 'Begin from here; there is nowhere else to begin.', from: UNKNOWN },
  { text: 'Each moment is a fresh page.', from: UNKNOWN },
  { text: 'Be soft with the part of you that is tired.', from: UNKNOWN },
  { text: 'The stone in the stream is smoothed by staying.', from: UNKNOWN },
  { text: 'Let the noise settle like silt in a glass.', from: UNKNOWN },
  { text: 'Enough is a feast.', from: UNKNOWN },
  { text: 'A clear thought is worth a hundred busy ones.', from: UNKNOWN },
  { text: 'Even the busiest day has a quiet centre.', from: UNKNOWN },
  { text: 'Pick one thing. Do it gently.', from: UNKNOWN },
  { text: 'You are not behind. You are here.', from: UNKNOWN },
  { text: 'The wind does not keep the leaf it carries.', from: UNKNOWN },
  { text: 'Just this.', from: ZEN },
  { text: 'Not two.', from: ZEN },
  { text: 'Walk slowly enough to notice the ground.', from: UNKNOWN },
  { text: 'Plant the seed; the season does the rest.', from: UNKNOWN },
  { text: 'An open hand holds more than a fist.', from: UNKNOWN },
  { text: 'Breathe out the day.', from: UNKNOWN },
  { text: 'The busy mind is just weather.', from: UNKNOWN },
  { text: 'Calm is a skill, practised a little at a time.', from: UNKNOWN },
  { text: 'Look closely: this ordinary moment is rare.', from: UNKNOWN },
  { text: 'Every moment can be a teacher.', from: UNKNOWN },
  { text: 'Let the silence say the rest.', from: UNKNOWN },
  { text: 'Be still, and let the dust settle.', from: UNKNOWN },
  { text: 'A cup of tea, a blank page, a full breath.', from: UNKNOWN },
  { text: 'You can begin again at any moment.', from: UNKNOWN },
  { text: 'There is nowhere you need to be but here.', from: UNKNOWN },
  { text: 'The day is long enough for what matters.', from: UNKNOWN },
  { text: 'Thank you for pausing.', from: UNKNOWN },
];

/**
 * A random saying that is never the one just shown, so two pulls in a row
 * always feel like two different moments.
 */
export function nextSayingIndex(previous: number | null, random: () => number = Math.random): number {
  const count = SAYINGS.length;
  if (count <= 1) return 0;
  if (previous === null || previous < 0 || previous >= count) return Math.floor(random() * count) % count;
  // Pick among the others: shift past the previous one.
  const pick = Math.floor(random() * (count - 1)) % (count - 1);
  return pick >= previous ? pick + 1 : pick;
}

/** A Google search that should explain the saying. Sends nothing but its words. */
export function sayingSearchUrl(saying: Saying): string {
  const source = saying.from === UNKNOWN ? '' : ` ${saying.from.replace(/^after /, '')}`;
  return `https://www.google.com/search?q=${encodeURIComponent(`${saying.text}${source} meaning`)}`;
}

export function formatSaying(saying: Saying): string {
  return `${saying.text} — ${saying.from}`;
}
