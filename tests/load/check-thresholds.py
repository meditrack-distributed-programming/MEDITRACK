"""Fails the load test when the JMeter results exceed the thresholds.

Usage: python check-thresholds.py <report folder> [max error %] [max 95th percentile ms]
"""
import json
import sys

report = sys.argv[1]
max_error_pct = float(sys.argv[2]) if len(sys.argv) > 2 else 0.0
max_p95_ms = float(sys.argv[3]) if len(sys.argv) > 3 else 1000.0

with open(f"{report}/statistics.json", encoding="utf-8") as handle:
    statistics = json.load(handle)

failed = False
print(f"{'Request':40} {'Samples':>8} {'Errors %':>9} {'Mean ms':>8} {'p95 ms':>8}")
for name, row in statistics.items():
    print(f"{name[:40]:40} {row['sampleCount']:8} {row['errorPct']:9.2f} "
          f"{row['meanResTime']:8.1f} {row['pct2ResTime']:8.1f}")
total = statistics["Total"]
if total["errorPct"] > max_error_pct:
    print(f"FAIL: {total['errorPct']:.2f} % of the requests failed (limit {max_error_pct} %)")
    failed = True
if total["pct2ResTime"] > max_p95_ms:
    print(f"FAIL: 95th percentile {total['pct2ResTime']:.0f} ms (limit {max_p95_ms:.0f} ms)")
    failed = True
print("Load test thresholds: " + ("FAILED" if failed else "passed"))
sys.exit(1 if failed else 0)
