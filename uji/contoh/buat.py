#!/usr/bin/env python3
"""Sample files for the README pictures, all made here: a page "photographed" at an angle on a desk, and a short clip.
Usage: buat.py  -> writes "Foto lembar kebun.jpg" next to this script. The clip is made by the workflow with FFmpeg."""
import io, pathlib
import cv2, numpy as np
from playwright.sync_api import sync_playwright
here = pathlib.Path(__file__).parent.resolve()
with sync_playwright() as p:
    b = p.chromium.launch(); g = b.new_page(viewport={"width": 1000, "height": 1400}, device_scale_factor=2)
    g.goto((here / "halaman.html").as_uri()); g.wait_for_timeout(400)
    page = cv2.imdecode(np.frombuffer(g.screenshot(), np.uint8), 1); b.close()
W, H = 2250, 3000
rng = np.random.default_rng(4)
# Desk: long soft wood grain
grain = cv2.resize(rng.normal(0, 1, (H // 6, 14)).astype(np.float32), (W, H), interpolation=cv2.INTER_CUBIC)
fine = cv2.GaussianBlur(rng.normal(0, 1, (H, W)).astype(np.float32), (0, 0), sigmaX=26, sigmaY=1)
desk = np.array([52, 78, 112], np.float32) * (1 + .10 * grain + 1.1 * fine)[..., None]
src = np.float32([[0, 0], [2000, 0], [2000, 2800], [0, 2800]])
dst = np.float32([[330, 330], [1860, 210], [2010, 2640], [230, 2560]])
M = cv2.getPerspectiveTransform(src, dst)
mask = cv2.warpPerspective(np.full((2800, 2000), 1, np.float32), M, (W, H), flags=cv2.INTER_AREA)
shade = cv2.GaussianBlur(np.roll(mask, (26, 20), (0, 1)), (0, 0), 24)
img = desk * (1 - .55 * shade)[..., None]
sheet = cv2.warpPerspective(page, M, (W, H), flags=cv2.INTER_AREA).astype(np.float32)
img = img * (1 - mask[..., None]) + sheet * mask[..., None]
# Room light from the upper right and a warm tint
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
light = 1.0 - .24 * ((W - xx) / W * .6 + yy / H * .4)
hand = 1 - .10 * np.exp(-(((xx - 250) / 620) ** 2 + ((yy - 2700) / 800) ** 2))
img = img * (light * hand)[..., None] * np.array([.90, .97, 1.0], np.float32) + rng.normal(0, 2.2, (H, W, 1))
cv2.imwrite(str(here / "Foto lembar kebun.jpg"), img.clip(0, 255).astype(np.uint8), [cv2.IMWRITE_JPEG_QUALITY, 86])
