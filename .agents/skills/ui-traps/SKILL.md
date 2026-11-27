---
name: ui-traps
description: Use when building or changing UI on Telegram's components - RecyclerListView and UItem lists, settings rows, bottom sheets, dialogs, bulletins, popup menus, custom drawing, drawables, animations, insets or touch handling - and when a UI bug shows only on device.
---

# UI Traps

Behavior of Telegram's and Android's UI code that has caused bugs in this project. None of it is
visible from a call site, and most of it shows only on a device, after recycling, or at the end of
an animation. Read the section that matches the code you are about to change.

## Lists and rows

- **A click listener on an item's root view never fires in `RecyclerListView`.** The list's own
  item-click interceptor takes any item that has no clickable child under the finger. A cell with
  its own click puts the listener and the selector on an inner child, reports `isClickable() = false`
  from its factory and receives the click through `UItem.clickCallback`.
- **`SelectionAdapter.isEnabled()` does not block clicks.** It only drives the selector and
  `setEnabled()` on attach; `onItemClick` still fires. A row that looks disabled needs its own guard
  in the click handler.
- **`UItem` identity is the id and the object instance.** For most view types DiffUtil compares
  `id` and `Objects.equals(object, other.object)`, and `TLRPC.*` objects have no `equals`. Rows built
  from freshly loaded objects with index-based ids are all "removed and inserted" on every update:
  animations break and the list jumps to the top. Derive the id from the entity and keep the
  instances stable.
- **Changing a row's value is a remove plus an insert** at the same index (`UItem.equals` compares
  `textValue`). The section background drawing depends on this; do not try to turn it into a change
  animation.
- **With segmented dividers every section item is its own card.** There is no "continuation" of a
  card. Expandable content lives inside one cell that changes its own height.
- **`UItem.asRippleCheck` rows paint a square background**, which shows through the rounded scrim of
  a long-press menu. Do not attach a long-press menu (a `linkAlias`) to such a row.
- **A `FrameLayout` child added without params is `MATCH_PARENT`.** A `TextView` with that width
  skips `requestLayout()` in `setText()` when its height stays the same, so a container that places
  a sibling after the text's measured width keeps the previous item's width on recycled cells. Add
  such a `TextView` with `WRAP_CONTENT` and test with fast scrolling, not a first bind.
- **`ChatMessageCell` is a disabled view**, and Android skips `OnTouchListener` on disabled views.
  Gestures over chat cells are claimed with an `OnItemTouchListener` on the list.

## Sheets, dialogs, menus, bulletins

- **`BottomSheetWithRecyclerListView` calls `getTitle()` from its constructor**, before the
  subclass's fields are assigned. A title that depends on a constructor argument needs
  `updateTitle()` after the fields are set.
- **`AlertDialog.Builder.makeRed()` only works with `Builder.show()`.** After `create()` and
  `showDialog(dialog)`, call `dialog.redPositive()` once the dialog is shown.
- **`BulletinFactory.createSimpleBulletin(int, CharSequence)` drops spans**: it runs
  `replaceTags(text.toString())`. Pass the raw `**bold**` markup. `createEmojiBulletin` keeps spans.
  Names in bulletins are shown in bold.
- **`ItemOptions.setGravity(Gravity.LEFT)` does not subtract the popup's padding**, so the card sits
  about 8dp to the right of the anchor edge; compensate with `translate(-padding.left, 0)`. A
  right-aligned menu needs an explicit `setGravity(Gravity.RIGHT)` for its swipe-back pages to align
  as well. Upstream callers depend on the current behavior, so do not change `ItemOptions`.

## Layout and text

- **`AndroidUtilities.lerp(int, int, float)` truncates.** `dp()` returns `int`, so
  `lerp(dp(20), dp(17), t)` picks this overload, and an ease-out animation snaps by a pixel on its
  last frame. For radii, strokes and translations use `dpf2()` or a `float` cast.
- **`LayoutHelper.createLinearRelatively(..., Gravity.LEFT, ...)` swaps the margins in RTL and keeps
  the gravity.** Views that have to line up with one built this way take their margins from its
  `LayoutParams`, not from a second `createLinear` call with the same numbers.
- **A single-line `TextView` lays out about a million pixels wide** and scrolls to its text. A hit
  test subtracts the padding and adds `getScrollX()`; comparing the layout width with the view width
  is wrong for every single-line view. The manifest sets `supportsRtl="false"`, so text direction
  comes from the first strong character of the paragraph, not from the UI language.
- **Synthetic `WindowInsets` have two values per type.** `WindowInsetsCompat.Builder.setInsets()`
  changes the visible insets only; `getInsetsIgnoringVisibility()` is copied through unchanged, and
  most bottom layout code here reads that one. Set both or half of the layout ignores the change.

## Drawing and animation

- **A parent's `drawChild` does not run when only a child's translation or alpha changes.** The
  parent replays its recorded display list while the child's render node moves. Anything a parent
  draws for an animation (scrims, clips, edge effects) needs the parent invalidated on every frame.
- **`Drawable.setCallback()` holds the callback weakly.** A wrapper drawable that forwards
  invalidations through an anonymous `Callback` loses it at the next GC and the child stops
  repainting. The wrapper implements `Drawable.Callback` itself and passes `this`.
- **A `VectorDrawable` instance cannot be drawn twice in one frame with different alpha or bounds**
  under hardware acceleration: every copy renders with the last values. Use one mutated copy per
  place it is drawn. The same holds for the blur drawables: one instance per rectangle.
- **Plain emoji share one static `Paint`.** `Emoji.getEmojiDrawable()` drawables write their alpha
  into it, so the sequence is `setAlpha`, draw, `setAlpha(255)`. Cached `AnimatedEmojiDrawable`
  instances are shared too and need the same restore.
- **Bitmap icons blur when scaled past their source.** Many icons are 72px webp; cap the scale of a
  `BitmapDrawable` at its bitmap size and look for a larger source or a vector of the same family.

## Hot paths

- **`onInitializeAccessibilityNodeInfo` runs for every appearing view** even with no accessibility
  service enabled (the platform's content capture calls it during traversal). No I/O, parsing or
  layout building there.
- **Code that runs during draw or bind must not create singletons, read the database, build lists
  or allocate `Paint`s, `RectF`s, layouts and formatted strings.** Lazily created controllers and
  "cheap" getters have blocked the UI thread from inside `ChatMessageCell` drawing; see the API notes
  in `AGENTS.md`.

## Design conventions

- Icons come from the existing drawable families (`msg_*`, `msg_filled_*`, `filled_*`, `settings_*`,
  `tabs_*`) or from the Solar and Remix sources the icon packs use. Do not draw new icons by hand.
- Progress and status text is one label and at most one dim counter ("11 of 39"), in the style of
  Telegram Desktop. Do not join several facts into one line with separators.
- The send button in the message bar is flush with the right edge on purpose, so that it sits
  exactly where the voice and video record button does. Do not center it.
