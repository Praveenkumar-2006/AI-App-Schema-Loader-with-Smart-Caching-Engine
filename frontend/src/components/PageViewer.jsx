import LoadingSpinner from './LoadingSpinner.jsx';
import ErrorMessage from './ErrorMessage.jsx';
import { formatCellValue, formatDurationMs } from '../utils/formatters.js';

export default function PageViewer({
  page,
  cacheMeta,
  loading,
  error,
  onEdit,
  onUndo,
  onRedo,
  canUndo,
  canRedo,
  restoring,
  restoreError,
  restoreConflict,
  onReloadPage,
  onToggleHistory,
  showHistory,
  saveMessage,
}) {
  if (loading) {
    return (
      <section className="flex min-h-[320px] items-center justify-center rounded-xl border border-slate-200 bg-white p-6 shadow-sm dark:border-slate-800 dark:bg-slate-900">
        <LoadingSpinner label="Loading page schema..." />
      </section>
    );
  }

  if (error) {
    return (
      <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm dark:border-slate-800 dark:bg-slate-900">
        <ErrorMessage message={error} />
      </section>
    );
  }

  if (!page) {
    return (
      <section className="flex min-h-[320px] items-center justify-center rounded-xl border border-dashed border-slate-300 bg-white p-6 text-center shadow-sm dark:border-slate-700 dark:bg-slate-900">
        <div>
          <h2 className="text-base font-medium text-slate-700 dark:text-slate-200">No Page Selected</h2>
          <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
            Select any page from the left sidebar to inspect its fields and sample records.
          </p>
        </div>
      </section>
    );
  }

  const fields = Array.isArray(page.schemaJson?.fields) ? page.schemaJson.fields : [];
  const records = Array.isArray(page.schemaJson?.records) ? page.schemaJson.records : [];
  const isHit = cacheMeta?.cacheStatus === 'HIT';

  return (
    <section className="space-y-6 rounded-xl border border-slate-200 bg-white p-6 shadow-sm transition-colors dark:border-slate-800 dark:bg-slate-900">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 pb-4 dark:border-slate-800">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-xl font-semibold text-slate-900 dark:text-slate-100" data-testid="viewer-page-name">
              {page.pageName}
            </h2>
            <span
              className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-semibold text-slate-700 dark:bg-slate-800 dark:text-slate-300"
              data-testid="viewer-page-version"
            >
              v{page.version}
            </span>
          </div>
          <p className="mt-0.5 text-xs text-slate-500 dark:text-slate-400">
            Key: {page.schemaJson?.pageKey || page.id} · Order #{page.pageOrder + 1}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {cacheMeta && (
            <>
              <span
                data-testid="cache-status-badge"
                className={`rounded-full px-3 py-1 text-xs font-semibold ${
                  isHit
                    ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                    : 'bg-amber-100 text-amber-800 dark:bg-amber-950 dark:text-amber-300'
                }`}
              >
                X-Cache: {cacheMeta.cacheStatus}
              </span>
              <span
                data-testid="cache-timing-badge"
                className="rounded-full bg-slate-100 px-3 py-1 text-xs font-medium text-slate-700 dark:bg-slate-800 dark:text-slate-300"
              >
                DB {formatDurationMs(cacheMeta.dbMillis)} · Delay {formatDurationMs(cacheMeta.simulatedDelayMillis)}
              </span>
            </>
          )}
          {onUndo && (
            <button
              type="button"
              data-testid="undo-btn"
              disabled={!canUndo || restoring}
              onClick={onUndo}
              title="Restore previous version"
              className="rounded-lg border border-slate-300 px-3 py-1 text-xs font-semibold text-slate-700 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
            >
              Undo
            </button>
          )}
          {onRedo && (
            <button
              type="button"
              data-testid="redo-btn"
              disabled={!canRedo || restoring}
              onClick={onRedo}
              title="Redo undone change"
              className="rounded-lg border border-slate-300 px-3 py-1 text-xs font-semibold text-slate-700 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
            >
              Redo
            </button>
          )}
          {onToggleHistory && (
            <button
              type="button"
              data-testid="toggle-history-btn"
              onClick={onToggleHistory}
              className="rounded-lg border border-slate-300 px-3 py-1 text-xs font-semibold text-slate-700 transition hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
            >
              {showHistory ? 'Hide History' : 'Version History'}
            </button>
          )}
          {onEdit && (
            <button
              type="button"
              data-testid="edit-page-btn"
              onClick={onEdit}
              className="rounded-lg border border-indigo-200 bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700 transition hover:bg-indigo-100 dark:border-indigo-800 dark:bg-indigo-950 dark:text-indigo-300 dark:hover:bg-indigo-900"
            >
              Edit Page
            </button>
          )}
        </div>
      </div>

      {restoreError && (
        <div
          role="alert"
          data-testid="restore-error-alert"
          className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-amber-300 bg-amber-50 p-3.5 text-sm text-amber-900 dark:border-amber-700 dark:bg-amber-950/60 dark:text-amber-200"
        >
          <span>{restoreError}</span>
          {restoreConflict && onReloadPage && (
            <button
              type="button"
              data-testid="restore-reload-btn"
              onClick={onReloadPage}
              className="rounded-lg bg-amber-600 px-3 py-1 text-xs font-semibold text-white transition hover:bg-amber-700"
            >
              Reload Page
            </button>
          )}
        </div>
      )}

      {saveMessage && (
        <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-sm text-emerald-800 dark:border-emerald-800 dark:bg-emerald-950 dark:text-emerald-300">
          {saveMessage}
        </div>
      )}

      <div>
        <h3 className="mb-2 text-sm font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300">
          Field Definitions ({fields.length})
        </h3>
        <div className="overflow-x-auto rounded-lg border border-slate-200 dark:border-slate-800">
          <table className="min-w-full divide-y divide-slate-200 text-left text-sm dark:divide-slate-800">
            <thead className="bg-slate-50 text-xs uppercase text-slate-500 dark:bg-slate-800/70 dark:text-slate-400">
              <tr>
                <th className="px-4 py-2.5">Field Name</th>
                <th className="px-4 py-2.5">Label</th>
                <th className="px-4 py-2.5">Type</th>
                <th className="px-4 py-2.5">Required</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white dark:divide-slate-800 dark:bg-slate-900">
              {fields.map((field) => (
                <tr key={field.fieldName}>
                  <td className="px-4 py-2 font-mono text-xs text-slate-800 dark:text-slate-200">{field.fieldName}</td>
                  <td className="px-4 py-2 text-slate-700 dark:text-slate-300">{field.label}</td>
                  <td className="px-4 py-2">
                    <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700 dark:bg-slate-800 dark:text-slate-300">
                      {field.type}
                    </span>
                  </td>
                  <td className="px-4 py-2 text-slate-700 dark:text-slate-300">{field.required ? 'Yes' : 'No'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div>
        <h3 className="mb-2 text-sm font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300">
          Sample Records ({records.length})
        </h3>
        {records.length === 0 ? (
          <p className="text-sm text-slate-500 dark:text-slate-400">No sample records on this page.</p>
        ) : (
          <div className="overflow-x-auto rounded-lg border border-slate-200 dark:border-slate-800">
            <table className="min-w-full divide-y divide-slate-200 text-left text-sm dark:divide-slate-800">
              <thead className="bg-slate-50 text-xs uppercase text-slate-500 dark:bg-slate-800/70 dark:text-slate-400">
                <tr>
                  {fields.map((field) => (
                    <th key={field.fieldName} className="px-4 py-2.5">
                      {field.label || field.fieldName}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 bg-white dark:divide-slate-800 dark:bg-slate-900">
                {records.map((record, idx) => (
                  <tr key={idx}>
                    {fields.map((field) => (
                      <td key={field.fieldName} className="px-4 py-2 text-slate-700 dark:text-slate-300">
                        {formatCellValue(record?.[field.fieldName])}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </section>
  );
}
