"""One-shot notification cues. Times are seconds, including the tail."""

from studio import Score


def cue(name, duration, level=-18, space=0.17):
    return Score(name, 60, duration, level, space, tail=0.65, human=0.001)


def bloom():
    # The first three intervals of Skylight compressed into a single gesture.
    s = cue("bloom", 1.45)
    s.play("tine", 0, "D4 A4", 0.49, 0.48, roll=0.011)
    s.line("harp", 0, "A4 D5 F#5", 0.145, 0.72, 0.94)
    s.play("glass", 0.29, "F#6", 0.48, 0.22)
    return s


def dew():
    s = cue("dew", 0.96, -18.6, 0.20)
    s.play("drop", 0, "E5", 0.27, 0.79)
    s.play("drop", 0.155, "B5", 0.36, 0.96)
    s.play("glass", 0.16, "E5", 0.42, 0.19)
    return s


def bookmark():
    s = cue("bookmark", 1.26, -19)
    s.play("page", 0, "C4", 0.125, 0.092)
    s.play("felt", 0.012, "A3 E4", 0.63, 0.49, roll=0.018)
    s.play("felt", 0.098, "B4", 0.61, 0.96)
    return s


def bento():
    s = cue("bento", 1.02, -17.5, 0.1)
    s.line("wood", 0, "C5 G4 . A4", 0.112, 0.31, 0.88)
    s.play("pluck", 0.336, "F4", 0.4, 0.42)
    return s


def orbit():
    s = cue("orbit", 1.12, -17)
    s.line("pulse", 0, "G4 D5 . G5", 0.104, 0.26, 0.72)
    s.line("tine", 0, "G4 D5 . B4", 0.104, 0.49, 0.51)
    return s


def rendezvous():
    s = cue("rendezvous", 1.68, -16.7)
    s.line("glass", 0, "B5 . E5", 0.153, 0.78, 0.71)
    s.line("piano", 0, "B4 . E4", 0.153, 0.8, 0.54)
    return s


def hush():
    s = cue("hush", 1.98, -19.4, 0.31)
    s.play("pad", 0, "D4 A4", 1.05, 0.24)
    s.line("harp", 0, "F#5 D5 A4", 0.27, 0.84, 0.82)
    return s


def knock():
    s = cue("knock", 0.83, -16.8, 0.1)
    s.line("rim", 0, "D5 D5", 0.164, 0.18, 0.42)
    s.line("wood", 0, "D5 A5", 0.164, 0.24, 0.95)
    return s


def wren():
    s = cue("wren", 1.22, -18.8, 0.29)
    s.play("harp", 0, "E4 B4", 0.78, 0.51, roll=0.047)
    s.play("songbird", 0.048, "G5", 0.34, 0.224)
    s.play("songbird", 0.394, "B5", 0.309, 0.187)
    return s


def pebble():
    s = cue("pebble", 1.39, -17.6, 0.24)
    s.play("handpan", 0, "A4", 0.74, 0.6)
    s.play("handpan", 0.218, "E4", 0.93, 0.86)
    return s


NOTIFICATION_SCORES = [bloom, dew, bookmark, bento, orbit, rendezvous, hush, knock, pebble, wren]
