"""Original, repeating miniatures for Daily Reminders. C4 = MIDI 60."""

from studio import Score


def beat(s, start, kicks, snares, volume=0.56, backbeat="brush"):
    for at in kicks:
        s.play("kick", start + at, "C2", 0.44, volume, wet=0.08)
    for at in snares:
        s.play(backbeat, start + at, "D5", 0.24, volume * 0.48, 0.08, wet=0.48)


def skylight():
    # An answered four-note phrase. Leave a breath before the returning pickup.
    s = Score("skylight", 78, 16, space=0.24)
    for i, (bass, chord, melody) in enumerate(
        [
            ("D3", "A3 C#4 E4 F#4", "A4+ . D5 E5 F#5+ . . E5-"),
            ("A2", "G3 B3 C#4 E4", "C#5 . . . B4- C#5 . ."),
            ("G2", "D3 F#3 A3 B3", "B4+ . D5 E5 A5 . F#5 ."),
            ("A2", "E3 G3 B3 D4", "E5 . D5 . C#5 . . ."),
        ]
    ):
        t = i * 4
        s.play("felt", t, bass, 3.6, 0.56, -0.1)
        s.play("tine", t, chord, 3.2, 0.21, -0.18, 0.024)
        s.line("piano", t, melody, 0.5, 1.49, 0.86, 0.11)
        s.play("harp", t + 2.5, chord.split()[1], 1.2, 0.32, -0.35)
        s.play("harp", t + 3, chord.split()[2], 1, 0.28, -0.14)
        if i in (0, 2):
            s.play("glass", t + 2, "F#6" if not i else "A6", 1.5, 0.14, 0.27)
    return s


def daybreak():
    # Six-eight harp ostinato over a slow, rising bed of sound.
    s = Score("daybreak", 108, 24, -16.4, 0.29, 2.5)
    for i, (arp, air, top) in enumerate(
        [
            ("D3 A3 E4 F#4 A4 F#4-", "D4 F#4", "D5+ . . A4 . ."),
            ("E3 B3 F#4 G#4 B4 G#4-", "E4 B4", "E5+ . F#5 G#5 . E5-"),
            ("C#3 E3 A3 B3 E4 A3-", "C#4 E4", "C#5+ . . B4 . A4-"),
            ("D3 A3 D4 F#4 E4 .", "A3 D4", "F#4 . A4 B4- . ."),
        ]
    ):
        t = i * 6
        s.line("harp", t, arp, 1, 2.8, 0.52, -0.3)
        s.play("pad", t, air, 5.1, 0.16, 0.14)
        s.line("felt", t, top, 1, 3.5, 1, 0.16)
    s.line("glass", 11, "B5 E6- F#6-", 0.5, 1.7, 0.21, 0.33)
    s.line("harp", 20.5, "A4 D5 E5- F#5-", 0.5, 1.8, 0.44, 0.27)
    return s


def cafe():
    # Nylon guitar with a syncopated bossa thumb and brushed rim.
    s = Score("cafe", 102, 24, -15.9, 0.17, 1.3, human=0.012)
    for i, (bass, upper, fifth, phrase) in enumerate(
        [
            ("F2", "A3 C4 E4", "C3", "A4+ . C5 . . G4 A4 ."),
            ("E2", "G3 B3 D4", "B2", "B4 . G4 . E4- . . ."),
            ("A2", "G3 B3 C4", "E3", "E4 . A4 . B4 C5 . ."),
            ("D3", "F3 A3 C4", "A2", "A4 . . G4 . F4 E4- ."),
            ("G2", "B3 D4 F4", "D3", "D4 G4 . B4 . A4 . G4-"),
            ("C3", "E3 B3 D4", "G2", "E4+ . . . G4- . . ."),
        ]
    ):
        t = i * 4
        s.play("nylon", t, bass, 1.41, 0.6, -0.12)
        s.play("nylon", t + 2, fifth, 1.27, 0.47, -0.07)
        for offset, amp in [(0, 0.23), (1.5, 0.24), (3, 0.19)]:
            s.play("nylon", t + offset, upper, 0.54, amp, -0.3, 0.011)
        s.line("nylon", t, phrase, 0.5, 0.83, 0.92, 0.22)
        s.line("shaker", t + 0.5, "C4- C4 C4- C4", 1, 0.28, 0.092, 0.4)
        beat(s, t, [0, 2], [1.5, 3], 0.34, "rim")
    return s


def wind_chimes():
    # Hollow bronze, then ripples of strings. Deliberately asymmetric rests.
    s = Score("wind_chimes", 72, 12, -17.2, 0.34, 2.7, human=0.016)
    for at, root, seq in [(0, "C3 G3", "C5 G5 E5-"), (4, "F3 C4", "A4 E5 C5-"), (8, "G3 D4", "D5 A5 G5-")]:
        s.play("pad", at, root, 3.44, 0.22, -0.18)
        s.play("harp", at, root, 2.65, 0.51, 0.12, 0.062)
        s.line("glass", at, seq, 0.68, 2, 0.82, -0.05, wet=1.5)
        s.line(
            "harp",
            at + 2.31,
            {"C": "G4 A4 C5-", "F": "E4 G4 A4-", "G": "G4 D4- ."}[root[0]],
            0.36,
            1.44,
            0.48,
            0.38,
        )
    return s


def first_steps():
    # Call and response between the two ends of the marimba.
    s = Score("first_steps", 102, 16, -15.8, 0.15, 1.2, swing=0.04)
    for i, (bass, hand, answer) in enumerate(
        [
            ("A2", "A4 C#5 E5+ . C#5 . A4- .", "E4 . C#4 E4-"),
            ("B2", "B4 D5 F#5+ . . E5 D5- .", "F#4 . D4 F#4-"),
            ("D3", "A4 D5 F#5+ . A5 . F#5- .", "F#4 . D4 A4-"),
            ("E3", "E5 . B4 G#4 B4 . . .", "E4 . B3 ."),
        ]
    ):
        t = i * 4
        s.play("bass", t, bass, 1.45, 0.52)
        s.line("wood", t, hand, 0.5, 0.86, 0.66, -0.2)
        s.line("tine", t, hand, 0.5, 0.98, 0.28, 0.1)
        s.line("pluck", t + 0.5, answer, 1, 0.45, 0.43, 0.3)
        s.line("shaker", t, "C4- . C4 C4- C4- . C4 C4-", 0.5, 0.23, 0.13, 0.3)
        beat(s, t, [0, 1.5, 2], [1, 3], 0.48, "rim")
    return s


def buttercup():
    # A lilting pizzicato miniature, with offbeat chord stabs.
    s = Score("buttercup", 118, 24, -16, 0.21, 1.35, swing=0.13)
    for i, (bass, chord, top) in enumerate(
        [
            ("C3", "E4 G4", "G4 . C5 E5- . D5 C5 ."),
            ("E3", "G3 C4", "G4 . . E4 G4+ . . ."),
            ("F3", "A3 C4", "A4 . C5 F5- . E5 D5 ."),
            ("D3", "F4 A4", "C5 . . A4 F4+ . . ."),
            ("G3", "B3 F4", "D5 . B4 G4 . F4 A4- ."),
            ("C3", "E4 B4", "G4+ . E4 . C4+ . . ."),
        ]
    ):
        t = i * 4
        s.line("pluck", t, bass + " . " + bass + " .", 1, 0.75, 0.64, -0.18)
        for step in [1, 3]:
            s.play("felt", t + step, chord, 0.38, 0.31, -0.3, 0.018)
        s.line("pluck", t, top, 0.5, 0.6, 0.96, 0.21)
        s.line("piano", t, top, 0.5, 0.44, 0.39, -0.07)
        s.play("brush", t + 1, "C4", 0.39, 0.13, 0.33)
    return s


def coast_road():
    # A picked steel-string travel tune with a second guitar playing muted upstrokes.
    s = Score("coast_road", 115, 24, -15.2, 0.16, 1.4)
    for i, (root, strum, hook) in enumerate(
        [
            ("G2", "B3 D4 G4", "G4 . B4 D5 . E5 D5 ."),
            ("D3", "A3 D4 F#4", "A4+ . . . F#4 A4 . ."),
            ("E3", "B3 E4 G4", "G4 . B4 D5 . E5 G5- ."),
            ("C3", "G3 C4 E4", "E5 . D5 . C5- . G4 ."),
            ("A2", "A3 C4 E4", "E4 A4 . B4 C5 . B4 ."),
            ("D3", "A3 D4 F#4", "A4 . . F#4 A4 . . ."),
        ]
    ):
        t = i * 4
        s.play("steel", t, root, 2.3, 0.52, -0.13)
        s.play("bass", t, root, 2, 0.38)
        for at, gain in [(0, 0.21), (1.5, 0.115), (2.5, 0.18), (3.5, 0.13)]:
            s.play("steel", t + at, strum, 0.83 if at == 0 else 0.25, gain, -0.41, 0.018)
        s.line("steel", t, hook, 0.5, 1.2, 0.71, 0.24)
        s.line("tine", t, hook, 0.5, 1.08, 0.42, 0.12)
        s.line("shaker", t + 0.5, "C4 C4- C4 C4-", 1, 0.39, 0.135, 0.34)
        beat(s, t, [0, 2.5], [1, 3], 0.56)
    return s


def last_call():
    # Clock-like double strikes. The octave answers cut through a small speaker.
    s = Score("last_call", 96, 16, -14.7, 0.17, 1.25)
    for t, bass, phrase in [
        (0, "E3", "B4 E5 . B4 G#5 . . ."),
        (4, "C#3", "C#5 E5 . B4 A5 . . ."),
        (8, "A2", "A4 C#5 . A4 E5 . . ."),
        (12, "B2", "B4 D#5 . F#5 B4 . . ."),
    ]:
        s.play("tine", t, bass, 2.7, 0.64)
        s.line("glass", t, phrase, 0.5, 1.5, 0.51, 0.21)
        s.line("piano", t, phrase, 0.5, 0.92, 0.61, -0.16)
        s.line("pulse", t + 2.5, bass + " " + bass + " " + bass + "-", 0.5, 0.28, 0.34, -0.05)
        beat(s, t, [0, 2], [1, 3], 0.44, "rim")
    return s


def signal():
    s = Score("signal", 118, 16, -14.9, 0.14, 1)
    for t, root, phrase in [
        (0, "D3", "D5 . A4 D5 . E5 F5 ."),
        (4, "Bb2", "F5 . D5 . C5 . . ."),
        (8, "F3", "C5 . A4 C5 . F5 G5 ."),
        (12, "C3", "E5 . D5 . C5 . . ."),
    ]:
        s.line("pulse", t, phrase, 0.5, 0.49, 0.53, 0.14)
        s.line("tine", t, phrase, 0.5, 0.65, 0.51, -0.23)
        s.line("pluck", t, phrase, 0.5, 0.4, 0.31, -0.12)
        s.line("bass", t, f"{root} . . {root} {root} . . {root}-", 0.5, 0.62, 0.61)
        s.line("shaker", t + 0.5, "C4- C4 C4- C4", 1, 0.22, 0.14, -0.31)
        beat(s, t, [0, 2], [1, 3], 0.66)
    return s


def lift_off():
    s = Score("lift_off", 124, 32, -15, 0.17, 1.5)
    for i, (root, stabs, lead) in enumerate(
        [
            ("F2", "A3 C4 E4", "C5+ . A4 C5 . G5 E5 ."),
            ("A2", "A3 C4 E4", "E5+ . . C5 . B4 A4 ."),
            ("G2", "B3 D4 G4", "B4+ . G4 B4 . E5 D5 ."),
            ("E2", "G3 B3 E4", "B4+ . . . . . . ."),
            ("F2", "A3 C4 E4", "A4+ . C5 A4 . E5 G5 ."),
            ("A2", "A3 C4 E4", "A5+ . . G5 . E5 C5 ."),
            ("G2", "B3 D4 G4", "D5+ . B4 D5 . G5 E5 ."),
            ("E2", "G3 B3 E4", "B4+ . . A4- B4 . . ."),
        ]
    ):
        t = i * 4
        for j in range(4):
            s.play("pulse", t + j + 0.5, stabs, 0.34, 0.23, -0.31, 0.004)
            s.play("bass", t + j + 0.31, root, 0.59, 0.56, wet=0.2)
        s.line("pulse", t, lead, 0.5, 0.83, 0.76, 0.12)
        s.line("wood", t, lead, 0.5, 0.64, 0.48, 0.3)
        s.line("shaker", t + 0.5, "C4 C4 C4 C4", 1, 0.3, 0.155, 0.28)
        beat(s, t, [0, 1, 2, 3], [1, 3], 0.74)
    return s


def golden_hour():
    # Soft Rhodes-like keys and a late snare. Two little nylon replies.
    s = Score("golden_hour", 79, 16, -16.9, 0.21, 1.8, swing=0.087, human=0.013)
    for i, (root, chord, top) in enumerate(
        [
            ("Db3", "F3 Ab3 C4 Eb4", "Ab4 . . C5 . Eb5 C5- ."),
            ("C3", "Eb3 G3 Bb3 D4", "Bb4 . G4 . . . . ."),
            ("Bb2", "Db3 F3 Ab3 C4", "F4 . . Ab4 . C5 Db5- ."),
            ("Eb3", "G3 C4 Db4 F4", "C5 . Bb4 . Ab4 . . ."),
        ]
    ):
        t = i * 4
        s.play("bass", t, root, 2.56, 0.58)
        s.play("tine", t, chord, 2.76, 0.3, -0.18, 0.022)
        s.line("tine", t, top, 0.5, 1.52, 0.95, 0.19)
        if i % 2:
            s.line("nylon", t + 2, "D4 Eb4- G4" if i == 1 else "F4 Eb4- .", 0.5, 0.9, 0.45, -0.38)
        s.line("shaker", t, "C4- . C4 C4- C4- . C4 .", 0.5, 0.34, 0.083, 0.38)
        beat(s, t, [0, 1.5, 2.5], [1.04, 3.04], 0.48)
    return s


def moonlight():
    s = Score("moonlight", 63, 16, -18, 0.41, 3.2, human=0.019)
    for i, (bass, air, melody) in enumerate(
        [
            ("A2", "E3 B3 C#4", "E5 . . . C#5 . B4- ."),
            ("F#2", "A3 E4", "A4 . . . . . E4- ."),
            ("D3", "A3 E4 F#4", "F#4 . . . A4 . C#5- ."),
            ("E3", "B3 F#4", "B4 . . . E4- . . ."),
        ]
    ):
        t = i * 4
        s.play("felt", t, bass, 3.71, 0.39, -0.15)
        s.play("pad", t, air, 3.52, 0.16, -0.04)
        s.line("felt", t, melody, 0.5, 2.9, 0.93, 0.15)
        s.line("harp", t + 0.5, air, 0.5, 2, 0.26, -0.47, wet=1.4)
    return s


def snow_globe():
    # A waltz for celesta, pizzicato strings and the jingle on a wooden sleigh.
    s = Score("snow_globe", 116, 24, -16.5, 0.23, 1.95)
    for i, (bass, strings, melody) in enumerate(
        [
            ("F3", "A3 C4", "A4+ . C5 . F5 ."),
            ("C3", "G3 Bb3", "E5 . . D5 C5- ."),
            ("D3", "F3 A3", "A4+ . D5 . F5 ."),
            ("A2", "C4 E4", "E5 . . . . ."),
            ("Bb2", "F3 D4", "D5 . F5 . A5- ."),
            ("F3", "A3 C4", "G5 . . F5 E5- ."),
            ("C3", "G3 Bb3", "D5 . C5 . Bb4 ."),
            ("F3", "F3 C4", "A4 . . . . ."),
        ]
    ):
        t = i * 3
        s.play("felt", t, bass, 1.79, 0.52)
        for k in (1, 2):
            s.play("pluck", t + k, strings, 0.39, 0.28, -0.27, 0.012)
        s.line("glass", t, melody, 0.5, 0.93, 0.42, 0.12)
        s.line("piano", t, melody, 0.5, 0.89, 0.59, -0.05)
        s.play("sleigh", t, "C5", 0.46, 0.126, 0.32)
        s.play("sleigh", t + 2, "G5", 0.32, 0.052, -0.3)
    return s


def tide_pool():
    # Water and acoustic harmonics, with a soft swell that follows the bar.
    s = Score("tide_pool", 68, 16, -17.7, 0.30, 2.8, human=0.018)
    for i, (chord, notes, drops) in enumerate(
        [
            ("F3 C4 G4", "A4 . C5 . G4- . . .", "C6 A5-"),
            ("G3 D4 A4", "G4 . . . D4- . . .", "A5 D6-"),
            ("E3 B3 D4", "G4 . B4 . E5- . . .", "B5 G5-"),
            ("A3 C4 E4", "C5 . . . A4- . . .", "E5 A5-"),
        ]
    ):
        t = 4 * i
        s.play("surf", t, "A3", 3.6, 0.074, (-1) ** i * 0.35, wet=0.2)
        s.play("pad", t, chord, 3.52, 0.16, 0.09)
        s.line("nylon", t, notes, 0.5, 1.65, 0.82, -0.18)
        s.line("harp", t + 0.5, chord, 0.5, 1.8, 0.41, 0.32)
        s.line("drop", t + 2.81, drops, 0.21, 0.49, 0.16, -0.25, wet=2)
    return s


def orchard():
    # Two songbirds answering in the garden. Sparse open guitar chords.
    s = Score("orchard", 80, 16, -17, 0.27, 2.1, human=0.014)
    for j, (bass, arp, chord, bird) in enumerate(
        [
            ("G2", "B3 D4 G4 D4", "G3 D4", "D6"),
            ("A2", "A3 E4 A4 E4", "A3 E4", "A5"),
            ("B2", "D4 F#4 B4 F#4", "B3 F#4", "F#6"),
            ("A2", "C#4 E4 A4 E4", "E3 A3", "B5"),
        ]
    ):
        t = j * 4
        s.line("nylon", t, arp, 1, 2.02, 0.63, 0.28)
        s.play("harp", t, bass, 2.7, 0.62, -0.35)
        s.play("pad", t, chord, 3.69, 0.14, 0.12)
        s.line(
            "harp",
            t + 0.5,
            [". B4 A4 .", "E4 . F#4 D4-", "D5 C#5 B4 .", "E4 B4 A4 ."][j],
            1,
            1.6,
            0.31,
            -0.24,
            wet=1.5,
        )
        s.play("songbird", t + 0.19, bird, 0.77 if j % 2 == 0 else 0.51, 0.087, (-1) ** j * 0.49, wet=1.5)
        if not j % 2:
            s.play("songbird", t + 1.05, bird, 0.4, 0.061, 0.44)
        if j < 3:
            s.play(
                "songbird",
                t + 2.56,
                "A5" if not j % 2 else "D6",
                0.54,
                0.061,
                (-1) ** (j + 1) * 0.63,
                wet=2,
            )
        s.play("surf", t, "A3", 3.89, 0.018, -0.29, wet=0.3)
    return s


def banyan():
    # Long flute breaths above a repeating pattern on a handpan.
    s = Score("banyan", 70, 16, -17.2, 0.31, 2.6, human=0.015)
    for i, (bass, chord, pan) in enumerate(
        [
            ("D3", "D3 A3", "D4 . A4 D5- F4 . A4- ."),
            ("C3", "G3 D4", "C4 . E4- . G4 . E4 D4-"),
            ("Bb2", "F3 A3", "D4 . F4 A4- F4 . D5- ."),
            ("D3", "D3 A3", "A3 . F4- G4 A4 . D4 ."),
        ]
    ):
        t = i * 4
        s.play("harp", t, bass, 3.29, 0.46, -0.11)
        s.play("pad", t, chord, 3.57, 0.18, 0.17)
        s.line("handpan", t, pan, 0.5, 1.54, 0.57, -0.25)
        s.line("steel", t + 0.47, chord, 1.94, 1.76, 0.18, 0.34, wet=1.5)
    for at, n, d, g in [
        (0.52, "A4", 1.43, 0.66),
        (2, "C5", 0.61, 0.48),
        (2.67, "D5", 1.29, 0.56),
        (4, "E5", 1.58, 0.63),
        (5.72, "D5", 0.91, 0.42),
        (7.96, "A4", 1.55, 0.57),
        (9.63, "C5", 0.37, 0.47),
        (10.08, "D5", 1.46, 0.65),
        (11.57, "A4", 0.62, 0.51),
        (12.34, "G4", 0.49, 0.47),
        (12.99, "F4", 1.48, 0.55),
    ]:
        s.play("flute", at, n, d, g * 0.64, 0.17, wet=1.14)
    return s


ALARM_SCORES = [
    skylight,
    daybreak,
    cafe,
    wind_chimes,
    first_steps,
    buttercup,
    coast_road,
    last_call,
    signal,
    lift_off,
    golden_hour,
    moonlight,
    snow_globe,
    tide_pool,
    orchard,
    banyan,
]
