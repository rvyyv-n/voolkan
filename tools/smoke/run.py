"""Bounded, private Linux display and runClient for the local development mod."""
import argparse
import ctypes
import hashlib
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import tempfile
import time

from evidence import read_run, summarize, validation_errors
from gpu import GPU
from report import report

ROOT = Path.cwd()
STACK = ROOT / "tools/bin/wayland/usr"
CLOCK = time.monotonic


def cleanup(processes):
    # As a Linux child subreaper we adopt Gradle's detached single-use JVM and
    # any orphaned client. Only signal saved, unreaped direct children. Their
    # PIDs cannot be reused until this single-threaded supervisor waits on them.
    for proc in processes:
        proc.poll()
    stopped = set()
    start = CLOCK()
    while True:
        while True:
            try:
                pid, _ = os.waitpid(-1, os.WNOHANG)
            except ChildProcessError:
                return
            if not pid:
                break
        children = [int(s) for s in Path("/proc/thread-self/children").read_text().split()]
        for pid in children:
            if CLOCK() - start > 5:
                os.kill(pid, signal.SIGKILL)
            elif pid not in stopped:
                os.kill(pid, signal.SIGTERM)
                stopped.add(pid)
        if CLOCK() - start > 10:
            raise RuntimeError(f"Children did not exit: {children}")
        time.sleep(.05)


def fingerprint(root):
    digest = hashlib.sha256()
    for file in sorted(root.rglob("*")):
        if file.is_file():
            digest.update(str(file.relative_to(root)).encode() + b"\0")
            digest.update(hashlib.sha256(file.read_bytes()).digest())
    return digest.hexdigest()


def prepare(client, args, width, height):
    (client / "config").mkdir(parents=True)
    config = dict(useWayland=args.display == "wayland", miniHud=True, miniHudCorner=0,
                  worldScale=100, windowMode=0)
    (client / "config/vulkanmod_settings.json").write_text(json.dumps(config))
    options = dict(version=4671, guiScale=height // 360, overrideWidth=width,
                   overrideHeight=height, fullscreen="false", startedCleanly="true",
                   onboardAccessibility="false", tutorialStep="none", enableVsync="false",
                   maxFps=260, renderDistance=16, simulationDistance=12, bobView="false",
                   fov=0.0, inactivityFpsLimit='"minimized"', renderClouds='"false"')
    (client / "options.txt").write_text("".join(f"{k}:{v}\n" for k, v in options.items()))
    if args.world:
        save = client / "saves" / args.world
        shutil.copytree(ROOT / "test-world" / args.world, save)
        return fingerprint(save)


def launch(args, out, runtime, width, height, processes):
    deadline = CLOCK() + args.seconds
    env = os.environ.copy()
    for key in ("CI", "DISPLAY", "WAYLAND_DISPLAY", "SWAYSOCK"):
        env.pop(key, None)
    java = env.get("VOOLKAN_JAVA21") or env.get("JAVA_HOME") or str(Path.home() / ".local/jdks/temurin-21")
    env.update(JAVA_HOME=java, PATH=f"{java}/bin:{env['PATH']}", ALSOFT_DRIVERS="null",
               VOOLKAN_RUN=str(out / "client"), VOOLKAN_WORLD=args.world or "",
               VOOLKAN_VALIDATE=str(args.validation).lower(), XDG_RUNTIME_DIR=str(runtime),
               XDG_SESSION_TYPE="wayland" if args.display == "wayland" else "x11")

    def start(cmd, log, **extra):
        with (out / log).open("w") as stream:
            proc = subprocess.Popen(cmd, env=env | extra, stdout=stream, stderr=subprocess.STDOUT)
        processes.append(proc)
        return proc

    display_processes = processes

    def check():
        if CLOCK() >= deadline:
            raise TimeoutError(f"{args.seconds}s hard timeout")
        for proc in display_processes:
            if proc.poll() is not None:
                raise RuntimeError(f"{proc.args[0]} exited early ({proc.returncode})")

    if args.display == "wayland":
        lib = STACK / "lib/x86_64-linux-gnu"
        env.update(PATH=f"{STACK}/bin:{env['PATH']}", GBM_BACKEND="nvidia-drm",
                   GBM_BACKENDS_PATH=str(lib / "gbm"),
                   LD_LIBRARY_PATH=os.pathsep.join(filter(None, [str(lib), env.get("LD_LIBRARY_PATH")])))
        config = out / "sway.conf"
        config.write_text(f"output * mode {width}x{height}@240Hz\nxwayland disable\ndefault_border none\n")
        start(["sway", "--unsupported-gpu", "-c", config], "display.log", WLR_BACKENDS="headless",
              WLR_RENDERER="vulkan", WLR_RENDER_DRM_DEVICE="/dev/dri/renderD128")
        while not (runtime / "wayland-1").is_socket() or not list(runtime.glob("sway-ipc.*.sock")):
            check()
            time.sleep(.05)
        env.update(WAYLAND_DISPLAY="wayland-1", SWAYSOCK=str(next(runtime.glob("sway-ipc.*.sock"))))
        outputs = subprocess.check_output(["swaymsg", "-t", "get_outputs", "-r"], env=env,
                                          timeout=max(.01, deadline - CLOCK()))
        (out / "outputs.json").write_bytes(outputs)
        if not any(o["active"] and (o["rect"]["width"], o["rect"]["height"]) == (width, height)
                   for o in json.loads(outputs)):
            raise RuntimeError("Missing requested Sway output")
        start(["wtype", "-s", str((args.seconds + 10) * 1000)], "keyboard.log")
    else:
        start(["Xvfb", "-displayfd", "1", "-screen", "0", f"{width}x{height}x24",
               "-nolisten", "tcp", "-noreset"], "display.log")
        while not any(line.isdigit() for line in (out / "display.log").read_text().splitlines()):
            check()
            time.sleep(.05)
        env["DISPLAY"] = ":" + next(line for line in (out / "display.log").read_text().splitlines() if line.isdigit())

    cmd = ["./gradlew", "runClient", "-I", "tools/smoke/client.gradle", "--no-daemon", "--console=plain"]
    game_args = ["--quickPlaySingleplayer", args.world] if args.world else []
    game_args.extend(args.game_args[1:])
    if game_args:
        cmd.append("--args=" + " ".join(game_args))
    check()
    gpu = GPU()
    launched = time.time_ns() // 1_000_000
    display_processes = processes.copy()
    client = start(cmd, "game.log")
    while client.poll() is None:
        check()
        if gpu.name and (not gpu.samples or time.monotonic_ns() - gpu.samples[-1]["ns"] >= 500_000_000):
            gpu.sample()
        time.sleep(.1)
    if client.returncode:
        raise RuntimeError(f"runClient failed ({client.returncode}), see game.log")
    return launched, gpu


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--seconds", type=int, help="hard timeout including Gradle (45 menu, 120 gameplay)")
    parser.add_argument("--world", help="local snapshot under test-world, e.g. HudTest")
    parser.add_argument("--mode", default="linux-smoke", help="run directory label")
    parser.add_argument("--display", choices=["auto", "wayland", "xvfb"], default="auto")
    parser.add_argument("--resolution", type=int, choices=[1080, 720], default=1080)
    parser.add_argument("--validation", action="store_true", help="require the Khronos validation layer")
    parser.add_argument("game_args", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    if args.game_args and (args.game_args[0] != "--" or any(
            flag in arg for arg in args.game_args for flag in ("--gameDir", "--quickPlay", "--server"))):
        parser.error("Use --world for local saves and -- before game arguments")
    if args.seconds is None:
        args.seconds = 120 if args.world else 45
    if args.world == "" or args.seconds <= 0 or any(not name.replace("-", "").replace("_", "").isalnum()
                                for name in (args.mode, args.world or "menu")):
        parser.error("Use positive seconds and simple names")
    if args.world and not (ROOT / "test-world" / args.world / "level.dat").is_file():
        parser.error("Missing test world")
    if args.display == "auto":
        args.display = "wayland" if (STACK / "bin/sway").exists() and os.access("/dev/dri/renderD128", os.R_OK) else "xvfb"
    height = args.resolution
    width = height * 16 // 9
    (ROOT / "logs").mkdir(exist_ok=True)
    out = Path(tempfile.mkdtemp(prefix=time.strftime("%Y%m%d-%H%M%S-") + args.mode + "-", dir=ROOT / "logs"))
    print(f"Run dir: {out}", flush=True)
    snapshot = prepare(out / "client", args, width, height)
    if ctypes.CDLL(None).prctl(36, 1, 0, 0, 0):  # PR_SET_CHILD_SUBREAPER
        raise RuntimeError("Cannot supervise descendants")
    processes = []
    signal.signal(signal.SIGTERM, signal.default_int_handler)
    with tempfile.TemporaryDirectory(prefix="voolkan.") as runtime:
        try:
            launched, gpu = launch(args, out, Path(runtime), width, height, processes)
        finally:
            for sig in (signal.SIGTERM, signal.SIGINT):
                signal.signal(sig, signal.SIG_IGN)
            cleanup(processes)
    log = (out / "game.log").read_text(errors="replace")
    if ("Stopping!" not in log or "BUILD SUCCESSFUL" not in log or "Game crashed!" in log
            or (args.world and ("joined the game" not in log or "All dimensions are saved" not in log))):
        raise RuntimeError("Missing clean shutdown or world join")
    data = read_run(out, args, width, height)
    data.update(display=args.display, launchMs=launched, snapshot=snapshot)
    data["cpu"] = next((line.split(":", 1)[1].strip() for line in Path("/proc/cpuinfo").read_text().splitlines()
                        if line.startswith("model name")), "unavailable")
    data.update(build=fingerprint(ROOT / "build/classes/java/main") + ":" + fingerprint(ROOT / "build/resources/main"),
                probe=fingerprint(out / "probe"), gameArgs=args.game_args, world=args.world,
                commit=subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip(),
                run=out.name, drmWarnings=(out / "display.log").read_text().count("Failed to get backend DRM FD"))
    data["gpuSamples"] = gpu.samples if gpu.name == data["gpu"] else []
    data["validationErrors"] = validation_errors(log) if args.validation else None
    if args.world:
        summarize(data)
        report(out, data)
    (out / "result.json").write_text(json.dumps(data, indent=2))
    if args.world:
        print("Gameplay report:", out / "report.html")
        if args.display == "wayland":
            print("Measured intervals:", data["stats"]["whole"])
    if data["validationErrors"]:
        print("Validation errors:", *data["validationErrors"])


if __name__ == "__main__":
    main()
