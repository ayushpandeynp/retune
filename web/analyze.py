"""Estimate how far a recording's tuning sits from the A440 grid.

Every detected pitch peak is reduced to its deviation from the nearest
equal-tempered semitone (-50..+50 cents). Because those deviations wrap around
at +/-50, they're averaged as angles on a circle (weighted by loudness). The
angle of the mean is the offset; its length (0..1) is how consistent the notes are.
"""
import sys

import librosa
import numpy as np

SR = 22050
MAX_SECONDS = 240


def estimate_offset(path):
    y, _ = librosa.load(path, sr=SR, mono=True, duration=MAX_SECONDS)
    # Drop drums/transients so pitch peaks come from tonal instruments.
    y = librosa.effects.harmonic(y, margin=2.0)

    S = np.abs(librosa.stft(y, n_fft=4096, hop_length=1024))
    pitches, mags = librosa.piptrack(S=S, sr=SR, fmin=70, fmax=2000, threshold=0.1)
    mask = pitches > 0
    freqs, weights = pitches[mask], mags[mask]
    if freqs.size < 50:
        raise ValueError("Not enough pitched content found in the audio")

    # Keep only the stronger half of the peaks to cut noise.
    keep = weights >= np.median(weights)
    freqs, weights = freqs[keep], weights[keep]

    midi = 69 + 12 * np.log2(freqs / 440.0)
    dev = midi - np.round(midi)  # semitones, in [-0.5, 0.5]

    vec = np.sum(weights * np.exp(2j * np.pi * dev)) / np.sum(weights)
    cents = float(np.angle(vec) / (2 * np.pi) * 100)
    confidence = float(np.abs(vec))

    hist, _ = np.histogram(dev * 100, bins=50, range=(-50, 50), weights=weights)
    hist = hist / hist.max()

    return {
        "cents": round(cents, 1),
        "a4": round(440 * 2 ** (cents / 1200), 2),
        "confidence": round(confidence, 3),
        "histogram": [round(float(h), 3) for h in hist],
    }


if __name__ == "__main__":
    print(estimate_offset(sys.argv[1]))
