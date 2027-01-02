"""Reject incomplete runs before publishing a result or comparing builds."""
import json
from PIL import Image, ImageStat


def capture(path, size):
    with Image.open(path, formats=["PNG"]) as image:
        image.verify()
    with Image.open(path) as image:
        if image.size != size:
            raise ValueError(f"Wrong capture size {image.size}: {path}")
        rgb = image.convert("RGB")
    # Ignore overlays and the hand. A HUD over a uniform scene isn't evidence.
    w, h = size
    scene = rgb.crop((w // 5, h // 5, w * 4 // 5, h * 4 // 5))
    if max(ImageStat.Stat(scene).stddev) < 5:
        raise ValueError(f"Blank scene: {path}")
    return rgb


def read_run(out, args, width, height):
    data = json.loads((out / "evidence.json").read_text())
    expected = dict(width=width, height=height, focused=True, chunks=16, scale=100,
                    hud=True, vsync=False, fpsLimit=260, validation=args.validation)
    for k, value in expected.items():
        if data[k] != value:
            raise ValueError(f"Unexpected {k}: {data[k]} (expected {value})")
    if not data["gpu"] or data["path"] not in ("Dynamic", "Legacy"):
        raise ValueError("Missing Vulkan device or path")
    capture(out / ("gameplay.png" if args.world else "menu.png"), (width, height))
    return data
