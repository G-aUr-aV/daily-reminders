"""Small PCM safety cue, independent of the studio dependencies and Vorbis decoder."""

import io
import math
import struct
import wave
from pathlib import Path


def note(t, hz):
    if t <= 0:
        return 0
    phase = math.tau * t * hz
    return (1 - math.exp(-200 * t)) * (
        math.sin(phase) * math.exp(-4.8 * t) + 0.29 * math.sin(phase * 2.002) * math.exp(-8 * t)
    )


def payload():
    rate = 16000
    out = io.BytesIO()
    with wave.open(out, "wb") as w:
        w.setparams((1, 2, rate, 0, "NONE", "not compressed"))
        for i in range(rate):
            t = i / rate
            cue = note(t, 523.25) + 0.91 * note(t - 0.24, 783.99)
            end = min(1, (rate - i - 1) / 1600)
            w.writeframesraw(struct.pack("<h", round(12600 * cue * end)))
    return out.getvalue()


if __name__ == "__main__":
    target = Path(__file__).resolve().parents[1] / "app/src/main/res/raw/alarm_fallback.wav"
    target.write_bytes(payload())
