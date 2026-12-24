/**
 * Console messages the app already makes, so that only NEW ones fail a test.
 * Iteration 5, Stage 2 ("a clean browser console") empties this list. Take a
 * line out when its cause is fixed; don't add one to make a test pass.
 */
export const KNOWN_CONSOLE: RegExp[] = [
  /`useNativeDriver` is not supported because the native animated module is missing/,
  // Safari's engine now and then refuses the storage once, and the database's
  // own retry a second later works. A second failed attempt isn't excused.
  /Attempt 1 of 3 to open database failed.*UnknownError: The operation failed for an unknown transient reason/,
  /\[Reanimated\] useAnimatedKeyboard is not available on web yet/,
];
