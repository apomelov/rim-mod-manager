import { useCallback, useEffect, useState, type ReactNode } from "react";
import { Dialog } from "./Dialog";
import { phone, type AdbStatus, type Device, type PresetPreview, type SendResult } from "./api";

interface Props {
  build: string;
  /** Display name for a packageId (falls back to the id). */
  nameOf: (packageId: string) => string;
  onClose: () => void;
}

/**
 * Sends a build to RimDroid as a preset (docs/rimdroid.md): finds adb (asking for its path if needed),
 * picks the phone, shows what goes into the preset and the warnings, then pushes it.
 */
export function SendDialog({ build, nameOf, onClose }: Props) {
  const [adb, setAdb] = useState<AdbStatus>();
  const [adbInput, setAdbInput] = useState("");
  const [preview, setPreview] = useState<PresetPreview>();
  const [devices, setDevices] = useState<Device[]>();
  const [serial, setSerial] = useState<string>();
  const [result, setResult] = useState<SendResult>();
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);

  const fail = (e: unknown) => setError((e as Error).message);

  useEffect(() => {
    phone.adb().then((s) => {
      setAdb(s);
      setAdbInput(s.setting ?? "");
    }, fail);
  }, []);

  const loadDevices = useCallback(() => {
    setError(undefined);
    setDevices(undefined);
    phone.devices().then((ds) => {
      setDevices(ds);
      const ready = ds.filter((d) => d.state === "device");
      setSerial((current) => (ready.some((d) => d.serial === current) ? current : ready.length === 1 ? ready[0].serial : undefined));
    }, fail);
  }, []);

  const ready = !!adb && !adb.problem;
  useEffect(() => {
    if (!ready) return;
    phone.preview(build).then(setPreview, fail);
    loadDevices();
  }, [ready, build, loadDevices]);

  async function saveAdb() {
    setError(undefined);
    try {
      setAdb(await phone.setAdbPath(adbInput));
    } catch (e) {
      fail(e);
    }
  }

  async function send() {
    setBusy(true);
    setError(undefined);
    try {
      setResult(await phone.send(build, serial));
    } catch (e) {
      fail(e);
    } finally {
      setBusy(false);
    }
  }

  const p = preview?.plan;
  const names = (ids: string[]) => ids.map(nameOf).join(", ");
  const depName = (id: string) => {
    const d = p?.missingDependencies.find((m) => m.dependency.packageId === id)?.dependency;
    return d?.displayName ?? id;
  };
  const readyDevices = devices?.filter((d) => d.state === "device") ?? [];
  const notReady = devices?.filter((d) => d.state !== "device") ?? [];

  return (
    <Dialog title={`Send “${build}” to phone`} onClose={onClose} locked={busy}>
      {error && <p className="error">{error}</p>}
      {!adb && !error && <p className="muted">Looking for adb…</p>}

      {adb?.problem && (
        <>
          <p>
            Sending goes over <code>adb</code> (USB debugging on the phone). {adb.problem}.
          </p>
          <p>
            <input
              className="wide"
              placeholder="/home/you/Android/Sdk/platform-tools/adb"
              value={adbInput}
              onChange={(e) => setAdbInput(e.target.value)}
              onKeyDown={(e) => e.key === "Enter" && saveAdb()}
              autoFocus
            />
          </p>
        </>
      )}

      {ready && !result && (
        <>
          <p>
            The selected mods, their dependencies and translations go to RimDroid as a preset, in load order. RimDroid asks
            on the phone before saving it; nothing on this PC changes.
          </p>

          <Section title="Phone">
            {!devices && !error && <span className="muted">Looking for phones…</span>}
            {devices && readyDevices.length === 0 && (
              <span className="error">
                {notReady.some((d) => d.state === "unauthorized")
                  ? "Allow USB debugging on the phone (it asks when connected)."
                  : "No phone found: connect it by USB with USB debugging on."}
              </span>
            )}
            {readyDevices.length === 1 && <code>{readyDevices[0].serial}</code>}
            {readyDevices.length > 1 && (
              <select value={serial ?? ""} onChange={(e) => setSerial(e.target.value || undefined)}>
                <option value="">Pick a phone…</option>
                {readyDevices.map((d) => (
                  <option key={d.serial} value={d.serial}>
                    {d.serial}
                  </option>
                ))}
              </select>
            )}{" "}
            {devices && (
              <button className="small" onClick={loadDevices}>
                Refresh
              </button>
            )}
          </Section>

          {!p && !error && <p className="muted">Resolving the build…</p>}
          {p && preview && (
            <>
              <dl>
                <dt>Selected</dt>
                <dd>{p.selected.length} mod(s)</dd>
                <dt>Dependencies</dt>
                <dd>{p.dependencies.length ? `+${p.dependencies.length}: ${names(p.dependencies)}` : "none to add"}</dd>
                <dt>Translations</dt>
                <dd>{p.translations.length ? `+${p.translations.length}: ${names(p.translations)}` : "none"}</dd>
                <dt>DLCs</dt>
                <dd>{p.dlcs.length ? names(p.dlcs) : "none"} (Core always)</dd>
                <dt>Total</dt>
                <dd>
                  {preview.entries} entries, file <code>{preview.file}</code>
                </dd>
              </dl>

              <Warning when={p.missingSelected.length > 0} title="Not on this PC, left out">
                {names(p.missingSelected)}
              </Warning>
              <Warning when={preview.missingSent.length > 0} title="Dependencies not on this PC, sent: the phone downloads them">
                {preview.missingSent.map(depName).join(", ")}
              </Warning>
              <Warning when={preview.missingLeftOut.length > 0} title="Dependencies not on this PC and without a Workshop id, left out">
                {preview.missingLeftOut.map(depName).join(", ")}
              </Warning>
              <Warning when={p.cycle.length > 0} title="Load order cycle: sent unsorted, RimDroid sorts it">
                {names(p.cycle)}
              </Warning>
              <Warning when={preview.noWorkshopId.length > 0} title="No Workshop id: the phone cannot download these, copy them by hand">
                {names(preview.noWorkshopId)}
              </Warning>
            </>
          )}
        </>
      )}

      {result && (
        <p>
          Sent {result.entries} entries as <code>{result.file}</code>. Unlock the phone and confirm the preset in RimDroid.
        </p>
      )}

      <div className="buttons">
        {result ? (
          <button onClick={onClose}>Close</button>
        ) : (
          <>
            <button onClick={onClose} disabled={busy}>
              Cancel
            </button>
            {adb?.problem ? (
              <button className="primary" onClick={saveAdb} disabled={!adbInput.trim()}>
                Save adb path
              </button>
            ) : (
              <button className="primary" onClick={send} disabled={!preview || !serial || busy}>
                {busy ? "Sending…" : "Send"}
              </button>
            )}
          </>
        )}
      </div>
    </Dialog>
  );
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <p>
      <strong>{title}:</strong> {children}
    </p>
  );
}

function Warning({ when, title, children }: { when: boolean; title: string; children: ReactNode }) {
  if (!when) return null;
  return (
    <div className="warning">
      <h3>{title}</h3>
      <p>{children}</p>
    </div>
  );
}
