export interface ModEntry {
  packageId: string;
  name: string;
  missing?: boolean;
  hidden?: boolean;
  translations?: ModEntry[];
  hasIcon?: boolean;
  languages?: string[];
}

export interface FolderView {
  name: string;
  expanded?: boolean;
  folders?: FolderView[];
  mods?: ModEntry[];
}

export interface LibraryView {
  sortout: ModEntry[];
  folders: FolderView[];
  /** Core and the DLCs found in the game folder, in release order. */
  game?: ModEntry[];
}

export interface LibraryResponse {
  gameVersion: string;
  library: LibraryView;
  /** translation packageId → packageIds it translates */
  translations: Record<string, string[]>;
  problems: Problem[];
  builds: Build[];
  /** The open tab; absent when there are no builds. */
  currentBuild?: string;
  /** Builds in the game at the time of this response; later changes come from pollGameStatus. */
  gameStatus: GameStatusView;
}

/** exact: same mods in the same order as the game; sameSet: same mods, other order; close: up to 5 mods apart. */
export type GameMatch = "exact" | "sameSet" | "close";

export interface BuildMatch {
  match: GameMatch;
  /** In the game, not in the build's plan. */
  added: string[];
  /** In the build's plan, not in the game. */
  removed: string[];
}

export interface GameStatusView {
  version: number;
  /** Builds that match the game, by name; the rest do not. */
  builds: Record<string, BuildMatch>;
}

/** Long poll: resolves once the server's status version differs from `after` (or after ~25 s with the current one). */
export async function pollGameStatus(after: number, signal: AbortSignal): Promise<GameStatusView> {
  const res = await fetch(`/api/game-status?after=${after}`, { signal });
  if (!res.ok) throw await errorOf(res, "game status");
  return res.json();
}

export interface Build {
  name: string;
  /** Explicitly selected packageIds. */
  mods: string[];
}

export interface Problem {
  message: string;
  /** Set when the app may delete this mods-folder entry (only .dds textures left): its folder name. */
  removableFolder?: string;
}

export interface Dependency {
  packageId: string;
  displayName?: string;
  workshopId?: string;
  alternatives?: string[];
}

export interface ModDetails {
  about: {
    packageId: string;
    packageIdOriginal: string;
    name: string;
    authors: string[];
    description: string;
    supportedVersions: string[];
    dependencies: Dependency[];
    url?: string;
    modVersion?: string;
  };
  workshopId?: string;
  folder: string;
  preview?: string;
  icon?: string;
}

export const iconUrl = (packageId: string) => `/api/mods/${encodeURIComponent(packageId)}/icon`;
export const previewUrl = (packageId: string) => `/api/mods/${encodeURIComponent(packageId)}/preview`;

async function errorOf(res: Response, what: string): Promise<Error> {
  const body = await res.json().catch(() => undefined);
  return new Error(body?.error ?? `${what}: ${res.status}`);
}

export async function fetchLibrary(): Promise<LibraryResponse> {
  const res = await fetch("/api/library");
  if (!res.ok) throw await errorOf(res, "GET /api/library");
  return res.json();
}

/** Resolves to undefined when the mod is not on disk. */
export async function fetchMod(packageId: string): Promise<ModDetails | undefined> {
  const res = await fetch(`/api/mods/${encodeURIComponent(packageId)}`);
  if (res.status === 404) return undefined;
  if (!res.ok) throw await errorOf(res, `GET /api/mods/${packageId}`);
  return res.json();
}

async function edit(command: string, body: object): Promise<LibraryResponse> {
  return post(`/api/library/${command}`, body);
}

async function post(url: string, body: object): Promise<LibraryResponse> {
  const res = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!res.ok) throw await errorOf(res, url);
  return res.json();
}

/** Deletes a leftover folder (only .dds textures) from the mods folder; the server re-checks it first. */
export const deleteLeftover = (folder: string) => post("/api/leftovers/delete", { folder });

/** Folder paths look like `QoL/base`; the root is "". `to: null` means Sortout. */
export const libraryEdits = {
  moveMods: (mods: string[], to: string | null) => edit("move-mods", { mods, to }),
  moveFolder: (from: string, toParent: string) => edit("move-folder", { from, toParent }),
  createFolder: (parent: string, name: string) => edit("create-folder", { parent, name }),
  renameFolder: (path: string, name: string) => edit("rename-folder", { path, name }),
  deleteFolder: (path: string) => edit("delete-folder", { path }),
  setExpanded: (path: string, expanded: boolean) => edit("expanded", { path, expanded }),
  markTranslation: (translation: string, originals: string[]) => edit("mark-translation", { translation, originals }),
  unmarkTranslation: (translation: string) => edit("unmark-translation", { translation }),
};

export interface ImportGameResponse {
  library: LibraryResponse;
  imported: number;
  /** Marked translations left out: they are added on apply. */
  translations: number;
  /** Active in the game but not on disk: left out. */
  missing: string[];
}

/** Creates a build from the game's current mod list (ModsConfig.xml is only read). */
export async function importGame(name: string): Promise<ImportGameResponse> {
  const res = await fetch("/api/builds/import-game", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ name }),
  });
  if (!res.ok) throw await errorOf(res, "/api/builds/import-game");
  return res.json();
}

export const buildEdits = {
  create: (name: string) => post("/api/builds/create", { name }),
  rename: (name: string, newName: string) => post("/api/builds/rename", { name, newName }),
  duplicate: (name: string) => post("/api/builds/duplicate", { name }),
  remove: (name: string) => post("/api/builds/delete", { name }),
  updateFromGame: (name: string) => post("/api/builds/update-from-game", { name }),
  setCurrent: (name: string) => post("/api/builds/current", { name }),
  select: (build: string, mods: string[], selected: boolean) => post("/api/builds/select", { build, mods, selected }),
};

export interface ApplyPlan {
  /** The sorted list to write; empty when blocked. */
  order: string[];
  selected: string[];
  dependencies: string[];
  translations: string[];
  dlcs: string[];
  missingSelected: string[];
  missingDependencies: { dependency: Dependency; requiredBy: string[] }[];
  cycle: string[];
}

export interface ApplyPreview {
  build: string;
  plan: ApplyPlan;
  blocked: boolean;
}

export interface ApplyResult {
  build: string;
  written: number;
  file: string;
  backup: string;
}

export async function fetchApplyPreview(build: string): Promise<ApplyPreview> {
  const res = await fetch(`/api/builds/apply?build=${encodeURIComponent(build)}`);
  if (!res.ok) throw await errorOf(res, "apply preview");
  return res.json();
}

export async function applyBuild(build: string): Promise<ApplyResult> {
  const res = await fetch("/api/builds/apply", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ build }),
  });
  if (!res.ok) throw await errorOf(res, "apply");
  return res.json();
}

export interface AdbStatus {
  /** The adb in use, when usable. */
  path?: string;
  /** `adbPath` as saved in settings.yaml. */
  setting?: string;
  /** Why sending is not possible. */
  problem?: string;
}

export interface Device {
  serial: string;
  /** `device` when ready; `unauthorized`, `offline`, … otherwise. */
  state: string;
}

export interface PresetPreview {
  build: string;
  plan: ApplyPlan;
  /** File name pushed to the phone. */
  file: string;
  entries: number;
  /** Dependencies not on the PC, sent with a Workshop id. */
  missingSent: string[];
  /** Dependencies not on the PC without a Workshop id: left out. */
  missingLeftOut: string[];
  /** Sent without a Workshop id: the phone cannot download them. */
  noWorkshopId: string[];
}

export interface SendResult {
  build: string;
  file: string;
  entries: number;
}

async function getJson<T>(url: string): Promise<T> {
  const res = await fetch(url);
  if (!res.ok) throw await errorOf(res, url);
  return res.json();
}

async function postJson<T>(url: string, body: object): Promise<T> {
  const res = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!res.ok) throw await errorOf(res, url);
  return res.json();
}

export const phone = {
  adb: () => getJson<AdbStatus>("/api/phone/adb"),
  /** Checks and saves `adbPath`; "" clears it (adb from PATH). */
  setAdbPath: (path: string) => postJson<AdbStatus>("/api/phone/adb", { path }),
  devices: () => getJson<{ devices: Device[] }>("/api/phone/devices").then((r) => r.devices),
  preview: (build: string) => getJson<PresetPreview>(`/api/builds/preset?build=${encodeURIComponent(build)}`),
  send: (build: string, serial?: string) => postJson<SendResult>("/api/builds/send", { build, serial }),
};

export interface TranslationSuggestion {
  translation: string;
  translationKeys: number;
  originals: { packageId: string; sharedKeys: number; translatedKeys: number; originalKeys: number; dependency: boolean; link: boolean }[];
}

export async function fetchSuggestions(): Promise<{ suggestions: TranslationSuggestion[] }> {
  const res = await fetch("/api/translations/suggestions");
  if (!res.ok) throw await errorOf(res, "translation suggestions");
  return res.json();
}

export interface SetupPaths {
  gameDir: string;
  gameConfigDir: string;
  workshopDir: string;
  localModsDir: string;
  libraryFile: string;
}

export interface Check {
  ok: boolean;
  message: string;
}

export type SetupChecks = Record<keyof SetupPaths, Check>;

export interface SetupResponse {
  configured: boolean;
  configDir: string;
  os: string;
  paths: SetupPaths;
  detected: SetupPaths;
  checks: SetupChecks;
}

export async function fetchSetup(): Promise<SetupResponse> {
  const res = await fetch("/api/setup");
  if (!res.ok) throw await errorOf(res, "setup");
  return res.json();
}

export async function checkSetup(paths: SetupPaths): Promise<SetupChecks> {
  const res = await fetch("/api/setup/check", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(paths) });
  if (!res.ok) throw await errorOf(res, "check");
  return res.json();
}

/** Saves settings.yaml; rejects with the checks' messages when a path is wrong. */
export async function saveSetup(paths: SetupPaths): Promise<void> {
  const res = await fetch("/api/setup", { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(paths) });
  if (!res.ok) throw new Error("Some paths are not valid");
}

/** The game's emblem for the Apply button, cached by the server; usable as a CSS mask (same origin). */
export const EMBLEM_URL = "/api/game-emblem";

let emblem: Promise<boolean> | undefined;

/** Whether the server has the emblem; asked once per page load. */
export function emblemAvailable(): Promise<boolean> {
  emblem ??= fetch(EMBLEM_URL).then(
    (r) => r.ok,
    () => false,
  );
  return emblem;
}

/** What "Update from the game" would change in a build (see UpdateFromGame on the server). */
export interface UpdatePlan {
  added: string[];
  removed: string[];
  select: string[];
  unselect: string[];
  selection: string[];
  /** "−" mods that stay, pulled in by selected mods. */
  kept: { mod: string; by: string[] }[];
  notOnDisk: string[];
  translationsLeftOut: string[];
  matchesAfter: boolean;
}

export async function fetchUpdatePlan(build: string): Promise<UpdatePlan> {
  const res = await fetch(`/api/builds/update-from-game?build=${encodeURIComponent(build)}`);
  if (!res.ok) throw await errorOf(res, "update preview");
  return res.json();
}
