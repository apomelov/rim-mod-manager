import { useEffect, useState } from "react";
import { Dialog } from "./Dialog";
import { buildEdits, fetchUpdatePlan, type LibraryResponse, type UpdatePlan } from "./api";

interface Props {
  build: string;
  nameOf: (packageId: string) => string;
  onEdit: (edit: Promise<LibraryResponse>) => Promise<boolean>;
  /** "Save as new build": the same as the ⤓ tab. */
  onSaveAsNew: () => void;
  onClose: () => void;
}

/** Update a build from the game: the diff, what changes in the selection, and what cannot. */
export function UpdateDialog({ build, nameOf, onEdit, onSaveAsNew, onClose }: Props) {
  const [plan, setPlan] = useState<UpdatePlan>();
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    fetchUpdatePlan(build).then(setPlan, (e: Error) => setError(e.message));
  }, [build]);

  async function run() {
    setBusy(true);
    const ok = await onEdit(buildEdits.updateFromGame(build));
    setBusy(false);
    if (ok) onClose();
  }

  const list = (ids: string[]) => (
    <ul>
      {ids.map((id) => (
        <li key={id}>{nameOf(id)}</li>
      ))}
    </ul>
  );
  const changes = plan ? plan.select.length + plan.unselect.length : 0;

  return (
    <Dialog title={`Update “${build}” from the game`} onClose={onClose} locked={busy}>
      {error && <p className="error">{error}</p>}
      {!plan && !error && <p className="muted">Checking…</p>}

      {plan && (
        <>
          <p>
            The game's mod list differs from this build by{" "}
            <span className="diff">
              +{plan.added.length} −{plan.removed.length}
            </span>
            . Updating changes the build's selection as little as possible; nothing is written to the game.
          </p>
          {plan.select.length > 0 && (
            <>
              <h3>Will be selected</h3>
              {list(plan.select)}
            </>
          )}
          {plan.unselect.length > 0 && (
            <>
              <h3>Will be unselected</h3>
              {list(plan.unselect)}
            </>
          )}
          {plan.kept.length > 0 && (
            <div className="warning">
              <h3>Not in the game, but stays: pulled in by a selected mod</h3>
              <ul>
                {plan.kept.map((k) => (
                  <li key={k.mod}>
                    {nameOf(k.mod)} <span className="muted">← {k.by.map(nameOf).join(", ")}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
          {plan.notOnDisk.length > 0 && (
            <div className="warning">
              <h3>In the game, but not on disk: cannot be selected</h3>
              {list(plan.notOnDisk)}
            </div>
          )}
          {plan.translationsLeftOut.length > 0 && (
            <div className="warning">
              <h3>Translations of mods not in the build: they come with their original</h3>
              {list(plan.translationsLeftOut)}
            </div>
          )}
          {!plan.matchesAfter && <p className="muted">After the update the build still differs from the game in the mods above.</p>}
        </>
      )}

      <div className="buttons">
        <button onClick={onClose} disabled={busy}>
          Cancel
        </button>
        <button
          onClick={() => {
            onClose();
            onSaveAsNew();
          }}
          disabled={busy}
        >
          Save as new build
        </button>
        <button className="primary" onClick={run} disabled={!plan || changes === 0 || busy}>
          Update
        </button>
      </div>
    </Dialog>
  );
}
