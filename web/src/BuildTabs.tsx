import { useCallback, useEffect, useState } from "react";
import { buildEdits, emblemAvailable, EMBLEM_URL, importGame, type Build, type BuildMatch, type GameMatch, type LibraryResponse } from "./api";
import { ApplyDialog } from "./ApplyDialog";
import { SendDialog } from "./SendDialog";
import { UpdateDialog } from "./UpdateDialog";
import { Dialog, useConfirm } from "./Dialog";
import { ContextMenu } from "./Menu";
import { freshName } from "./treeData";

interface Props {
  builds: Build[];
  current?: string;
  /** Builds that match the game's mod list (see GameStatusView). */
  inGame: Record<string, BuildMatch>;
  onEdit: (edit: Promise<LibraryResponse>) => Promise<boolean>;
  nameOf: (packageId: string) => string;
}

/** Browser-like tabs, one per build; the last tab, "+", creates a new build. */
export function BuildTabs({ builds, current, inGame, onEdit, nameOf }: Props) {
  const [applying, setApplying] = useState<string>();
  const closeApply = useCallback(() => setApplying(undefined), []);
  const [sending, setSending] = useState<string>();
  const [updating, setUpdating] = useState<string>();
  const closeUpdate = useCallback(() => setUpdating(undefined), []);
  const closeSend = useCallback(() => setSending(undefined), []);
  const [menu, setMenu] = useState<{ x: number; y: number; build: string } | null>(null);
  const [renaming, setRenaming] = useState<string>();
  const closeMenu = useCallback(() => setMenu(null), []);
  const confirm = useConfirm();
  const [missing, setMissing] = useState<{ build: string; mods: string[] }>();
  const closeMissing = useCallback(() => {
    setRenaming(missing?.build);
    setMissing(undefined);
  }, [missing]);

  async function create() {
    const name = freshName(builds.map((b) => b.name), "New build");
    if (await onEdit(buildEdits.create(name))) setRenaming(name);
  }

  /** A new build with every mod active in the game; mods not on disk are listed, then the name is up for editing. */
  async function fromGame() {
    const name = freshName(builds.map((b) => b.name), "From game");
    let notOnDisk: string[] = [];
    const ok = await onEdit(
      importGame(name).then((r) => {
        notOnDisk = r.missing;
        return r.library;
      }),
    );
    if (!ok) return;
    if (notOnDisk.length > 0) setMissing({ build: name, mods: notOnDisk });
    else setRenaming(name);
  }

  async function rename(name: string, newName: string) {
    setRenaming(undefined);
    if (newName.trim() && newName.trim() !== name) await onEdit(buildEdits.rename(name, newName));
  }

  async function remove(name: string) {
    const ok = await confirm({
      title: "Delete build",
      message: <>Delete build “{name}”? Its mod selection is lost; the mods themselves stay.</>,
      confirm: "Delete",
      danger: true,
    });
    if (ok) onEdit(buildEdits.remove(name));
  }

  const hasCurrent = builds.some((b) => b.name === current);
  const currentMatch = current ? inGame[current]?.match : undefined;

  return (
    <>
      <div className="tabs" role="tablist">
        {builds.map((b) => (
          <div
            key={b.name}
            role="tab"
            aria-selected={b.name === current}
            className={["tab", b.name === current && "current", outlined(inGame[b.name]) && `in-game ${inGame[b.name].match}`]
              .filter(Boolean)
              .join(" ")}
            onClick={() => b.name !== current && onEdit(buildEdits.setCurrent(b.name))}
            onDoubleClick={() => setRenaming(b.name)}
            onContextMenu={(e) => {
              e.preventDefault();
              setMenu({ x: e.clientX, y: e.clientY, build: b.name });
            }}
            title={`${b.mods.length} mod(s) selected${inGame[b.name] ? IN_GAME_NOTE[inGame[b.name].match] : ""}`}
          >
            {renaming === b.name ? (
              <input
                className="rename"
                autoFocus
                defaultValue={b.name}
                onFocus={(e) => e.currentTarget.select()}
                onClick={(e) => e.stopPropagation()}
                onBlur={(e) => rename(b.name, e.currentTarget.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter") e.currentTarget.blur();
                  if (e.key === "Escape") {
                    e.currentTarget.value = b.name; // blur then sees no change
                    e.currentTarget.blur();
                  }
                }}
              />
            ) : (
              <>
                {b.name}
                {inGame[b.name]?.match === "close" && (
                  <span className="diff">
                    +{inGame[b.name].added.length} −{inGame[b.name].removed.length}
                  </span>
                )}
              </>
            )}
          </div>
        ))}
        {builds.length === 0 && <span className="tabs-hint">Start your first build here →</span>}
        <div className="tab add" role="tab" title="New build" onClick={create}>
          +
        </div>
        <div className="tab add" role="tab" title="New build from the mods active in the game" onClick={fromGame}>
          ⤓
        </div>
        {menu && (
          <ContextMenu x={menu.x} y={menu.y} onClose={closeMenu}>
            <li onClick={() => setRenaming(menu.build)}>Rename</li>
            <li onClick={() => onEdit(buildEdits.duplicate(menu.build))}>Duplicate</li>
            <li onClick={() => remove(menu.build)}>Delete</li>
            <li onClick={() => setApplying(menu.build)}>Apply…</li>
            <li onClick={() => setSending(menu.build)}>Send to phone…</li>
            {inGame[menu.build]?.match === "close" && <li onClick={() => setUpdating(menu.build)}>Update from game…</li>}
          </ContextMenu>
        )}
        {missing && (
          <Dialog title="Not on disk" onClose={closeMissing}>
            <p>
              These mods are active in the game but not found on disk, so “{missing.build}” does not include them:
            </p>
            <ul>
              {missing.mods.map((m) => (
                <li key={m}>{m}</li>
              ))}
            </ul>
            <div className="buttons">
              <button className="primary" autoFocus onClick={closeMissing}>
                OK
              </button>
            </div>
          </Dialog>
        )}
        {applying && <ApplyDialog build={applying} nameOf={nameOf} onClose={closeApply} />}
        {sending && <SendDialog build={sending} nameOf={nameOf} onClose={closeSend} />}
        {updating && (
          <UpdateDialog build={updating} nameOf={nameOf} onEdit={onEdit} onSaveAsNew={fromGame} onClose={closeUpdate} />
        )}
      </div>
      {hasCurrent && (
        <button
          className="apply-fab"
          disabled={currentMatch === "exact"}
          title={
            currentMatch === "exact"
              ? `“${current}” is in the game as is`
              : currentMatch === "sameSet"
                ? `The game has the same mods as “${current}” in another order: Apply writes the build's order`
                : `Write “${current}” to the game's mod list`
          }
          onClick={() => setApplying(current)}
        >
          <ApplyIcon />
          {currentMatch === "exact" ? "✓ Applied" : "Apply"}
        </button>
      )}
    </>
  );
}

const IN_GAME_NOTE: Record<GameMatch, string> = {
  exact: "\nIn the game as is",
  sameSet: "\nIn the game, in another order",
  close: "\nClose to the game's mod list: + in the game only, − in the build only. Right-click to update it from the game",
};

/** Only a build with the game's mods gets an outline; a close one gets a diff badge instead. */
const outlined = (m?: BuildMatch) => m?.match === "exact" || m?.match === "sameSet";

/** A wide arrow pointing at the RimWorld emblem: the build goes into the game. */
function ApplyIcon() {
  const [hasEmblem, setHasEmblem] = useState<boolean>();
  useEffect(() => {
    let live = true;
    emblemAvailable().then((ok) => live && setHasEmblem(ok));
    return () => {
      live = false;
    };
  }, []);

  return (
    <span className="apply-icon" aria-hidden="true">
      <svg className="apply-arrow" viewBox="0 0 18 24" fill="currentColor">
        <path d="M1 9h9V4l7.5 8L10 20v-5H1z" />
      </svg>
      {hasEmblem ? (
        // Drawn as a mask so the emblem takes the button's text colour.
        <span className="apply-emblem masked" style={{ maskImage: `url(${EMBLEM_URL})`, WebkitMaskImage: `url(${EMBLEM_URL})` }} />
      ) : hasEmblem === false ? (
        // Fallback when the emblem cannot be downloaded: a star in a ring.
        <svg className="apply-emblem" viewBox="0 0 24 24" fill="currentColor">
          <circle cx="12" cy="12" r="10" fill="none" stroke="currentColor" strokeWidth="2.2" />
          <path d="M12.00 4.70L13.91 9.97L19.51 10.16L15.09 13.60L16.64 18.99L12.00 15.85L7.36 18.99L8.91 13.60L4.49 10.16L10.09 9.97Z" />
        </svg>
      ) : (
        <span className="apply-emblem" />
      )}
    </span>
  );
}
