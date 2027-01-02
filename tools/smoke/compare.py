"""Compare two explicit triplicates. References are read only."""
import argparse
import json
from pathlib import Path
from statistics import median

from PIL import Image, ImageChops, ImageDraw

from evidence import SEGMENTS, summarize, validate_scenes
from report import render, png

MATCH = ("probe", "snapshot", "width", "height", "scale", "chunks", "vsync", "fpsLimit",
         "gpu", "driver", "path", "display", "java", "cores", "cpu", "heapMax", "gameArgs", "validation")
LIMITS = {"fps": -5, "low1": -10, "vramMB": 100, "p99": 10}


def matched(runs):
    if len(runs) != 6 or len({r["run"] for r in runs}) != 6 or len({r["launchMs"] for r in runs}) != 6:
        raise ValueError("Supply six distinct runs")
    for group in runs[:3], runs[3:]:
        if len({r["build"] for r in group}) != 1:
            raise ValueError("Mixed build outputs within triplicate")
    for key in MATCH:
        if any(r[key] != runs[0][key] for r in runs):
            raise ValueError(f"Mismatched {key}")
    if runs[0]["display"] != "wayland" or not runs[0]["snapshot"]:
        raise ValueError("Comparison requires Wayland gameplay evidence")


def change(values, key):
    if None in values:
        return {"flag": False, "unavailable": True}
    a, b = values[:3], values[3:]
    old, new = median(a), median(b)
    scale = 1 if key == "vramMB" else 100 / old
    delta = (new - old) * scale
    spread = max(max(g) - min(g) for g in (a, b)) * scale
    threshold = LIMITS[key]
    return dict(reference=old, candidate=new, delta=delta, limit=threshold, spread=spread,
                flag=delta <= threshold if threshold < 0 else delta >= threshold,
                withinSpread=abs(delta) <= spread)


def compare_stats(runs):
    return {name: {key: change([r["stats"][name][key] for r in runs], key)
                   for key in LIMITS} for name in (*SEGMENTS, "whole")}


def difference(one, two):
    red, green, blue = ImageChops.difference(one, two).split()
    return ImageChops.lighter(ImageChops.lighter(red, green), blue)


def visual(out, name, images):
    # Use reference-only motion to mask water, entities and other animation.
    # Never let a candidate artifact teach the mask to ignore itself.
    base = images[0]
    w, h = base.size
    mask = Image.new("L", base.size, 255)
    draw = ImageDraw.Draw(mask)
    for box in ((0, 0, 1, .36), (0, .92, 1, 1), (.635, .70, 1, 1), (.485, .475, .515, .525)):
        draw.rectangle(tuple(round(x * d) for x, d in zip(box, (w, h, w, h))), fill=0)
    for other in images[1:3]:
        stable = difference(base, other).point(lambda x: 255 if x <= 16 else 0)
        mask = ImageChops.darker(mask, stable)
    pixels = mask.histogram()[255]
    if pixels < w * h * .30:
        raise ValueError(f"Insufficient stable reference area for {name}")
    mask.save(out / f"{name}-mask.png")
    changes = []
    for i, candidate in enumerate(images[3:], 1):
        diff = ImageChops.multiply(mask, difference(base, candidate))
        changes.append(100 * sum(diff.histogram()[25:]) / pixels)
        diff.point(lambda x: min(255, 4 * x)).save(out / f"{name}-diff-{i}.png")
    return dict(stablePct=100 * pixels / (w * h), changedPct=changes, flag=max(changes) > .5)


def new_errors(runs):
    if not all(r["validation"] and r["validationErrors"] is not None for r in runs):
        return None

    def errors(group):
        return {error for run in group for error in run["validationErrors"]}

    return sorted(errors(runs[3:]) - errors(runs[:3]))


def compare(paths, out):
    if out.exists() or any(path.resolve() in out.resolve().parents for path in paths):
        raise ValueError("Choose a new output directory outside all run directories")
    runs = [json.loads((p / "result.json").read_text()) for p in paths]
    matched(runs)
    size = (runs[0]["width"], runs[0]["height"])
    shots = []
    for run, path in zip(runs, paths):
        summarize(run)
        shots.append(validate_scenes(path, size))
    out.mkdir()
    changes = compare_stats(runs)
    visuals = {name: visual(out, name, images) for name, images in zip(SEGMENTS, zip(*shots))}
    result = dict(runs=[{k: v for k, v in r.items() if k not in (*SEGMENTS, "gpuSamples")} for r in runs],
                  changes=changes, visual=visuals, newErrors=new_errors(runs))
    (out / "comparison.json").write_text(json.dumps(result, indent=2))
    images = {name: [png(paths[0] / f"{name}.png"), png(out / f"{name}-mask.png"),
                     *[png(path / f"{name}.png") for path in paths[3:]],
                     *[png(out / f"{name}-diff-{i}.png") for i in range(1, 4)]]
              for name in SEGMENTS}
    render(out, dict(comparison=result, images=images))
    print("Report", out / "report.html")
    for name, row in changes.items():
        for key, info in row.items():
            if info["flag"]:
                print(f"Provisional change in {name} {key}: {info['delta']:+.2f}")
    for name, row in visuals.items():
        if row["flag"]:
            print("Inspect visual change in", name, row["changedPct"])
    print("New validation errors", result["newErrors"] if result["newErrors"] is not None else "not covered")
    return bool(result["newErrors"])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", nargs=3, required=True, type=Path)
    parser.add_argument("--candidate", nargs=3, required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path, help="new directory only")
    args = parser.parse_args()
    raise SystemExit(compare(args.reference + args.candidate, args.out))
