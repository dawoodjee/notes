/**
 * Random usernames for anonymous accounts: an adjective and a noun, such as
 * `quiet_comet`. Every pair has to pass the username rules in the database
 * (3 to 20 characters, a-z and single underscores), which the test checks, so
 * keep each word to 9 letters or fewer.
 */
export const FIRST = [
  'amber', 'arctic', 'astral', 'binary', 'blue', 'bold', 'brave', 'bright',
  'cobalt', 'copper', 'cosmic', 'crimson', 'crystal', 'dusky', 'electric',
  'ember', 'fabled', 'frosty', 'gentle', 'golden', 'hidden', 'indigo', 'ivory',
  'jade', 'lucid', 'lunar', 'mellow', 'midnight', 'misty', 'mossy', 'neon',
  'nimble', 'northern', 'opal', 'polar', 'quiet', 'restless', 'roaming',
  'rustic', 'scarlet', 'secret', 'shadow', 'silent', 'silver', 'solar',
  'stellar', 'still', 'sunlit', 'swift', 'tidal', 'twilight', 'velvet',
  'violet', 'wandering', 'wild', 'winter', 'zen',
] as const;

export const SECOND = [
  'anchor', 'atlas', 'aurora', 'badger', 'beacon', 'canyon', 'cedar', 'cipher',
  'comet', 'compass', 'coral', 'crane', 'delta', 'drifter', 'echo', 'eclipse',
  'falcon', 'fern', 'fjord', 'fox', 'glacier', 'harbour', 'hawk', 'heron',
  'horizon', 'ibis', 'juniper', 'kestrel', 'lantern', 'lynx', 'maple',
  'meadow', 'meteor', 'nebula', 'nomad', 'oracle', 'orbit', 'otter', 'owl',
  'panther', 'phoenix', 'pilot', 'quasar', 'raven', 'reef', 'river', 'saffron',
  'satellite', 'signal', 'sparrow', 'summit', 'thunder', 'tiger',
  'voyager', 'willow', 'wolf', 'zephyr',
] as const;

const pick = <T>(words: readonly T[], random: () => number): T =>
  words[Math.floor(random() * words.length)];

export function randomName(random: () => number = Math.random): string {
  return `${pick(FIRST, random)}_${pick(SECOND, random)}`;
}
