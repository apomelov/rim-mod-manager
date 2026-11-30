import { useCallback, useState } from "react";
import { buildEdits, importGame, type Build, type LibraryResponse } from "./api";
import { ActivateDialog } from "./ActivateDialog";
import { SendDialog } from "./SendDialog";
import { Dialog, useConfirm } from "./Dialog";
import { ContextMenu } from "./Menu";
import { freshName } from "./treeData";

interface Props {
  builds: Build[];
  current?: string;
  onEdit: (edit: Promise<LibraryResponse>) => Promise<boolean>;
  nameOf: (packageId: string) => string;
}

/** Browser-like tabs, one per build; the last tab, "+", creates a new build. */
export function BuildTabs({ builds, current, onEdit, nameOf }: Props) {
  const [activating, setActivating] = useState<string>();
  const closeActivate = useCallback(() => setActivating(undefined), []);
  const [sending, setSending] = useState<string>();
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

  return (
    <div className="tabs" role="tablist">
      {builds.map((b) => (
        <div
          key={b.name}
          role="tab"
          aria-selected={b.name === current}
          className={b.name === current ? "tab current" : "tab"}
          onClick={() => b.name !== current && onEdit(buildEdits.setCurrent(b.name))}
          onDoubleClick={() => setRenaming(b.name)}
          onContextMenu={(e) => {
            e.preventDefault();
            setMenu({ x: e.clientX, y: e.clientY, build: b.name });
          }}
          title={`${b.mods.length} mod(s) selected`}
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
            b.name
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
          <li onClick={() => setActivating(menu.build)}>Activate…</li>
          <li onClick={() => setSending(menu.build)}>Send to phone…</li>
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
      {activating && <ActivateDialog build={activating} nameOf={nameOf} onClose={closeActivate} />}
      {sending && <SendDialog build={sending} nameOf={nameOf} onClose={closeSend} />}
    </div>
  );
}
