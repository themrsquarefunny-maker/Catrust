# Repair notes — groups, APK exporter and menus (2027-01-01)

This document records what was actually changed in this repair pass, how it was
verified, and what still needs on-device verification. Nothing here claims a
runtime test that was not executed.

## Verified in this environment

- All edited XML files parse (layout, menu, strings EN/ES, new drawables).
- Every `@string/apk_builder_*` / `R.string.apk_builder_*` reference used by the
  exporter exists in both `values` and `values-es` (Spanish coverage for the
  exporter went from 3/21 to complete).
- Brace/paren balance on edited Java/Kotlin files; no dangling references to
  removed resources.
- Compilation and APK production are verified through GitHub Actions
  (`assembleCatroidDebug` + `assembleStandaloneDebug`) on the PR branch — the
  sandbox has no JDK/Android SDK, so local Gradle builds are not possible here.

## Priority 1 — Group system root causes fixed in code

1. **Crash when dragging an object into/on a group.**
   `MultiViewSpriteAdapter.onItemMove` used to call `GroupHierarchy.reparent(...)`
   and rebuild the whole adapter list (`notifyDataSetChanged()`) *while*
   `ItemTouchHelper` was still dragging. That invalidates the dragged row;
   subsequent move events receive `NO_POSITION (-1)` and `items.get(-1)` crashes,
   or the dropped row silently disappears when it lands in a collapsed group.
   Fix: move events now only swap rows visually (`super.onItemMove`) and remember
   the intended parent; the real reparent is applied once on drop
   (`applyPendingDragReparent()`, called from `SpriteListFragment` when the drag
   ends), with full position guards, cycle rejection, expansion of the target
   group, and persistence of the visual sibling order
   (`GroupHierarchy.applyVisualOrder`).
2. **Adding an existing object to a group lost the object.**
   Imported sprites keep their source name, and `Scene.addSprite` silently
   ignores a sprite whose name already exists (`Sprite.equals` compares names
   only). Fix: the group-import path assigns a unique name in the scene before
   adding, expands the group so the object stays visible, and uses the effective
   instance returned by `reparent` (sprite type conversion replaces instances).
3. **`Sprite.convert()` lost look state and shared mutable lists.**
   Converting between plain sprite and group-item sprite rebuilt the look from
   scratch, losing position/size/rotation, and shared the same list objects with
   the replaced instance. Fix: `look.copyTo(...)` preserves look state; lists are
   copied into new `ArrayList`s.
4. **Clones of group-hidden objects appeared visible.**
   `StageListener.cloneSpriteAndAddToStage` now reapplies group visibility
   (`GroupHierarchy.applyVisibility`) after adding a clone.
5. **Group "run scripts" could duplicate executions.**
   `GroupSprite.startSubtreeScripts` now stops the subtree first, so
   `initializeEventThreads` never leaves previously scheduled sequences running
   alongside the new ones.
6. **Stale-instance hazards after conversion.**
   `GroupHierarchy.resolveInScene` resolves the instance actually contained in
   the scene (identity first, then name equality), `reparent` returns the
   effective sprite, and `Scene.checkForInvisibleSprites` locates orphans by
   identity before falling back to name equality.
7. Incidental pre-existing bug: `SpriteController.copyForCloneBrick` discarded
   the prepared `UserList` copy (losing its device key) and added a fresh one;
   it now adds the prepared copy.

Group visibility semantics were audited and kept: the eye toggle only sets the
transient `hiddenByGroup` flag (via `Look.isLookVisible()`); it never changes
`Look.lookVisible` and never stops script threads, so visibility and execution
stay independent. Empty groups, deleted groups and orphaned group items are
handled by `removeGroupKeepChildren` and `checkForInvisibleSprites`.

## Priority 2 — APK exporter

- **Real destination-folder selection (SAF):** the user can pick a folder with
  `OpenDocumentTree`; the permission is persisted, the choice is remembered, and
  the finished `.zip` is copied there via `DocumentFile`. Without a choice, the
  package stays in the app-internal `CatrustExports` folder, which the UI now
  states explicitly with its real path.
- **Informative, fully Spanish UI:** project summary (name, scenes, objects
  including groups, scripts, looks, sounds), contents list, detected permissions
  with per-permission reasons (computed from the project's bricks through
  `BrickResourcesToRuntimePermissions`), and size information that is only shown
  when calculable: the approximate included-resources size before exporting
  (real file sizes, deduplicated, with a warning if referenced files are
  missing) and the real saved package size afterwards. Localized error prefix
  instead of raw English exceptions; the generated
  `README-OFFLINE-BUILD.txt` is now in Spanish; version errors have their own
  message; orientation labels are localized while the machine values
  (`portrait/landscape/sensor`) are mapped by spinner position.
- **Honest build state:** the screen never pretends to compile an APK on-device.
  It creates the lightweight offline package (`project.zip` with only
  `code.xml` + referenced media, optional icon, `standalone-build.json` now also
  containing detected permissions and destination, and the Spanish README with
  the exact offline Gradle command). En wording of the progress/done strings was
  corrected so it no longer says "compiling/build finished".
- Spanish coverage completed for all `apk_builder_*` strings and the
  orientations array.

## Priority 3 — Menus

- Per-sprite group actions (add subgroup/object, edit/run/stop scripts, eye
  toggle, scoped broadcasts) are no longer shown as dead entries in the activity
  toolbar menu; they remain in the sprite popup menu where they are handled.
- `ic_placeholder` icons replaced: new group/subgroup → `ic_group`, scoped
  broadcasts → new `ic_broadcast_message`, new scene → new `ic_scene`,
  show details → `ic_info`.

## Follow-up after on-device feedback (same day)

The user tested an earlier build on a real phone and reported: newly created
objects did not appear in the list until leaving/re-entering the screen,
objects seemed to disappear when put into groups, and the new-object dialog had
two confusingly similar local-import options. Root causes found and fixed:

1. **New objects invisible until re-entering the screen.** The adapter shows a
   flattened *copy* of the scene list, but `notifyDataSetChanged()` only
   notified the adapter, so sprites added to the scene afterwards never
   appeared. `SpriteListFragment` now overrides `notifyDataSetChanged()` to
   rebuild the flattened tree (`refreshTree()`).
2. **Drop-on-header semantics.** Dropping an object onto a group header now
   enters that group regardless of drag direction (previously, dragging from
   below exited to the parent level). A collapsed target group is expanded on
   drop so the object stays visible.
3. **Dialog organisation.** `dialog_new_actor` rows are now grouped by intent
   (create: draw/gallery/camera/empty object; reuse: backpack/local actors and
   objects/import from a local project), and the last option was relabelled
   "Import from a local project" / "Importar desde un proyecto local" to
   distinguish it from "Local actors and objects" (both features preserved —
   they open different libraries).
4. **Save/reload suspicion ruled out with evidence:** an emulator test saves a
   project with a group + child to `code.xml`, reloads it, and verifies types,
   `groupId`, `parentGroupId` and expanded state survive.

Automated coverage grew to 28 tests: 16 `GroupHierarchyTest` + 4
`GroupDragAdapterTest` (JVM/Robolectric), 2 instrumented tests including the
save/reload roundtrip, and 6 Espresso UI tests (`GroupUiTest`) including a
realistic end-to-end flow: create group via toolbar, create object via the +
dialog, drag it into the group, open the background editor, return, and
recreate the activity — asserting at each step that the object stays visible
inside its group. The Espresso drag uses a long-press slow swipe on a real
emulator; multi-row finger drags on a physical phone are still worth a manual
retest with the new build.

## Pending / not yet runtime-verified (honest list)

- Manual finger-drag interaction on a physical phone still deserves a retest
  with the current build (multi-row drags, import-into-group UI, installing an
  APK produced from the exported package). Automated coverage (`.github/workflows/tests.yml`,
  every PR) is described in the follow-up section above; failures appear as PR
  annotations with the assertion messages. Two legacy instrumented tests that
  referenced UI deleted in the offline conversion were repaired/removed so the
  emulator job compiles (`AddNewActorOrLookDialogTest`, `ReplaceApiKeyDialogTest`).
- Dragging a group *header* moves the header row visually; its subtree is
  reparented/reordered on drop and the tree is rebuilt, so the final state is
  correct, but the intermediate drag looks like a single-row move.
- The exporter still cannot run Gradle/AAPT/D8 inside the Android app sandbox
  (platform limitation, reported in the UI). Producing the installable APK
  requires one offline Gradle run on a computer using the included command —
  this is stated in the UI and in the generated README instead of being faked.
- Permission detection aggregates brick-level required resources; formula-level
  resources (e.g. camera-distance formulas) are not included in this estimate.

## Device-feedback round 2: nested-group incorporation still failing on phone (2027-01-01)

New screenshots (12:28/12:29) showed the hierarchy still broken on a real
phone even though emulator tests were green: (1) a collapsed "Grupo" with the
object still in the main list below it; (2) the group expanded showing
subgroup "Grupo (1)" but the object not inside. Root causes found in code
(after reproducing the exact nested structure in JVM + Espresso tests):

1. **Drop targeting gap (main suspect).** In `MultiViewSpriteAdapter.onItemMove`,
   the pending parent was the hovered row's group. Releasing an object in the
   slot *directly below a group header* — the natural aim for "into the
   empty group", whose header is the only visible row — resolved to the root
   item below the header, so the object silently stayed at root level.
   Fix: drop in the slot directly below a `GroupSprite` header now enters
   that group. New Espresso test `dragObjectJustBelowEmptySubgroupHeader_entersSubgroup`
   (fails without the fix by construction: last hovered row is a root item).
2. **Transient collapsed flag on items.** `Sprite.convert()` created
   `GroupItemSprite` with transient `collapsed = true` (the default) and the
   adapter *hid* such rows with layout height 0. After conversion or an
   XStream reload (transient fields reset), incorporated objects could
   render invisibly while present in the data. Fixes: `convert()` now sets
   `collapsed = false`; the adapter no longer hides rows by height —
   visibility is owned solely by `GroupHierarchy.flattenVisible`.
3. Real-drag nested tests added (programmatic nesting alone was not enough):
   drag object from below onto subgroup header, onto collapsed outer group,
   and between groups (exactly once, no loss). All pass on emulator API 34.

Verified: Tests run `53176777711` (JVM + emulator jobs green, incl. the new
tests; suite now 15 JVM hierarchy + convert test + 4 drag-adapter + 2
instrumented + 9 Espresso = 30 checks). Caveat stands: emulator/synthetic
gestures cannot 100% reproduce a specific finger path on a specific phone;
the new build (below) should be retested manually with the exact sequence.

## Debug APK size: 226.3 MiB identified and halved (2027-01-01)

The "~226 MB debug" was real: the universal debug APK measured
**237,318,647 bytes (226.3 MiB)** — earlier "~95 MB" figures were GitHub's
compressed artifact storage, not the APK. CI audit (`.github/scripts/apk_size_audit.py`,
emitted as run annotations) breakdown of the universal APK:

| component | MiB |
|---|---|
| dex (all deps, debug unminified) | 51.8 |
| lib/x86 + x86_64 + arm64-v8a + armeabi-v7a | 146.9 (41.0 + 40.0 + 38.8 + 27.1) |
| assets (face models + AAR assets) | 13.3 |
| resources.arsc (76 locales) | 8.9 |
| res/ | 6.1 |

Fix: **ABI splits** (`splits.abi` in `catroid/build.gradle`, universalApk=false,
signedRelease names kept unique per ABI). Every feature/library is kept; each
APK now carries only its architecture's native libraries. Measured after
(run `53176777644`): `catroid-catroid-arm64-v8a-debug.apk` =
**123,669,435 bytes (117.9 MiB)** — 108.4 MiB (−48%) smaller for phones.
Emulator tests pass with splits (x86_64 split auto-installed). The remaining
size is real functionality (dex of all engine/vision deps, arm64 natives,
models, 76 locales); trimming further would mean removing features or
languages, or compressing native libs at install time — deliberately not done.
Debug vs release: release was not measured here (no signing key in CI);
splits also apply to release outputs, and the AAB path is unaffected.
