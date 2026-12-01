---
name: upstream-merge
description: Use when applying an upstream Telegram release to the fork ("update to X", submodule updates), resolving conflicts against upstream, or diagnosing a build or behavior regression that appeared right after an upstream release was applied.
---

# Upstream Merge

Read this before applying an upstream release, while resolving its conflicts, and when something
broke right after an `update to …` commit.

The fork tracks `DrKLO/Telegram`. The conflicts are the visible part of an upstream release. The
expensive part is what a pick that applies cleanly gets wrong without any conflict: build wiring the
fork sets up differently, symbols the fork renamed, and fork changes in files upstream also edits.
After every pick the question is what it undid.

## How upstream lands

| Fact | Consequence |
|---|---|
| Releases are applied as cherry-picked squashed commits, not merges | `git merge` finds an old merge base and conflicts on everything applied since. Pick, do not merge. |
| The main checkout is usually in use | Try the pick in a detached scratch worktree (`git worktree add --detach`), without creating a branch. |
| A commit made while a pick is in progress ends the pick | `CHERRY_PICK_HEAD` is gone and the commit carries upstream's author and date. Check `git reflog` before `git cherry-pick --continue`, and recover a stranded pick deliberately. |
| Submodules are fetched from blobless remotes | A pick that moves an initialized submodule can fail to fetch the old gitlink. Apply the `.gitmodules` and gitlink change by hand, then run `git submodule update --init` for the touched paths. |

## What goes wrong

The details change with every release; the categories do not. Walk them after each pick.

### 1. Build tooling

The fork uses a newer AGP and Gradle than upstream, so upstream's build changes are written against
an older toolchain.

- **Module wiring.** A new upstream module, or a changed `projectDir` prefix, can assume a directory
  layout the fork does not have. `settings.gradle` maps the media3 modules by hand.
- **Groovy and AGP API changes.** DSL blocks and implicit imports upstream relies on may be gone or
  work differently under the fork's AGP.
- **Kotlin plugin collisions.** The fork uses AGP's built-in Kotlin. A module that applies its own
  Kotlin plugin collides with it; adapt or exclude the module.
- **Application-module settings.** Upstream keeps application-level configuration in separate
  application modules. Here `TMessagesProj` is the application, so those settings are dropped
  without a conflict. Diff upstream's application `build.gradle` after every release and move
  anything mandatory (packaging, `noCompress`, signing, flavor configuration) into the fork's build.

The `gradle` skill lists the flavor rules and keep rules these edits have to preserve.

### 2. Renamed and moved symbols

Upstream code can reference a build flag or a class the fork renamed or moved, and an import hunk
taken from upstream's side can bring back an import of a class that now lives in another package.
After a pick, search its diff for the fork's renamed flags and moved packages, and keep the fork's
side of an import hunk when the class was relocated.

### 3. Fork changes that revert without a conflict

The fork carries deliberate changes in files upstream also edits. A squashed pick can restore
upstream's version of such a place with no conflict. The result compiles and runs; it just looks or
behaves like upstream again.

Diff the fork-customized files against the pick and restore the fork's intent. The surfaces that
regress most often:

| Surface | What the fork owns there |
|---|---|
| Shared settings cells and row spacing | The fork's row metrics and card design |
| Avatar and story-ring geometry | Corner radius and ring offset math, repeated in several draw methods |
| Action bar and glass chrome | Pill sizes and offsets, derived from the fork's avatar size |
| Round-video camera | Upstream's `InstantCameraView2` and `RoundVideoSession` are the only implementation since 13.4.0. The fork's part is `RoundVideoUiHelper.applySessionSettings(...)` (CameraX backend, facing, frame rate, bitrate) and the ASK-camera flow in `ChatActivityEnterView` |
| `NotificationCenter` registration | When upstream moves a class to a weak `ObserversGroup`, a fork-added strong `addObserver(this, …)` in that class is never removed and becomes a leak. Search the pick for `createWeakObserversGroup` and `createObserversGroup` (see the `memory-leaks` skill) |

Fixes the fork made inside upstream code (leaks, UI-thread database reads, a stale alpha write) are
lost the same way when upstream rewrites the surrounding lines. After a pick, check that each such
fix is still present.

Where the fork replaced an upstream line and left the original commented out next to it, later
upstream changes to that line land in the comment. Diff commented-out upstream lines as well.

## Workflow

| Step | Action |
|---|---|
| 1 | Pick in a detached scratch worktree. |
| 2 | Resolve conflicts, keeping the fork's side for relocated symbols and fork-owned changes. |
| 3 | Diff upstream's application `build.gradle` and move dropped settings over. |
| 4 | Search the whole pick diff for renamed flags, moved classes and weak observer groups. |
| 5 | Walk the surfaces in the table above and restore what the pick reverted. |
| 6 | If submodules moved, apply the gitlink and `.gitmodules` change by hand and re-initialize them. |
| 7 | Type-check the reconciled files without a full build (`AGENTS.md`, Verification). |
| 8 | If a commit was made during the pick, confirm with `git reflog` that nothing was stranded or attributed to the wrong author. |
