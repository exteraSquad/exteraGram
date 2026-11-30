# Icon And Color Fixes

## Why Monet Icon Bugs Happen

Telegram has many older UI surfaces where a white icon is drawn over a fixed blue/accent circle.
Monet can turn that background into a very light dynamic color, so `Color.WHITE` becomes invisible.
The fix is usually not "replace white everywhere"; it is "preserve legacy contrast outside Monet and
switch to a themed key inside Monet".

## Core Pattern

Keep the old color for normal themes, switch to a surface-appropriate key under Monet:

```java
imageView.setColorFilter(
        Theme.isCurrentThemeMonet() ? Theme.getColor(Theme.key_chats_actionIcon) : Color.WHITE,
        PorterDuff.Mode.SRC_IN
);
```

Without the Monet guard, a small icon fix silently alters every old theme, which is a regression.

## Fix By Surface Type

The right Monet key depends on what the white element actually is. Common failure modes:

| Surface | Non-Monet | Monet replacement |
|---|---|---|
| Icon over an action/accent circle | `Color.WHITE` | `Theme.key_chats_actionIcon` |
| Text embedded in a dynamic colored chart segment | `Color.WHITE` | `Theme.key_windowBackgroundGray` |
| Colored badge/label background (e.g. green) | `Theme.key_color_green` | `Theme.key_chats_actionBackground` |

When a composite cell has a colored square, an icon, and a badge, move all related pieces to the same
Monet pair (`key_chats_actionBackground` / `key_chats_actionIcon`) together. Fixing only the icon
while the badge keeps its old green/white pair still looks broken.

When the same icon-background drawable is reused by multiple cells, teach the drawable about Monet
(pass a `boolean applyMonet`, swap the fill to `key_chats_actionBackground`, disable its border) so the
Monet logic stays in one place instead of being patched at every caller.

## Icon Tint Decision Table

| Surface | Use |
|---|---|
| Icon inside floating/action circle | `Theme.key_chats_actionIcon` |
| Icon inside cell row | `Theme.key_windowBackgroundWhiteGrayIcon` |
| Icon next to dialog title/text | `Theme.key_dialogTextBlack` or nearby dialog icon key |
| Action bar icon | `Theme.key_actionBarDefaultIcon` |
| Action mode icon | `Theme.key_actionBarActionModeDefaultIcon` |
| Chat input icon | `Theme.key_chat_messagePanelIcons` |
| Send/primary chat action | `Theme.key_chat_messagePanelSend` |
| Popup/menu item icon | `Theme.key_actionBarDefaultSubmenuItemIcon` or local submenu key |
| Premium/gradient art | Existing premium gradient keys, not generic text/icon keys |
| Story/media overlay | Fixed white may be correct if drawn over media with scrim |

## Hardcoded Color Audit

When fixing a theming bug, inspect nearby uses of `Color.WHITE`, `Color.BLACK`, `0xffffffff`,
`0xff000000`, `setColorFilter(...)`, `PorterDuffColorFilter(...)`, `setTextColor(...)`, and
`paint.setColor(...)`.

Do not blindly remove every hardcoded color. Classify it first:

| Hardcoded color role | Action |
|---|---|
| Media overlay / story overlay / video controls | Usually keep fixed white, but check scrim contrast |
| Legacy icon on fixed blue/accent background | Consider Monet conditional |
| Text or icon on normal themed surface | Replace with `Theme.key_*` |
| Mask, alpha layer, shader input | Usually keep raw color |
| Debug-only UI | Low priority unless user-facing |

## `ThemeDescription` Checklist

Constructor tinting is not enough when the fragment supports live theme changes.

| Situation | Required work |
|---|---|
| `BaseFragment.getThemeDescriptions()` exists | Add/update a `ThemeDescription` entry for the view/drawable |
| View uses `setTag(Theme.key_*)` pattern nearby | Set the same kind of tag for automatic updates |
| Custom drawable stores raw color | Add a setter or recompute color in theme update path |
| Bottom sheet/dialog with `resourcesProvider` | Use provider-aware `Theme.getColor(key, resourcesProvider)` |
| One-shot static component recreated on theme switch | Constructor tint can be enough |

## Common Fix Shapes

Themed icon on a themed surface:

```java
imageView.setColorFilter(
        new PorterDuffColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider), PorterDuff.Mode.SRC_IN)
);
```

Paint color with provider:

```java
paint.setColor(Theme.getColor(Theme.key_dialogTextBlack, resourcesProvider));
```

Kotlin:

```kotlin
imageView.colorFilter = PorterDuffColorFilter(
    Theme.getColor(Theme.key_windowBackgroundWhiteGrayIcon, resourcesProvider),
    PorterDuff.Mode.SRC_IN
)
```

`SRC_IN` is usually the right mode for tinting vectors and images; `MULTIPLY` darkens dynamic
colors.

## Review Checklist

| Check | Why |
|---|---|
| Does the chosen key match the surface semantics? | Wrong keys make custom themes inconsistent |
| Does Monet need a conditional or should all themes change? | Avoid silent visual regressions |
| Does the tint update when theme changes? | Static constructor color can go stale |
| Does `resourcesProvider` exist and get passed? | Dialogs and previews can use scoped colors |
| Did the fix touch only the relevant lines? | Extra changes in upstream files conflict with later releases |
