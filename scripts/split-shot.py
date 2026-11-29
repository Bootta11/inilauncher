#!/usr/bin/env python3
"""Builds one website picture from several screenshots of the same screen (docs/website.md#screenshots).

Three ways to combine them:
  --columns X0,Y0,X1,Y1  cut the same box out of every shot and put the pieces side by side
                         (e.g. one column per icon style). Divider lines and rounded corners.
  --rows Y-edges         each shot fills one horizontal band in place; the rest comes from the first shot.
  --cols X-edges         each shot fills one vertical strip in place; the rest comes from the first shot.

  scripts/split-shot.py --columns 20,880,260,1560 off.png system.png mono.png -o icons-dark.webp
  scripts/split-shot.py --cols 0,540,1080 --lines dark.png light.png -o daynight.webp

Edges are in screenshot pixels: for --rows/--cols, N shots need N+1 edges. The shots must be the same
size and differ only where they're used (same wallpaper and layout), so seams don't show. Writes WebP,
720 px wide unless --width says otherwise.
"""
import argparse
import sys

from PIL import Image, ImageDraw


def ints(text: str) -> list[int]:
    return [int(v) for v in text.split(",")]


def side_by_side(shots, box, radius, line_rgba):
    x0, y0, x1, y1 = box
    w, h = x1 - x0, y1 - y0
    out = Image.new("RGBA", (w * len(shots), h))
    for i, shot in enumerate(shots):
        out.paste(shot.crop(box), (i * w, 0))
    draw = ImageDraw.Draw(out, "RGBA")
    for i in range(1, len(shots)):
        draw.line([(i * w, 0), (i * w, h)], fill=line_rgba, width=3)
    if radius:
        mask = Image.new("L", out.size, 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, out.width - 1, out.height - 1], radius, fill=255)
        out.putalpha(mask)
    return out


def in_place(shots, edges, rows, lines, line_rgba):
    w, h = shots[0].size
    out = shots[0].copy()
    for shot, start, end in zip(shots, edges, edges[1:]):
        box = (0, start, w, end) if rows else (start, 0, end, h)
        out.paste(shot.crop(box), box[:2])
    if lines:
        draw = ImageDraw.Draw(out, "RGBA")
        for e in edges[1:-1]:
            draw.line([(0, e), (w, e)] if rows else [(e, 0), (e, h)], fill=line_rgba, width=3)
    return out


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    mode = p.add_mutually_exclusive_group(required=True)
    mode.add_argument("--columns", type=ints, help="crop box X0,Y0,X1,Y1 taken from every shot")
    mode.add_argument("--rows", type=ints, help="y edges of horizontal bands")
    mode.add_argument("--cols", type=ints, help="x edges of vertical strips")
    p.add_argument("--lines", action="store_true", help="--rows/--cols: draw a line on each inner edge")
    p.add_argument("--line", default="255,255,255,90", help="divider colour R,G,B,A (default white, faint)")
    p.add_argument("--radius", type=int, default=36, help="--columns: corner radius in screenshot pixels")
    p.add_argument("--width", type=int, default=720)
    p.add_argument("--quality", type=int, default=82)
    p.add_argument("-o", "--out", required=True)
    p.add_argument("shots", nargs="+")
    a = p.parse_args()

    shots = [Image.open(s).convert("RGBA") for s in a.shots]
    if len({s.size for s in shots}) != 1:
        sys.exit("All shots must be the same size.")
    line = tuple(ints(a.line))

    if a.columns:
        if len(a.columns) != 4:
            sys.exit("--columns needs X0,Y0,X1,Y1")
        out = side_by_side(shots, tuple(a.columns), a.radius, line)
    else:
        edges = a.rows or a.cols
        if len(edges) != len(shots) + 1 or edges != sorted(edges):
            sys.exit(f"Need {len(shots) + 1} rising edges for {len(shots)} shots, got {edges}")
        out = in_place(shots, edges, bool(a.rows), a.lines, line)

    if a.width and a.width != out.width:
        out = out.resize((a.width, round(out.height * a.width / out.width)), Image.LANCZOS)
    out.save(a.out, "WEBP", quality=a.quality, method=6)
    print(f"Wrote {a.out} ({out.width}×{out.height})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
