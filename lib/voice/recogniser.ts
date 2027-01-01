import type { Recogniser } from './ears';

/** Without a platform of its own (tests, Expo Go): nothing listens. */
export const recogniser: Recogniser = {
  readiness: async () => 'no',
  download: async () => {},
  listen: async () => {
    throw new Error('No recogniser here');
  },
};
