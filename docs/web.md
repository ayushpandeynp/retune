# Web app

<img src="images/web-song.png" width="300" alt="Web app, Song tab">

A small FastAPI server plus a static page. The server downloads a YouTube video's audio, measures its
tuning offset and returns it; the page has the same Tune and Song tabs as the Android app, with the tuner
running in the browser through the Web Audio API.

## Setup

```bash
brew install ffmpeg yt-dlp
cd web
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
./run.sh
```

`run.sh` starts the server on port 8765 and opens `http://localhost:8765`. The browser asks for
microphone access the first time the Tune tab opens. Browsers only allow the microphone on `localhost`
or HTTPS, so to use it from a phone on the same network you need an HTTPS setup (for example a tunnel).

If downloads start failing, update yt-dlp first (`brew upgrade yt-dlp`); YouTube changes often.

## API

`POST /api/analyze` with `{"url": "<YouTube link>"}` returns:

```json
{
  "id": "dQw4w9WgXcQ",
  "title": "…",
  "cents": 10.2,
  "a4": 442.6,
  "confidence": 0.357,
  "histogram": [0.22, 0.18, …]
}
```

- `cents`: offset from A440, between −50 and +50
- `a4`: matching reference frequency in Hz
- `confidence`: 0–1 (shown as bars: > 0.4 high, > 0.2 medium, else low)
- `histogram`: 50 bins of 2 cents each from −50 to +50, normalised to a maximum of 1

Results are cached in `web/cache/<video id>.json`, so analysing the same link again is instant. The
downloaded audio is deleted after analysis.

## Analysis

`analyze.py` loads up to 240 s of audio at 22 050 Hz and keeps only the harmonic part
(`librosa.effects.harmonic`) to drop drums. It then finds spectral peaks between 70 and 2000 Hz with
`librosa.piptrack`, keeps the stronger half, and takes the weighted circular mean of their deviations
from the A440 grid. See [how-it-works.md](how-it-works.md).
