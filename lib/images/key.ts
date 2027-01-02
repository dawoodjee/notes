import { base64ToBytes } from '../crypto/base64';
import { tryDecryptField } from '../crypto/noteCrypto';

export function readKey(value: string) {
  const key = tryDecryptField(value);
  // The same 32-byte key spelling as tests/fixtures/imageFiles.json.
  return key.ok && /^[A-Za-z0-9+/]{43}=$/.test(key.text) ? base64ToBytes(key.text) : null;
}
