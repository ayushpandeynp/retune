import json
import re
import shutil
import subprocess
from pathlib import Path

from fastapi import FastAPI, HTTPException
from fastapi.responses import FileResponse
from fastapi.staticfiles import StaticFiles
from pydantic import BaseModel

from analyze import estimate_offset

ROOT = Path(__file__).parent
CACHE = ROOT / "cache"
CACHE.mkdir(exist_ok=True)

YTDLP = shutil.which("yt-dlp") or "/opt/homebrew/bin/yt-dlp"
FFMPEG = shutil.which("ffmpeg") or "/opt/homebrew/bin/ffmpeg"

app = FastAPI()


class AnalyzeRequest(BaseModel):
    url: str


def video_id(url):
    m = re.search(r"(?:v=|youtu\.be/|shorts/|embed/|live/)([\w-]{11})", url)
    return m.group(1) if m else None


def download_wav(url):
    """Download a video's audio and convert it to mono WAV. Returns (id, title, wav path)."""
    proc = subprocess.run(
        [
            YTDLP, "--no-playlist", "-f", "bestaudio/best",
            "--ffmpeg-location", FFMPEG,
            "-o", str(CACHE / "%(id)s.%(ext)s"),
            "--no-simulate", "--print", "after_move:%(id)s\t%(title)s\t%(filepath)s",
            url,
        ],
        capture_output=True, text=True, timeout=600,
    )
    if proc.returncode != 0:
        err = proc.stderr.strip().splitlines()
        raise HTTPException(400, f"Download failed: {err[-1] if err else 'unknown error'}")
    vid, title, src = proc.stdout.strip().splitlines()[-1].split("\t", 2)

    wav = CACHE / f"{vid}.wav"
    subprocess.run(
        [FFMPEG, "-y", "-loglevel", "error", "-i", src, "-ac", "1", "-ar", "22050", str(wav)],
        check=True, timeout=300,
    )
    Path(src).unlink(missing_ok=True)
    return vid, title, wav


@app.post("/api/analyze")
def analyze(req: AnalyzeRequest):
    vid = video_id(req.url)
    cached = CACHE / f"{vid}.json" if vid else None
    if cached and cached.exists():
        return json.loads(cached.read_text())

    vid, title, wav = download_wav(req.url)
    try:
        result = estimate_offset(str(wav))
    except ValueError as e:
        raise HTTPException(422, str(e))
    finally:
        wav.unlink(missing_ok=True)

    result.update(id=vid, title=title)
    (CACHE / f"{vid}.json").write_text(json.dumps(result))
    return result


@app.get("/")
def index():
    return FileResponse(ROOT / "static" / "index.html")


app.mount("/static", StaticFiles(directory=ROOT / "static"), name="static")
