"""Render Daily Reminders' original alarm and notification scores. See docs/sounds.md."""

import argparse
import struct
import sys
import zlib
from pathlib import Path

RAW = Path(__file__).resolve().parents[1] / "app/src/main/res/raw"


def fix_serial(data, name):
    """Give libsndfile's randomized Ogg serial a stable value and renew page CRCs."""
    table = []
    for i in range(256):
        value = i << 24
        for _ in range(8):
            value = ((value << 1) ^ (0x04C11DB7 if value & 0x80000000 else 0)) & 0xFFFFFFFF
        table.append(value)
    # Even a fixed slice at the very end may include a random serial from a short final page.
    serial = zlib.crc32(name.encode("ascii"))
    page = 0
    while page < len(data):
        assert data[page : page + 4] == b"OggS"
        header = page + 27 + data[page + 26]
        end = header + sum(data[page + 27 : header])
        struct.pack_into("<I", data, page + 14, serial)
        struct.pack_into("<I", data, page + 22, 0)
        crc = 0
        for b in data[page:end]:
            crc = ((crc << 8) & 0xFFFFFFFF) ^ table[(crc >> 24) ^ b]
        struct.pack_into("<I", data, page + 22, crc)
        page = end
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, default=RAW)
    parser.add_argument("sounds", nargs="*", help="Optional score names, e.g. daybreak bloom")
    args = parser.parse_args()
    sys.path.insert(0, str(Path(__file__).resolve().parent / "music"))
    import numpy as np
    import soundfile as sf
    from alarms import ALARM_SCORES
    from notifications import NOTIFICATION_SCORES
    from studio import RATE, loudness

    args.output.mkdir(parents=True, exist_ok=True)
    scores = ALARM_SCORES + NOTIFICATION_SCORES
    if set(args.sounds) - {score.__name__ for score in scores}:
        parser.error("Unknown score name")
    levels = args.output / "sound_levels.txt"
    bars = (
        dict(line.split() for line in levels.read_text().splitlines())
        if args.sounds and levels.exists()
        else {}
    )
    for score in scores:
        if args.sounds and score.__name__ not in args.sounds:
            continue
        short = score in NOTIFICATION_SCORES
        song = score()
        if short:
            path = args.output / f"notice_{song.name}.wav"
            sf.write(path, song.finish(True), RATE, subtype="PCM_16")
        else:
            path = args.output / f"alarm_{song.name}.ogg"
            sf.write(path, song.finish(), RATE, compression_level=0.54)
            path.write_bytes(fix_serial(bytearray(path.read_bytes()), song.name))
        data, sample_rate = sf.read(path)
        assert sample_rate == RATE
        # 36 compact amplitude bins for the native preview, measured after encoding.
        rms = [np.sqrt(np.mean(chunk**2)) for chunk in np.array_split(data, 36)]
        bars[path.stem] = "".join(str(round(9 * x / max(rms))) for x in rms)
        print(f"{path.name:<27} {len(data) / RATE:5.2f}s  {loudness(data):5.1f} LUFS", flush=True)
    levels.write_text("".join(f"{key} {bars[key]}\n" for key in sorted(bars)))


if __name__ == "__main__":
    main()
