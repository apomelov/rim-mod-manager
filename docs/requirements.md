# RimWorld Mod Manager — Requirements

2026-11-26 · Aleksei Pomelov

> Source: Claude Docs "RimWorld Mod Manager — Requirements" (https://claude.ai/artifact/VZ991vciSe2xpPT6ikjoN2), exported 2026-11-26.

## Problem and goals

A personal mod manager that makes assembling a RimWorld mod list for a given playthrough a matter of ticking boxes, with translations and dependencies handled invisibly.

The library holds a few hundred mods. About a third are Russian translations of other mods: noise that should never need a thought. Different playthroughs (solo campaign, multiplayer co-op, etc.) need different mod sets, and switching between them is currently manual and error-prone. Previous attempts failed mostly because the requirements were never pinned down.

Goals:

- **Translations follow their mod.** Picking a mod silently brings its translation(s) from the collection.
- **A readable library.** One user-controlled hierarchy (folders) instead of tags or graphs; derived relations stay out of sight.
- **Builds as first-class objects.** Named mod sets that can be switched, duplicated and applied to the game in one click.
- **Clean hand-off to the game.** Export writes a mod list the game can start with: sorted by the game's own rules (dependencies, load before/after), so no extra start-up to fix the order.

Principle: where the game has a defined behaviour (how it finds a mod's icon, treats packageIds, resolves versions), the app mirrors it.

## Core concepts

Two orthogonal axes: the **tree** answers "what do I have", **builds** answer "what am I playing now".

| Concept | What it is | Who maintains it |
|---|---|---|
| Mod | A mod found in the mods folder on disk | Disk scan |
| Library tree | Folders and subfolders holding mods; the single user-defined ontology | User (drag and drop) |
| Hidden mod | A mod marked as a translation; not shown unless "show hidden" is on. Libraries are not hidden: they live in an ordinary `Library` folder | Follows the translation mark |
| Translation link | Translation mod → the mod(s) it translates | User (marking); auto-suggestions later |
| Dependency | Mod → mods it requires, from About.xml | Disk scan only |
| Build | Named set of explicitly selected mods (a tab) | User |
| Preset | RimDroid's resolved mod list (load order, Workshop IDs); what "send to phone" produces from a build. Never called a build | RimDroid |
| Sortout | Virtual inbox folder: mods on disk that are not placed in the tree and are not shown under an original | Computed, never stored |

Rule of thumb: anything derivable from disk is recomputed and never stored; only user decisions are persisted.

## Data model

Disk is the source of truth about mods; a single user file holds only decisions. The two are joined by packageId.

**From disk (rescanned on every start, never persisted):**

- Two mods folders, both optional: the Steam Workshop content folder and the game's local `Mods` folder (manual installs, GOG copies without Workshop). A packageId found in both: the local copy is used, as the game does, and the duplicate is reported.
- Per mod: `About/About.xml` (packageId, name, description, author, modDependencies, loadAfter/loadBefore, supported versions) and the Workshop id (Workshop mods: the folder name; local mods: `About/PublishedFileId.txt` if it holds only digits).
- Scanning a few hundred mods is fast enough that no cache is needed.

**User file (persisted):**

- Library tree: folders, order, which mod sits where.
- Translation links: which mods are translations and what they translate.
- Builds: name, explicitly selected mods.
- Optional per-mod notes.

**Storage:** see `docs/user-files.md` for the exact format. One human-readable YAML file (YAML so it is easy to edit by hand), loaded whole into memory and saved whole. Location: by default next to the app settings in the app's config folder (Linux `$XDG_CONFIG_HOME/rimmodmanager`, default `~/.config/rimmodmanager`; Windows `%APPDATA%\rimmodmanager`; macOS `~/Library/Application Support/rimmodmanager`). Its path is a setting of its own, so the library can live in a git repository or a synced folder and be shared between machines, while `settings.yaml` (this machine's paths) and the `ModsConfig.xml` backups stay local. Keep it under git for history and undo. A DBMS is overkill at this size (hundreds of records, tens of KB); SQLite is the fallback if complex queries ever appear.

**Identity:** packageId is the only key; it is what the game uses in `ModsConfig.xml` and survives resubscribing. The Workshop id from `PublishedFileId.txt` is read as metadata only (e.g. to resolve `?id=…` links when matching translations).

**Configuration:** paths are app settings, not hard-coded: the game folder, the game's config folder (holding `ModsConfig.xml`), the Workshop mods folder, the local mods folder and the library file. Without `settings.yaml` the app opens a welcome page: it shows the paths it detected (the way RimSort does, per OS), with a check of each, lets the user correct them, and saves them.

## Library tree UI

The library is a file-manager-style tree with drag and drop; checkboxes next to it show the active build.

- **Folders and subfolders**, arbitrary depth. Typical layout: `QoL/base` (always on), `QoL/other`, content packs such as vehicles, storage, fortifications.
- **One mod, one folder.** No shortcuts or multi-placement; a mod has exactly one location in the tree.
- **Drag and drop** moves mods and folders. The drop target is a whole folder: dropping anywhere in its subtree (the folder row, its mods, its subfolders' rows) moves into that folder, which is highlighted while dragging. A mod's context menu also offers "Move to …" each top-level folder and Sortout, so a long Sortout can be sorted without scrolling while dragging; a nested folder's menu offers "Move to top level", since the root itself is not a drop target.
- **Checkboxes** reflect the build in the current tab. A mod's checkbox is the stored state.
- **Folder checkbox is purely derived**: all children checked, some, or none (tri-state). Clicking it checks or unchecks all descendants. It stores nothing itself.
- **Hidden mods** (marked translations) are not shown; a "show hidden" toggle reveals them.
- **Translations sit under their original**: a marked translation is shown as a child row of each original mod it translates that is on disk, wherever that original is (a folder or Sortout). If none of its originals is on disk, it stays in Sortout. So a translation is always findable (with "show hidden") and can be re-marked.
- **Missing mods** (in the tree but not on disk) are shown greyed out.
- **Languages** a mod ships (its `Languages` folders, see `docs/about-xml.md`) are shown as flags after its name. A mod with its own content counts as English, so a missing 🇬🇧 marks a pure translation. Only English and Russian are shown unless "show all languages" is on (next to "show hidden"): many mods ship a dozen languages. Flags are ordered English, Russian, then alphabetically. A mod with marked translations shows "+" and its translations' flags ("+N tr" if they ship no recognisable language).
- **Sortout** is a virtual folder, always last (below the folders, so that while it is open the folders stay in reach as drop targets): it is computed as every mod on disk that is neither placed in the tree nor shown under an original, and is never stored. On the very first run every mod lands there.
- **Deleting a folder** (with confirmation): a nested folder's mods and subfolders move up into its parent (a subfolder named like one already there is merged into it); a top-level folder takes its subtree with it, so its mods return to Sortout.
- **Folder contents** are ordered like a file manager: subfolders first, then mods, each sorted by name case-insensitively (Sortout too). There is no manual order: it is not stored, and a drop position inside a folder means nothing. Folders remember their expanded/collapsed state.
- **Predefined folders** are created when the library file does not exist yet: `Library`, `UI`, `UX`, `QoL`, `Tools` (taken from the user's earlier tagging drafts; the rest are created by hand). They stay at the top level: they can be renamed or deleted, but not nested into another folder (easy to do by accident when dragging). Libraries are identified by the user placing them there on the first run, not by a heuristic: libraries appear rarely, and there are no builds yet to derive anything from.

## Mod details panel

A panel to the left of the tree shows the selected mod: preview image, name, packageId, mod version and supported game versions, authors, Workshop link, dependencies and the description. The description is shown as preformatted text for now (it may contain HTML-like tags, which are not interpreted yet). Tree rows show the mod's icon. Where both images come from: `docs/about-xml.md`, "Images".

## Translations

A mod is a translation only once the user marks it as one; until then it sits in Sortout like any other mod. Marked translations are hidden and applied silently at export.

**Marking (MVP):** mark a mod as a translation and pick the mod(s) it translates; unmark or re-link at any time. The mark lives in the user file and is the source of truth.

**Rules:**

- `translates` and `translatedBy` are both lists: one translation can cover a pack of mods, one mod can have several translations.
- `translatedBy` is always computed from `translates`, never stored separately.
- A translation of a mod not in the collection keeps the target id rather than losing it.
- A marked translation is hidden: it is shown only with "show hidden", under its original(s) (see Library tree UI).

**Finding translations in Sortout:** a helper that *suggests* marks for mods still in Sortout, from the mods' files rather than their descriptions: a translation ships a non-English language and usually no content of its own, and the keys it translates are the ones its original defines. Suggestions are shown in a dialog (originals left, translations right, matched pairs first); each can be confirmed (written as a mark) or dismissed. Never applied silently. Details: `docs/translations.md`.

Why manual first: the mark must be correct and always reconfigurable; automation only saves typing and can come once the basics are in use.

## Builds

Builds are tabs over the same tree; switching a tab changes the checkboxes, nothing else: folders' expanded state belongs to the library, not to a build, and the tree keeps its scroll position.

- **Tabs** sit above the tree, like browser tabs; the last ones create a new build: "+" an empty one, "⤓" one from the game's current mod list. A tab's context menu: rename, duplicate, delete (with confirmation), apply (see Apply button below), send to phone (see below). The current tab is stored in the library file.
- **Apply button:** a large floating button over the tree, bottom right of the viewport, in the theme's accent colour, with an icon (a wide arrow pointing at the RimWorld emblem, drawn in the button's text colour to fit the theme) and the text "Apply". The emblem is not shipped with the app: the server downloads it once from the RimWorld wiki into `cache/` in the config folder and serves it from there; when that fails (offline), the button shows a drawn star in a ring instead, and the download is retried only after a restart. Why not link the wiki directly: the app must work offline, and the wiki sends no CORS header, which a CSS mask needs. It applies the current tab's build, with the same confirmation as the menu item: the selected mods, their required dependencies and the available translations will be written directly to the game's mod list. Shown whenever there is a build. Disabled, reading "✓ Applied", when the build is in the game as is (see Game status); enabled otherwise, including when only the order differs, since applying then changes the order. The tree leaves room below its last row so the button never covers it. Why: in a web app a context menu is not discoverable, and users did not find activation there. Why "Apply" and not "Activate": "active" was ambiguous (the open tab or the build in the game), and the icon says where the build goes.
- **Checkboxes** are hidden while there are no builds. Sortout has no folder checkbox (one click must not select every unsorted mod); the mods inside it do. Translation rows have none: translations are added when a build is applied.

- **Content:** a build stores only explicitly selected mods. Dependencies, translations and libraries are added when a build is applied, never stored.
- **Folder state is not stored.** A new mod placed into a folder does not auto-join any build.
- **New mod into a fully checked folder:** nothing happens; the mod is not selected and the folder simply becomes partly checked. No "add to builds?" prompt: the folder checkbox is purely derived, and a prompt on every move would get in the way while sorting.
- **Tab actions:** create, create from the game, duplicate, rename, delete, apply.
- **Create from the game** reads `ModsConfig.xml` (never writes it) and selects every active mod on disk, dependencies included, in the game's order. Left out: Core (always written) and marked translations (no checkbox; added when a build is applied, so one whose original is not active is dropped). Mods not on disk are left out and listed after the import. Why keep dependencies: content mods pull each other in, and the user knows the list by its size; a minimal set that applying expands again looks like half the mods were lost.
- **Edits save immediately**; duplicate and the backup made on apply make experiments safe.
- **Apply** writes the build to the game's mod list (see Export pipeline).
- **Game status** (which build is in the game): a dry run of Apply for every build (the plan, nothing written) is compared with the active mods in `ModsConfig.xml`.
  - Same mods in the same order → *exact*: the tab gets a solid outline in a contrasting colour (green), and the Apply button is disabled for it.
  - Same mods, other order (e.g. sorted by RimSort or by hand in the game) → *same set*: a dashed outline; Apply stays enabled and its tooltip says the order differs.
  - Up to 5 mods apart (mods in the game but not in the plan, "+", and in the plan but not in the game, "−", counted together; order ignored) → *close*: a badge on the tab, e.g. "+2 −1", no outline. Every tab within the limit gets one, not only the closest: duplicates showing the same badge is the truth. Mods in the game list that are not on disk count too, so a badge never contradicts an outline.
  - Otherwise nothing. A blocked build (missing dependency, cycle) is compared all the same: the game list may have been put together elsewhere.
  - Recomputed when `ModsConfig.xml` changes (the server watches its folder: the game replaces the file rather than writing into it), after the library is reloaded or edited, and after a rescan. The client learns of changes by long polling: no new dependency, and one small status does not need a push channel.
  - Why a dry run instead of stripping dependencies and translations from the game list: the plan is exactly what Apply would write, so "exact" means applying would change nothing. It costs milliseconds per build on the existing scan.
  - A side effect: after Apply the watcher sees the new file and the tab turns green, which confirms the write.
- **Update from the game** (tab context menu, on a close match): a dialog lists the "+" and "−" mods by name and, on confirm, changes the build as little as possible: "+" mods get selected, "−" mods that are selected get unselected. A "−" mod that is not selected but pulled in by another (a dependency or a translation) cannot be removed this way; the dialog says which mod pulls it in, and it stays. A "+" mod not on disk cannot be selected and is marked as such. Why not replace the selection like "From game": that would turn every dependency into an explicit selection and lose what the user actually chose. The dialog also offers "Save as new build", the same as the ⤓ tab.
- Not done: offering a new build when nothing matches; the ⤓ tab is always there for that. Builds are never created by themselves.
- **Send to phone:** a build goes to RimDroid (RimWorld on Android) as a *preset*, RimDroid's resolved mod list in load order with Workshop IDs, over `adb`; the phone downloads what it lacks. Same pipeline as applying, but nothing in the build blocks it: RimDroid downloads and sorts on its side; every mod with a known Workshop ID goes in, including dependencies missing on the PC. Needs `adb` (in `PATH` or the `adbPath` setting); without it the rest of the app works and sending asks for the path. Spec and contract: `docs/rimdroid.md`.
- **Sharing for multiplayer:** export/import a build as a file; on import, show which mods are missing locally.

## Sync rules on startup

On every start the disk scan is reconciled with the user file; nothing the user decided is ever deleted automatically.

| Situation | Action |
|---|---|
| Mod on disk, not in tree | Shows up in Sortout (or under its original, if marked as a translation); nothing is written |
| Mod in tree, not on disk | Keep its place, show greyed out as missing |
| Missing mod selected in a build | Keep it; warn when applied |
| Mod updated on disk | Nothing; metadata is reread anyway |
| New translation appears | Lands in Sortout like any new mod until marked |
| Folder without About.xml (e.g. only `.dds` textures left after unsubscribing) | Reported as leftovers; a textures-only folder can be deleted from the UI after a confirmation (see `docs/about-xml.md`, Errors) |

A separate "Remove missing" action cleans up missing mods deliberately; mods are often unsubscribed and resubscribed, so their tree position should survive.

## Export pipeline

Apply turns a build into the game's mod list in a straight run, sorted so that the game starts with it as is.

1. Collect the explicitly selected mods of the build.
2. Add transitive dependencies (from About.xml).
3. Add translations of every mod in the set.
4. Check for problems: missing mods, missing dependencies. A missing dependency **blocks applying** and is listed: the game would not run with that list anyway, and the fix (subscribing and adding the mod) happens through this app. A missing *selected* mod only produces a warning: the rest of the list still runs.
5. Back up the current `ModsConfig.xml` into `~/.config/rimmodmanager/backups/` (timestamped; kept out of the game's folder; never pruned automatically).
6. Sort the list the way the game's own "Auto-sort mods" does: see `docs/sort.md`.
7. Write the new mod list directly to `ModsConfig.xml` (the file the game reads).

Why sort at all: not every user runs RimSort, and an unsorted list means starting the game, fixing the order in its mod manager and restarting, which takes minutes for a large build. Community rule databases (RimSort's) are not reimplemented: they change and are maintained by others; launching RimSort after applying may come later as an option.

## Core and DLCs

Core and the DLCs (`ludeon.rimworld`, `ludeon.rimworld.royalty`, `ludeon.rimworld.biotech`, …) live in the game's install folder (`<game>/Data/<name>/About/About.xml`), not in Workshop. They are scanned from there like mods (name, preview, load-order rules); what is found there is what is installed.

- They are shown at the top of the tree, before the folders, in release order. They cannot be moved or placed in folders.
- **Core** has a checkbox that is always on and cannot be changed: Core is always written to the mod list.
- **A DLC** is content in its own right: its checkbox selects it in the build like an ordinary mod.
- A DLC some mod in the set requires is added on apply even if not selected, like any dependency; the apply dialog lists it.

## Platform and stack

A local web application for Linux, Windows and macOS (the author plays on Kubuntu; Windows and macOS are supported but not tested by the author).

- **Backend:** Kotlin + Ktor. Spring is overkill for a single-user local tool.
- **Frontend:** React + TypeScript, built with Vite. A ready-made tree component (e.g. react-arborist) covers drag and drop and checkboxes.
- **Build:** one Gradle project. The full build bundles the client's artifacts into the server, which serves them as static files alongside the API: one jar plus a run script (`run.sh` on Linux and macOS, `run.cmd` on Windows) that starts the server on localhost and opens the browser. The distribution (`./gradlew :server:dist` → `server/build/dist/rimworld-mod-manager.zip`) holds the jar, start scripts from `dist/` and a README; it needs Java 21 and is not part of releases. The `run.sh`/`run.cmd` in the repository root are for development (they build the jar first). Native packages with a trimmed Java runtime need nothing installed: `./gradlew :server:jpackageZip` builds `rimworld-mod-manager-<version>-<os>.zip` (an app image, no installer; about 45 MB) for the OS it runs on, so GitHub Actions (`.github/workflows/package.yml`) builds Linux, Windows and macOS on a manual run or a `v*` tag (a tag also makes a draft release). On Windows a console window shows the address and closing it stops the app. The packages are not signed: Windows SmartScreen and macOS Gatekeeper warn on first start (the README in the zip says how to proceed).
- **Development:** Vite dev server with hot reload, proxying API calls to Ktor.
- **Logic placement:** the domain logic (scan, sync, translations, export) lives in Kotlin with JUnit tests; the frontend stays thin.

Why: the user reads Kotlin and TypeScript, not Python; the core UI (a drag-and-drop tree with tri-state checkboxes) is cheapest in React. Compose Desktop was considered (one language, no API layer) but would need the tree written from scratch; a Lanterna TUI loses drag and drop, which is the main interaction when sorting a few hundred mods.

## Scope

The MVP is tree + checkboxes + builds + export; everything else waits until it has been used for a couple of playthroughs.

**MVP:**

- Disk scan and sync rules.
- Marking translations by hand; auto-inclusion at export.
- Library tree with drag and drop, derived tri-state folder checkboxes, show hidden.
- Build tabs: create, duplicate, rename, apply.
- Export pipeline with backup and the game's basic sort.

**Next (after MVP):**

- Send a build to RimDroid (`docs/rimdroid.md`).

**Later:**

- Build export/import for multiplayer.
- Per-mod notes.

**Non-goals:**

- Reimplementing community sorting rules (RimSort's rule databases).
- Tags, graphs or multi-placement of mods.
- Downloading or subscribing to mods.

## Open questions


None at the moment.
