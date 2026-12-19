#!/usr/bin/env python3
"""Release QA on Pico_Emulator_6_3. Usage: python3 tools/playthrough_test.py --clean
This clears Genesis Lab data and the guest crash buffer. Does not edit app files.
Requires Python 3.9+, pico-cli, adb and ImageMagick 7 (magick). Keep the emulator
online and unlocked. All input is via published controls. Review PNGs for visual QA.
"""
import argparse
import hashlib
import io
import json
from pathlib import Path
import re
import subprocess
import tempfile
import time
import wave
import zipfile
from datetime import datetime

ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / "dist/app-release.apk"
PACKAGE = "com.genesislab.spatial"
DEVICE, AVD = "emulator-5554", "Pico_Emulator_6_3"
CORE = "scene.world_core_collider"
TITLES = "初始空环 沧海初生 岛屿升起 云雨降临 草木萌发 万物苏醒 灯火人间 创世星海".split()
CAPTION = "世界最初一无所有，直到你伸出了手。"
TABS = dict(base="基础", nature="自然", ecology="生态", life="生命", cosmos="星海")
# A result can remain on the table as the next ingredient. A second star needs
# its own distinct instance, spawned from the newly unlocked Codex card.
MAIN = [
    ("water", []),
    ("island", [("water", "earth", "mud"), ("mud", "earth", "island")]),
    ("rain", [("water", "fire", "steam"), ("steam", "wind", "cloud"),
              ("cloud", "water", "rain")]),
    ("plant", [("earth", "rain", "plant")]),
    ("life", [("plant", "water", "life")]),
    ("village", [("life", "earth", "human"), ("human", "island", "village")]),
    ("cosmos", [("fire", "fire", "star"), ("star", "star", "galaxy"),
                ("galaxy", "village", "cosmos")]),
]
BONUS = [("cloud", "fire", "lightning"), ("rain", "wind", "storm"),
         ("water", "wind", "ice"), ("star", "fire", "sun"),
         ("cloud", "sun", "rainbow"), ("fire", "earth", "lava"),
         ("island", "lava", "volcano")]


def require(ok, message):
    if not ok:
        raise RuntimeError(message)


def run(*cmd):
    p = subprocess.run(cmd, cwd=ROOT, capture_output=True, text=True,
                       errors="replace", timeout=90)
    require(p.returncode == 0, f"{cmd!r} failed: {p.stderr} {p.stdout[-2000:]}")
    return p.stdout.strip()


def ready():
    d = json.loads(run("pico-cli", "emulator", "status", "--adb-device", DEVICE,
                       "--format", "json"))["data"]
    require(d["adbOnline"] and d["adbDeviceId"] == DEVICE and
            d["state"]["avd"] == AVD, "Wrong or offline AVD")


def adb(*args):
    ready()
    return run("adb", "-s", DEVICE, *args)


def cli(*args):
    ready()
    result = subprocess.run(["pico-cli", *args, "--device", DEVICE, "--format", "json"],
                            cwd=ROOT, capture_output=True, text=True, timeout=90)
    require(result.stdout.strip(), result.stderr or "Missing CLI response")
    response = json.loads(result.stdout)
    require(result.returncode == 0 or response.get("tool_status") == "FAILED",
            f"Unexpected CLI failure {response}")
    return response


def success(response):
    require(response["tool_status"] == "SUCCESS", str(response))
    return response["data"]


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def one(items, label):
    items = list(items)
    require(len(items) == 1, f"Expected one {label}, got {items}")
    return items[0]


class QA:
    def __init__(self, out):
        self.out = Path(out)
        self.out.mkdir(parents=True, exist_ok=True)
        with zipfile.ZipFile(APK) as z:
            data = json.loads(z.read("assets/data/elements_recipes.json"))
            self.cues = {}
            for name in z.namelist():
                if name.endswith(".wav"):
                    with wave.open(io.BytesIO(z.read(name))) as source:
                        self.cues[Path(name).stem] = (source.getframerate(), source.getnframes())
        self.elements = {e["id"]: e for e in data["elements"]}
        self.q = {}
        self.seen_audio = set()

    def log(self, event, **data):
        row = dict(time=datetime.now().astimezone().isoformat(timespec="milliseconds"),
                   event=event, **data)
        line = json.dumps(row, ensure_ascii=False)
        print(line, flush=True)
        with (self.out / "events.jsonl").open("a") as f:
            print(line, file=f)

    def save(self, label, data):
        (self.out / (label + ".json")).write_text(json.dumps(data, ensure_ascii=False, indent=2))

    def query(self):
        self.q = success(cli("interact", "query", "--package", PACKAGE,
                             "--include-hidden", "--compact"))
        require(self.q["package"] == PACKAGE, "Wrong app")
        self.controls = self.q["controls"]
        self.names = [n["name"] for n in self.q["content"]]
        self.orbs = {n["semanticId"]: n for n in self.controls
                     if n.get("semanticId", "").startswith("scene.orb_")}
        return self.q

    def by_id(self, sid):
        return one((n for n in self.controls if n.get("semanticId") == sid), sid)

    def named(self, name):
        return one((n for n in self.controls if n["name"] == name), name)

    def click(self, node, optional=False):
        action = one((a for a in node["actions"] if a["key"] == "click"), "click")
        r = cli("interact", "perform", "--package", PACKAGE, "--node", node["node"],
                "--action-id", str(action["id"]), "--arguments", "{}", "--compact")
        ok = (r.get("data") or {}).get("performed") is True
        operation = {"name": node["name"], "semanticId": node.get("semanticId"), "result": r}
        with (self.out / "actions.jsonl").open("a") as f:
            print(json.dumps(operation, ensure_ascii=False), file=f)
        if not ok:
            self.log("dispatch rejected", name=node["name"], response=r)
            require(optional and "SCENARIO_UNSUPPORTED" not in str(r) and
                    ("REJECT" in str(r).upper() or (r.get("data") or {}).get("performed") is False),
                    str(r))
        return ok

    def ensure_windows(self):
        if "已发现" not in self.names and any(n["name"] == "窗口" for n in self.controls):
            self.click(self.named("窗口"))
            time.sleep(1.1)
            self.observe(lambda: "已发现" in self.names and "合成手记" in self.names,
                         "window restore")
            self.log("restore windows", restored=True)

    def observe(self, predicate, label, windows=False):
        # Never repeat a click when a transition is still in flight.
        for _ in range(3):
            self.query()
            if windows:
                self.ensure_windows()
            if predicate():
                return
            time.sleep(.4)
        self.save("unmet", self.q)
        raise RuntimeError(f"Unmet {label}: {self.names}, {list(self.orbs)}")

    def state(self):
        i = self.names.index("已发现")
        require(self.names[i+2] == "/ 40", "Missing discovery denominator")
        text = "\n".join(self.names)
        stage = int(re.search(r"阶段\s*(\d+) / 8", text)[1])
        bonus = one(set(re.findall(r"风景\s*(\d+) / 15", text)), "scenery count")
        hist = re.search(r"(\d+) / 20 条", text)
        return [self.by_id(CORE)["value"], stage, int(self.names[i+1]), int(bonus),
                int(hist[1]) if hist else None]

    def checkpoint(self, label, expected):
        self.save(label, self.q)
        state = self.state()
        self.log(label, state=state, orbs=list(self.orbs))
        require(state == expected and f"创世演化 · {expected[0]}" in self.names,
                f"Expected {expected}, observed {state}")
        require(not any(n["name"] == "退出演示" for n in self.controls), "Demo leaked")

    def tab(self, label):
        def selected():
            return "checked" in self.named(label).get("state", [])
        if not selected():
            self.click(self.named(label))
            self.observe(selected, label)

    def spawn(self, element):
        e = self.elements[element]
        prefix = "取出" + e["nameZh"] + "，" + e["nameEn"]
        def cards():
            return [n for n in self.controls if n["name"].startswith(prefix)
                    and "hidden" not in n.get("state", [])]
        if not cards():
            self.tab(TABS[e["category"]])
        before = set(self.orbs)
        self.click(one(cards(), prefix))
        self.observe(lambda: set(self.orbs) > before, "spawn " + element)
        sid = one(set(self.orbs) - before, "new orb")
        require(sid.startswith(f"scene.orb_{element}_"), "Unexpected spawn " + sid)
        return sid

    def obtain(self, element, exclude=None):
        for sid in self.orbs:
            if sid != exclude and sid.startswith(f"scene.orb_{element}_"):
                return sid
        return self.spawn(element)

    def select(self, sid):
        require(self.orbs[sid]["value"] == "可选取", "Orb not selectable")
        self.click(self.orbs[sid])
        self.observe(lambda: self.orbs[sid]["value"] == "已选中", "select " + sid)

    def inject(self, element, stage, discovered, landscapes, history):
        sid = self.obtain(element)
        self.select(sid)
        self.click(self.by_id(CORE))
        time.sleep(.55)
        self.observe(lambda: sid not in self.orbs and self.by_id(CORE)["value"] == TITLES[stage]
                     and f"阶段 {stage+1} / 8" in self.names
                     and f"风景 {landscapes} / 15" in self.names, "inject " + element, windows=True)
        self.checkpoint("inject_" + element, [TITLES[stage], stage+1, discovered, landscapes, history])

    def capture(self, label):
        for attempt in range(1, 4):
            path = self.out / (label + ("" if attempt == 1 else f"_{attempt}") + ".png")
            require(not path.exists(), "Use a new evidence directory")
            success(cli("capture", "screenshot", "--spatial", "--size", "1920x1080",
                        "--out", str(path)))
            info = run("magick", str(path), "-alpha", "off", "-format",
                       "%m %wx%h %[fx:mean] %[fx:standard_deviation]", "info:")
            fmt, size, avg, sigma = info.split()
            self.log("screenshot", file=path.name, bytes=path.stat().st_size, pixels=info)
            if fmt == "PNG" and size == "1920x1080" and float(avg) > .001 and float(sigma) > .001:
                return path
        raise RuntimeError("Invalid screenshots: " + label)

    def craft(self, a, b, result):
        before = self.state()
        first = self.obtain(a)
        second = self.obtain(b, first)
        others = set(self.orbs) - {first, second}
        self.select(first)
        self.click(self.orbs[second])
        if result in ("lightning", "storm", "ice", "sun", "rainbow"):
            self.weather(result)
        else:
            time.sleep(.55)
        def synthesized():
            new = set(self.orbs) - others
            return (set(self.orbs) >= others and len(new) == 1 and
                    next(iter(new)).startswith("scene.orb_" + result + "_") and
                    self.state()[2] == before[2] + 1)
        self.observe(synthesized, result, windows=True)
        expected = before.copy()
        expected[2] += 1
        expected[4] += 1
        self.checkpoint("craft_" + result, expected)
        equation = " + ".join(self.elements[e]["nameZh"] for e in (a, b))
        equation += " → " + self.elements[result]["nameZh"]
        require(equation in self.names, "Latest synthesis does not match " + equation)
        require(self.orbs[one(set(self.orbs)-others, result)]["value"] == "可选取",
                "Result not selectable")

    def mainline(self):
        count = 4
        for stage, (target, recipes) in enumerate(MAIN, 1):
            for recipe in recipes:
                self.craft(*recipe)
                count += 1
            self.inject(target, stage, count, 0, count - 4)
            if stage == 7:
                self.observe(lambda: CAPTION in self.names and
                             any(n["name"] == "回到实验台" for n in self.controls), "finale")
                self.save("finale", self.q)
                self.log("caption", text=CAPTION)
                time.sleep(1.2)
                self.capture("playthrough_verified_stage7")
            elif stage in (2, 4, 6):
                self.capture("stage_" + str(stage))

    def dismiss(self):
        require(CAPTION in self.names, "Missing caption before dismissal")
        accepted = self.click(self.named("回到实验台"), optional=True)
        time.sleep(.65)
        self.query()
        self.save("after_dismiss", self.q)
        closed = CAPTION not in self.names and not any(
            n["name"] == "回到实验台" for n in self.controls)
        self.log("dismiss", accepted=accepted, closed=closed)
        if not closed:
            # The attachment can reject click. Continue the separate Codex checks once.
            self.capture("caption_retained")
        if "已发现" not in self.names:
            # Focus on the attachment can leave only stage controls in the ROM query.
            # Reopen the existing named windows through the public Dock action.
            self.capture("dismiss_settled")
            self.query()
            self.ensure_windows()
        self.checkpoint("post_finale", [TITLES[7], 8, 16, 0, 12])

    def audio_tracks(self, label, cue):
        rate, frame_count = self.cues[cue]
        pid = adb("shell", "pidof", PACKAGE).split()[0]
        dump = adb("shell", "dumpsys", "media.audio_flinger")
        rows = [s.strip() for s in dump.splitlines() if "AT::" in s and
                f" {pid}/" in s and f" {rate} " in s and f" {frame_count} " in s]
        adds = {s for s in rows if "AT::add" in s}
        fresh = bool(adds - self.seen_audio) and list(self.cues.values()).count((rate, frame_count)) == 1
        self.seen_audio.update(adds)
        self.save(label + "_tracks", rows)
        self.log("AudioFlinger", pid=pid, effect=label, frames=frame_count,
                 unique_new_match=fresh, latest=rows[-2:])

    def weather(self, result):
        if result not in ("lightning", "storm"):
            time.sleep(.75)
        self.capture("weather_" + result)
        if result in ("lightning", "storm"):
            if result == "storm":
                self.capture("storm_rain")
            self.audio_tracks(result, "sfx_thunder")

    def bonus(self):
        for recipe in BONUS:
            self.craft(*recipe)
            if recipe[2] == "rainbow":
                self.inject("rainbow", 7, 21, 1, 17)
                self.capture("landscape_1")
            if recipe[2] == "volcano":
                self.inject("volcano", 7, 23, 2, 19)
                self.capture("landscape_2")

    def negative(self):
        first = self.spawn("fire")
        second = self.spawn("lava")
        before = self.state()
        table = {sid: n["name"] for sid, n in self.orbs.items()}
        self.save("before_negative", self.q)
        self.capture("before_rejection")
        self.query()
        self.select(first)
        self.click(self.orbs[second])
        self.capture("rejection")
        self.observe(lambda: self.orbs.get(first, {}).get("value") == "可选取" and
                     self.orbs.get(second, {}).get("value") == "可选取", "rejection")
        require({sid: n["name"] for sid, n in self.orbs.items()} == table, "Table changed")
        self.save("rejection_dock", self.q)
        self.ensure_windows()
        self.checkpoint("negative", before)
        rejection = "这两个元素暂时没有发生变化。"
        self.log("recipe rejection", message=rejection if rejection in self.names else None,
                 intact=table)
        require(rejection in self.names, "No rejection message")
        self.capture("after_rejection")
        self.audio_tracks("reject", "sfx_reject")

    def public_ui(self):
        # Exclude dispatch tokens and ephemeral ROM node IDs, keep all other fields.
        return {key: [{k: v for k, v in n.items() if k != "node"} for n in self.q[key]]
                for key in ("controls", "content")}

    def cold_launch(self):
        launch = success(cli("app", "launch", PACKAGE))
        require(launch["activityStarted"], "Launch not accepted")
        time.sleep(3.5)
        self.query()

    def log_button(self, label):
        # Two panels have DemoAction. The LogWindow row follows its tab strip.
        names = [n["name"] for n in self.controls]
        start = names.index("手记")
        require(names[start:start+3] == ["手记", "神谕", "控制"], "Missing LogWindow tabs")
        # A scrollable synthesis history adds a node between tabs and sound.
        sound = next(i for i in range(start+3, len(names)) if names[i].startswith("音效"))
        require(sound in (start+3, start+4) and names[sound+1] == label,
                "LogWindow button ambiguous")
        return self.controls[sound+1]

    def restart_and_demo(self):
        self.tab("全部")
        before = self.state()
        require(before == [TITLES[7], 8, 23, 2, 19], "Unexpected manual save")
        self.checkpoint("pre_restart", before)
        old = adb("shell", "pidof", PACKAGE)
        adb("shell", "am", "force-stop", PACKAGE)
        require(not adb("shell", "pidof " + PACKAGE + " || true"), "Original process alive")
        self.cold_launch()
        self.checkpoint("after_restart", before)
        persisted_ui = self.public_ui()
        new = adb("shell", "pidof", PACKAGE)
        self.log("cold start", old_pid=old, new_pid=new)
        require(new and old != new and not self.orbs, "Cold start not proved")
        self.capture("cold_start")
        self.query()
        self.click(self.log_button("30s 演示"))
        time.sleep(3)
        self.query()
        self.save("in_demo", self.q)
        self.log("demo", state=self.state(), exit_button=self.log_button("退出演示")["name"])
        require("演示" in self.names and self.state() != before, "No distinct demo")
        self.click(self.log_button("退出演示"))
        time.sleep(2)
        self.query()
        self.checkpoint("after_demo", before)
        self.log_button("30s 演示")
        require(not self.orbs and "演示" not in self.names, "Residual demo state")
        self.log("demo UI comparison", identical=self.public_ui() == persisted_ui)
        self.capture("after_demo")

    def film_bounce(self):
        """Independent negative case on an empty desk, followed by a disk recheck."""
        self.query()
        baseline = self.state()
        require(baseline == [TITLES[7], 8, 23, 2, 19] and not self.orbs, "Not post-demo")
        water = self.spawn("water")
        mud = self.spawn("mud")
        self.select(water)
        session = "genesis-bounce-" + str(time.time_ns())
        start = cli("capture", "record", "start", "--session", session, "--time", "20",
                    "--out", str(self.out / "bounce.mp4"))
        self.save("record_start", start)
        success(start)
        try:
            self.query()
            self.click(self.orbs[mud])
            time.sleep(1.4)
        finally:
            ready()
            stop = json.loads(run("pico-cli", "capture", "record", "stop",
                                  "--session", session, "--format", "json"))
            self.save("record_stop", stop)
            success(stop)
        self.query()
        require(set(self.orbs) == {water, mud} and
                all(n["value"] == "可选取" for n in self.orbs.values()) and
                "这两个元素暂时没有发生变化。" in self.names, "Water + mud rejection")
        self.ensure_windows()
        self.checkpoint("bounce", baseline)
        old = adb("shell", "pidof", PACKAGE)
        adb("shell", "am", "force-stop", PACKAGE)
        self.cold_launch()
        new = adb("shell", "pidof", PACKAGE)
        require(new and old != new and not self.orbs, "Post-demo cold launch failed")
        self.log("post-demo disk check", old_pid=old, new_pid=new)
        self.checkpoint("disk_after_demo", baseline)

    def package_audit(self):
        with zipfile.ZipFile(APK) as z:
            require(z.testzip() is None, "Bad ZIP CRC")
            counts = {}
            for ext in (".glb", ".wav"):
                items = [i for i in z.infolist() if i.filename.lower().endswith(ext)]
                counts[ext] = [sum(i.compress_type == zipfile.ZIP_STORED for i in items), len(items)]
            hits = {}
            for i in z.infolist():
                if i.filename.endswith(".dex") or i.filename == "AndroidManifest.xml":
                    contents = z.read(i)
                    hits[i.filename] = sum(contents.count(s.encode(enc))
                        for s in ("androidx.compose.material", "androidx/compose/material")
                        for enc in ("ascii", "utf-16le"))
        self.log("APK", sha256=sha(APK), bytes=APK.stat().st_size, stored_total=counts,
                 material_hits=hits)
        require(counts == {".glb": [42, 42], ".wav": [17, 17]}, "Unexpected resources")
        require("AndroidManifest.xml" in hits and "classes.dex" in hits and not any(hits.values()),
                "DEX or manifest audit failed")

    def install(self):
        ready()
        require(run("pico-cli", "shell", "getprop", "sys.boot_completed",
                    "--device", DEVICE) == "1", "AVD not booted")
        adb("shell", "am", "force-stop", "com.b612.echoes")
        adb("logcat", "-b", "crash", "-c")
        adb("shell", "am", "force-stop", PACKAGE)
        install = cli("app", "install", str(APK), "--replace")
        self.save("install", install)
        require(success(install)["installed"], "Install failed")
        info = cli("app", "info", PACKAGE)
        self.save("info", info)
        path = one(success(info)["apkPaths"], "installed APK")
        installed = adb("shell", "sha256sum", path).split()[0]
        require(installed == sha(APK), "APK hash mismatch")
        self.log("installed", sha256=installed, version=info["data"]["versionName"])
        require(adb("shell", "pm", "clear", PACKAGE) == "Success", "pm clear failed")
        self.cold_launch()
        self.checkpoint("initial", [TITLES[0], 1, 4, 0, 0])
        require(not self.orbs, "Initial table not empty")

    def diagnostics(self):
        crash = adb("logcat", "-b", "crash", "-d")
        logs = adb("logcat", "-d")
        matches = [s for s in logs.splitlines() if
                   re.search(r"FATAL EXCEPTION|ANR in com\.genesislab", s, re.I)]
        (self.out / "crash.txt").write_text(crash)
        (self.out / "fatal_anr.txt").write_text("\n".join(matches))
        self.log("logcat", crash_lines=len(crash.splitlines()), fatal_anr=len(matches))
        require(not crash and not matches, f"Inspect logs in {self.out}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--clean", required=True, action="store_true",
                        help="Install Release, clear the app save and crash buffer on emulator-5554")
    parser.add_argument("--out", type=Path, help="New evidence directory (default: temporary)")
    parser.add_argument("--record-bounce", action="store_true",
                        help="Film an additional water + mud rejection and recheck the disk save")
    args = parser.parse_args()
    if args.out and args.out.exists():
        parser.error("--out must be a new directory to protect prior evidence")
    qa = QA(args.out.resolve() if args.out else tempfile.mkdtemp(prefix="genesisQA."))
    print("Evidence:", qa.out, flush=True)
    run("magick", "-version")
    qa.package_audit()
    try:
        qa.install()
        qa.mainline()
        qa.dismiss()
        qa.bonus()
        qa.negative()
        qa.restart_and_demo()
        if args.record_bounce:
            qa.film_bounce()
    except Exception:
        qa.save("last_observation", qa.q)
        raise
    finally:
        qa.diagnostics()
    print("State checks complete. Review dismissal, audio tracks and all captures in", qa.out)


if __name__ == "__main__":
    main()
