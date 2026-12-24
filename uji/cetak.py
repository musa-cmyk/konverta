#!/usr/bin/env python3
"""Prints pictures into the job log as text, for whoever cannot download artifacts. Usage: cetak.py <dir>"""
import base64, glob, io, os, sys
from PIL import Image
for f in sorted(glob.glob(f"{sys.argv[1]}/*.png")):
    b = io.BytesIO(); Image.open(f).convert("RGB").save(b, "WEBP", quality=90)
    t = base64.b64encode(b.getvalue()).decode()
    for i in range(0, len(t), 3000): print(f"IMG|{os.path.basename(f)}|{i//3000}|{t[i:i+3000]}")
