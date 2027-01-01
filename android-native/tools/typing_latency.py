"""Read one TypingLatencyTest run from logcat -v raw -s Latency17:I."""
import math
import statistics
import sys
from collections import defaultdict

groups = defaultdict(list)
for line in sys.stdin:
    fields = line.split()
    if len(fields) != 17 or fields[1] not in ("commit", "compose", "direct"):
        continue
    run, mode, position, *keys = fields
    if int(run) < 2:
        continue
    groups[mode].extend(int(value) / 1000 for value in keys)

for mode in ("direct", "commit", "compose"):
    keys = groups[mode]
    if len(keys) != 70:
        sys.exit(f"{mode}: expected 70 measurements, got {len(keys)}")
    first = keys[::14]
    rest = [t for i, t in enumerate(keys) if i % 14]
    p95 = sorted(keys)[math.ceil(len(keys) * 0.95) - 1]
    print(f"{mode} (ms) median {statistics.median(keys):.2f}, p95 {p95:.2f}, "
          f"first {statistics.median(first):.2f}, following {statistics.median(rest):.2f}")
