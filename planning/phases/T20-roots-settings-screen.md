# T20 — Roots settings screen

**Status**: Done  
**Parent INDEX**: [INDEX.md](./INDEX.md)  
**Depends-on**: T19  
**Next**: T21  
**Layer**: L7

## Description

Settings gains a **Roots** row that opens a nested screen (not a full Settings reorg). Operator adds/removes moons (id+seed or SAF), imports a custom planet, picks Earth vs Custom, and uses the airgap latch + switch. Clipboard/QR/camera are **out**. Apply/restart is T19; this task is UI + ViewModel wiring + strings.

## Status History

| Timestamp | Event | From | To | Details | User |
| --------- | ----- | ---- | -- | ------- | ---- |
| 2026-09-05 | created | — | Pending | /setup-tasks Roots feature | |
| 2026-09-05 | notes | Pending | Pending | T19 close-out: Application already collects roots → refresh | |
| 2026-09-05 | planned | Pending | Planned | /task-1-plan — nested Roots overlay, SAF, airgap latch | |
| 2026-09-05 | execute | Planned | InProgress | /task-2-execute | |
| 2026-09-08 | complete | InProgress | Done | /task-3-complete — verify green; no push | |

## Requirements

- [ ] Settings: one **Roots** row → nested screen. Reliability / battery / links / advanced DNS **unchanged**.
- [ ] Moon list (max 16): add id+seed; remove. SAF: one document picker → parser (T17) → confirm sheet “Moon `id` — orbit?” / “Planet `id` — save?” / moon.json id+seed (keys not saved) / reject unknown.
- [ ] Airgap: **no moons** → show **Enable airgap without moons**; hide **Enable airgap** until latch on. **≥1 moon** → hide latch, show **Enable airgap**. Custom planet does **not** replace the latch. Latch subtitle: LAN / moons only; no public roots.
- [ ] Last moon removed with latch off and airgap on → airgap forced off (T19) + snack: airgap ended because no moons.
- [ ] After custom planet import: **Earth vs Custom planet** control. Hidden/disabled until a custom blob exists. Import does **not** auto-select Custom. Airgap on → control disabled (Dummy wins). Delete custom while Custom selected → force Earth + restart.
- [ ] One custom planet file; new import replaces. Strings in `strings.xml`.
- [ ] Starting copy when airgap and not Online: waiting for roots/moons (LAN ok). Do not fake Online.
- [ ] `make verify`.

## Non-goals (this task)

- QR, clipboard b64, CAMERA, `joinzt.com` intent (V2)
- Generating operator `mkworld` / `initmoon` keys
- Multiple saved custom planets
- Settings information architecture rewrite

## Constraints

- `.cursor/rules/compose.mdc` — Expressive theme already; `@OptIn(ExperimentalMaterial3ExpressiveApi)` as existing screens
- ViewModel is the only UI→service bridge
- No `VpnService.prepare()` from this screen
- Do not bump AGP/BOM

## References

- `app/src/main/java/com/brukb/zerotier/ui/SettingsBottomSheet.kt`
- `app/src/main/java/com/brukb/zerotier/ui/MainScreen.kt` / `MainViewModel.kt`
- T13 nested-sheet pattern; Links overlay as a prior “navigate out of settings” example

## Reality notes (from T19 close-out)

- Apply/restart is T19: `LivePlanetResolver` + `RootsApplier` + orchestrator `RootsFingerprint`. UI only mutates Room/prefs; do **not** restage from the ViewModel. `ZerotierBApplication` already `combine`s airgap / latch / planetSource / `observeMoons()` / `observeCustomPlanetEpoch()` → `refresh()`. `saveCustomPlanet` / `deleteCustomPlanet` bump the epoch — replacing a custom blob while already CUSTOM restarts without a ViewModel refresh call.
- Last-moon latch: T19 writes `setAirgap(false)` in both the Application collector and `stageBeforeNode`. Snack copy is this task.
- Starting subtitle: `R.string.roots_waiting_lan` for Dummy; Earth offline stays “Node offline — waiting for roots” (`RootsStatusCopy`). Hero chip stays `lifecycle_starting`. Do not fake Online.
- Dummy generate stays in start path: `{ ZeroTierNative.zts_util_make_dummy_planet() }` — never `Application.onCreate`.
- Identity-home allowlist **throws** on denied paths including `exists()` / `read()` — do not probe `dummy.planet` through `IdentityHomeStore`.
- `orbit(id, 0)` only when the `.moon` was **copied** into identity home (`copiedMoonIds`). Missing file + seed → `orbit(id, seed)`. Missing both → skip.

## Implementation Plan

See Execution plan.

### High-level notes (setup-tasks)

1. Settings: one Roots row → dismiss sheet → sibling overlay (Links pattern), not a second `ModalBottomSheet`.
2. ViewModel mutates `rootsRepository` + airgap/planet prefs only. Do **not** call `orchestrator.refresh()` — Application already collects moons/prefs/custom epoch.
3. SAF `OpenDocument`; parse; confirm dialog; copy bytes into `zt-worlds` / Room. No camera.

## Execution plan (filled by /task-1-plan)

**Date:** 2026-09-05  
**Codebase snapshot:** branch `T20-roots-settings-screen` @ `ca952d8` (T19 + ABC hotfix). T19 apply/restart live. No Roots UI. No SAF `OpenDocument` in app.  
**Execute model:** medium

### Context for executor

**Goal:** Operator can add/remove moons (id+seed or SAF), import one custom planet, pick Earth vs Custom, and use airgap + latch from Settings. Apply/restart is already T19. Hero chip stays **Starting**; when Dummy + STARTING, show `roots_waiting_lan` under the chip. Do not fake Online.

**Do not:** QR / clipboard / CAMERA. `VpnService.prepare()` from this screen. `orchestrator.refresh()` from the ViewModel. Restage identity home from UI. Call `ensureDummyPlanet` / `zts_util_make_dummy_planet` from Application or ViewModel. Change `lifecycle_starting` / `nodeLifecycleLabelRes`. Nested `LazyColumn` in sheets. Rebuild AAR. T21/T22 work.

**Key files:**

| Path | Action |
| ---- | ------ |
| `app/.../ui/RootsSettingsFormat.kt` | **New** pure visibility helpers (latch / airgap switch / planet control / hero waiting) |
| `app/.../ui/RootsScreen.kt` | **New** overlay (AlertDialog + `verticalScroll`, copy `LinksScreen`) |
| `app/.../ui/SettingsBottomSheet.kt` | Roots section + `onOpenRoots` |
| `app/.../ui/MainScreen.kt` | `showRoots` overlay; SAF launcher; hero waiting line |
| `app/.../ui/MainViewModel.kt` | `RootsUiState` into `MainUiState`; add/remove/import/airgap/planet setters; snack |
| `app/.../ui/RuntimeHeroCard` in MainScreen | Optional supporting text when Dummy+STARTING |
| `app/src/main/res/values/strings.xml` | All Roots copy |
| `app/src/test/.../ui/RootsSettingsFormatTest.kt` | **New** tables |

**Invariants:** `.cursor/rules/compose.mdc` — Expressive opt-in, sheet `verticalScroll` + `skipPartiallyExpanded`, overlay has **local** `SnackbarHostState`, ViewModel is only UI→service bridge. `.cursor/rules/kotlin.mdc` — JVM tests, extract visibility predicates. T19 Application collector already refreshes on moons / airgap / latch / planetSource / custom epoch.

**Overlay pattern (copy Links, not a nested ModalBottomSheet):**

```kotlin
onOpenRoots = {
    showSettings = false
    viewModel.setShowRoots(true)
}
```

`LinksScreen` is an `AlertDialog` with scrollable `Column` (`LinksScreen.kt` ~55). Roots is the same shape. Settings sheet stays `ModalBottomSheet` (`SettingsBottomSheet.kt` 86–88, `skipPartiallyExpanded = true`).

### Steps

1. **Pure UI predicates** `app/.../ui/RootsSettingsFormat.kt` (no Compose, no Android types except none):
   ```kotlin
   fun rootsLatchVisible(moonCount: Int): Boolean           // moonCount == 0
   fun rootsAirgapSwitchVisible(moonCount: Int, latchOn: Boolean): Boolean
       // moonCount >= 1 || latchOn
   fun rootsPlanetControlVisible(customPresent: Boolean): Boolean
   fun rootsPlanetControlEnabled(customPresent: Boolean, airgap: Boolean): Boolean
       // customPresent && !airgap
   fun heroRootsWaitingVisible(lifecycle: NodeLifecycleStatus, liveSource: LivePlanetSource): Boolean
       // STARTING && DUMMY
   ```
   Live source for hero: `LivePlanetResolver.resolve(airgap, latch, planetSource, moonCount, customPresent).source` — already exists; call from ViewModel/hero, do not duplicate rules.
   → verify: `RootsSettingsFormatTest` table below. `LivePlanetResolverTest` unchanged.

2. **`MainUiState` + ViewModel**
   - Add `data class RootsUiState(moons, airgap, airgapWithoutMoons, planetSource, customPlanetPresent)` (or fields on `MainUiState`).
   - Nested `combine(observeMoons, airgap, airgapWithoutMoons, planetSource, observeCustomPlanetEpoch)` → `RootsUiState`. Read `customPlanetPresent()` inside the transform (epoch exists so replace-file recomputes). Fold that flow into the existing `uiState` combine (already 11-arg array at `MainViewModel.kt` ~99 — add as 12th value / bundle like `DnsUiBundle`).
   - Overlay: `_showRoots: MutableStateFlow<Boolean>` + `setShowRoots`.
   - Snack: `_rootsSnack: MutableStateFlow<String?>` (res id or already-resolved string). **No** SharedFlow. Roots overlay `LaunchedEffect` + local `SnackbarHostState` then clear. Compose rule: overlay ≠ main Scaffold host.
   - Methods (`viewModelScope.launch`, prefs/repo only — **no** `orchestrator.refresh()`):
     - `addMoonById(worldId: String, seed: String?)` → `rootsRepository.addMoon(...)`; map `AddMoonResult` to snack (invalid / duplicate / cap).
     - `removeMoon(worldId: String)`: snapshot `airgap` + `airgapWithoutMoons` + moon count **before** delete. `removeMoon`. If previous airgap **on**, latch **off**, and moons now empty: `setAirgap(false)` (idempotent with T19 collector) + snack `roots_snack_airgap_ended`.
     - `importWorldBytes(bytes: ByteArray)`: if `bytes.size > 256 * 1024` snack reject. `WorldBlobParser.parse`. Do **not** persist yet — stash pending in `_pendingImport: MutableStateFlow<PendingRootsImport?>` for confirm dialog.
     - `confirmPendingImport()`: Moon binary → `addMoon(id, seed=null, moonBytes=bytes)`. Moon JSON → `addMoon(id, seed, moonBytes=null)` (**keys not saved**). Planet → `saveCustomPlanet(bytes)` only — **do not** `setPlanetSource(CUSTOM)`. Error/unknown → snack `roots_snack_unrecognized`.
     - `cancelPendingImport()`.
     - `setAirgap` / `setAirgapWithoutMoons` / `setPlanetSource` wrappers around prefs.
     - `deleteCustomPlanet()`: if `planetSource == CUSTOM` then `setPlanetSource(EARTH)` **first**, then `deleteCustomPlanet()`. Epoch bump + Earth pref both trigger T19 restart.
   → verify: `rg orchestrator.refresh MainViewModel` still only existing non-roots paths (none required). `ensureDummyPlanet` not called from VM.

3. **Strings** in `strings.xml` (exact names so tests/resources match):
   - `settings_section_roots` = Roots
   - `settings_open_roots` = Moons and planet
   - `roots_title` = Roots
   - `roots_moons_header` = Moons
   - `roots_add_world_id` / `roots_add_seed` / `roots_add_moon` (id+seed form)
   - `roots_import_file` = Import moon or planet
   - `roots_confirm_orbit` = Moon %1$s — orbit?
   - `roots_confirm_planet` = Planet %1$s — save?
   - `roots_confirm_moon_json` = Moon %1$s (id+seed, keys not saved) — orbit?
   - `roots_airgap` = Enable airgap
   - `roots_airgap_latch` = Enable airgap without moons
   - `roots_airgap_latch_hint` = LAN and moons only — no public roots
   - `roots_planet_earth` / `roots_planet_custom` (segmented)
   - `roots_delete_custom` = Delete custom planet
   - `roots_dummy_hint` = Airgap uses a Dummy planet (no public roots)
   - `roots_snack_airgap_ended` = Airgap ended because no moons remain
   - `roots_snack_unrecognized` = Unrecognized file
   - `roots_snack_too_large` / invalid / duplicate / cap (reuse or add)
   Keep `roots_waiting_lan` as-is. Do **not** change `lifecycle_starting`.
   → verify: resource names exist; `StatusFormat.nodeLifecycleLabelRes` unchanged.

4. **`SettingsBottomSheet`**: new `SettingsSection` **between Battery and Links** (~after line 185) with one `TextButton(onClick = onOpenRoots)` labeled `settings_open_roots`. Add param `onOpenRoots: () -> Unit`. Do not move Reliability/Battery/Advanced.
   `MainScreen` `onOpenRoots = { showSettings = false; viewModel.setShowRoots(true) }` (no location permission).
   → verify: other settings callbacks unchanged; grep `onOpenLinks` still dismisses + permissions.

5. **`RootsScreen.kt`** — `@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)`. `AlertDialog` like Links:
   - Local `SnackbarHostState` + `Box` overlay (copy Settings sheet snack pattern `SettingsBottomSheet.kt` 77 / 317).
   - Moon list (`ui.moons`): label + worldId; delete `IconButton` → `removeMoon`. Cap 16: disable add when `moons.size >= Moon.MAX_MOONS`.
   - Id+seed: two `OutlinedTextField` + Add. Empty seed OK.
   - Import: `TextButton` → caller-provided `onImportFile` (launcher lives in `MainScreen` so it survives dialog).
   - Confirm: if `pendingImport != null`, nested `AlertDialog` (orbit / save / json copy from step 3). Confirm / Cancel.
   - Airgap: if `rootsLatchVisible` show latch switch + `roots_airgap_latch_hint`. If `rootsAirgapSwitchVisible` show airgap switch. If airgap on, show `roots_dummy_hint`. Custom planet does **not** hide latch.
   - Planet: if `rootsPlanetControlVisible`, `SingleChoiceSegmentedButtonRow` Earth | Custom. `enabled = rootsPlanetControlEnabled`. Airgap on → disabled (Dummy wins). Delete custom button → confirm then `deleteCustomPlanet()`.
   Body: `Column(Modifier.verticalScroll(rememberScrollState()))` — **no** `LazyColumn`.
   → verify: no `LazyColumn`; Expressive opt-in; no `prepare()`.

6. **SAF in `MainScreen`** (not ViewModel):
   ```kotlin
   val openDoc = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
       if (uri == null) return@rememberLauncherForActivityResult
       val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
       if (bytes != null) viewModel.importWorldBytes(bytes)
   }
   ```
   Launch `openDoc.launch(arrayOf("*/*"))` from Roots `onImportFile`. Read immediately; **do not** `takePersistableUriPermission` (bytes copied into `zt-worlds`). No `OpenDocument` exists today — this is the first.
   → verify: `rg OpenDocument` only MainScreen; MIME `*/*`.

7. **Hero waiting copy.** `RuntimeHeroCard` (`MainScreen.kt` ~348): add optional `waitingLine: String?`. When `heroRootsWaitingVisible(lifecycle, liveSource)` pass `stringResource(R.string.roots_waiting_lan)` as a `bodySmall` line **under** the Starting chip. Compute `liveSource` from `RootsUiState` via `LivePlanetResolver`. Chip label stays `nodeLifecycleLabelRes` (Starting). Do **not** map Dummy to Online.
   → verify: `StatusFormatTest` airgap Starting assertion if any still passes; `heroRootsWaitingVisible` false when ONLINE or Earth.

8. **`make verify`**. Compose lint: keep `@OptIn(ExperimentalMaterial3ExpressiveApi)`. Do not bump BOM.

### Tests to add

**`RootsSettingsFormatTest`** (JUnit 4, no Robolectric):

| moonCount | latch | latchVisible | airgapSwitchVisible |
| --------- | ----- | ------------ | ------------------- |
| 0 | false | true | false |
| 0 | true | true | true |
| 1 | false | false | true |
| 1 | true | false | true |

| customPresent | airgap | planetVisible | planetEnabled |
| ------------- | ------ | ------------- | ------------- |
| false | * | false | false |
| true | false | true | true |
| true | true | true | false |

| lifecycle | liveSource | heroWaiting |
| --------- | ---------- | ----------- |
| STARTING | DUMMY | true |
| STARTING | EARTH | false |
| ONLINE | DUMMY | false |

**Do not** add Compose UI tests. Parser / insert policy already covered by T17.

### Verify commands

- `make verify`

### Risks / pitfalls

- **ViewModel `refresh()`.** Duplicate restart / skip bugs. Mutate Room/prefs only.
- **Import auto-Custom.** Saving planet must not `setPlanetSource(CUSTOM)`. Operator picks Earth vs Custom after file exists.
- **Hero Online.** Dummy without public roots stays STARTING. Waiting string is extra copy, not a new lifecycle.
- **SAF URI.** Copy bytes then forget URI. Persistable permission not needed and can fail.
- **Snackbar window.** Roots `AlertDialog` is a separate window — local host, same as Settings/detail.
- **combine arity.** `uiState` already uses `combine { values -> }` array. Add a `RootsUiBundle` nested combine rather than a 13th raw flow.
- **JSON moon keys.** `addMoon(..., moonBytes = null)` — only id+seed in Room.
- **Last moon snack.** Collector also `setAirgap(false)`. VM must still snack; do not wait for UI to observe the pref flip.

### Out of scope

- T21 orbit-fail / VPN `runBlocking` / shared `RootsFileStore`
- T22 Dummy C buffer
- QR / clipboard / CAMERA
- Settings IA rewrite
- Dummy generate in UI

### Execute model recommendation

- medium — Compose overlay + SAF + latch matrix; apply path already exists. Not large.

## Test Plan

- JVM: `RootsSettingsFormatTest` tables; existing resolver/parser tests still green
- Device: Settings → Roots; add moon id+seed; SAF moon + planet; airgap latch; last-moon snack; hero Starting + LAN copy under Dummy; chip never Online from Dummy
- Commands: `make verify`

## Acceptance Criteria

- [x] Settings Roots row opens nested overlay; Reliability / battery / links / advanced DNS unchanged
- [x] Moon list max 16: id+seed add; remove; SAF confirm Moon / Planet / moon.json / reject
- [x] Airgap latch visibility per matrix; custom planet does not replace latch
- [x] Last moon + latch off + airgap on → airgap off + snack
- [x] Earth vs Custom hidden until custom blob; import does not auto-select Custom; airgap disables control; delete custom while Custom → Earth
- [x] Hero Starting + `roots_waiting_lan` when Dummy and not Online; do not fake Online
- [x] Tests added/updated for new behavior
- [x] Full lint + test verify suite green (auto-fix applied first)
- [x] Verification commands recorded and passing
- [x] No secrets committed

## Verification

- Presence: `Makefile` `verify` target, `lefthook.yml`, `app/lint.xml` — OK
- `make verify` (2026-09-08, `/task-3-complete` re-run):
  - `:app:lintDebug` — BUILD SUCCESSFUL
  - `:app:testDebugUnitTest` + `:core:testDebugUnitTest` — BUILD SUCCESSFUL (`RootsSettingsFormatTest` included)
  - `:app:assembleDebug` — BUILD SUCCESSFUL
- `rg orchestrator.refresh MainViewModel` — existing network/link/grant paths only; roots setters do not refresh
- `OpenDocument` only in `MainScreen`; MIME `*/*`
- No `LazyColumn` under `ui/`

## Files Modified

- `planning/phases/INDEX.md` — T20 InProgress
- `planning/phases/T20-roots-settings-screen.md` — execute status
- `app/src/main/java/com/brukb/zerotier/ui/RootsSettingsFormat.kt` — new
- `app/src/main/java/com/brukb/zerotier/ui/RootsScreen.kt` — new
- `app/src/main/java/com/brukb/zerotier/ui/MainViewModel.kt`
- `app/src/main/java/com/brukb/zerotier/ui/MainScreen.kt`
- `app/src/main/java/com/brukb/zerotier/ui/SettingsBottomSheet.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/brukb/zerotier/ui/RootsSettingsFormatTest.kt` — new

## Manual test (for humans)

```bash
./gradlew :app:installDebug
```

1. Settings → Roots (sheet dismisses; overlay, not a second sheet).
2. Add moon id+seed (empty seed OK). Cap 16 disables add.
3. Import file: moon binary / planet / moon.json confirm copy; junk → unrecognized; huge file → too large. Import planet does **not** flip Custom.
4. Earth vs Custom appears only after custom blob; airgap disables it. Delete custom while Custom → Earth.
5. 0 moons: latch visible, airgap hidden until latch on. ≥1 moon: latch hidden.
6. Airgap on + latch off + remove last moon → snack “Airgap ended because no moons remain”.
7. Dummy + Starting: hero chip still Starting; line under chip `Waiting for roots/moons (LAN ok)`. Never Online from Dummy.

## Learnings

- SAF `OpenDocument` dismisses overlay `AlertDialog`. Do not clear pending on hide; restore overlay on picker result. Cap-read the stream; drop the URI.
- Overlay snack: clear Flow before `showSnackbar`.
- Roots VM mutates Room/prefs only. Application collector already refreshes. Import planet does not `setPlanetSource(CUSTOM)`.
- Encoded in `.cursor/rules/compose.mdc`.

## Reality notes

*(from T19 close-out + ABC hotfix — see section above)*

