/**
 * The pull-down easter egg (Stage 9, Adam): pull the note list down far enough
 * on a phone and one of these appears. Nothing syncs; it is just a pause.
 *
 * In the spirit of zen and Buddhist teaching, written plainly for this app.
 * The attributed ones are paraphrases of anonymous traditional sayings or of
 * the Dhammapada (c. 3rd century BCE), never a modern translation's wording.
 * One line each, short enough to read in the second a pull lasts.
 */
export type Saying = { text: string; from?: string };

const DHAMMAPADA = 'after the Dhammapada';
const ZEN = 'zen saying';

export const SAYINGS: readonly Saying[] = [
  { text: 'Chop wood, carry water.', from: ZEN },
  { text: 'When hungry, eat. When tired, sleep.', from: ZEN },
  { text: 'When you sit, just sit. When you walk, just walk.', from: ZEN },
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
  { text: 'Fall down seven times, stand up eight.', from: ZEN },
  { text: 'No snowflake falls in the wrong place.', from: ZEN },
  { text: 'Empty your cup so it can be filled.', from: ZEN },
  { text: 'Sit quietly. Spring comes; the grass grows.', from: ZEN },
  { text: 'Every day is a good day.', from: ZEN },
  { text: 'The mountain was there before it had a name.' },
  { text: 'This breath is enough to begin with.' },
  { text: 'Nothing needs to be finished right now.' },
  { text: 'The note can wait. So can you.' },
  { text: 'Be where your feet are.' },
  { text: 'A cluttered desk, a clear sky.' },
  { text: 'You are allowed to put it down.' },
  { text: 'The kettle boils when it boils.' },
  { text: 'Write it down, then let it rest.' },
  { text: 'One thing at a time is still a lot.' },
  { text: 'Slow is also a speed.' },
  { text: 'The river does not hurry, and still arrives.' },
  { text: 'Notice the pause between thoughts.' },
  { text: 'Even the moon is only half lit, always.' },
  { text: 'What you resist, you carry.' },
  { text: 'Let the list be a list, not a weight.' },
  { text: 'Rest is part of the work.' },
  { text: 'A small step is still a step.' },
  { text: 'The present moment has no to-do list.' },
  { text: 'Clouds pass. The sky stays.' },
  { text: 'Breathe in. That was the whole task.' },
  { text: 'Not knowing is a fine place to start.' },
  { text: 'You have already arrived.' },
  { text: 'An empty page is not a problem to solve.' },
  { text: 'Tea first. Then everything else.' },
  { text: 'The bell sounds; return to now.' },
  { text: 'Wherever you go, the sky comes too.' },
  { text: 'Leaves fall without being told.' },
  { text: 'A quiet mind hears more.' },
  { text: 'Hold your plans the way you hold a bird.' },
  { text: 'Nothing is permanent, not even this worry.' },
  { text: 'The path is made by walking.' },
  { text: 'Kindness to yourself counts too.' },
  { text: 'Sweep the floor; the floor is enough.' },
  { text: 'The wave is never apart from the ocean.' },
  { text: 'Simplicity is not less; it is clearer.' },
  { text: 'Gentle effort, every day.' },
  { text: 'Look up. The sky has been there all along.' },
  { text: 'Thoughts are visitors. You need not feed them all.' },
  { text: 'Even a long road is walked one breath at a time.' },
  { text: 'The lotus grows from the mud, not despite it.' },
  { text: 'Water takes the shape of what holds it.' },
  { text: 'Listen to the silence between the notes.' },
  { text: 'What is here now is enough to work with.' },
  { text: 'You need not remember everything. Notes do that.' },
  { text: 'Let today be a single, ordinary day.' },
  { text: 'Unclench your jaw. Lower your shoulders.' },
  { text: 'A full mind and a mindful one are different things.' },
  { text: 'The mountain does not try to be tall.' },
  { text: 'Peace is not somewhere else.' },
  { text: 'Wash the bowl. Then rest.', from: ZEN },
  { text: 'The wise shape themselves, as carpenters shape wood.', from: DHAMMAPADA },
  { text: 'A single lamp can light a thousand more.' },
  { text: 'There is no hurry in the garden.' },
  { text: 'Begin from here; there is nowhere else to begin.' },
  { text: 'Each moment is a fresh page.' },
  { text: 'Be soft with the part of you that is tired.' },
  { text: 'The stone in the stream is smoothed by staying.' },
  { text: 'Let the noise settle like silt in a glass.' },
  { text: 'Enough is a feast.' },
  { text: 'A clear thought is worth a hundred busy ones.' },
  { text: 'Even the busiest day has a quiet centre.' },
  { text: 'Pick one thing. Do it gently.' },
  { text: 'You are not behind. You are here.' },
  { text: 'The wind does not keep the leaf it carries.' },
  { text: 'Just this.', from: ZEN },
  { text: 'Not two.', from: ZEN },
  { text: 'Walk slowly enough to notice the ground.' },
  { text: 'Plant the seed; the season does the rest.' },
  { text: 'An open hand holds more than a fist.' },
  { text: 'Breathe out the day.' },
  { text: 'The busy mind is just weather.' },
  { text: 'Calm is a skill, practised a little at a time.' },
  { text: 'Look closely: this ordinary moment is rare.' },
  { text: 'Every moment can be a teacher.' },
  { text: 'Let the silence say the rest.' },
  { text: 'Be still, and let the dust settle.' },
  { text: 'A cup of tea, a blank page, a full breath.' },
  { text: 'You can begin again at any moment.' },
  { text: 'There is nowhere you need to be but here.' },
  { text: 'The day is long enough for what matters.' },
  { text: 'Thank you for pausing.' },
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

export function formatSaying(saying: Saying): string {
  return saying.from ? `${saying.text} — ${saying.from}` : saying.text;
}
