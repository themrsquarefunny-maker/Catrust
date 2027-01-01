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

## Pending / not yet runtime-verified (honest list)

- Manual on-device interaction tests still need a human with a phone/emulator:
  tapping through group creation, dragging with fingers, import-into-group UI,
  save/reopen by hand, run/stop buttons, and installing/running an APK produced
  from the exported package. What IS automated now (`.github/workflows/tests.yml`,
  every PR): 16 JVM tests for `GroupHierarchy` (`GroupHierarchyTest`), 4
  Robolectric tests for the drag adapter (`GroupDragAdapterTest`, regression for
  the `-1` position crash), and 1 instrumented test executed on a real Android
  emulator API 34 (`GroupInstrumentedTest`). Failures appear as PR annotations
  with the assertion messages. Two legacy instrumented tests that referenced UI
  deleted in the offline conversion were repaired/removed so the emulator job
  compiles (`AddNewActorOrLookDialogTest`, `ReplaceApiKeyDialogTest`).
- Dragging a group *header* moves the header row visually; its subtree is
  reparented/reordered on drop and the tree is rebuilt, so the final state is
  correct, but the intermediate drag looks like a single-row move.
- The exporter still cannot run Gradle/AAPT/D8 inside the Android app sandbox
  (platform limitation, reported in the UI). Producing the installable APK
  requires one offline Gradle run on a computer using the included command —
  this is stated in the UI and in the generated README instead of being faked.
- Permission detection aggregates brick-level required resources; formula-level
  resources (e.g. camera-distance formulas) are not included in this estimate.
