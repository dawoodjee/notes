"""Verify the native voice payload in each signed or debug Android APK."""
import gzip
import hashlib
from pathlib import Path
import sys
import zipfile

if len(sys.argv) < 2:
    raise SystemExit("Pass at least one APK")
for filename in sys.argv[1:]:
    with zipfile.ZipFile(filename) as apk:
        blob = apk.read("assets/silero_vad.packed")
        if hashlib.sha256(gzip.decompress(blob)).hexdigest() != "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31":
            raise ValueError("Unexpected Silero detector")
        for name in ("Silero", "TinyASR"):
            apk.getinfo(f"assets/{name}-LICENSE.txt")
        for abi in ("arm64-v8a", "armeabi-v7a"):
            if "universal" in Path(filename).name or abi in Path(filename).name:
                library = apk.read(f"lib/{abi}/libnotes_asr.so")
                for symbol in ("open", "feed", "voiced", "close"):
                    if f"Java_com_adawoodjee_notes_poc_voice_TinyNative_{symbol}".encode() not in library:
                        raise ValueError(f"{abi} is missing {symbol}")
        print(Path(filename).name, "verified")
