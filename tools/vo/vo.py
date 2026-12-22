"""Koko's voice and the fox's (ElevenLabs), from the lesson scripts. Who speaks a line: its "who", or Koko.

Every "say" beat in app/src/main/assets/script (the later playthroughs in r2 to r5) is recorded once, transcribed back, and recorded again (up to
TRIES) only if it was misheard: the month's quota is small. Build trims, levels, darkens the voice by the lesson's stage
and writes app/src/main/assets/vo/<id>.ogg plus env.json, the loudness every 50 ms that moves her mouth.

    python tools/vo/vo.py list
    python tools/vo/vo.py record [--lesson l1] [--only id,id] [--redo]
    python tools/vo/vo.py build [--force]

Takes are kept in tools/vo/takes (not in git). The API key is read at run time by el.py and never printed or written.
"""
import argparse
import difflib
import json
import re
import subprocess
import sys
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
sys.path.insert(0, str(HERE))
import el  # noqa: E402

sys.stdout.reconfigure(encoding="utf-8")
SCRIPT = ROOT / "app/src/main/assets/script"
OUT = ROOT / "app/src/main/assets/vo"
TAKES = HERE / "takes"
MANIFEST = HERE / "manifest.json"
CAST = json.loads((HERE / "cast.json").read_text(encoding="utf-8"))
RATE = 24000
TRIES = 3
GOOD = 0.86

# The voice by Koko's stage: an octave-down double creeps in under her, then a room that is too big.
DARK = {
    0: "", 1: "", 2: "",
    3: "asplit[a][b];[b]asetrate={r}*0.75,aresample={r},atempo=1.3333,volume=0.20[c];[a][c]amix=2:normalize=0",
    4: "asetrate={r}*0.96,aresample={r},atempo=1.0417,asplit[a][b];[b]asetrate={r}*0.5,aresample={r},atempo=2.0,volume=0.55[c];[a][c]amix=2:normalize=0",
    # From here the fangs: lower again, a growl under it (the deep voice torn by a fast tremolo), and a room too big.
    5: "asetrate={r}*0.88,aresample={r},atempo=1.1364,asplit=3[a][b][d];[b]asetrate={r}*0.5,aresample={r},atempo=2.0,volume=0.75[c];"
       "[d]asetrate={r}*0.6,aresample={r},atempo=1.6667,tremolo=f=34:d=0.85,lowpass=f=1400,volume=0.6[e];[a][c][e]amix=3:normalize=0,aecho=0.8:0.5:60|97:0.24|0.15",
    6: "asetrate={r}*0.76,aresample={r},atempo=1.3158,asplit=3[a][b][d];[b]asetrate={r}*0.5,aresample={r},atempo=2.0,volume=0.95[c];"
       "[d]asetrate={r}*0.55,aresample={r},atempo=1.8182,tremolo=f=27:d=0.9,lowpass=f=1200,volume=0.8[e];[a][c][e]amix=3:normalize=0,aecho=0.8:0.55:80|131|197:0.3|0.22|0.14",
    # The fox out of the mask, another voice altogether (cast "fox", a man's, deep already): a shade lower, an octave below that,
    # a growl, and a little of the same words whispered. Close and dry, because it is said into the player's face.
    7: "asetrate={r}*0.85,aresample={r},atempo=1.1765,asplit=4[a][b][d][w];[b]asetrate={r}*0.5,aresample={r},atempo=2.0,lowpass=f=700,volume=0.55[c];"
       "[d]asetrate={r}*0.7,aresample={r},atempo=1.4286,tremolo=f=23:d=0.9,lowpass=f=900,volume=0.55[e];"
       "[w]highpass=f=1200,afftfilt=real='hypot(re,im)*cos((random(0)*2-1)*6.28)':imag='hypot(re,im)*sin((random(1)*2-1)*6.28)':win_size=512:overlap=0.8,volume=0.6[v];"
       "[a][c][e][v]amix=4:normalize=0,equalizer=f=2600:t=q:w=1:g=3,acompressor=threshold=0.12:ratio=3:attack=5:release=120,aecho=0.8:0.5:43|71:0.14|0.08",
}


# The fox speaks from all round the player (audio/Around.kt): beside the line itself, from in front, a deep double that comes
# a little late from both sides behind, and a whisper that goes round the head. One file each, assets/vo_deep/<id>_<layer>.ogg.
DEEP = {
    "low": "asetrate={r}*0.52,aresample={r},atempo=1.9231,tremolo=f=19:d=0.45,lowpass=f=1500,aecho=0.8:0.6:110|190:0.35|0.2,adelay=45,loudnorm=I=-18:TP=-1.5:LRA=11",
    "hiss": "asetrate={r}*0.85,aresample={r},atempo=1.1765,highpass=f=900,afftfilt=real='hypot(re,im)*cos((random(0)*2-1)*6.28)':imag='hypot(re,im)*sin((random(1)*2-1)*6.28)':win_size=512:overlap=0.8,"
            "aecho=0.8:0.5:70|140:0.3|0.2,adelay=90,loudnorm=I=-20:TP=-1.5:LRA=11",
}


def lines():
    """[(id, speaker, stage, text)] in script order."""
    for f in sorted(SCRIPT.rglob("*.json")):
        d = json.loads(f.read_text(encoding="utf-8"))
        for b in d["beats"]:
            if "say" in b:
                if "{" in b.get("spoken", b["text"]):
                    sys.exit(f"{b['say']}: a voiced line cannot hold a fact: {b['text']}")
                yield d["id"], b["say"], b.get("who", "koko"), int(b.get("stage", d["stage"])), b.get("spoken", b["text"])
                # What is said from behind the player while she speaks: her own first voice.
                if "under" in b:
                    yield d["id"], b["under"], "koko", 0, b["undertext"]


# Lines that can come in any lesson are built once in each of her voices: <id>.ogg, and <id>_s3.ogg and up.
ANY = (3, 4, 5, 6)


def voices():
    """Every file there is to build: (its name, whose take, stage)."""
    for lesson, lid, _who, stage, _text in lines():
        yield lid, lid, stage
        if lesson == "common":
            for n in ANY:
                yield f"{lid}_s{n}", lid, n


def words(s):
    return re.findall(r"[a-z0-9']+", s.lower().replace("’", "'").replace("-", " "))


def ff(*args, **kw):
    p = subprocess.run(["ffmpeg", "-hide_banner", "-nostats", "-loglevel", "error", "-y", *args], capture_output=True, **kw)
    if p.returncode:
        sys.exit(p.stderr.decode(errors="replace"))
    return p.stdout


def manifest():
    return json.loads(MANIFEST.read_text(encoding="utf-8")) if MANIFEST.exists() else {}


def record(a):
    man, only = manifest(), set(a.only.split(",")) if a.only else None
    TAKES.mkdir(exist_ok=True)
    spent = 0
    for lesson, lid, who, _stage, text in lines():
        if (only and lid not in only) or (a.lesson and lesson != a.lesson):
            continue
        if not a.redo and man.get(lid, {}).get("text") == text and (TAKES / f"{lid}.wav").exists():
            continue
        c, best = CAST[who], None
        for n in range(TRIES):
            pcm = el.tts(text, c["voice_id"], c["model"], c["settings"], seed=701 + n)
            spent += len(text)
            wav = TAKES / f"{lid}_{n}.wav"
            ff("-f", "s16le", "-ar", str(RATE), "-ac", "1", "-i", "-", str(wav), input=pcm)
            heard = el.stt(wav, "en").get("text", "")
            sc = difflib.SequenceMatcher(a=words(text), b=words(heard), autojunk=False).ratio()
            if best is None or sc > best[0]:
                best = (sc, wav, heard)
            if sc >= GOOD:
                break
        best[1].replace(TAKES / f"{lid}.wav")
        for n in range(TRIES):
            (TAKES / f"{lid}_{n}.wav").unlink(missing_ok=True)
        man[lid] = {"text": text, "score": round(best[0], 3), "heard": best[2]}
        MANIFEST.write_text(json.dumps(man, ensure_ascii=False, indent=1), encoding="utf-8")
        print(f"{lid:16} {best[0]:.2f}" + ("" if best[0] >= GOOD else f"  CHECK: {text!r} heard {best[2]!r}"))
    print("characters sent:", spent)


def build(a):
    OUT.mkdir(parents=True, exist_ok=True)
    env, live, n = {}, set(), 0
    trim = "silenceremove=start_periods=1:start_threshold=-45dB:start_silence=0.06"
    for lid, take, stage in voices():
        live.add(lid)
        src, out = TAKES / f"{take}.wav", OUT / f"{lid}.ogg"
        if not src.exists():
            print("not recorded:", lid)
            continue
        if a.force or not out.exists() or out.stat().st_mtime < src.stat().st_mtime:
            dark = DARK[stage].format(r=RATE)
            tail = f"{trim},areverse,{trim},areverse"
            # The effects work on a sample rate of RATE: a take of another one would come out slowed down.
            chain = f"[0:a]aresample={RATE},{tail}[t];[t]{dark + ',' if dark else ''}loudnorm=I=-16:TP=-1.5:LRA=11,aresample={RATE}[o]"
            ff("-i", str(src), "-filter_complex", chain, "-map", "[o]", "-ac", "1", "-c:a", "libvorbis", "-q:a", "4", str(out))
            n += 1
        for layer, f in DEEP.items() if stage == 7 else ():
            deep = OUT.parent / "vo_deep" / f"{lid}_{layer}.ogg"
            deep.parent.mkdir(exist_ok=True)
            if a.force or not deep.exists() or deep.stat().st_mtime < src.stat().st_mtime:
                ff("-i", str(src), "-filter_complex", f"[0:a]aresample={RATE},{trim},areverse,{trim},areverse,{f.format(r=RATE)},aresample={RATE}[o]", "-map", "[o]", "-ac", "1", "-c:a", "libvorbis", "-q:a", "3", str(deep))
        x = np.frombuffer(ff("-i", str(out), "-f", "s16le", "-ar", str(RATE), "-ac", "1", "-"), np.int16).astype(np.float32)
        step = RATE // 20
        x = np.pad(x, (0, -len(x) % step)).reshape(-1, step)
        r = np.sqrt((x * x).mean(1))
        top = np.percentile(r, 95) + 1e-6
        env[lid] = "".join(str(int(v)) for v in np.clip(r / top * 9, 0, 9))
    for f in OUT.glob("*.ogg"):
        if f.stem not in live:
            f.unlink()
    (OUT / "env.json").write_text(json.dumps(env, indent=0), encoding="utf-8")
    print("encoded", n, "of", len(env))


def show(_a):
    total = 0
    for lesson, lid, who, stage, text in lines():
        total += len(text)
        print(f"{lesson} {lid:16} {who} {stage} {text}")
    print("characters:", total)


p = argparse.ArgumentParser()
p.add_argument("cmd", choices=["list", "record", "build"])
p.add_argument("--lesson")
p.add_argument("--only")
p.add_argument("--redo", action="store_true")
p.add_argument("--force", action="store_true")
args = p.parse_args()
{"list": show, "record": record, "build": build}[args.cmd](args)
