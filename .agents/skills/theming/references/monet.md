# Monet And Custom Monet Themes

## Mental Model

Monet support in this project has three layers:

| Layer | Files | Purpose |
|---|---|---|
| Dynamic color source | `MonetUtils.kt` | Reads Android 12+ system color resources and resolves short tokens |
| Theme engine integration | `Theme.java` | Registers built-in Monet themes, parses Monet tokens in `.attheme`, refreshes active themes |
| Accent integration | `MonetAccentHelper.java` | Adds primary/secondary/tertiary Monet accents to themes with accent lists |

This is not a plain resource overlay. Monet colors can change at runtime when Android overlays change,
so code must assume the same token can resolve to a different color later.

## Built-In Monet Themes

Built-in Monet themes are added only on Android S+:

| Theme name | Asset | Preview background | Preview incoming | Preview outgoing |
|---|---|---|---|---|
| `Monet Light` | `monet_light.attheme` | `n1_10` | `n1_50` | `a1_600` |
| `Monet Dark` | `monet_dark.attheme` | `n1_900` | `n1_800` | `a1_200` |
| `Monet Black` | `monet_black.attheme` | `mBlack` | `n1_800` | `a1_200` |

`Theme.ThemeInfo.isMonet()` is name-based. Renaming these themes without updating that method breaks
Monet detection.

## Token Syntax In `.attheme`

`Theme.java` parses theme lines as `key=value`.

| Value shape | Meaning | Example |
|---|---|---|
| `#RRGGBB` / `#AARRGGBB` | Fixed color | `windowBackgroundWhite=#ffffff` |
| integer | Fixed integer color | Legacy Telegram values |
| `a1_600`, `n1_900`, `mBlack` | Monet token on Android S+ | `windowBackgroundWhite=a1_600` |
| `token(a=60)` | Alpha percentage | `listSelectorSDK21=n2_200(a=60)` |
| `token(s=70)` | Blend from white toward token by saturation percentage | `chat_inBubble=n1_800(s=70)` |
| `token(l=70)` | Blend from black toward token by lightness percentage | `chat_inBubble=n1_800(l=70)` |
| `#hexh` or `tokenh` | Harmonize final color with system accent | `text_RedRegular=mRed500h` |

Whitespace inside parameter parentheses is tolerated by current parsing because keys and values are
trimmed during parameter processing, but keep files consistent and compact.

## Token Families

| Prefix | Source | Intended use |
|---|---|---|
| `a1_` | `android.R.color.system_accent1_*` | Primary accent |
| `a2_` | `android.R.color.system_accent2_*` | Secondary accent, less dominant icons and controls |
| `a3_` | `android.R.color.system_accent3_*` | Tertiary accents, links, alternate highlights |
| `n1_` | `android.R.color.system_neutral1_*` | Surfaces, primary text contrast, large backgrounds |
| `n2_` | `android.R.color.system_neutral2_*` | Muted surfaces, dividers, secondary icons |
| `mBlack`, `mWhite` | Static project colors | Absolute black/white when Monet theme explicitly wants them |
| `mRed*`, `mGreen*` | Static semantic colors, harmonized by `MonetUtils` | Error/success states that should still fit system accent |

Available Android tones are usually `10`, `50`, `100`, `200`, `300`, `400`, `500`, `600`, `700`,
`800`, `900`.

## Code API

Use these helpers instead of manually reading Android system color resources:

```kotlin
MonetUtils.isSupported()
MonetUtils.getColor("a1_600")
MonetUtils.getSystemAccentColor(index, isDark)
MonetUtils.harmonize(color)
```

```java
Theme.isCurrentThemeMonet()
Theme.isCurrentAccentMonet()
Theme.refreshMonetColors()
```

## Runtime Refresh

`MonetUtils.registerReceiver(...)` is called from `LaunchActivity`. The receiver listens for:

```text
android.intent.action.OVERLAY_CHANGED
```

When Android system colors change, it:

| Step | Action |
|---|---|
| 1 | Calls `Theme.refreshMonetColors()` |
| 2 | Refreshes built-in Monet preview colors and generated Monet accents |
| 3 | Recreates pattern loader if remote pattern wallpapers must be reloaded |
| 4 | Reapplies the active theme when current theme or current accent is Monet |

Do not add a second receiver. Fix refresh behavior through this path.

## Monet Accents

`MonetAccentHelper` appends three dynamic accents to supported themes with accent lists:

| ID | Accent | Source token family |
|---|---|---|
| `91` | Primary | `a1_` |
| `90` | Secondary | `a2_` |
| `89` | Tertiary | `a3_` |

Rules:

- Do not reuse IDs `89`, `90`, or `91` for custom static accents.
- `MonetAccentHelper.canEditAccent(...)` intentionally rejects Monet accents.
- Monet accents copy wallpaper pattern information from the source accent when possible.
- If the parent theme uses `firstAccentIsDefault`, Monet accents get fallback pattern slug
  `__monet_default_pattern__` and default intensity `0.34f`.
- `ThemeActivity` counts leading Monet accents and inserts a divider between Monet and custom/static
  accents when needed.

## Custom Monet Theme Assets

When creating or editing a custom Monet `.attheme`:

| Concern | Rule |
|---|---|
| Asset location | Put built-in assets in `TMessagesProj/src/main/assets` |
| Registration | Register built-ins in `Theme.java` near existing default themes |
| Android version | Gate Monet-only built-ins behind Android S+ |
| Preview colors | Use `MonetUtils.getColor(...)`, not stale constants |
| Theme identity | Update `ThemeInfo.isMonet()` only if adding a new built-in Monet theme name |
| Key coverage | Keep key coverage comparable to existing `monet_light`, `monet_dark`, `monet_black` assets |
| Fallback | Do not make non-S devices parse raw Monet tokens unless the theme is hidden from non-S |

If a new Monet-like built-in is not name-recognized by `isMonet()`, then `Theme.isCurrentThemeMonet()`
returns false and every conditional Monet fix silently misses it.

## Safe Editing Checklist

| Check | Why |
|---|---|
| Compare the same key across `monet_light`, `monet_dark`, `monet_black` | Prevent one mode from becoming unreadable |
| Search for the key in normal themes | Keep semantics aligned with Telegram defaults |
| Check contrast for `a1_100`/`a1_200` backgrounds | Light system accents can erase white icons |
| Keep semantic red/green using `mRed*`/`mGreen*` or harmonized values | Error/success must remain recognizable |
| Refresh preview colors if token choices change | Theme cells otherwise show colors the theme does not have |
| Do not reformat `.attheme` files | They are large, and a noisy diff hides the real change |
