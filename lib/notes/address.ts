/**
 * The address to use for a link, or null for one that must not be used.
 *
 * A link opens because somebody chose it, so their own router or home server is
 * fine. A `picture` loads by itself, so it has to be https on a public host: a
 * note must never make a browser call something on the reader's own network.
 * URL spells decimal and hex IPv4 and IPv6 one way before the host is checked.
 */
export function address(raw: string, picture = false): string | null {
  let value = raw.trim();
  if (/[\s<>"\\]/.test(value)) return null;
  if (!picture && /^(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,63}(?:[/?#]|$)/i.test(value))
    value = 'https://' + value;
  if (!picture && /^(mailto:[^@]+@[^@]+|tel:\+?[\d().-]+)$/i.test(value)) return value;
  if (!/^https?:\/\/[^/]/i.test(value) || (picture && !/^https:/i.test(value))) return null;
  try {
    const url = new URL(value);
    if (url.username || url.password || value.split('/')[2]?.includes('@')) return null;
    if (!picture) return value;
    const host = url.hostname.replace(/\.$/, '');
    if (host.startsWith('[')) {
      // Global unicast only. Excludes mapped, local, multicast and loopback.
      if (!/^\[[23][a-f\d]{3}:/.test(host) || /^\[(2002:|2001:(db8:|0:|:))/.test(host)) return null;
    } else if (/^\d+(\.\d+){3}$/.test(host)) {
      const [a,b,c] = host.split('.').map(Number);
      if (a === 0 || a === 10 || a === 127 || a >= 224 ||
          (a === 100 && b >= 64 && b < 128) || (a === 169 && b === 254) ||
          (a === 172 && b >= 16 && b < 32) || (a === 192 && (b === 168 || (b === 0 && (c === 0 || c === 2)))) ||
          (a === 198 && (b === 18 || b === 19))) return null;
    } else if (!host.includes('.') || /\.(local|localhost|internal|lan|home|arpa)$/.test(host) ||
      host.split('.').some(part => !/^[a-z\d](?:[a-z\d-]*[a-z\d])?$/.test(part))) return null;
    return value;
  } catch {
    return null;
  }
}
