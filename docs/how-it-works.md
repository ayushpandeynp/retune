# How Retune works

A short version of the [technical report (PDF)](retune-report.pdf), which explains everything from
the basics with diagrams and formulas.

## Notes and cents

With reference pitch *A* for A4, note number *m* (MIDI numbering, A4 = 69) has frequency

    f(m) = A · 2^((m − 69) / 12)

Small differences are measured in **cents**, hundredths of a semitone:

    cents = 1200 · log2(f / f_ref)

A recording tuned to A4 = 444 Hz sits 1200 · log2(444/440) ≈ **+15.7 cents** above standard. Retune finds
that number and uses the matching *A* for all string targets. The low E target, for example, becomes
83.16 Hz instead of 82.41 Hz.

## Calibration

1. **Capture.** Mic audio arrives at 48 kHz with the phone's voice processing turned off. The app
   analyses a sliding window of 8192 samples (≈ 171 ms) every 2048 samples (≈ 43 ms).
2. **Skip silence.** Windows with RMS below 0.001 are ignored.
3. **Spectrum.** Each window gets a Hann window and is zero-padded 4× to 32 768 points before the FFT, so
   peaks can be located precisely.
4. **Peaks.** Local maxima between 80 and 2000 Hz that are within 26 dB of the strongest are kept. A
   parabola through the log-magnitudes of each peak and its neighbours gives the exact frequency.
5. **Deviation.** Each peak becomes a fractional note number. Subtracting the nearest whole number
   gives its deviation *d* from the A440 grid, between −50 and +50 cents. The note itself doesn't matter:
   in a shifted recording every note has about the same *d*.
6. **Circular mean.** Deviations wrap around (+49¢ and −49¢ are neighbours), so each becomes a unit
   vector at angle 2π·d, weighted by peak strength. The angle of the sum is the offset; its length
   divided by the total weight (0–1) is the confidence.
7. **Result.** `A4 = 440 · 2^(offset/1200)`. The estimate updates live; Apply can be pressed as soon
   as about half a second of music has been analysed.

**Limitation:** only the offset *within* a semitone can be measured. E♭ standard at A440 looks the
same as E standard at A440, so the tuning itself is chosen by the player.

## Tuning

1. The last 4096 samples (≈ 85 ms) are checked every 43 ms. Windows quieter than RMS 0.0012 are
   ignored. This is kept low because the raw mic signal has no automatic gain.
2. **YIN** finds the period: the difference function d(τ) = Σ (xᵢ − xᵢ₊τ)², normalised by its
   running mean, then the first dip below 0.12 is followed to its minimum and refined with parabolic
   interpolation. Frequency = sample rate / τ. Range 60–1200 Hz.
3. The median of the last five readings ignores glitches at the moment of plucking.
4. The nearest string (or the locked one) gives the error in cents. Within 3¢ shows green, within
   10¢ amber, otherwise red. The colour is applied to the pointer, the peg and the whole screen.

## Accuracy

From `android/build.sh test` (synthetic signals, same code as the app):

| True A4 | True offset | Estimated | Confidence |
|---|---|---|---|
| 440.0 | 0.0¢ | −0.7¢ | 0.82 |
| 432.0 | −31.8¢ | −31.9¢ | 0.81 |
| 444.0 | +15.7¢ | +15.9¢ | 0.81 |
| 452.0 | +46.6¢ | +46.0¢ | 0.82 |
| 428.0 | −47.9¢ | −47.9¢ | 0.81 |

YIN is within 0.02¢ on all six open strings.

## Web version differences

The web app analyses the recording itself (downloaded from YouTube) instead of mic audio. It
removes percussion with harmonic/percussive separation and uses `librosa.piptrack` for peak finding.
The rest is the same circular-mean method. See [web.md](web.md).
