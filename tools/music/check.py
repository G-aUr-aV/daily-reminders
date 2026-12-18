"""Check decoded releases independently of the mixer. Run with the studio environment."""

import argparse
from pathlib import Path

import numpy as np
import pyloudnorm as pyln
import soundfile as sf
from scipy.signal import butter, resample_poly, sosfilt


def db(peak):
    return 20 * np.log10(max(peak, 1e-6))


def measure(path):
    data, rate = sf.read(path, always_2d=True)
    meter = pyln.Meter(rate)
    oversampled = resample_poly(data, 4, 1, axis=0)
    # A deliberately narrow mono audition, useful for finding missing or phase-cancelled lines.
    band = butter(3, [300, 4300], "bandpass", fs=rate, output="sos")
    phone = sosfilt(band, data.mean(axis=1))
    front = phone[: rate // 4]
    return {
        "LUFS": meter.integrated_loudness(data),
        "dBTP": db(np.max(np.abs(oversampled))),
        "mono": meter.integrated_loudness(phone),
        "onset": db(np.sqrt(np.mean(front**2))),
        "join": db(np.max(np.abs(data[-1] - data[0]))),
    }


# Keep headroom after encoding and a clear first 250 ms even after the mono fold-down.
LIMITS = {
    "LUFS": (-20, -14),
    "dBTP": (-14, -1),
    "mono": (-24, -14),
    "onset": (-26, -10),
    "join": (-121, -70),
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "directory",
        nargs="?",
        type=Path,
        default=Path(__file__).resolve().parents[2] / "app/src/main/res/raw",
    )
    root = parser.parse_args().directory
    files = sorted(root.glob("alarm_*.ogg")) + sorted(root.glob("notice_*.wav"))
    if not files:
        parser.error("No music or notification audio in the selected directory")
    print(f"{'Recording':<21}" + "".join(f"{name:>8}" for name in LIMITS))
    errors = []
    for path in files:
        stats = measure(path)
        print(f"{path.stem:<21}" + "".join(f"{value:8.1f}" for value in stats.values()))
        for key, value in stats.items():
            low, high = LIMITS[key]
            if not low <= value <= high:
                errors.append(f"{path.name} {key} {value:.2f} is outside [{low}, {high}]")
    if errors:
        raise SystemExit("\n".join(errors))
    print(f"Passed for all {len(files)} recordings.")


if __name__ == "__main__":
    main()
