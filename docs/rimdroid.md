# Spec: send a build to RimDroid

Status: agreed, 2026-11-30. The RimDroid side (mod presets and the import entry point) is being
written on the RimDroid branches `apomelov/mod-presets` and `apomelov/preset-import` and is not
released yet. The contract below is what that side will accept; any change to it is agreed on both
sides first.

## Goal

RimDroid runs RimWorld on Android phones. Managing a mod list of 100+ mods on a phone is awkward, and
this app already does it well. A build put together here should reach the phone in one action,
complete with dependencies, translations and load order, and the phone should be able to download
the mods it lacks.

Not a goal: a general import/export format. RimDroid does not learn this app's format; this app
produces RimDroid's own preset format.

## Terminology

Two different things; keep the names apart in code, UI and docs.

| Term | Where | What it is |
|---|---|---|
| **build** | this app (in Russian: "сборка модов") | A *selection*: the mods the user ticked. No dependencies, no translations, no order. Stored in `library.yaml`. |
| **preset** | RimDroid | A *resolved mod list*: every mod to load, in load order, as it will end up in the game's `ModsConfig.xml`. Each entry also carries the mod's Steam Workshop ID, so the phone can download what it lacks. Stored inside RimDroid. |

Sending a build to the phone turns a build into a preset: the same pipeline as activation, but its
result goes to RimDroid instead of `ModsConfig.xml`. "Build" is not used for presets anywhere: in
RimDroid "build" already means an APK build.

## User flow

1. The user opens a build tab and picks **Send to phone** (tab context menu, next to Activate).
2. The app resolves the build (dependencies, translations, sort), shows the same summary dialog as
   activation (what is added, warnings; see Warnings) and, on confirm, sends the preset.
3. RimDroid opens on the phone with a confirmation dialog: save the preset (or, if a preset with that
   name exists, a diff of what changes, then replace). Nothing is saved without the user's tap.
4. Later, in RimDroid: Mods → Presets → the preset → **Apply** or **Apply, install missing**. That
   part is RimDroid's alone.

The app cannot see the outcome of step 3 (`am start` returns at once). It reports "sent, confirm on
the phone".

## Pipeline

Steps 1–4 and 6 of the export pipeline (`docs/requirements.md`, "Export pipeline"): collect, add
transitive dependencies, add translations, check, sort. Then, instead of steps 5 and 7 (backup,
write `ModsConfig.xml`):

5. Build the preset (format below) from the sorted list.
6. Send it (transport below).

No backup: nothing on the PC changes, and RimDroid keeps the old preset until the user confirms.

**Nothing in the build blocks sending** (unlike activation; only a missing `adb` does, see Transport). RimDroid downloads missing mods ("Apply, install
missing") and sorts the list itself, so the app sends what it has and lists the rest as warnings:

## Warnings

Shown in the summary dialog; none of them blocks sending.

| Case | In the preset | Why |
|---|---|---|
| Selected mod not on the PC | Left out | As in activation: no Workshop ID, no name, nothing to send. |
| Dependency not on the PC, Workshop ID known (`steamWorkshopUrl` in the requiring mod's About.xml) | Sent: `name` from `displayName` (else the packageId), placed right before the first mod that requires it | RimDroid downloads whatever has a Workshop ID; a mod absent from the preset is never downloaded, so everything with a known ID goes in. |
| Dependency not on the PC, no Workshop ID | Left out | Nothing to download it by. |
| Load-order cycle | Sent in the initial order (before sorting) | RimDroid sorts on its side. |
| Mod without a Workshop ID (`""`, e.g. a local mod) | Sent | The phone cannot download it: listed as "copy to the phone by hand". Core and DLCs are not listed. |

Activation keeps its blockers: these relaxations are for the preset only, so the plan must give a
sorted (or initial-order) list even when it has missing dependencies or a cycle.

## Preset format (contract, version 1)

One JSON object, UTF-8, no BOM:

```json
{
  "version": 1,
  "name": "Solo",
  "mods": [
    { "packageId": "ludeon.rimworld",  "name": "Core",    "workshopId": "" },
    { "packageId": "brrainz.harmony",  "name": "Harmony", "workshopId": "2009463077" }
  ]
}
```

- `version`: always `1`. RimDroid refuses versions it does not know.
- `name`: the build's name, trimmed, non-empty. RimDroid matches existing presets case-insensitively.
- `mods`: the load order, first loads first. Every mod of the resolved list: Core, DLCs, selected
  mods, dependencies, translations.
  - `packageId`: lower case, as in `ModsConfig.xml`. No duplicates.
  - `name`: the mod's `<name>` from About.xml (shown to the user for mods the phone does not have).
  - `workshopId`: decimal digits as a string, or `""` when unknown. Source, first that applies:
    - a Workshop mod: its folder name under `workshopDir` (`…/content/294100/<id>`);
    - a local mod: `About/PublishedFileId.txt`, trimmed, if it holds only digits;
    - Core and DLCs: `""` (bought on Steam, never downloaded from the Workshop).
  - The scanner's `workshopId` follows the same rule (also used to match translations by `?id=`
    links). Before this spec it read `PublishedFileId.txt` first, unchecked, for every mod, and used a
    digits-only folder name in any mods folder.
- Unknown fields are ignored by RimDroid; the app does not add any.

## Transport

Over `adb`, USB debugging on (the phone's developer options). No root, no debuggable RimDroid build.

1. Find `adb` (before anything else, before the summary dialog):
   - `adbPath` in `settings.yaml` if set, else `adb` in `PATH`. It must be an executable file.
   - Not found (setting empty and nothing in `PATH`, or the set path is not an executable file) →
     sending is not possible: the dialog says so and asks for the path (a field, checked and saved
     to `adbPath`); the rest of the app works without it. No auto-detection: the Android SDK lives
     wherever its owner put it (e.g. `~/Android/Sdk/platform-tools/adb`).
2. Find the device:
   - `adb devices`: none → error; `unauthorized` → "allow USB debugging on the phone"; several → the
     user picks one (pass `-s <serial>` to every later call);
   - `adb -s <serial> shell pm path com.rimdroid`: empty → "RimDroid is not installed".
3. Write the preset to a temp file and push it:
   `adb -s <serial> push <tmp> /sdcard/Download/RimDroid/presets/<file>.json`
   - `<file>`: the build name with every character outside `[A-Za-z0-9._-]` replaced by `_`; the
     real name travels inside the JSON.
   - The sanitising is also what makes step 4 safe: `adb shell` joins its arguments into one shell
     command line on the device. Never pass anything unsanitised to `adb shell`.
   - Different names may map to one file (a Cyrillic name becomes all `_`). Harmless: the file is
     overwritten and RimDroid reads it when its import screen opens, right after the push.
   - The app owns this folder: it overwrites its own file each time; RimDroid only reads it.
4. Open RimDroid's import screen:
   `adb -s <serial> shell am start -n com.rimdroid/.PresetImportActivity --es file <file>.json`
   - `file` is a bare file name inside `presets/`; RimDroid rejects paths.
   - The phone must be unlocked for the dialog to show; say so in the "sent" message.
   - Non-zero exit or "Error:" in the output (e.g. an old RimDroid without the screen) → report it.

RimDroid needs its all-files access (which it asks for to download mods) to read the file; without
it the import screen says so.

## Settings

| Key | What | Default |
|---|---|---|
| `adbPath` | The `adb` executable. Set from the send dialog when `adb` is not found. | empty: look it up in `PATH` |

## Tests

- Preset JSON for a small resolved list: golden file (order, lower-case ids, Core/DLC with `""`).
- Workshop ID resolution: Workshop folder name; `PublishedFileId.txt` with digits, with junk, missing;
  a digits-only local folder name without `PublishedFileId.txt` gives `""`.
- Plan for a preset: missing selected mod, missing dependency and a cycle produce warnings and a
  list; activation of the same build still blocks.
- File name sanitising.
- Transport: the exact `adb` command lines through a fake runner; each error case above.
- `adb` lookup: setting set and executable; set but missing or not executable (no fallback to `PATH`);
  empty with and without `adb` in `PATH`.
- Preset with a missing dependency: with a Workshop ID (entry before its first requirer), without one
  (left out, warned).
- Manual (user): send a build to a real phone, confirm, apply with "install missing".

## Out of scope

- Reading presets back from the phone, or the phone's installed mods.
- Applying a preset to a RimDroid instance (RimDroid's Mods screen does that).
- Transfer of mod files: the phone downloads them from the Workshop.
- Wireless adb pairing UI (works if the user pairs with `adb pair` / `adb connect` themselves).

- A game version in the preset. RimDroid's instance may run another version than the PC; the
  per-mod "not for 1.x" marks on the phone are enough for version 1. A field is added in a later
  contract version if the versions drift apart in practice.

## Open questions

None at the moment.
