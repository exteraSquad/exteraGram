from __future__ import annotations

import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter


def replace_required(root: Path, relative: str, replacements: list[tuple[str, str]]) -> None:
    path = root / relative
    if not path.is_file():
        raise FileNotFoundError(f"Required source file is missing: {relative}")
    content = path.read_text(encoding="utf-8-sig")
    for old, new in replacements:
        if old in content:
            content = content.replace(old, new)
        elif new not in content:
            raise RuntimeError(f"Branding anchor not found in {relative}: {old}")
    path.write_text(content, encoding="utf-8", newline="\n")


def make_master_icon() -> Image.Image:
    size = 1024
    image = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    start = (36, 112, 238)
    end = (19, 183, 213)
    for x in range(size):
        ratio = x / (size - 1)
        color = tuple(round(start[i] * (1 - ratio) + end[i] * ratio) for i in range(3))
        draw.line((x, 0, x, size), fill=(*color, 255))

    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle((18, 18, 1006, 1006), radius=260, fill=255)
    image.putalpha(mask)

    shadow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    shadow_draw = ImageDraw.Draw(shadow)
    shadow_draw.rounded_rectangle((172, 170, 858, 724), radius=164, fill=(4, 35, 91, 82))
    shadow_draw.polygon([(370, 680), (260, 850), (492, 724)], fill=(4, 35, 91, 82))
    image.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(28)))

    draw = ImageDraw.Draw(image)
    bubble = (249, 252, 255, 255)
    draw.rounded_rectangle((156, 132, 868, 692), radius=170, fill=bubble)
    draw.polygon([(366, 652), (258, 848), (500, 696)], fill=bubble)
    v_color = (25, 82, 174, 255)
    width = 78
    points = [(350, 300), (510, 518), (690, 292)]
    draw.line(points, fill=v_color, width=width, joint="curve")
    radius = width // 2
    for x, y in (points[0], points[-1]):
        draw.ellipse((x - radius, y - radius, x + radius, y + radius), fill=v_color)
    return image


def brand_svg() -> str:
    return """<?xml version="1.0" encoding="UTF-8"?>
<svg width="512" height="512" viewBox="0 0 512 512" fill="none" xmlns="http://www.w3.org/2000/svg">
  <defs>
    <linearGradient id="vova-bg" x1="0" y1="0" x2="512" y2="512" gradientUnits="userSpaceOnUse">
      <stop stop-color="#2470EF"/>
      <stop offset="1" stop-color="#13B7D5"/>
    </linearGradient>
  </defs>
  <rect width="512" height="512" rx="128" fill="url(#vova-bg)"/>
  <circle cx="112" cy="106" r="118" fill="white" fill-opacity=".08"/>
  <path d="M158 116H354C392 116 416 140 416 178V318C416 356 392 380 354 380H244L158 444V380H158C120 380 96 356 96 318V178C96 140 120 116 158 116Z" fill="#F9FCFF"/>
  <path d="M178 213L256 315L340 204" stroke="#1952AE" stroke-width="34" stroke-linecap="round" stroke-linejoin="round"/>
</svg>
"""


def tray_svg(dot: str | None = None) -> str:
    extra = f'<circle cx="12.4" cy="12.2" r="2.1" fill="{dot}"/>' if dot else ""
    return f"""<?xml version="1.0" encoding="UTF-8"?>
<svg width="16" height="16" viewBox="0 0 16 16" xmlns="http://www.w3.org/2000/svg">
  <path d="M3 2.4H13A1.6 1.6 0 0 1 14.6 4V9.8A1.6 1.6 0 0 1 13 11.4H8L3.2 14V11.4H3A1.6 1.6 0 0 1 1.4 9.8V4A1.6 1.6 0 0 1 3 2.4Z" fill="none" stroke="#FFFFFF" stroke-width="1.35" stroke-linejoin="round"/>
  <path d="M5 5.2L8 9L11 5.2" fill="none" stroke="#FFFFFF" stroke-width="1.45" stroke-linecap="round" stroke-linejoin="round"/>
  {extra}
</svg>
"""


def generate_icons(root: Path) -> None:
    art = root / "Telegram/Resources/art"
    default_icon = art / "ayu/default"
    default_icon.mkdir(parents=True, exist_ok=True)
    master = make_master_icon()
    sizes = {
        "icon16.png": 16, "icon16@2x.png": 32,
        "icon32.png": 32, "icon32@2x.png": 64,
        "icon48.png": 48, "icon48@2x.png": 96,
        "icon64.png": 64, "icon64@2x.png": 128,
        "icon128.png": 128, "icon128@2x.png": 256,
        "icon256.png": 256, "icon256@2x.png": 512,
        "icon512.png": 512, "icon512@2x.png": 1024,
        "logo_256.png": 256, "logo_256_no_margin.png": 256,
    }
    for name, pixels in sizes.items():
        master.resize((pixels, pixels), Image.Resampling.LANCZOS).save(art / name, format="PNG")
    master.save(art / "icon_round512@2x.png", format="PNG")
    ico_sizes = [(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)]
    master.save(art / "icon256.ico", format="ICO", sizes=ico_sizes)
    master.save(default_icon / "app_icon.ico", format="ICO", sizes=ico_sizes)
    (default_icon / "app.svg").write_text(brand_svg(), encoding="utf-8", newline="\n")

    icon_dir = root / "Telegram/Resources/icons"
    (icon_dir / "tray_monochrome.svg").write_text(tray_svg(), encoding="utf-8", newline="\n")
    (icon_dir / "tray_monochrome_attention.svg").write_text(tray_svg("#F23C34"), encoding="utf-8", newline="\n")
    (icon_dir / "tray_monochrome_mute.svg").write_text(tray_svg("#888888"), encoding="utf-8", newline="\n")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("Usage: python scripts/desktop_brand.py <AyuGramDesktop-source-folder>")
    root = Path(sys.argv[1]).resolve()
    if not (root / "Telegram/CMakeLists.txt").is_file():
        raise SystemExit(f"Not an AyuGram Desktop source tree: {root}")

    qrc = (root / "Telegram/Resources/qrc/ayu/ayu.qrc").read_text(encoding="utf-8")
    cmake = (root / "Telegram/CMakeLists.txt").read_text(encoding="utf-8")
    if "art/ayu/extera/app.svg" not in qrc or "Extera2" not in cmake:
        raise RuntimeError("The expected ExteraGram icon variants are missing; refusing to continue.")

    replace_required(root, "CMakeLists.txt", [
        ('DESCRIPTION "AyuGram Desktop"', 'DESCRIPTION "VovaGram Desktop"'),
        ('HOMEPAGE_URL "https://ayugram.one"', 'HOMEPAGE_URL "https://github.com/daun999666/daunGram"'),
    ])
    replace_required(root, "Telegram/CMakeLists.txt", [
        ('"one.ayugram.AyuGramDesktop$<$<CONFIG:Debug>:Debug>"', '"com.vovagram.desktop$<$<CONFIG:Debug>:Debug>"'),
        ('"one.ayugram.AyuGramDesktop"', '"com.vovagram.desktop"'),
        ('set(output_name "AyuGram")', 'set(output_name "VovaGram")'),
        ('STREQUAL "AyuGram"', 'STREQUAL "VovaGram"'),
    ])
    replace_required(root, "Telegram/Resources/winrc/Telegram.rc", [
        ('VALUE "CompanyName", "Radolyn Labs"', 'VALUE "CompanyName", "VovaGram Project"'),
        ('VALUE "FileDescription", "AyuGram Desktop"', 'VALUE "FileDescription", "VovaGram Desktop"'),
        ('VALUE "ProductName", "AyuGram Desktop"', 'VALUE "ProductName", "VovaGram Desktop"'),
    ])
    replace_required(root, "Telegram/Resources/winrc/Updater.rc", [
        ('VALUE "CompanyName", "Radolyn Labs"', 'VALUE "CompanyName", "VovaGram Project"'),
        ('VALUE "FileDescription", "AyuGram Desktop Updater"', 'VALUE "FileDescription", "VovaGram Desktop Updater"'),
        ('VALUE "ProductName", "AyuGram Desktop"', 'VALUE "ProductName", "VovaGram Desktop"'),
    ])
    replace_required(root, "Telegram/SourceFiles/ayu/ui/ayu_logo.cpp", [
        ('u"tdata/AyuGram-"_q', 'u"tdata/VovaGram-"_q'),
    ])

    lang = root / "Telegram/Resources/langs/lang.strings"
    lang_text = lang.read_text(encoding="utf-8-sig")
    if "AyuGram" not in lang_text:
        raise RuntimeError("Expected AyuGram localization entries were not found.")
    lang_text = lang_text.replace("AyuGram", "VovaGram")
    lang_text = lang_text.replace(
        '"ayu_SettingsWatermark" = "VovaGram is developed and maintained by Radolyn Labs.";',
        '"ayu_SettingsWatermark" = "VovaGram Desktop is based on AyuGram Desktop.";',
    )
    lang.write_text(lang_text, encoding="utf-8", newline="\n")

    generate_icons(root)
    print("VovaGram Desktop branding applied.")
    print("AyuGram ExteraGram and alternate app-icon variants were preserved.")


if __name__ == "__main__":
    main()
