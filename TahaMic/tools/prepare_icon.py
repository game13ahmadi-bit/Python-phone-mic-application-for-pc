from pathlib import Path
import base64

root = Path(__file__).resolve().parents[1]
raw = base64.b64decode((root / "icon" / "tahamic_icon_foreground.png.b64").read_text(encoding="ascii"))
out = root / "app" / "src" / "main" / "res" / "drawable-nodpi" / "ic_launcher_foreground.png"
out.parent.mkdir(parents=True, exist_ok=True)
out.write_bytes(raw)
print(f"Prepared launcher icon: {out}")
