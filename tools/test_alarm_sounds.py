import hashlib
import struct
import unittest
import wave

from generate_alarm_sounds import LOOPS, RATE, RAW


class AlarmSoundTest(unittest.TestCase):
    def test_original_loops_are_distinct_pcm_with_silent_boundaries_and_headroom(self):
        fingerprints = set()
        for name, (duration, _, _) in LOOPS.items():
            with self.subTest(sound=name), wave.open(str(RAW / f'alarm_{name}.wav'), 'rb') as audio:
                self.assertEqual((1, 2, RATE), audio.getparams()[:3])
                self.assertEqual(round(duration * RATE), audio.getnframes())
                data = audio.readframes(audio.getnframes())
                samples = struct.unpack(f'<{audio.getnframes()}h', data)
                self.assertEqual((0, 0), (samples[0], samples[-1]))
                self.assertTrue(10000 < max(map(abs, samples)) < 30000)
                fingerprints.add(hashlib.sha256(data).digest())
        self.assertEqual(len(LOOPS), len(fingerprints))
