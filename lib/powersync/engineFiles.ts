/**
 * What the database's worker loads, for the storage openDatabase.web.ts picks.
 * The names change when @powersync/web is updated and `npm run
 * powersync:assets` is run; tests/engineDownload.test.ts says so.
 */
export const ENGINE_FILES = [
  'worker.js',
  'mc-wa-sqlite-DDFgWP93.js',
  'OPFSCoopSyncVFS-BgTiWPfa.js',
  'FacadeVFS-d1ZDvud7.js',
  'assets/mc-wa-sqlite-DoDpgFfE.wasm',
];
