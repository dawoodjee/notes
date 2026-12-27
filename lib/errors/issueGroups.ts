/**
 * Settings > Advanced > Issues, sorted by kind. The kind is read from the key
 * each issue is already stored under (issueLog.ts), so nothing stored changes.
 */
const KINDS: [title: string, keys: string[]][] = [
  ['Sync', ['offline', 'sync', 'upload', 'endpoints']],
  ['Account', ['account', 'sign-out', 'device-link', 'token', 'erase', 'share-code']],
  [
    'Security',
    ['unlock', 'lock', 'lock-settings', 'passcode', 'vault', 'vault-reset', 'security-read', 'new-recovery-code',
      'recovery-confirm', 'apps-access', 'api-gate-watch', 'hide-from-apps', 'skills-visibility'],
  ],
  [
    'Editor',
    ['save-note', 'editor-title', 'replace', 'undo-load', 'undo-save', 'format-use', 'last-hue', 'open-link',
      'clipboard', 'writing', 'draw-note'],
  ],
];
const OTHER = 'Other';

function kindOf(key: string): string {
  // A bare note id: a note the server wouldn't take (connector.ts).
  if (!key.startsWith('app:')) return 'Sync';
  const name = key.slice('app:'.length);
  return KINDS.find(([, keys]) => keys.includes(name))?.[0] ?? OTHER;
}

export function groupIssues<T extends { note_id: string }>(issues: T[]): { title: string; issues: T[] }[] {
  return [...KINDS.map(([title]) => title), OTHER]
    .map((title) => ({ title, issues: issues.filter((issue) => kindOf(issue.note_id) === title) }))
    .filter((group) => group.issues.length > 0);
}
