#!/usr/bin/env python3
"""Check the DECODED ogg files: duration, peak, loudness, loop seam and total size."""
import subprocess
import sys

import numpy as np

from generate import OUT, SOUNDS, SR, TARGET, loudness, secs

MAX_TOTAL = 9 * 1024 * 1024


def decode(path):
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-f", "f32le", "-ac", "1", "-"],
                         capture_output=True, check=True).stdout
    return np.frombuffer(raw, dtype="<f4").astype(float)


def seam(x):
    """Compare the loop point with ordinary places in the same file.

    step: sample-to-sample jump across the seam / 99.9th percentile of jumps elsewhere.
    click: largest second difference within 3 ms of the seam / 99th percentile of the
    same measure over all 6 ms windows.
    level: dB difference between the second before and the second after the seam.
    """
    d1 = np.abs(np.diff(x))
    step = abs(x[0] - x[-1]) / (np.quantile(d1, 0.999) + 1e-9)
    w = secs(0.003)
    around = np.concatenate((x[-w:], x[:w]))
    d2 = np.abs(np.diff(x, 2))
    windows = d2[: len(d2) // (2 * w) * (2 * w)].reshape(-1, 2 * w).max(axis=1)
    click = np.abs(np.diff(around, 2)).max() / (np.quantile(windows, 0.99) + 1e-9)
    h = secs(1.0)
    rms = [np.sqrt(np.mean(s ** 2)) + 1e-6 for s in (x[-h:], x[:h])]
    return step, click, abs(20 * np.log10(rms[0] / rms[1]))


def main():
    failures, total = [], 0
    print(f"{'file':24} {'sec':>6} {'peak dB':>8} {'LUFS':>7} {'step':>5} {'click':>5} {'level':>5}")
    for name, (_, dur) in SOUNDS.items():
        path = OUT / f"{name}.ogg"
        total += path.stat().st_size
        x = decode(path)
        kind = name.split("_")[0]
        peak = 20 * np.log10(np.abs(x).max())
        lufs = loudness(x, kind)
        line = f"{name:24} {len(x) / SR:6.2f} {peak:8.2f} {lufs:7.1f}"
        bad = []
        # Loops must keep the exact sample count; one-shots may lose a few end samples in Vorbis.
        if abs(len(x) - secs(dur)) > (0 if kind == "noise" else 256):
            bad.append(f"length {len(x)} != {secs(dur)}")
        if peak > -0.3:
            bad.append("peak")
        # Spiky sounds are peak-limited, so they may sit below the target but never above.
        if lufs > TARGET[kind] + 1.0 or lufs < TARGET[kind] - (1.0 if peak < -6 else 8.0):
            bad.append("loudness")
        if kind == "noise":
            step, click, level = seam(x)
            line += f" {step:5.2f} {click:5.2f} {level:5.1f}"
            if step > 1.0 or click > 1.5 or level > 6:
                bad.append("seam")
        elif max(abs(x[0]), abs(x[-1])) > 0.01:
            bad.append("does not start/end at silence")
        print(line + ("  FAIL " + ", ".join(bad) if bad else ""))
        if bad:
            failures.append(name)
    extra = {p.stem for p in OUT.glob("*.ogg")} - set(SOUNDS)
    print(f"total {total / 1024 / 1024:.2f} MB in {len(SOUNDS)} files")
    if total > MAX_TOTAL or extra:
        failures.append(f"size or unknown files {extra}")
    print("FAILED: " + ", ".join(failures) if failures else "all checks passed")
    sys.exit(bool(failures))


if __name__ == "__main__":
    main()
