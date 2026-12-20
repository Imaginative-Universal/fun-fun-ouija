"""ElevenLabs helpers (copied from Agent Jones tools/vo/el.py).

The key is read at run time from ELEVENLABS_API_KEY or D:/Source/Repos/monsters-pico/.env.local.
It is never printed and never written to any file.
"""
import os
import sys
import time
from pathlib import Path

import requests

API = "https://api.elevenlabs.io"
ENV = Path(r"D:\Source\Repos\monsters-pico\.env.local")


def key():
    k = os.environ.get("ELEVENLABS_API_KEY")
    if k:
        return k
    for line in ENV.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if line.startswith("ELEVENLABS_API_KEY="):
            return line.split("=", 1)[1].strip().strip('"').strip("'")
    sys.exit("no ELEVENLABS_API_KEY")


def call(method, path, **kw):
    for attempt in range(5):
        r = requests.request(method, API + path, headers={"xi-api-key": key()}, timeout=300, **kw)
        if r.status_code in (429, 500, 502, 503) and attempt < 4:
            time.sleep(4 * (attempt + 1))
            continue
        if r.status_code >= 400:
            sys.exit(f"HTTP {r.status_code} {path}: {r.text[:600]}")
        return r


def tts(text, voice_id, model, settings, seed=None, fmt="pcm_24000", lang=None):
    body = {"text": text, "model_id": model, "voice_settings": settings}
    if seed is not None:
        body["seed"] = seed
    if lang:
        body["language_code"] = lang
    r = call("POST", f"/v1/text-to-speech/{voice_id}", params={"output_format": fmt}, json=body)
    return r.content


def stt(path, lang):
    with open(path, "rb") as f:
        r = call("POST", "/v1/speech-to-text", files={"file": (Path(path).name, f)},
                 data={"model_id": "scribe_v1", "language_code": "zh" if lang == "zh" else "en",
                       "tag_audio_events": "false", "timestamps_granularity": "word"})
    return r.json()
