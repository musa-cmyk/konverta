#!/usr/bin/env python3
"""Builds the README pictures from the raw screenshots of the "Potret layar untuk README" workflow.
Usage: susun.py <folder-with-screenshots>   (needs: pip install playwright pillow)"""
import io, pathlib, sys, tempfile
from PIL import Image
from playwright.sync_api import sync_playwright

here = pathlib.Path(__file__).parent
src = pathlib.Path(sys.argv[1]).resolve()
NAMES = ["banner", "hp-1-pilih", "hp-2-format", "hp-3-atur", "hp-4-hasil", "hp-sudut", "hp-potong", "hp-gelap",
         "windows-terang", "windows-gelap", "tombol-android", "tombol-windows"]

with tempfile.TemporaryDirectory() as t:
    tmp = pathlib.Path(t)
    for f in src.glob("[0-9w]*.png"):
        im = Image.open(f).convert("RGB")
        w, h = im.size
        # Phone: without Android's own status bar and gesture bar. Windows: without the one-pixel window edge.
        im = im.crop((0, 90, w, h - 66)) if w == 1080 else im.crop((1, 1, w - 1, h - 1))
        im.save(tmp / f.name)
    page = tmp / "susun.html"
    page.write_text((here / "susun.html").read_text().replace("IN/", tmp.as_uri() + "/"))
    with sync_playwright() as p:
        b = p.chromium.launch()
        g = b.new_page(viewport={"width": 1700, "height": 1000})
        g.goto(page.as_uri()); g.wait_for_timeout(800)
        for n in NAMES:
            im = Image.open(io.BytesIO(g.locator(f"#{n}").screenshot(omit_background=True)))
            im.save(here / f"{n}.webp", quality=90, method=6)
            kb = (here / f"{n}.webp").stat().st_size / 1024
            print(f"{n}.webp {im.width}x{im.height} {kb:.0f} KB")
            assert kb < 200, "terlalu besar"
        b.close()
