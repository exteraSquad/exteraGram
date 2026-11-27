---
name: extera-config-options
description: Use when adding, changing, migrating, or removing ExteraConfig user-tunable options, fork preferences, ExteraConfig.kt delegates, PrefClasses.kt delegates, preference backup keys, or settings UI wired to ExteraConfig.
---

# ExteraConfig Options

Read this before adding, changing, migrating or removing a fork setting backed by `ExteraConfig`.

## Core Files

| Area           | Path                                                                         | Rule                                                          |
|----------------|------------------------------------------------------------------------------|---------------------------------------------------------------|
| Config values  | `TMessagesProj/src/main/java/com/exteragram/messenger/ExteraConfig.kt`       | Add user-tunable fork options here                            |
| Delegate types | `TMessagesProj/src/main/java/com/exteragram/messenger/config/PrefClasses.kt` | Reuse existing delegates before adding a new type             |
| Settings UI    | `*PreferencesActivity` under `com.exteragram.messenger.preferences` and its subpackages (`.appearance`, `.chats`); some live outside it (see table below) | Add the control in the matching category's `fillItems(...)`; wire through `ExteraConfig` |

## Preference Pattern

- Prefer delegated preferences in `ExteraConfig.kt`.
- Do not add direct `SharedPreferences` keys for fork settings unless the surrounding code already
  requires direct access.
- Delegates register backup keys through `registeredKeys`; bypassing them creates backup gaps.
- `registeredKeys` in `PrefClasses.kt` is the registry behind the public `backupKeys` getter in
  `ExteraConfig.kt`.
- Keep preference names stable. If an existing option is renamed, preserve the old key with
  `backupKey` or add an explicit migration.
- Place the option in the existing logical section of `ExteraConfig.kt`; do not scatter related
  settings across the file.

Supported delegates:

| Type                   | Use for                                              |
|------------------------|------------------------------------------------------|
| `BooleanPref`          | Boolean switches                                     |
| `IntegerPref`          | Integer modes, indexes, counters                     |
| `SanitizedIntegerPref` | Integer settings needing existing sanitizer behavior |
| `FloatPref`            | Fractional or radius/intensity values                |
| `LongPref`             | Long IDs or timestamps                               |
| `StringPref`           | Non-null strings                                     |
| `NullableStringPref`   | Optional strings                                     |
| `StringSetPref`        | Sets of strings                                      |
| `EnumPref`             | Enum-backed modes stored by their `PrefEnum.prefId`  |

## Placing The Option In Settings UI

When the task does not say where the option goes, do not create a new screen and do not leave the
option without a control. Add it to the existing screen and section it fits best.

The settings screens are `*PreferencesActivity` classes extending `BasePreferencesActivity` and
building their rows in `fillItems(ArrayList<UItem> items, UniversalAdapter adapter)`. The core
categories sit in `com.exteragram.messenger.preferences` and its `.appearance` / `.chats`
subpackages; screens that belong to one feature (AI, PillStack) live next to that feature.
`MainPreferencesActivity` routes into the category activities.

1. Pick the category activity by feature area (paths are relative to
   `com.exteragram.messenger.preferences` unless fully qualified):

| Feature area                                            | Activity                                   |
|---------------------------------------------------------|--------------------------------------------|
| Translate, profile, storage, archive, general toggles   | `GeneralPreferencesActivity`               |
| Appearance, chat list, folder tabs, blur                | `appearance.AppearancePreferencesActivity` |
| Navigation bar / bottom-nav layout                      | `appearance.AppNavigationPreferencesActivity` |
| In-chat behavior, messages, reactions, message menu     | `chats.ChatsPreferencesActivity`           |
| Swipe actions in the chat list                          | `chats.SwipeActionsPreferencesActivity`    |
| Inline results (calculator, currency rates)             | `chats.InlineResultsPreferencesActivity`   |
| AI features and AI-backed options                       | `com.exteragram.messenger.ai.ui.activities.AiPreferencesActivity` |
| PillStack options                                       | `com.exteragram.messenger.pillstack.ui.PillStackPreferencesActivity` |
| Misc / support / no better fit                          | `OtherPreferencesActivity`                 |

2. Inside that activity's `fillItems(...)`, add the row under the existing
   `UItem.asHeader(LocaleController.getString(...))` section that best matches the feature. Reuse a
   section; add a new `asHeader` (and a trailing `UItem.asShadow(...)`) only when no existing section
   fits.

3. Choose the component that matches the delegate type, and copy the chained setup from neighbouring
   rows (`.setChecked(...)`, `.setSearchable(this)`, `.setLinkAlias("camelCaseKey", this)`):

| Option shape                                  | Component                                                        |
|-----------------------------------------------|------------------------------------------------------------------|
| `BooleanPref` switch                          | `UItem.asCheck`                                                   |
| `BooleanPref` that reveals sub-options        | `UItem.asExteraExpandableSwitch`                                  |
| `EnumPref` / `IntegerPref` mode choice        | `UItem.asButton` opening a selector, or `UItem.asRoundCheckbox` for inline mutually-exclusive choices |
| `StringSetPref` multi-select                  | `UItem.asRoundCheckbox`                                           |
| `FloatPref` / `IntegerPref` range             | Slider: `UItem.asSlideView`, `UItem.asIntSlideView` or an `AltSeekbar` row |
| Navigation into a sub-screen                  | `UItem.asButton` or `UItem.asButtonWithSubtext`                   |

4. Register the row's id in the activity's item enum (e.g. `GeneralItem`), mirroring how neighbours
   declare ids; rows reference `SomeItem.NAME.getId()`.

5. Keep the row consistent with its neighbours: preserve `.setSearchable(this)` and a
   `.setLinkAlias(...)` when the surrounding rows use them, so search and deep links keep working.

Kotlin screens build rows with the `uCheck` / `uButton` helpers of `BasePreferencesActivity`. The
item enum's ids are `ordinal + 1`, `uCheck` registers the row as searchable by default, a boolean row
is handled with `toggleBooleanSettingAndRefresh(item) { ... }`, and a change that needs a restart
shows `showRestartBulletin()`.

## Settings Search, Links And The New Badge

- A link alias (`setLinkAlias(...)` or `linkAlias = ...`) registers the row in settings search and
  makes it linkable as `https://t.me/exteraSettings?s=<alias>`. Aliases are a public contract: unique
  across the app and not renamed without a compatibility path.
- The search index is built by instantiating every screen listed in
  `SettingsRegistry.categoriesIcons`. Rows of a screen missing from that map are found only after the
  user has opened it once, so a new screen is added there with its icon and keeps a no-argument
  constructor.
- An alias listed in `SettingsRegistry.newFeatures` shows the "new" badge until the user has seen the
  row for a day.

## Backup Export And Import

`PreferencesUtils.isExpectedValue` decides whether a key is exported and imported. A value it
rejects is left out of the backup without any error.

| Stored type          | Accepted when                                                  |
|----------------------|----------------------------------------------------------------|
| Boolean              | Always                                                         |
| String               | `isExpectedString` accepts it (length limit, per-key formats)  |
| Integer, `EnumPref`  | The key has a range in `isExpectedInteger`                     |
| Float                | The key has a range in `isExpectedFloat`                       |
| Long                 | Never                                                          |
| String set           | Only `pinnedPlugins`                                           |

- A new integer, enum or float option that should survive a backup gets its range in the matching
  `switch`.
- Keys that are not delegates need a `BackupItem` in `extraExteraKeys`.
- Device-local state (plugin engine switches, safe mode, schedule timestamps) goes into
  `excludedExteraKeys`.

## Change Checklist

| Step | Check                                                                            |
|------|----------------------------------------------------------------------------------|
| 1    | Add or update the `ExteraConfig.kt` property with the right delegate and default |
| 2    | Confirm the default preserves existing behavior                                  |
| 3    | If no location was given, pick the matching category and section (see above)     |
| 4    | Add the row with the component matching the delegate type and register its id    |
| 5    | Wire UI reads and writes through the property                                    |
| 6    | Add default strings/resources first if the option appears in UI                  |
| 7    | For renames or type changes, handle old stored values deliberately               |
| 8    | Give a numeric option a backup range (see "Backup Export And Import")            |
| 9    | Add the link alias, and add it to `newFeatures` when the option is new           |

## Migration Notes

- `EnumPref` stores the entry's `prefId`, not its ordinal. Entries can be reordered; a `prefId` is
  never changed or reused.
- `FloatPref` already tolerates old integer values.
- `SanitizedIntegerPref` currently sanitizes through `DoubleTapUtils`; do not use it for unrelated
  integer options unless that sanitizer is intended.
- Do not change the delegate type of an existing key in place. `EnumPref` and `IntegerPref` read with
  `getInt` outside any try/catch, so a value stored with the old type throws `ClassCastException` on
  first read. Instead, add a new key and a `migrateX()` in `ExteraConfig.kt` that reads the legacy
  key, writes the new one, and removes the old one; call it from `loadConfig()` next to the existing
  `migrate*` functions.
- Keep the legacy key in `PreferencesUtils.extraExteraKeys` so old `.extera` backups still import it.
  Import calls `reloadConfig()`, so the migration converts it right after.

## Verification

Choose the smallest useful check:

| Change                        | Minimum check                                          |
|-------------------------------|--------------------------------------------------------|
| New delegated preference only | Inspect `ExteraConfig.kt` and `PrefClasses.kt` diff    |
| Settings UI wiring            | Inspect UI reads and writes                            |
| Resources added               | Check default `values` resources and relevant overlays |
| Type migration or key rename  | Verify old-key handling and backup registration        |
