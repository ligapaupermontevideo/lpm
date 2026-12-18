"""Builds maintenance/public/index.html from page.template.html.

The maintenance page is served in place of the site (see the template's
header comment), so the logos and the title font are embedded as base64
instead of linked. Logos are shrunk first to keep the page small.

Run from the repository root after editing the template or the assets:
    python maintenance/build.py
Needs Pillow (pip install pillow).
"""
import base64
import io
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
STATIC = ROOT / "src" / "main" / "resources" / "static"
HERE = ROOT / "maintenance"

LOGO_HEIGHT = 192  # px; shown at 96px wide, so sharp on 2x screens too


def logo(name):
    image = Image.open(STATIC / "img" / name)
    width = round(image.width * LOGO_HEIGHT / image.height)
    image = image.resize((width, LOGO_HEIGHT), Image.LANCZOS)
    out = io.BytesIO()
    image.save(out, format="PNG", optimize=True)
    return base64.b64encode(out.getvalue()).decode()


def main():
    page = (HERE / "page.template.html").read_text(encoding="utf-8")
    page = (page
            .replace("{{LOGO}}", logo("logo.png"))
            .replace("{{LOGO_DARK}}", logo("logo-dark.png"))
            .replace("{{FONT}}", base64.b64encode(
                (STATIC / "fonts" / "Beleren2016-Bold.woff2").read_bytes()).decode()))
    (HERE / "public").mkdir(exist_ok=True)
    (HERE / "public" / "index.html").write_text(page, encoding="utf-8", newline="\n")
    print(f"maintenance/public/index.html: {len(page.encode()) // 1024} KB")


if __name__ == "__main__":
    main()
