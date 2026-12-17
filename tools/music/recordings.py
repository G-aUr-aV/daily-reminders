"""Pitched CC0 single notes. The build never fetches anything from here."""

import csv
from functools import lru_cache
from hashlib import sha256
from pathlib import Path
from urllib.parse import quote
from urllib.request import urlopen

import numpy as np
import soundfile as sf
from scipy.signal import butter, sosfilt

META = "facebookincubator/Meta-open-sound/514c926efecdb3c7812bf00eedf8e5c8d61dd681/"
VERSILIAN = "sgossner/VSCO-2-CE/440300901dfe9275fd84e0b7763af1f8443ae62e/"
CACHE = Path(__file__).resolve().parents[2] / "local-review/sound/samples"
with Path(__file__).with_name("recordings.tsv").open() as source:
    NOTES = {}
    for row in csv.DictReader(source, delimiter="\t"):
        NOTES.setdefault(row["instrument"], {})[int(row["midi"])] = row


def recording(row, download=False):
    path = row["path"]
    target = CACHE / Path(path).name
    if download and not target.exists():
        repo = META if path.startswith("systems/instruments/") else VERSILIAN
        url = "https://raw.githubusercontent.com/" + repo + quote(path)
        with urlopen(url, timeout=60) as response:
            data = response.read(8_000_000)
        if sha256(data).hexdigest() != row["sha256"]:
            raise ValueError(f"Unrecognized recording: {path}")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(data)
    if sha256(target.read_bytes()).hexdigest() != row["sha256"]:
        raise ValueError(f"Recording changed: {path}")
    return target


@lru_cache(maxsize=80)
def source_note(instrument, root):
    spec = NOTES[instrument][root]
    samples, sr = sf.read(recording(spec), always_2d=True)
    mono = samples.mean(axis=1)
    # Align the strikes without cutting off string noise. Filter subsonic rumble.
    onset = np.argmax(np.abs(mono) > 0.03 * np.max(np.abs(mono)))
    mono = mono[max(0, onset - int(0.004 * sr)) :][: sr * 7]
    mono = sosfilt(butter(2, 52, "high", fs=sr, output="sos"), mono)
    return mono, sr, root + float(spec["cents"]) / 100


def pitched(instrument, pitch, t):
    root = min(NOTES[instrument], key=lambda note: abs(pitch - note))
    samples, sr, tuned = source_note(instrument, root)
    pos = t * sr * 2 ** ((pitch - tuned) / 12)
    return np.interp(pos, np.arange(len(samples)), samples, right=0)


if __name__ == "__main__":
    for instrument in NOTES.values():
        for note in instrument.values():
            recording(note, download=True)
