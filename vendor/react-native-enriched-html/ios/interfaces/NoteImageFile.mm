#import "NoteImageFile.h"
#import <Security/Security.h>
#if __has_include(<OpenSSL/evp.h>)
#import <OpenSSL/evp.h>
#else
#import <openssl/evp.h>
#endif

static const NSUInteger Start = 28, Tag = 16;
static NSArray *types() { return @[@"image/webp", @"image/jpeg", @"image/png"]; }

// OpenSSL has ChaCha20-Poly1305 with a 12 byte nonce. HChaCha20 makes XChaCha20 of it: a key for this
// nonce's first 16 bytes, then the other 8 as the nonce (draft-irtf-cfrg-xchacha, 2.2 and 2.3).
static void hchacha(const uint8_t *key, const uint8_t *nonce, uint8_t *out) {
  uint32_t s[16] = {0x61707865, 0x3320646e, 0x79622d32, 0x6b206574};
  memcpy(s+4, key, 32);
  memcpy(s+12, nonce, 16);
  auto quarter = [&](int a, int b, int c, int d) {
    auto turn = [](uint32_t v, int n) { return (v << n) | (v >> (32-n)); };
    s[a] += s[b]; s[d] = turn(s[d]^s[a], 16);
    s[c] += s[d]; s[b] = turn(s[b]^s[c], 12);
    s[a] += s[b]; s[d] = turn(s[d]^s[a], 8);
    s[c] += s[d]; s[b] = turn(s[b]^s[c], 7);
  };
  for (int i = 0; i < 10; i++) {
    quarter(0,4,8,12); quarter(1,5,9,13); quarter(2,6,10,14); quarter(3,7,11,15);
    quarter(0,5,10,15); quarter(1,6,11,12); quarter(2,7,8,13); quarter(3,4,9,14);
  }
  memcpy(out, s, 16);
  memcpy(out+16, s+12, 16);
}

// `tag` is written when encrypting and checked when decrypting.
static BOOL run(BOOL encrypt, NSData *key, const uint8_t *nonce, NSString *identifier,
                const uint8_t *in, NSUInteger length, uint8_t *out, uint8_t *tag) {
  uint8_t sub[32], short_nonce[12] = {0};
  hchacha((const uint8_t *)key.bytes, nonce, sub);
  memcpy(short_nonce+4, nonce+16, 8);
  NSData *bound = [[@"notes-image:v1:" stringByAppendingString:identifier.lowercaseString] dataUsingEncoding:NSUTF8StringEncoding];
  EVP_CIPHER_CTX *ctx = EVP_CIPHER_CTX_new();
  int n = 0;
  BOOL ok = ctx && EVP_CipherInit_ex(ctx, EVP_chacha20_poly1305(), NULL, sub, short_nonce, encrypt) == 1 &&
      (encrypt || EVP_CIPHER_CTX_ctrl(ctx, EVP_CTRL_AEAD_SET_TAG, Tag, tag) == 1) &&
      EVP_CipherUpdate(ctx, NULL, &n, (const uint8_t *)bound.bytes, (int)bound.length) == 1 &&
      EVP_CipherUpdate(ctx, out, &n, in, (int)length) == 1 && n == (int)length &&
      EVP_CipherFinal_ex(ctx, out+n, &n) == 1 &&
      (!encrypt || EVP_CIPHER_CTX_ctrl(ctx, EVP_CTRL_AEAD_GET_TAG, Tag, tag) == 1);
  EVP_CIPHER_CTX_free(ctx);
  OPENSSL_cleanse(sub, sizeof sub);
  return ok;
}

@implementation NoteImageFile
+ (NSData *)seal:(NSData *)picture type:(NSString *)type identifier:(NSString *)identifier key:(NSData *)key {
  NSUInteger kind = [types() indexOfObject:type];
  if (kind == NSNotFound || key.length != 32 || !identifier || picture.length > INT_MAX-64) return nil;
  NSMutableData *plain = [NSMutableData dataWithCapacity:picture.length+1];
  uint8_t first = kind;
  [plain appendBytes:&first length:1];
  [plain appendData:picture];
  NSMutableData *file = [NSMutableData dataWithLength:Start+plain.length+Tag];
  uint8_t *out = (uint8_t *)file.mutableBytes;
  memcpy(out, "NIM1", 4);
  if (SecRandomCopyBytes(kSecRandomDefault, 24, out+4) != errSecSuccess) return nil;
  return run(YES, key, out+4, identifier, (const uint8_t *)plain.bytes, plain.length, out+Start, out+Start+plain.length) ? file : nil;
}

+ (NSDictionary *)open:(NSData *)file identifier:(NSString *)identifier key:(NSData *)key {
  const uint8_t *in = (const uint8_t *)file.bytes;
  if (file.length <= Start+Tag || file.length > INT_MAX || key.length != 32 || !identifier || memcmp(in, "NIM1", 4)) return nil;
  NSUInteger length = file.length-Start-Tag;
  NSMutableData *plain = [NSMutableData dataWithLength:length];
  uint8_t *out = (uint8_t *)plain.mutableBytes;
  uint8_t tag[Tag];
  memcpy(tag, in+Start+length, Tag);
  if (!run(NO, key, in+4, identifier, in+Start, length, out, tag) || out[0] >= types().count) return nil;
  return @{@"type":types()[out[0]], @"bytes":[plain subdataWithRange:NSMakeRange(1,length-1)]};
}
@end
