import { useEffect, useState } from 'react';
import { getSchemaVersion, listSchemaVersions } from '../services/schemaService.js';
import ErrorMessage from './ErrorMessage.jsx';
import LoadingSpinner from './LoadingSpinner.jsx';

export default function VersionHistoryPanel({ schemaId, refreshToken }) {
  const [versions, setVersions] = useState([]);
  const [loadingList, setLoadingList] = useState(false);
  const [listError, setListError] = useState('');

  const [selectedSnapshot, setSelectedSnapshot] = useState(null);
  const [loadingSnapshot, setLoadingSnapshot] = useState(false);
  const [snapshotError, setSnapshotError] = useState('');

  useEffect(() => {
    let active = true;
    setLoadingList(true);
    setListError('');
    setSelectedSnapshot(null);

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

  return (
    <section className="space-y-4 rounded-xl border border-slate-200 bg-white p-5 shadow-sm dark:border-slate-800 dark:bg-slate-900">
      <div className="flex items-center justify-between">
        <h3 className="text-sm font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300">
          Version History (Snapshots)
        </h3>
        <span className="text-xs text-slate-500 dark:text-slate-400">
          Read-only append-only log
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
              className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-800/60"
            >
              <div>
                <span className="font-semibold text-slate-900 dark:text-slate-100">
                  v{v.versionNumber} · {v.pageName}
                </span>
                {v.changeSummary && (
                  <p className="mt-0.5 text-slate-600 dark:text-slate-300">{v.changeSummary}</p>
                )}
              </div>
              <button
                type="button"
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
          className="space-y-2 rounded-lg border border-slate-200 bg-slate-50 p-4 dark:border-slate-700 dark:bg-slate-800/40"
        >
          <div className="flex items-center justify-between">
            <span className="text-xs font-semibold text-slate-800 dark:text-slate-200">
              Snapshot v{selectedSnapshot.versionNumber}: {selectedSnapshot.pageName}
            </span>
            <button
              type="button"
              onClick={() => setSelectedSnapshot(null)}
              className="text-xs text-slate-500 hover:text-slate-800 dark:text-slate-400 dark:hover:text-slate-200"
            >
              Close
            </button>
          </div>
          <pre className="max-h-64 overflow-auto rounded bg-white p-3 font-mono text-xs text-slate-800 dark:bg-slate-950 dark:text-slate-200">
            {JSON.stringify(selectedSnapshot.schemaSnapshot, null, 2)}
          </pre>
        </div>
      )}
    </section>
  );
}
