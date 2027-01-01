#!/usr/bin/env python3
"""Generate every line in voice/lines once with ElevenLabs (eleven_v4).

Each line becomes voice/clips/<speaker>/<situation>_<n>.mp3. A clip that already
exists is never generated again. Lines already made in an ElevenLabs flow are
downloaded from the account history instead of being generated a second time.
The API key is sent by the environment's network proxy; the xi-api-key header
here is a placeholder it overwrites.
"""
import glob, json, os, re, sys, time, urllib.request, urllib.error
from concurrent.futures import ThreadPoolExecutor

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
API = "https://api.elevenlabs.io"
HDR = {"xi-api-key": os.environ.get("ELEVENLABS_API_KEY", "proxy-injected")}
MODEL = "eleven_v4"
SINCE = int(os.environ.get("HISTORY_SINCE", "0"))

def req(path, body=None, tries=6):
    for t in range(tries):
        h = dict(HDR)
        data = None
        if body is not None:
            data = json.dumps(body).encode(); h["Content-Type"] = "application/json"
        try:
            with urllib.request.urlopen(urllib.request.Request(API + path, data=data, headers=h), timeout=120) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            msg = e.read()[:300]
            if e.code in (429, 500, 502, 503, 504) and t < tries - 1:
                time.sleep(2 + 3 * t); continue
            raise RuntimeError(f"{e.code} {path}: {msg}")
        except urllib.error.URLError:
            if t < tries - 1: time.sleep(2 + 3 * t); continue
            raise

def lines():
    out = []
    for f in sorted(glob.glob(os.path.join(ROOT, "lines", "*.txt"))):
        spk = os.path.basename(f)[:-4]; voice = None; sit = None; n = 0
        for l in open(f, encoding="utf-8"):
            l = l.rstrip("\n")
            m = re.search(r"\b([A-Za-z0-9]{20})\b", l) if l.startswith("# ") and voice is None else None
            if m: voice = m.group(1); continue
            if l.startswith("## "): sit = l[3:].strip(); n = 0; continue
            if not l.strip() or l.startswith("#"): continue
            n += 1
            out.append((spk, voice, f"{sit}_{n}", l.split("||")[0].strip()))
    out += [(spk, voice, key, full.split("||")[0].strip()) for spk, voice, key, full in talk_lines()]
    out += [(spk, voice, key, full.split("||")[0].strip()) for spk, voice, key, full in base_lines()]
    return out

def base_lines():
    """The Base's scenes in base/*.txt: (speaker, voice id, key, full sheet line, effects cut off). A speaker's
    n-th line in scene <id> (every branch, in sheet order) is base_<id>_<n>, take 1. Command's lines only
    once Command has a voice (a voice id on the first line of lines/command.txt)."""
    voices = {}
    for f in glob.glob(os.path.join(ROOT, "lines", "*.txt")):
        for l in open(f, encoding="utf-8"):
            m = re.search(r"\b([A-Za-z0-9]{20})\b", l) if l.startswith("# ") else None
            if m: voices[os.path.basename(f)[:-4]] = m.group(1); break
    out = []
    for sheet in ["overheard", "talks", "romance", "idle", "events"]:
        f = os.path.join(ROOT, "base", sheet + ".txt")
        sid = None; n = {}
        for l in open(f, encoding="utf-8"):
            l = l.rstrip("\n")
            if l.startswith("## "): sid = l[3:].split("·")[0].strip(); n = {}; continue
            if l.startswith("> "): l = l[2:]
            m = re.match(r"^([A-Z]+): (.*)$", l)
            if not m or not sid: continue
            spk = m.group(1).lower(); n[spk] = n.get(spk, 0) + 1
            body = m.group(2).split(" | ")[0].strip()
            if spk in voices:
                out.append((spk, voices[spk], f"base_{sid}_{n[spk]}_1", body))
    return out

def talk_lines():
    """The conversations in talk/*.txt: (speaker, voice id, key, full sheet line). A speaker's n-th line in
    exchange <id> is talk_<id>_<n>, take 1 (the game's TalkLine.clip is talk_<id>_<n>_1)."""
    voices = {}
    for f in glob.glob(os.path.join(ROOT, "lines", "*.txt")):
        for l in open(f, encoding="utf-8"):
            m = re.search(r"\b([A-Za-z0-9]{20})\b", l) if l.startswith("# ") else None
            if m: voices[os.path.basename(f)[:-4]] = m.group(1); break
    out = []
    for f in sorted(glob.glob(os.path.join(ROOT, "talk", "*.txt"))):
        tid = None; n = {}
        for l in open(f, encoding="utf-8"):
            l = l.rstrip("\n")
            if l.startswith("## "): tid = l[3:].split("·")[0].strip(); n = {}; continue
            m = re.match(r"^([A-Z]+): (.*)$", l)
            if not m or not tid: continue
            spk = m.group(1).lower(); n[spk] = n.get(spk, 0) + 1
            out.append((spk, voices[spk], f"talk_{tid}_{n[spk]}_1", m.group(2)))
    return out

def history():
    found = {}; after = None
    while True:
        q = "/v1/history?page_size=1000" + (f"&start_after_history_item_id={after}" if after else "")
        d = json.loads(req(q))
        for h in d["history"]:
            if h["date_unix"] < SINCE: return found
            for dl in (h.get("dialogue") or []):
                found.setdefault((dl["voice_id"], dl["text"]), []).append(h["history_item_id"])
            if h.get("text") and h.get("voice_id"):
                found.setdefault((h["voice_id"], h["text"]), []).append(h["history_item_id"])
        if not d.get("has_more"): return found
        after = d["last_history_item_id"]

def main():
    todo = lines()
    hist = history() if SINCE else {}
    print(f"{len(todo)} lines; {sum(len(v) for v in hist.values())} history clips to reuse", flush=True)
    jobs = []
    for spk, voice, key, text in todo:
        path = os.path.join(ROOT, "clips", spk, key + ".mp3")
        if os.path.exists(path): continue
        hid = (hist.get((voice, text)) or [None]).pop(0) if hist.get((voice, text)) else None
        jobs.append((path, voice, text, hid))
    print(f"{len(jobs)} to fetch, {sum(1 for j in jobs if j[3])} from history", flush=True)
    done = [0]
    def run(job):
        path, voice, text, hid = job
        os.makedirs(os.path.dirname(path), exist_ok=True)
        if hid:
            audio = req(f"/v1/history/{hid}/audio")
        else:
            audio = req(f"/v1/text-to-speech/{voice}?output_format=mp3_44100_128", {"text": text, "model_id": MODEL})
        tmp = path + ".part"; open(tmp, "wb").write(audio); os.replace(tmp, path)
        done[0] += 1
        if done[0] % 50 == 0: print(done[0], "done", flush=True)
    errs = []
    with ThreadPoolExecutor(int(os.environ.get("JOBS", "3"))) as ex:
        for job, fut in [(j, ex.submit(run, j)) for j in jobs]:
            try: fut.result()
            except Exception as e: errs.append((job[0], str(e)))
    for p, e in errs: print("FAILED", p, e)
    print("finished;", len(errs), "failed")
    sys.exit(1 if errs else 0)

if __name__ == "__main__":
    main()
