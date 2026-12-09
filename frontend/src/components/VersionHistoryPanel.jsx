import { useEffect, useState } from 'react';
import { getSchemaVersion, listSchemaVersions } from '../services/schemaService.js';
import ErrorMessage from './ErrorMessage.jsx';
import LoadingSpinner from './LoadingSpinner.jsx';

function computeFieldDiff(currentFields, snapshotFields) {
  const currentNames = new Set((currentFields || []).map((f) => f.fieldName));
  const snapshotNames = new Set((snapshotFields || []).map((f) => f.fieldName));
  const addedInCurrent = [...currentNames].filter((name) => !snapshotNames.has(name));
  const removedInCurrent = [...snapshotNames].filter((name) => !currentNames.has(name));
  return { addedInCurrent, removedInCurrent };
}

export default function VersionHistoryPanel({
  schemaId,
  currentPage,
  refreshToken,
  onRestoreVersion,
  restoring,
}) {
  const [versions, setVersions] = useState([]);
  const [loadingList, setLoadingList] = useState(false);
  const [listError, setListError] = useState('');

  const [selectedSnapshot, setSelectedSnapshot] = useState(null);
  const [loadingSnapshot, setLoadingSnapshot] = useState(false);
  const [snapshotError, setSnapshotError] = useState('');
  const [confirmTarget, setConfirmTarget] = useState(null);

  useEffect(() => {
    let active = true;
    setLoadingList(true);
    setListError('');
    setSelectedSnapshot(null);
    setConfirmTarget(null);

    listSchemaVersions(schemaId)
      .then((data) => {
        if (active) {
          setVersions(data || []);
        }
      })
      .catch((err) => {
        if (active) {
          setListError(err.message || 'Failed to load version history');
        }
      })
      .finally(() => {
        if (active) {
          setLoadingList(false);
        }
      });

    return () => {
      active = false;
    };
  }, [schemaId, refreshToken]);

  useEffect(() => {
    if (confirmTarget == null) {
      return;
    }
    const onKeyDown = (e) => {
      if (e.key === 'Escape' && !restoring) {
        setConfirmTarget(null);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [confirmTarget, restoring]);

  const handleInspect = async (versionNumber) => {
    setLoadingSnapshot(true);
    setSnapshotError('');
    try {
      const data = await getSchemaVersion(schemaId, versionNumber);
      setSelectedSnapshot(data);
    } catch (err) {
      setSnapshotError(err.message || 'Failed to load version snapshot');
    } finally {
      setLoadingSnapshot(false);
    }
  };

  const handleConfirmRestore = async () => {
    if (confirmTarget == null) {
      return;
    }
    const target = confirmTarget;
    setConfirmTarget(null);
    await onRestoreVersion(target);
  };

  const diff = selectedSnapshot
    ? computeFieldDiff(
        currentPage?.schemaJson?.fields,
        selectedSnapshot?.schemaSnapshot?.fields
      )
    : null;

  return (
    <section className="space-y-4 rounded-xl border border-slate-200 bg-white p-5 shadow-sm dark:border-slate-800 dark:bg-slate-900">
      <div className="flex items-center justify-between">
        <h3 className="text-sm font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300">
          Version History
        </h3>
        <span className="text-xs text-slate-500 dark:text-slate-400">
          Live: v{currentPage?.version} · {versions.length} snapshot{versions.length === 1 ? '' : 's'}
        </span>
      </div>

      {loadingList && <LoadingSpinner label="Loading version history..." />}
      {listError && <ErrorMessage message={listError} />}

      {!loadingList && !listError && versions.length === 0 && (
        <p className="text-sm text-slate-500 dark:text-slate-400">
          No previous versions yet. Edit this page to record a version snapshot.
        </p>
      )}

      {versions.length > 0 && (
        <ul className="space-y-2" data-testid="version-history-list">
          {versions.map((v) => (
            <li
              key={v.id}
              data-testid={`history-item-v${v.versionNumber}`}
              className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-800/60"
            >
              <div>
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-semibold text-slate-900 dark:text-slate-100">
                    v{v.versionNumber} · {v.pageName}
                  </span>
                  {v.createdAt && (
                    <span className="text-[11px] text-slate-500 dark:text-slate-400">
                      {new Date(v.createdAt).toLocaleString()}
                    </span>
                  )}
                </div>
                {v.changeSummary && (
                  <p className="mt-0.5 text-slate-600 dark:text-slate-300">{v.changeSummary}</p>
                )}
              </div>
              <button
                type="button"
                data-testid={`view-snapshot-v${v.versionNumber}`}
                onClick={() => handleInspect(v.versionNumber)}
                className="rounded border border-indigo-200 bg-indigo-50 px-2.5 py-1 font-semibold text-indigo-700 hover:bg-indigo-100 dark:border-indigo-800 dark:bg-indigo-950 dark:text-indigo-300"
              >
                View Snapshot
              </button>
            </li>
          ))}
        </ul>
      )}

      {loadingSnapshot && <LoadingSpinner label="Loading snapshot..." />}
      {snapshotError && <ErrorMessage message={snapshotError} />}

      {selectedSnapshot && (
        <div
          data-testid="snapshot-viewer"
          className="space-y-3 rounded-lg border border-slate-200 bg-slate-50 p-4 dark:border-slate-700 dark:bg-slate-800/40"
        >
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="text-xs font-semibold text-slate-800 dark:text-slate-200">
              Snapshot v{selectedSnapshot.versionNumber}: {selectedSnapshot.pageName}
            </span>
            <div className="flex items-center gap-2">
              <button
                type="button"
                data-testid="restore-snapshot-btn"
                disabled={restoring}
                onClick={() => setConfirmTarget(selectedSnapshot.versionNumber)}
                className="rounded-lg bg-indigo-600 px-3 py-1 text-xs font-semibold text-white transition hover:bg-indigo-700 disabled:bg-indigo-300"
              >
                Restore this version
              </button>
              <button
                type="button"
                onClick={() => setSelectedSnapshot(null)}
                className="text-xs text-slate-500 hover:text-slate-800 dark:text-slate-400 dark:hover:text-slate-200"
              >
                Close
              </button>
            </div>
          </div>

          {diff && (diff.addedInCurrent.length > 0 || diff.removedInCurrent.length > 0) && (
            <div className="flex flex-wrap gap-2 text-[11px]">
              {diff.addedInCurrent.map((name) => (
                <span
                  key={`added-${name}`}
                  className="rounded bg-emerald-100 px-2 py-0.5 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300"
                >
                  + {name} (in current)
                </span>
              ))}
              {diff.removedInCurrent.map((name) => (
                <span
                  key={`removed-${name}`}
                  className="rounded bg-rose-100 px-2 py-0.5 text-rose-800 dark:bg-rose-950 dark:text-rose-300"
                >
                  − {name} (removed since v{selectedSnapshot.versionNumber})
                </span>
              ))}
            </div>
          )}

          <pre className="max-h-64 overflow-auto rounded bg-white p-3 font-mono text-xs text-slate-800 dark:bg-slate-950 dark:text-slate-200">
            {JSON.stringify(selectedSnapshot.schemaSnapshot, null, 2)}
          </pre>
        </div>
      )}

      {confirmTarget != null && (
        <div
          className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4"
          role="dialog"
          aria-modal="true"
          aria-labelledby="restore-confirm-title"
        >
          <div className="w-full max-w-md space-y-4 rounded-xl border border-slate-200 bg-white p-6 shadow-xl dark:border-slate-800 dark:bg-slate-900">
            <h4 id="restore-confirm-title" className="text-base font-semibold text-slate-900 dark:text-slate-100">
              Restore version {confirmTarget}?
            </h4>
            <p className="text-sm text-slate-600 dark:text-slate-300">
              Restoring creates a <strong>new version</strong> (v{(currentPage?.version || 1) + 1}) with the content of v{confirmTarget}. Your current state (v{currentPage?.version}) is saved as a snapshot, so nothing in history is lost.
            </p>
            <div className="flex justify-end gap-2">
              <button
                type="button"
                onClick={() => setConfirmTarget(null)}
                disabled={restoring}
                className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
              >
                Cancel
              </button>
              <button
                type="button"
                data-testid="confirm-restore-btn"
                onClick={handleConfirmRestore}
                disabled={restoring}
                className="rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-indigo-700 disabled:bg-indigo-300"
              >
                {restoring ? 'Restoring...' : 'Confirm Restore'}
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}
