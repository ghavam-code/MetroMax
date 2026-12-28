"""Aggregate main-thread CPU intervals in a non-streaming dual-clock ART v3 sample."""
from collections import Counter
import json
from pathlib import Path
import struct
import sys


def summarize(data):
    header, raw = data.split(b"*end\n", 1)
    if raw[:8] != b"SLOW\x03\x00\x20\x00" or b"clock=dual" not in header or b"data-file-overflow=false" not in header:
        raise ValueError("Need a complete dual-clock ART v3 trace")
    threads, methods = header.decode(errors="replace").split("*methods\n")
    main, = [int(x.split()[0]) for x in threads.splitlines() if x.endswith("\tmain")]
    labels = {}
    for line in methods.splitlines():
        key, cls, method, *_ = line.split("\t")
        labels[int(key, 16)] = cls + "." + method
    stack = []
    previous = None
    own, inclusive = Counter(), Counter()
    for tid, event, cpu, _ in struct.iter_unpack("<HIII", raw[32:]):
        if tid != main:
            continue
        if previous is not None and stack:
            delta = cpu - previous
            own[stack[-1]] += delta
            for label in set(stack):
                if "ir.metromax" in label:
                    inclusive[label] += delta
        previous = cpu
        if event & 3:
            if stack:
                stack.pop()
        else:
            stack.append(labels.get(event, "?"))
    return dict(accounted_us=sum(own.values()), self_us=own.most_common(12),
                app_inclusive_us=inclusive.most_common(20))


if __name__ == "__main__":
    print(json.dumps(summarize(Path(sys.argv[1]).read_bytes())))
