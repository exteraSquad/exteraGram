from __future__ import annotations

import sys
from pathlib import Path
import re
import zipfile
from io import BytesIO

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



M3_LIGHT = {
    "windowBg": "#F7F9FF",
    "windowFg": "#191C20",
    "windowBgOver": "#EEF2FA",
    "windowBgRipple": "#DCE4F1",
    "windowSubTextFg": "#5E6674",
    "windowSubTextFgOver": "#434B57",
    "windowBoldFg": "#191C20",
    "windowBoldFgOver": "#191C20",
    "windowBgActive": "#0B57D0",
    "windowFgActive": "#FFFFFF",
    "windowActiveTextFg": "#0B57D0",
    "windowShadowFg": "#152033",
    "windowShadowFgFallback": "#EEF2FA",
    "shadowFg": "#17263A18",
    "activeButtonBg": "#0B57D0",
    "activeButtonBgOver": "#0846A8",
    "activeButtonBgRipple": "#063B8F",
    "activeButtonFg": "#FFFFFF",
    "activeButtonSecondaryFg": "#DCE8FF",
    "activeLineFg": "#0B57D0",
    "lightButtonBg": "#E7EDF7",
    "lightButtonBgOver": "#D9E3F3",
    "lightButtonBgRipple": "#CCD9ED",
    "lightButtonFg": "#0B57D0",
    "menuBg": "#F7F9FF",
    "menuBgOver": "#EEF2FA",
    "menuBgRipple": "#DFE6F1",
    "menuIconFg": "#596273",
    "menuIconFgOver": "#343D4B",
    "menuSubmenuArrowFg": "#343D4B",
    "menuFgDisabled": "#A8AFBA",
    "menuSeparatorFg": "#DDE3ED",
    "scrollBarBg": "#69758666",
    "scrollBarBgOver": "#69758699",
    "scrollBg": "#17263A18",
    "scrollBgOver": "#17263A2A",
    "placeholderFg": "#5E6674",
    "placeholderFgActive": "#6A7382",
    "inputBorderFg": "#747D8C",
    "filterInputBorderFg": "#0B57D0",
    "filterInputActiveBg": "#F7F9FF",
    "filterInputInactiveBg": "#E9EEF7",
    "checkboxFg": "#747D8C",
    "sliderBgInactive": "#DCE4F0",
    "sliderBgActive": "#0B57D0",
    "tooltipBg": "#E7EDF7",
    "tooltipFg": "#354154",
    "tooltipBorderFg": "#B8C2D3",
    "titleBg": "#F7F9FF",
    "titleBgActive": "#F7F9FF",
    "titleButtonBg": "#F7F9FF",
    "titleButtonFg": "#596273",
    "titleButtonBgOver": "#E2E9F4",
    "titleButtonFgOver": "#343D4B",
    "titleFg": "#5E6674",
    "titleFgActive": "#191C20",
    "boxBg": "#F7F9FF",
    "boxTextFg": "#191C20",
    "boxTextFgGood": "#237A4B",
    "boxTextFgError": "#BA1A1A",
    "boxTitleFg": "#191C20",
    "boxSearchBg": "#EEF2FA",
    "boxTitleAdditionalFg": "#5E6674",
    "boxDividerBg": "#E2E8F2",
    "boxDividerFg": "#17263A14",
    "contactsBg": "#F7F9FF",
    "contactsBgOver": "#EEF2FA",
    "contactsNameFg": "#191C20",
    "contactsStatusFg": "#5E6674",
    "contactsStatusFgOver": "#434B57",
    "contactsStatusFgOnline": "#0B57D0",
    "introBg": "#F7F9FF",
    "introTitleFg": "#191C20",
    "introDescriptionFg": "#5E6674",
    "introCoverTopBg": "#DCE8FF",
    "introCoverBottomBg": "#E9F0FF",
    "dialogsBg": "#F7F9FF",
    "dialogsNameFg": "#191C20",
    "dialogsDateFg": "#5E6674",
    "dialogsTextFg": "#5E6674",
    "dialogsTextFgService": "#0B57D0",
    "dialogsDraftFg": "#BA1A1A",
    "dialogsVerifiedIconBg": "#0B57D0",
    "dialogsVerifiedIconFg": "#FFFFFF",
    "dialogsUnreadBg": "#0B57D0",
    "dialogsUnreadFg": "#FFFFFF",
    "dialogsUnreadBgMuted": "#9CA5B5",
    "dialogsBgOver": "#EEF2FA",
    "dialogsNameFgOver": "#191C20",
    "dialogsDateFgOver": "#434B57",
    "dialogsTextFgOver": "#434B57",
    "dialogsBgActive": "#DCE8FF",
    "dialogsNameFgActive": "#16365F",
    "dialogsDateFgActive": "#35547D",
    "dialogsTextFgActive": "#35547D",
    "dialogsTextFgServiceActive": "#0B57D0",
    "dialogsUnreadBgMutedActive": "#A9B6CA",
    "dialogsRippleBg": "#DCE4F1",
    "topBarBg": "#F7F9FF",
    "emojiPanBg": "#F7F9FF",
    "emojiPanCategories": "#EEF2FA",
    "emojiPanHeaderFg": "#5E6674",
    "emojiPanHeaderBg": "#F7F9FF",
    "historyTextInFg": "#191C20",
    "historyTextOutFg": "#191C20",
    "historyLinkInFg": "#0B57D0",
    "historyLinkOutFg": "#0B57D0",
    "historyUnreadBarBg": "#E7EDF7",
    "historyUnreadBarFg": "#0B57D0",
    "msgInBg": "#EEF2FA",
    "msgOutBg": "#DCE8FF",
    "msgInDateFg": "#5E6674",
    "msgOutDateFg": "#35547D",
    "historyComposeAreaBg": "#EEF2FA",
    "historyComposeAreaFg": "#191C20",
    "historyComposeIconFg": "#5E6674",
    "historyComposeIconFgOver": "#0B57D0",
    "historySendIconFg": "#0B57D0",
    "historyReplyIconFg": "#0B57D0",
    "historyComposeButtonBg": "#EEF2FA",
    "historyComposeButtonBgOver": "#E2E9F4",
    "historyComposeButtonBgRipple": "#DCE4F1",
    "historyToDownBg": "#F7F9FF",
    "historyToDownBgOver": "#EEF2FA",
    "sideBarBg": "#EEF2FA",
    "sideBarBgActive": "#DCE8FF",
    "sideBarBgRipple": "#C7D9F3",
    "sideBarTextFg": "#596273",
    "sideBarTextFgActive": "#0B57D0",
    "sideBarIconFg": "#596273",
    "sideBarIconFgActive": "#0B57D0",
    "sideBarBadgeBg": "#0B57D0",
    "sideBarBadgeBgMuted": "#9CA5B5",
    "sideBarBadgeFg": "#FFFFFF",
    "mediaPlayerBg": "#EEF2FA",
    "mediaPlayerActiveFg": "#0B57D0",
    "mediaPlayerInactiveFg": "#DCE4F1"
}
M3_DARK = {
    "windowBg": "#111318",
    "windowFg": "#E2E2E9",
    "windowBgOver": "#20242D",
    "windowBgRipple": "#323844",
    "windowSubTextFg": "#BFC6D4",
    "windowSubTextFgOver": "#D7DCE5",
    "windowBoldFg": "#E2E2E9",
    "windowBoldFgOver": "#F4F2FA",
    "windowBgActive": "#A8C7FA",
    "windowFgActive": "#0B1C32",
    "windowActiveTextFg": "#A8C7FA",
    "windowShadowFg": "#000000",
    "windowShadowFgFallback": "#20242D",
    "shadowFg": "#00000055",
    "activeButtonBg": "#A8C7FA",
    "activeButtonBgOver": "#C4D8FF",
    "activeButtonBgRipple": "#D6E3FF",
    "activeButtonFg": "#0B1C32",
    "activeButtonSecondaryFg": "#234A78",
    "activeLineFg": "#A8C7FA",
    "lightButtonBg": "#252B36",
    "lightButtonBgOver": "#303846",
    "lightButtonBgRipple": "#3B4657",
    "lightButtonFg": "#A8C7FA",
    "menuBg": "#191D24",
    "menuBgOver": "#252B36",
    "menuBgRipple": "#343D4B",
    "menuIconFg": "#BFC6D4",
    "menuIconFgOver": "#E2E2E9",
    "menuSubmenuArrowFg": "#E2E2E9",
    "menuFgDisabled": "#727C8B",
    "menuSeparatorFg": "#343B47",
    "scrollBarBg": "#9AA9C066",
    "scrollBarBgOver": "#9AA9C099",
    "scrollBg": "#FFFFFF14",
    "scrollBgOver": "#FFFFFF24",
    "placeholderFg": "#AAB3C2",
    "placeholderFgActive": "#BFC6D4",
    "inputBorderFg": "#8D96A5",
    "filterInputBorderFg": "#A8C7FA",
    "filterInputActiveBg": "#252B36",
    "filterInputInactiveBg": "#191D24",
    "checkboxFg": "#8D96A5",
    "sliderBgInactive": "#3A4351",
    "sliderBgActive": "#A8C7FA",
    "tooltipBg": "#303846",
    "tooltipFg": "#E2E8F4",
    "tooltipBorderFg": "#4C586A",
    "titleBg": "#111318",
    "titleBgActive": "#111318",
    "titleButtonBg": "#111318",
    "titleButtonFg": "#BFC6D4",
    "titleButtonBgOver": "#252B36",
    "titleButtonFgOver": "#E2E2E9",
    "titleFg": "#AAB3C2",
    "titleFgActive": "#E2E2E9",
    "boxBg": "#191D24",
    "boxTextFg": "#E2E2E9",
    "boxTextFgGood": "#8BD5A6",
    "boxTextFgError": "#F2B8B5",
    "boxTitleFg": "#E2E2E9",
    "boxSearchBg": "#20242D",
    "boxTitleAdditionalFg": "#BFC6D4",
    "boxDividerBg": "#343B47",
    "boxDividerFg": "#00000055",
    "contactsBg": "#191D24",
    "contactsBgOver": "#252B36",
    "contactsNameFg": "#E2E2E9",
    "contactsStatusFg": "#BFC6D4",
    "contactsStatusFgOver": "#D7DCE5",
    "contactsStatusFgOnline": "#A8C7FA",
    "introBg": "#111318",
    "introTitleFg": "#E2E2E9",
    "introDescriptionFg": "#BFC6D4",
    "introCoverTopBg": "#1C2A3D",
    "introCoverBottomBg": "#203A58",
    "dialogsBg": "#111318",
    "dialogsNameFg": "#E2E2E9",
    "dialogsDateFg": "#AAB3C2",
    "dialogsTextFg": "#AAB3C2",
    "dialogsTextFgService": "#A8C7FA",
    "dialogsDraftFg": "#F2B8B5",
    "dialogsVerifiedIconBg": "#A8C7FA",
    "dialogsVerifiedIconFg": "#0B1C32",
    "dialogsUnreadBg": "#A8C7FA",
    "dialogsUnreadFg": "#0B1C32",
    "dialogsUnreadBgMuted": "#657082",
    "dialogsBgOver": "#20242D",
    "dialogsNameFgOver": "#F4F2FA",
    "dialogsDateFgOver": "#D7DCE5",
    "dialogsTextFgOver": "#D7DCE5",
    "dialogsBgActive": "#233B58",
    "dialogsNameFgActive": "#D6E4FF",
    "dialogsDateFgActive": "#B9D0F5",
    "dialogsTextFgActive": "#C4D8F7",
    "dialogsTextFgServiceActive": "#A8C7FA",
    "dialogsUnreadBgMutedActive": "#657A98",
    "dialogsRippleBg": "#323844",
    "topBarBg": "#111318",
    "emojiPanBg": "#191D24",
    "emojiPanCategories": "#20242D",
    "emojiPanHeaderFg": "#BFC6D4",
    "emojiPanHeaderBg": "#191D24",
    "historyTextInFg": "#E2E2E9",
    "historyTextOutFg": "#E2E2E9",
    "historyLinkInFg": "#A8C7FA",
    "historyLinkOutFg": "#A8C7FA",
    "historyUnreadBarBg": "#252B36",
    "historyUnreadBarFg": "#A8C7FA",
    "msgInBg": "#232A34",
    "msgOutBg": "#1E3552",
    "msgInDateFg": "#AAB3C2",
    "msgOutDateFg": "#B9D0F5",
    "historyComposeAreaBg": "#232A34",
    "historyComposeAreaFg": "#E2E2E9",
    "historyComposeIconFg": "#BFC6D4",
    "historyComposeIconFgOver": "#A8C7FA",
    "historySendIconFg": "#A8C7FA",
    "historyReplyIconFg": "#A8C7FA",
    "historyComposeButtonBg": "#232A34",
    "historyComposeButtonBgOver": "#303846",
    "historyComposeButtonBgRipple": "#3B4657",
    "historyToDownBg": "#191D24",
    "historyToDownBgOver": "#252B36",
    "sideBarBg": "#191D24",
    "sideBarBgActive": "#233B58",
    "sideBarBgRipple": "#344B69",
    "sideBarTextFg": "#BFC6D4",
    "sideBarTextFgActive": "#A8C7FA",
    "sideBarIconFg": "#BFC6D4",
    "sideBarIconFgActive": "#A8C7FA",
    "sideBarBadgeBg": "#A8C7FA",
    "sideBarBadgeBgMuted": "#657082",
    "sideBarBadgeFg": "#0B1C32",
    "mediaPlayerBg": "#232A34",
    "mediaPlayerActiveFg": "#A8C7FA",
    "mediaPlayerInactiveFg": "#3A4351"
}


def replace_palette_values(content: str, colors: dict[str, str], allow_append: bool) -> str:
    for name, value in colors.items():
        pattern = re.compile(
            rf"(?m)^(\s*{re.escape(name)}\s*:\s*)([^;\r\n]+)(;[^\r\n]*)$"
        )
        content, count = pattern.subn(
            lambda match: f"{match.group(1)}{value}{match.group(3)}",
            content,
            count=1,
        )
        if count == 0:
            if not allow_append:
                raise RuntimeError(f"Material 3 palette token was not found: {name}")
            content = content.rstrip() + f"\n{name}: {value};\n"
    return content


def patch_palette_source(root: Path) -> None:
    path = root / "Telegram/lib_ui/ui/colors.palette"
    if not path.is_file():
        raise FileNotFoundError("AyuGram lib_ui palette source is missing.")
    content = path.read_text(encoding="utf-8-sig")
    content = replace_palette_values(content, M3_LIGHT, allow_append=False)
    path.write_text(content, encoding="utf-8", newline="\n")


def patch_theme_archive(root: Path, relative: str, colors: dict[str, str]) -> None:
    path = root / relative
    if not path.is_file() or not zipfile.is_zipfile(path):
        raise RuntimeError(f"Built-in theme archive is missing or invalid: {relative}")

    with zipfile.ZipFile(path, "r") as source:
        entries = {
            item.filename: source.read(item.filename)
            for item in source.infolist()
            if not item.is_dir()
        }

    palette_name = next(
        (
            name for name in ("colors.tdesktop-theme", "colors.tdesktop-palette")
            if name in entries
        ),
        "colors.tdesktop-theme",
    )
    palette = entries.get(palette_name, b"").decode("utf-8-sig")
    palette = replace_palette_values(palette, colors, allow_append=True)
    entries[palette_name] = palette.encode("utf-8")

    buffer = BytesIO()
    with zipfile.ZipFile(
        buffer,
        "w",
        compression=zipfile.ZIP_DEFLATED,
        compresslevel=9,
    ) as target:
        for name, data in entries.items():
            target.writestr(name, data)
    path.write_bytes(buffer.getvalue())


def patch_material3_shapes(root: Path) -> None:
    replace_required(root, "Telegram/lib_ui/ui/basic.style", [
        ("roundRadiusLarge: 6px;", "roundRadiusLarge: 16px;"),
        ("roundRadiusSmall: 3px;", "roundRadiusSmall: 8px;"),
    ])
    replace_required(root, "Telegram/lib_ui/ui/widgets/widgets.style", [
        ("buttonRadius: 4px;", "buttonRadius: 12px;"),
        ("innerDropdownRadius: 8px;", "innerDropdownRadius: 12px;"),
        ("radius: 4px;", "radius: 8px;"),
        ("radius: 6px;", "radius: 12px;"),
    ])
    replace_required(root, "Telegram/SourceFiles/settings/settings.style", [
        ("settingsThemeBubbleRadius: 2px;", "settingsThemeBubbleRadius: 8px;"),
        ("chatThemeBubbleRadius: 10px;", "chatThemeBubbleRadius: 14px;"),
        ("settingsIconRadius: 6px;", "settingsIconRadius: 12px;"),
        ("settingsColorSampleCenterRadius: 2px;", "settingsColorSampleCenterRadius: 5px;"),
    ])
    replace_required(root, "Telegram/SourceFiles/ayu/ui/ayu_styles.style", [
        ("stickerRoundingSize: 5px;", "stickerRoundingSize: 8px;"),
    ])


def apply_material3_desktop(root: Path) -> None:
    patch_palette_source(root)
    patch_theme_archive(root, "Telegram/Resources/day-blue.tdesktop-theme", M3_LIGHT)
    patch_theme_archive(root, "Telegram/Resources/night.tdesktop-theme", M3_DARK)
    patch_material3_shapes(root)
    print("VovaGram Material 3 palette and shape tokens applied.")
    print("Light and dark built-in themes now use the VovaGram blue Material 3 scheme.")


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

    apply_material3_desktop(root)
    generate_icons(root)
    print("VovaGram Desktop branding applied.")
    print("AyuGram ExteraGram and alternate app-icon variants were preserved.")


if __name__ == "__main__":
    main()
