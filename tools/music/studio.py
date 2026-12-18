"""Render a scored phrase into a phone-friendly stereo master. All times in beats."""

import zlib
from functools import lru_cache

import numpy as np
import pyloudnorm as pyln
from recordings import NOTES, pitched
from scipy.signal import butter, fftconvolve, resample_poly, sosfilt

RATE = 44100
TAU = np.pi * 2


def midi(name):
    note = "C D EF G A B".index(name[0])
    return 12 * (int(name[-1]) + 1) + note + name.count("#") - name.count("b")


def band(x, low, high):
    return sosfilt(butter(2, [low, high], "bandpass", fs=RATE, output="sos"), x, axis=0)


def synth(voice, t, pitch, rng):
    f = 440 * 2 ** ((pitch - 69) / 12)
    phase = TAU * f * t
    sin, exp = np.sin, np.exp
    if voice == "tine":  # Hammer and a gently beating electric reed.
        body = sin(phase + 1.35 * exp(-8 * t) * sin(phase * 2.004)) + 0.3 * sin(phase * 0.997 + 0.3)
        return (1 - exp(-310 * t)) * (body * exp(-1.55 * t) + 0.23 * exp(-12 * t) * sin(phase * 4.02))
    if voice == "glass":
        return (1 - exp(-190 * t)) * sum(
            a * sin(phase * p) * exp(-t / d)
            for p, a, d in [
                (1, 1, 0.64),
                (1.002, 0.37, 0.71),
                (2.01, 0.24, 0.31),
                (2.73, 0.18, 0.15),
                (4.12, 0.06, 0.08),
            ]
        )
    if voice == "pad":  # Soft bow, no sawtooth buzz in the telephone band.
        return (1 - exp(-7 * t)) * sum(
            a * sin(phase * p + 0.32 * sin(t * 13) + i * 2)
            for i, (p, a) in enumerate([(1, 1), (0.996, 0.67), (1.004, 0.54), (1.995, 0.34), (3.006, 0.14)])
        )
    if voice == "bass":
        return (
            (1 - exp(-120 * t))
            * (sin(phase) + 0.49 * sin(2 * phase) + 0.29 * sin(3 * phase) + 0.16 * sin(4 * phase))
            * exp(-2 * t)
        )
    if voice == "pulse":
        return (
            (1 - exp(-260 * t))
            * exp(-4 * t)
            * sum(sin(phase * j + 0.26 * sin(2 * phase)) * exp(-j * 1.7 * t) / j for j in range(1, 7))
        )
    if voice == "drop":  # Pitch curls upwards as the bubble contracts.
        p = phase - TAU * 0.44 * f * 0.018 * (1 - exp(-t / 0.018))
        return (sin(p) + 0.23 * sin(2.025 * p) + 0.08 * sin(3.14 * p)) * exp(-14 * t)
    if voice == "kick":
        return sin(TAU * (75 * t + 2.23 * (1 - exp(-42 * t)))) * exp(-14 * t) + 0.21 * sin(1370 * t) * exp(
            -42 * t
        )
    if voice == "songbird":
        # Connected glides with alternating light and strong syllables.
        u = t / t[-1]
        contour = np.interp(
            u,
            [0, 0.09, 0.19, 0.29, 0.33, 0.43, 0.54, 0.67, 0.76, 0.87, 1],
            [1.4, 2.1, 1.75, 1.42, 1.52, 1.97, 1.79, 1.89, 1.92, 1.54, 1.61],
        )
        if t[-1] < 0.49:
            contour = np.interp(u, [0, 0.3, 0.66, 0.9, 1], [1.37, 1.78, 2.25, 1.71, 1.65])
        if t[-1] < 0.36:
            contour = np.interp(u, [0, 0.26, 0.47, 0.69, 0.93, 1], [1.38, 2.22, 1.86, 1.88, 1.31, 1.27])
        tremolo = np.interp(
            u,
            [0, 0.06, 0.17, 0.25, 0.32, 0.38, 0.45, 0.51, 0.63, 0.75, 0.81, 0.92, 1],
            [0, 0.66, 0.43, 0.02, 0, 0.49, 0.06, 0.43, 0.96, 0.57, 0.11, 0.33, 0],
        )
        if t[-1] < 0.49:
            tremolo = np.interp(u, [0, 0.2, 0.44, 0.54, 0.73, 1], [0, 0.81, 0.64, 0.16, 0.73, 0])
        if t[-1] < 0.36:
            tremolo = np.sin(np.pi * u) ** 2
        p = np.cumsum(TAU * f / RATE * (contour + 0.054 * sin(204 * t) * u + 0.008 * sin(140 * t)))
        return (sin(p) + 0.11 * sin(2 * p) + 0.026 * sin(3 * p)) * tremolo**1.3
    if voice == "handpan":
        # Handpan-like membrane, octave and fifth modes with a soft finger strike.
        p = phase + 0.19 * (1 - exp(-84 * t))
        return (1 - exp(-340 * t)) * sum(
            a * sin(p * r) * exp(-t / d)
            for r, a, d in [
                (1, 1, 0.64),
                (1.006, 0.35, 0.52),
                (2.001, 0.46, 0.46),
                (3.01, 0.42, 0.39),
                (4.17, 0.19, 0.08),
                (5.4, 0.23, 0.032),
            ]
        )
    noise = rng.normal(size=t.size)
    if voice == "rim":
        return (0.34 * band(noise, 1300, 6800) + 0.25 * sin(phase) + 0.2 * sin(phase * 1.64)) * exp(-51 * t)
    if voice == "brush":
        return band(noise, 510, 4600) * (exp(-26 * t) + 0.64 * exp(-(((t - 0.026) / 0.012) ** 2)))
    if voice == "shaker":
        return band(noise, 3600, 11300) * (1 - exp(-145 * t)) * exp(-33 * t)
    if voice == "sleigh":
        return sum(
            sin(phase * j) * exp(-t * decay)
            for j, decay in [(4.67, 18), (5.19, 31), (5.97, 16), (7.54, 20), (9.92, 23)]
        ) + band(noise, 4600, 12500) * exp(-25 * t)
    if voice == "surf":
        return (
            band(noise, 350, 4000)
            * sin(np.pi * t / t[-1]) ** 2
            * (0.61 + 0.24 * sin(2 * t) + 0.13 * sin(9 * t))
        )
    if voice == "page":
        return band(noise, 700, 5300) * sin(np.pi * t / t[-1]) ** 2 * (0.7 + 0.3 * sin(145 * t))
    raise ValueError(voice)


@lru_cache(maxsize=128)
def normalized(voice, pitch, length):
    t = np.arange(length) / RATE
    if voice in NOTES:
        x = pitched(voice, pitch, t)
    else:
        rng = np.random.default_rng(pitch * 1000 + length)
        x = synth(voice, t, pitch, rng)
    # Scale by the strongest 40ms, rather than emphasizing a pick or key click.
    x *= np.minimum(t / 0.003, 1)
    chunks = x[: len(x) // 1764 * 1764].reshape(-1, 1764)
    return x / np.sqrt((chunks**2).mean(axis=1).max())


def room(tail):
    """Short irregular early reflections and a diffuse, damped stereo tail."""
    rng = np.random.default_rng(312)
    t = np.arange(round(tail * RATE)) / RATE
    ir = band(rng.normal(size=(len(t), 2)), 260, 4900)
    ir *= (np.exp(-6 * t / tail) * np.clip((t - 0.022) / 0.024, 0, 1))[:, None]
    ir /= np.sqrt((ir**2).sum(axis=0))
    for ms, pan in [(17, 0.8), (24, 0.3), (32, 0.57), (46, 0.19), (64, 0.72), (87, 0.25)]:
        ir[round(ms * RATE / 1000)] += np.array([pan, 1 - pan]) * np.exp(-ms / 80)
    return ir


def loudness(x):
    return pyln.Meter(RATE).integrated_loudness(x)


def master(x, target):
    # Compress peaks using a linked envelope, leaving the rhythmic accents intact.
    x = band(x, 72, 15500)
    x += 0.21 * band(x, 340, 1800)
    x *= 10 ** ((-18 - loudness(x)) / 20)
    window = np.hanning(round(0.13 * RATE))
    level = np.sqrt(np.maximum(0, fftconvolve((x * x).mean(axis=1), window / window.sum(), mode="same")))
    x /= np.maximum(1, level[:, None] / 0.112) ** 0.49
    # A restrained soft knee and oversampled peak check leave codec headroom.
    for _ in range(2):
        x *= 10 ** ((target - loudness(x)) / 20)
        hot = np.maximum(np.abs(x) - 0.52, 0)
        x += np.sign(x) * (0.25 * np.tanh(hot / 0.25) - hot)
    peak = np.max(np.abs(resample_poly(x, 4, 1, axis=0)))
    return x * min(1, 0.785 / peak)


class Score:
    def __init__(self, name, tempo, beats, target=-16, space=0.18, tail=1.64, swing=0, human=0.009):
        self.name, self.beat, self.swing = name, 60 / tempo, swing
        self.n = round(beats * self.beat * RATE)
        self.mix = np.zeros((self.n, 2))
        self.send = np.zeros(self.n)
        self.space, self.tail, self.target = space, tail, target
        self.rng = np.random.default_rng(zlib.crc32(name.encode()))
        self.human = human

    def play(self, voice, start, notes, length, level, pan=0, roll=0, wet=1):
        """Play a note or a space-separated chord. Pan -1..1, roll in seconds."""
        dur = length * self.beat
        for i, n in enumerate(notes.split()):
            off = self.swing if start % 1 == 0.5 else 0
            drift = self.rng.uniform(-self.human, self.human)
            position = max(0.006, (start + off) * self.beat + roll * i + drift + 0.009)
            a = round(position * RATE)
            release = min(0.43 if voice == "pad" else 0.2, 0.62 * dur)
            frames = round((dur + release) * RATE)
            samples = normalized(voice, midi(n), frames).copy()
            samples[-round(release * RATE) :] *= (
                np.cos(np.linspace(0, np.pi / 2, round(release * RATE))) ** 2
            )
            samples *= level * self.rng.uniform(0.953, 1.047)
            size = min(frames, self.n - a)
            if size <= 0:
                raise ValueError(f"{self.name}: {n} at {start} is beyond the score")
            self.mix[a : a + size] += samples[:size, None] * np.sqrt([1 - pan, 1 + pan])
            self.send[a : a + size] += wet * samples[:size]

    def line(self, voice, start, phrase, step, length, level, pan=0, wet=1):
        """A dot rests, a trailing + accents and a trailing - plays a ghost note."""
        for i, n in enumerate(phrase.split()):
            if n == ".":
                continue
            gain = level * {"+": 1.18, "-": 0.69}.get(n[-1], 1)
            self.play(voice, start + i * step, n.rstrip("+-"), length, gain, pan, wet=wet)

    def finish(self, notification=False):
        dry = self.mix
        ir = room(self.tail)
        wet = fftconvolve(self.send[:, None], ir, axes=0)[: self.n]
        scale = np.std(dry) / np.std(wet)
        x = dry + self.space * wet * scale
        fade = int((0.10 if notification else 0.24) * RATE)
        x[-fade:] *= np.cos(np.linspace(0, np.pi / 2, fade))[:, None] ** 2
        if notification:
            x = x.mean(axis=1, keepdims=True)
        x = master(x, self.target)
        # Return to digital silence at loop points, including after the EQ filters.
        x[-256:] *= np.linspace(1, 0, 256)[:, None]
        return x
