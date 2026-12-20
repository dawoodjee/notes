/**
 * The letters on the account badge. The name first ("Ada Lovelace" is AL), then
 * the username ("quiet_comet" is QC), and the email only for an account that has
 * neither yet: someone who left their name out shouldn't find their address on
 * the badge.
 */
export function getInitials(
  fullName: string | null | undefined,
  username: string | null | undefined,
  email: string | null | undefined
): string {
  for (const name of [fullName, username]) {
    const parts = (name ?? '').split(/[\s_]+/).filter(Boolean);
    if (parts.length === 0) continue;
    const last = parts.length > 1 ? parts[parts.length - 1][0] : '';
    return (parts[0][0] + last).toUpperCase();
  }
  return (email ?? '').split('@')[0].slice(0, 2).toUpperCase() || '?';
}
