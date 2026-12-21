"""Koko's lines recorded through the ElevenLabs connector's flows (half price there in December 2026), fetched for vo.py.

The connector makes the takes; they land in the account's history with their text and settings. This finds the ones
that are lines of the scripts and not yet kept, writes them to takes/<id>.wav, has each transcribed back as vo.py does,
and lists what is still missing or was misheard. Fetching costs nothing; the transcribing is what vo.py always did.

    python tools/vo/flows.py status        what the history holds of the lines still wanted
    python tools/vo/flows.py fetch         keep them
    python tools/vo/flows.py better        for lines that were misheard, hear any other takes made and keep the best
"""
import difflib
import json
import sys
from concurrent.futures import ThreadPoolExecutor

CMD = sys.argv[1] if len(sys.argv) > 1 else "status"
sys.argv = ["vo.py", "list"]
import contextlib  # noqa: E402
import io  # noqa: E402


class Quiet(io.StringIO):
    def reconfigure(self, **_): pass


with contextlib.redirect_stdout(Quiet()):
    import vo  # noqa: E402
import el  # noqa: E402



def wanted():
    return [(i, t, w) for _, i, w, _s, t in vo.lines() if not (vo.TAKES / f"{i}.wav").exists()]


def history(who):
    """{text: [history ids, newest first]} of the takes made by flows in the voice of [who] of the cast, with its settings."""
    C = vo.CAST[who]
    out, after = {}, None
    while True:
        q = {"page_size": 1000, "voice_id": C["voice_id"], **({"start_after_history_item_id": after} if after else {})}
        d = el.call("GET", "/v1/history", params=q).json()
        for h in d["history"]:
            s = h.get("settings") or {}
            if h.get("source") == "Flows" and h["model_id"] == C["model"] and all(abs(s.get(k, -1) - v) < 1e-6 for k, v in C["settings"].items()):
                out.setdefault(h["text"].strip(), []).append(h["history_item_id"])
        if not d.get("has_more"): return out
        after = d["last_history_item_id"]


def hear(lid, text, item):
    raw = el.call("GET", f"/v1/history/{item}/audio").content
    wav = vo.TAKES / f"{lid}.{item}.part.wav"
    vo.ff("-i", "-", "-ar", str(vo.RATE), "-ac", "1", str(wav), input=raw)
    heard = el.stt(wav, "en").get("text", "")
    score = difflib.SequenceMatcher(a=vo.words(text), b=vo.words(heard), autojunk=False).ratio()
    return wav, {"text": text, "score": round(score, 3), "heard": heard, "item": item}


def keep(job):
    wav, m = hear(*job)
    wav.replace(vo.TAKES / f"{job[0]}.wav")
    return job[0], m


def better(have):
    man = vo.manifest()
    for _, lid, who, _s, text in vo.lines():
        m = man.get(lid, {})
        if m.get("score", 1) >= vo.GOOD or "item" not in m: continue
        for item in have[who].get(text.strip(), []):
            if item == m["item"]: continue
            wav, n = hear(lid, text, item)
            print(f"{lid} {m['score']:.2f} {m['heard']!r} -> {n['score']:.2f} {n['heard']!r}")
            if n["score"] > m["score"]:
                wav.replace(vo.TAKES / f"{lid}.wav")
                m = man[lid] = n
            else: wav.unlink()
    vo.MANIFEST.write_text(json.dumps(man, ensure_ascii=False, indent=1), encoding="utf-8")


def main():
    have = {w: history(w) for w in vo.CAST}
    if CMD == "better": return better(have)
    want = wanted()
    ready = [(i, t, have[w][t.strip()][0]) for i, t, w in want if t.strip() in have[w]]
    print("wanted", len(want), "made", len(ready), "still to make", len(want) - len(ready), "takes made twice", sum(len(v) - 1 for h in have.values() for v in h.values()))
    if CMD != "fetch": return
    man = vo.manifest()
    with ThreadPoolExecutor(4) as pool:
        for lid, m in pool.map(keep, ready):
            man[lid] = m
            if m["score"] < vo.GOOD: print(f"CHECK {lid} {m['score']:.2f}: {m['text']!r} heard {m['heard']!r}")
    vo.MANIFEST.write_text(json.dumps(man, ensure_ascii=False, indent=1), encoding="utf-8")
    print("kept", len(ready))


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main()
