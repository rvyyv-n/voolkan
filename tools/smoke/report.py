"""Embed raw data and original PNGs in a portable, network-free report."""
from base64 import b64encode
import json
from pathlib import Path
import sys

from evidence import SEGMENTS, summarize, validate_scenes


def png(path):
    return "data:image/png;base64," + b64encode(path.read_bytes()).decode("ascii")


def render(out, data):
    payload = json.dumps(data, separators=(",", ":")).replace("<", "\\u003c")
    template = Path(__file__).with_name("report.html").read_text()
    with (out / "report.html").open("x") as stream:
        stream.write(template.replace("/*DATA*/", payload))


def report(out, data):
    render(out, dict(run=data, images={name: png(out / f"{name}.png") for name in SEGMENTS}))


if __name__ == "__main__":
    for arg in sys.argv[1:]:
        path = Path(arg)
        run = json.loads((path / "result.json").read_text())
        validate_scenes(path, (run["width"], run["height"]))
        summarize(run)
        report(path, run)
