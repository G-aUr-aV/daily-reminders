"""Fast, offline asset checks. The emulator exercises the Android decoders."""

import hashlib
import struct
import unittest
import wave
from pathlib import Path

from generate_alarm_sounds import RAW, fix_serial
from generate_fallback import payload


def ogg_frames(data):
    # Page sequence and the final PCM granule are independent of the encoder.
    offset = page = 0
    while offset < len(data):
        if data[offset : offset + 4] != b"OggS" or struct.unpack_from("<I", data, offset + 18)[0] != page:
            raise ValueError("Missing Ogg page")
        header = offset + 27 + data[offset + 26]
        end = header + sum(data[offset + 27 : header])
        if end > len(data):
            raise ValueError("Truncated Ogg page")
        if page == 0 and data[header : header + 16] != b"\x01vorbis" + struct.pack("<IBI", 0, 2, 44100):
            raise ValueError("Expected stereo 44100 Hz Vorbis")
        if data[offset + 5] & 4:
            if end != len(data):
                raise ValueError("Unexpected data after the last page")
            return struct.unpack_from("<q", data, offset + 6)[0]
        offset = end
        page += 1
    raise ValueError("Missing final Ogg page")


class AlarmSoundTest(unittest.TestCase):
    def test_originals_match_catalog_and_preview_shapes(self):
        clips = sorted(RAW.glob("alarm_*.ogg")) + sorted(RAW.glob("notice_*.wav"))
        self.assertEqual(26, len(clips))
        self.assertLess(sum(p.stat().st_size for p in clips), 4 * 1024 * 1024)
        self.assertEqual(len(clips), len({hashlib.sha256(p.read_bytes()).digest() for p in clips}))
        catalog = (
            Path(__file__).resolve().parents[1] / "app/src/main/java/dev/gaurav/dailyrhythm/BuiltInAlarm.kt"
        ).read_text()
        shapes = dict(line.split() for line in (RAW / "sound_levels.txt").read_text().splitlines())
        self.assertEqual(set(shapes), {p.stem for p in clips})
        for p in clips:
            with self.subTest(clip=p.name):
                self.assertEqual(1, catalog.count("R.raw." + p.stem + ")"))
                self.assertRegex(shapes[p.stem], r"^[0-9]{36}$")
                self.assertIn("9", shapes[p.stem])

    def test_alarms_have_complete_stereo_phrases(self):
        alarms = list(RAW.glob("alarm_*.ogg"))
        self.assertEqual(16, len(alarms))
        for p in alarms:
            with self.subTest(sound=p.name):
                data = p.read_bytes()
                self.assertTrue(8 <= ogg_frames(data) / 44100 <= 16)
                # Recompute every page checksum, including short end-of-stream pages.
                self.assertEqual(data, fix_serial(bytearray(data), p.stem.removeprefix("alarm_")))

    def test_notifications_are_short_and_fade_to_silence(self):
        for path in RAW.glob("notice_*.wav"):
            with self.subTest(sound=path.name), wave.open(str(path), "rb") as audio:
                self.assertEqual((1, 2, 44100), audio.getparams()[:3])
                frames = audio.getnframes()
                self.assertTrue(0.7 < frames / 44100 < 2)
                samples = struct.unpack(f"<{frames}h", audio.readframes(frames))
                self.assertEqual((0, 0), (samples[0], samples[-1]))
                self.assertTrue(10000 < max(map(abs, samples)) < 28000)

    def test_small_safety_cue_is_reproducible_and_the_only_alarm_wav(self):
        self.assertEqual(["alarm_fallback.wav"], [p.name for p in RAW.glob("alarm_*.wav")])
        self.assertEqual(payload(), (RAW / "alarm_fallback.wav").read_bytes())
