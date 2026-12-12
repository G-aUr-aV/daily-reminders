#!/usr/bin/env python3
"""Render original short alarm loops as mono PCM16. No samples or external packages."""
from array import array
from math import exp, pi, sin, sqrt
from pathlib import Path
import sys
import wave

RATE = 22050
RAW = Path(__file__).resolve().parents[1] / 'app/src/main/res/raw'

# Attack and decay in seconds, followed by (frequency ratio, level) partials.
VOICES = {
    'keys': (.009, .48, [(1, 1), (2, .30), (3, .09), (4.01, .08)]),
    'wood': (.003, .14, [(1, 1), (2.99, .32), (4.06, .15)]),
    'bell': (.005, .65, [(1, 1), (2.01, .25), (2.76, .32), (5.4, .09)]),
    'brass': (.028, .24, [(1, 1), (2, .48), (3, .31), (4, .19), (5, .08)]),
    'pad': (.15, .78, [(1, 1), (1.006, .40), (2, .18), (3, .06)]),
    'arcade': (.003, .12, [(1, 1), (3, .31), (5, .13), (7, .07)]),
}

# Loop length, target RMS, then layers of (instrument, gain, [(onset, MIDI note)]).
LOOPS = {
    'daybreak': (5.6, .125, [
        ('pad', .42, [(0, 55), (0, 62), (2.2, 60), (2.2, 67)]),
        ('keys', 1, [(0, 67), (.42, 71), (.84, 74), (1.48, 78), (2.2, 76),
                     (2.62, 79), (3.04, 83), (3.88, 79)]),
        ('bell', .36, [(.84, 86), (2.2, 88), (3.88, 91)]),
    ]),
    'steps': (3.2, .11, [
        ('wood', 1, [(0, 69), (.22, 73), (.44, 76), (1.32, 69), (1.54, 76), (1.76, 81)]),
        ('keys', .47, [(.44, 64), (1.76, 69)]),
    ]),
    'toast': (3.8, .092, [
        ('keys', .65, [(0, 60), (.8, 65), (1.6, 67), (2, 64)]),
        ('wood', 1, [(0, 76), (.4, 79), (.6, 81), (.8, 84), (1.6, 79), (2, 76)]),
    ]),
    'departure': (3.2, .15, [
        ('brass', .87, [(0, 74), (.26, 74), (.52, 81), (1.56, 74), (1.82, 74), (2.08, 83)]),
        ('keys', .6, [(.52, 62), (2.08, 67)]),
    ]),
    'platform': (4.5, .14, [
        ('bell', 1, [(0, 83), (.48, 76), (2, 83), (2.48, 76)]),
        ('keys', .65, [(0, 71), (.48, 64), (2, 71), (2.48, 64)]),
    ]),
    'clock_out': (4.6, .10, [
        ('keys', .95, [(0, 79), (.36, 74), (.72, 71), (1.44, 76), (1.8, 74), (2.16, 67)]),
        ('pad', .4, [(0, 59), (1.44, 60), (2.16, 55)]),
    ]),
    'starting_line': (3.6, .14, [
        ('arcade', 1, [(0, 76), (.5, 76), (1, 76), (1.5, 81), (1.625, 85), (1.75, 88)]),
        ('brass', .58, [(1.75, 76), (2.0, 81)]),
    ]),
    'moonlight': (6.4, .078, [
        ('pad', .56, [(0, 57), (0, 64), (1.6, 54), (1.6, 61), (3.2, 50), (3.2, 57)]),
        ('keys', .72, [(0, 76), (.8, 73), (1.6, 69), (2.4, 64), (3.2, 62)]),
    ]),
}


def render(length, rms, layers):
    mix = [0.] * round(length * RATE)
    for voice, gain, notes in layers:
        attack, decay, partials = VOICES[voice]
        for start, note in notes:
            offset = round(start * RATE)
            omega = 2 * pi * 440 * 2 ** ((note - 69) / 12)
            for i in range(min(len(mix) - offset, round(7 * decay * RATE))):
                t = i / RATE
                attack_gain = 1 - exp(-t / attack)
                mix[offset + i] += gain * attack_gain * sum(
                    level * sin(omega * ratio * t) * exp(-t * sqrt(ratio) / decay)
                    for ratio, level in partials)
    # Fade to silence at the loop boundary. Preserve transient headroom.
    for i in range(round(.3 * RATE)):
        mix[-1 - i] *= i / (.3 * RATE)
    scale = min(.89 / max(map(abs, mix)), rms / sqrt(sum(x*x for x in mix) / len(mix)))
    pcm = array('h', (round(32767 * scale * x) for x in mix))
    if sys.byteorder != 'little':
        pcm.byteswap()
    return pcm.tobytes()


if __name__ == '__main__':
    for name, score in LOOPS.items():
        with wave.open(str(RAW / f'alarm_{name}.wav'), 'wb') as out:
            out.setparams((1, 2, RATE, 0, 'NONE', 'not compressed'))
            out.writeframes(render(*score))
