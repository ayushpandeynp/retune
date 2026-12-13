#!/bin/bash
# Start the Song Tuner server and open it in the browser.
cd "$(dirname "$0")"
export PATH="/opt/homebrew/bin:$PATH"
PORT=8765
(sleep 2 && open "http://localhost:$PORT") &
exec .venv/bin/python -W ignore -m uvicorn server:app --port "$PORT"
