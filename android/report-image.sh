#!/bin/bash
# TEMPORARY: emits the screenshot as annotations so it can be checked without signing in.
[ -s screen.png ] || exit 0
pip install -q pillow
python3 - <<'PY'
import base64, io
from PIL import Image
im = Image.open("screen.png").convert("RGB")
im.thumbnail((420, 940))
for q in (60, 50, 40, 30, 20):
    b = io.BytesIO(); im.save(b, "WEBP", quality=q, method=6)
    s = base64.b64encode(b.getvalue()).decode()
    if len(s) < 9 * 3900: break
parts = [s[i:i+3900] for i in range(0, len(s), 3900)]
for i, p in enumerate(parts): print(f"::notice title=IMG{i}of{len(parts)}::{p}")
PY
