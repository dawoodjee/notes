"""Summarize one EditorComparisonTest logcat run from stdin, in milliseconds."""
import re
import statistics
import sys
from collections import defaultdict

samples = defaultdict(dict)
checks = defaultdict(list)
for line in sys.stdin:
    match = re.search(r"(\d+) (\d+) (\w+) (\w+) (us|exact)=(\w+)", line)
    if not match:
        continue
    size, run, editor, step, metric, value = match.groups()
    if int(run) < 2:
        continue
    if metric == "exact":
        checks[size, editor].append(value == "true")
        continue
    key = size, editor, step
    if run in samples[key]:
        sys.exit("Multiple runs with the same ID. Supply one instrumentation run per file.")
    samples[key][run] = int(value) / 1000

for (size, editor), results in sorted(checks.items()):
    print(f"{size} {editor}  canonical {sum(results)}/{len(results)}")
    for (count, candidate, step), runs in samples.items():
        if (count, candidate) != (size, editor):
            continue
        values = runs.values()
        print(f"  {step:12} {statistics.median(values):8.1f} "
              f"({min(values):.1f}–{max(values):.1f}) n={len(values)}")
if not checks:
    sys.exit("No measured runs after two warm-ups.")
