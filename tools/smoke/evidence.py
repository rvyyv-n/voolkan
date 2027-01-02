"""Reject incomplete runs before publishing a result or comparing builds."""
import json
from math import ceil
import re
from statistics import mean

from PIL import Image, ImageChops, ImageStat


def capture(path, size):
    with Image.open(path, formats=["PNG"]) as image:
        image.verify()
    with Image.open(path) as image:
        if image.size != size:
            raise ValueError(f"Wrong capture size {image.size}: {path}")
        if "A" in image.getbands() and image.getchannel("A").getextrema()[1] == 0:
            raise ValueError(f"Transparent capture: {path}")
        rgb = image.convert("RGB")
    # Ignore overlays and the hand. A HUD over a uniform scene isn't evidence.
    w, h = size
    scene = rgb.crop((w // 5, h // 5, w * 4 // 5, h * 4 // 5))
    if max(ImageStat.Stat(scene).stddev) < 5:
        raise ValueError(f"Blank scene: {path}")
    return rgb


def check_profile(data, width, height, validation):
    expected = dict(width=width, height=height, focused=True, chunks=16, scale=100,
                    hud=True, vsync=False, fpsLimit=260, validation=validation)
    for k, value in expected.items():
        if data[k] != value:
            raise ValueError(f"Unexpected {k}: {data[k]} (expected {value})")
    if (width, height) not in ((1920, 1080), (1280, 720)):
        raise ValueError("Unsupported resolution")
    if not data["gpu"] or data["path"] not in ("Dynamic", "Legacy"):
        raise ValueError("Missing Vulkan device or path")


def read_run(out, args, width, height):
    data = json.loads((out / "evidence.json").read_text())
    check_profile(data, width, height, args.validation)
    if args.world:
        validate_scenes(out, (width, height))
    else:
        capture(out / "menu.png", (width, height))
    return data


SEGMENTS = ("stationary", "flight", "block")


def validate_gameplay(data):
    if (data["dayTime"] != 6000 or data["rain"] or not data["newChunk"]
            or data["steps"] != 340 or data["before"] != "air" or data["after"] != "gold_block"
            or data["serverArrival"] != [13.5, 140, 545.5]):
        raise ValueError("Wrong conditions, route or block state")
    if not (data["launchMs"] <= data["jvmMs"] <= data["worldLoadMs"] <= data["readyMs"]
            and data["warmupMs"] >= 8000):
        raise ValueError("Missing startup or warmup evidence")
    previous_end = 0
    for name in SEGMENTS:
        segment = data[name]
        length = sum(segment["framesNs"])
        if segment["startNs"] <= previous_end or length < {"stationary": 8, "flight": 15, "block": 4}[name] * 1e9:
            raise ValueError(f"Overlapping or truncated interval: {name}")
        previous_end = segment["startNs"] + length
        rows = segment["samples"]
        if len(rows) < 2 or rows[0]["ms"] != 0 or rows[-1]["ms"] != length / 1e6:
            raise ValueError(f"Missing timing evidence for {name}")
        if name == "flight" and not any(1.5 < row["xyz"][2] < 545.5 and -90 < row["yaw"] < 0 for row in rows):
            raise ValueError("Missing intermediate flight and camera samples")
        for i in (0, -1):
            row = rows[i]
            at_start = name == "stationary" or (name == "flight" and i == 0)
            if (row["xyz"] != [13.5, 140, 1.5 if at_start else 545.5] or row["pitch"] != 18
                    or row["yaw"] != (0 if at_start else -90) or row["chunks"] <= 0):
                raise ValueError(f"Unexpected {name} camera or missing chunks: {row}")


def metrics(frames):
    if not frames or any(type(t) is not int or t <= 0 for t in frames):
        raise ValueError("Missing or invalid frame times")
    times = sorted(frames)
    n = len(times)
    seconds = sum(times) / 1e9
    return dict(seconds=seconds, frames=n, fps=n / seconds,
                low1=1e9 / mean(times[-ceil(n / 100):]),
                low01=1e9 / mean(times[-ceil(n / 1000):]),
                p95=times[ceil(n * .95) - 1] / 1e6,
                p99=times[ceil(n * .99) - 1] / 1e6,
                over33=sum(t > 1e9 / 30 for t in times),
                over50=sum(t > 50_000_000 for t in times))


def validate_scenes(out, size):
    still, arrival, placed = (capture(out / f"{name}.png", size) for name in SEGMENTS)
    w, h = size
    terrain = (w // 10, h * 3 // 5, w * 3 // 5, h * 4 // 5)
    if max(ImageStat.Stat(ImageChops.difference(still, arrival).crop(terrain)).mean) < 10:
        raise ValueError("Flight did not change the view")
    # The crosshair points through the new gold face toward the stone support.
    face = (int(w * .46), int(h * .52), int(w * .54), int(h * .57))
    for shot, gold in ((arrival, False), (placed, True)):
        red, green, blue = ImageStat.Stat(shot.crop(face)).mean
        if (red - blue > 50 and green - blue > 35) != gold:
            raise ValueError("Gold placement not visible in the expected frame")
    return still, arrival, placed


def validation_errors(log):
    errors = set()
    for line in log.splitlines():
        # Vulkan.debugCallback colors errors red and prints warnings uncolored.
        if "\x1b[31m" in line or "Validation Error" in line:
            ids = re.findall(r"(?:VUID|UNASSIGNED)-[\w.-]+", line)
            errors.update(ids or [re.sub(r"0x[\da-fA-F]+", "<address>", line.split("\x1b[31m")[-1])])
    return sorted(errors)


GPU_KEYS = ("gpuPct", "coreMHz", "memoryMHz", "tempC", "powerW", "vramMB")


def summarize(data):
    check_profile(data, data["width"], data["height"], data["validation"])
    validate_gameplay(data)
    whole = []
    stats = {}
    unavailable = set()
    for name in SEGMENTS:
        segment = data[name]
        raw = segment["framesNs"]
        stats[name] = metrics(raw)
        whole.extend(raw)
        start = segment["startNs"]
        end = start + sum(raw)
        rows = segment["samples"]
        gpu = [s for s in data["gpuSamples"] if start <= s["ns"] <= end]
        for key in GPU_KEYS:
            if not gpu or any(s[key] is None for s in gpu):
                unavailable.add(key)
        if any("rssMiB" not in row for row in rows):
            unavailable.add("rssMiB")
        for key in ("gcMs", "gcCount", "hits", "misses"):
            stats[name][key] = rows[-1][key] - rows[0][key]
        stats[name]["cpuPct"] = (rows[-1]["cpuNs"] - rows[0]["cpuNs"]) * 100 / sum(raw)
        stats[name]["vramMB"] = (max(s["vramMB"] for s in gpu)
                                  if gpu and all(s["vramMB"] is not None for s in gpu) else None)
    stats["whole"] = metrics(whole)
    stats["whole"]["vramMB"] = (None if "vramMB" in unavailable
                                 else max(stats[name]["vramMB"] for name in SEGMENTS))
    data["unavailable"] = sorted(unavailable)
    data["stats"] = stats
