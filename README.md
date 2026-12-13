<p align="center">
  <img src="web/static/icon.svg" width="96" alt="Retune icon">
</p>

<h1 align="center">Retune</h1>

<p align="center">A guitar tuner that calibrates to the song you're playing along with.</p>

<p align="center">
  <img src="docs/images/android-tune.png" width="260" alt="Tune tab: dial and headstock, in tune">
  &nbsp;&nbsp;
  <img src="docs/images/android-song.png" width="260" alt="Song tab: listening to a song">
</p>

## Why

Many recordings are not tuned to A4 = 440 Hz. Bands tune to 432 or 444 Hz, tape machines
drift, and tracks get sped up or slowed down. If you tune to a normal tuner and play along, every
note is slightly off even though your guitar is in tune with itself.

Retune measures how far a song sits from A440 (for example "+12¢, A4 = 443.1 Hz") and then tunes
your guitar to standard tuning **shifted by that amount**.

## Two versions

| | Android app | Web app |
|---|---|---|
| Calibrates from | the song playing out loud (phone mic, up to 30 s) | a YouTube link |
| Runs | on the phone, offline | locally on your computer (Python server + browser) |
| Folder | [`android/`](android/) | [`web/`](web/) |

Both have the same two tabs:

- **Tune**: dial gauge plus a guitar headstock. The screen turns red, amber or green as you get
  close. Pegs ring green once a string is in tune. Tap a peg to lock onto that string and hear a
  reference tone. Listening starts automatically.
- **Song**: calibrate to a song. You get the song's A4, the offset in cents, a confidence meter
  and a histogram of note deviations. **Apply** sends the A4 to the tuner (on Android you can
  apply early, without waiting the full 30 s).

Supported tunings: E Standard, E♭ Standard, D Standard, Drop D, Drop C♯, Drop C, Open G, DADGAD.
A4 can also be set by hand (415–466 Hz).

## Quick start

### Android

Download `Retune.apk` from the [Releases](https://github.com/ayushpandeynp/retune/releases) page,
open it on your phone and allow "install unknown apps". No root needed. To build it yourself, see
[docs/android.md](docs/android.md).

### Web

Requires Python 3.9+ and Homebrew's `ffmpeg` and `yt-dlp`.

```bash
brew install ffmpeg yt-dlp
cd web
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
./run.sh            # opens http://localhost:8765
```

More detail: [docs/web.md](docs/web.md).

## How it works

**Calibration** finds every strong spectral peak in the music (Hann window, 4× zero-padded FFT,
parabolic peak interpolation). It measures each peak's distance from the nearest A440 semitone and
averages those deviations with a weighted **circular mean**, because deviations wrap around at
±50 cents. The mean's direction is the offset; its length is the confidence.

**Tuning** measures the string's period with the **YIN** algorithm, takes a median of the last
five readings, picks the nearest string and shows the error in cents against targets computed from
the calibrated A4.

Pitch can only reveal the offset *within* a semitone, so a song in E♭ standard looks like E
standard at A440. Pick the tuning yourself; the calibration still applies.

The full explanation is in [docs/how-it-works.md](docs/how-it-works.md) and the
[technical report (PDF)](docs/retune-report.pdf).

## Accuracy

Measured on synthetic signals with known pitch, using the same code as the apps:

- Tuner: within 0.02 cents on all six open strings.
- Calibration: within about 1 cent on chords with vibrato, random detuning and noise, including
  offsets near ±50 cents.

## Project layout

```
android/     Android app (Java, plain SDK tools, no Gradle)
  src/dev/songtuner/   Dsp, MicEngine, MainActivity, DialView, HeadstockView, SongViews, ...
  test/                desktop JVM checks for the DSP code
  build.sh             builds a signed APK (or runs tests with `./build.sh test`)
web/         Web app
  server.py            FastAPI server: downloads audio with yt-dlp, caches results
  analyze.py           librosa-based tuning estimation
  static/              tuner UI (HTML/CSS/JS, Web Audio)
docs/        How it works, build notes, technical report, screenshots
```

## Note on YouTube

The web app downloads audio with `yt-dlp` to analyze it locally. Downloading from YouTube may be
against YouTube's Terms of Service; use it only for personal use and content you have the right to
download.

## License

[MIT](LICENSE)
