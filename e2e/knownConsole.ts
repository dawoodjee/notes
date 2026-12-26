/**
 * Console messages the app already makes, so that only NEW ones fail a test.
 * Iteration 5, Stage 2 ("a clean browser console") empties this list. Take a
 * line out when its cause is fixed; don't add one to make a test pass.
 *
 * The code box (react-native-otp-entry) warns about `useNativeDriver` from its
 * blinking line. Only the two tests that open it allow that, so our own code can't.
 */
export const KNOWN_CONSOLE: RegExp[] = [
  // Safari's engine now and then refuses the storage once, and the database's
  // own retry a second later works. A second failed attempt isn't excused.
  /Attempt 1 of 3 to open database failed.*UnknownError: The operation failed for an unknown transient reason/,
];
