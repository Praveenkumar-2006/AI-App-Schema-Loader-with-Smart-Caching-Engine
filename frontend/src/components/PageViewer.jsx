import LoadingSpinner from './LoadingSpinner.jsx';
import ErrorMessage from './ErrorMessage.jsx';
import { formatCellValue, formatDurationMs } from '../utils/formatters.js';

export default function PageViewer({
  page,
  loading,
  error,
  elapsedMs,
  onEdit,
  saveMessage,
}) {
  if (loading) {
    return (
      <section className="flex min-h-[320px] items-center justify-center rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <LoadingSpinner label="Loading page from backend..." />
      </section>
    );
  }

  if (error) {
    return (
      <section className="rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
        <ErrorMessage message={error} />
      </section>
    );
  }

  if (!page) {
    return (
      <section className="flex min-h-[320px] items-center justify-center rounded-xl border border-dashed border-slate-300 bg-white p-6 text-center shadow-sm">
        <div>
          <h2 className="text-base font-medium text-slate-700">No Page Selected</h2>
          <p className="mt-1 text-sm text-slate-500">
            Select any page from the left sidebar to inspect its fields and sample records.
          </p>
        </div>
      </section>
    );
  }

  const fields = page.fields || [];
  const records = page.records || [];

  return (
    <section className="space-y-6 rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 pb-4">
        <div>
          <h2 className="text-xl font-semibold text-slate-900">{page.pageName}</h2>
          <p className="text-xs text-slate-500">Page ID: {page.pageId}</p>
        </div>

        <div className="flex items-center gap-2">
          <span
            className={`rounded-full px-3 py-1 text-xs font-semibold ${
              elapsedMs !== null && elapsedMs < 200
                ? 'bg-emerald-100 text-emerald-800'
                : 'bg-amber-100 text-amber-800'
            }`}
          >
            Response: {formatDurationMs(elapsedMs)}
          </span>
          {onEdit && (
            <button
              type="button"
              onClick={onEdit}
              className="rounded-lg border border-indigo-200 bg-indigo-50 px-3 py-1 text-xs font-semibold text-indigo-700 transition hover:bg-indigo-100"
            >
              Edit Page
            </button>
          )}
        </div>
      </div>

      {saveMessage && (
        <div className="rounded-lg border border-emerald-200 bg-emerald-50 px-4 py-2.5 text-sm text-emerald-800">
          {saveMessage}
        </div>
      )}

      <div>
        <h3 className="mb-2 text-sm font-semibold uppercase tracking-wide text-slate-600">
          Field Definitions ({fields.length})
        </h3>
        <div className="overflow-x-auto rounded-lg border border-slate-200">
          <table className="min-w-full divide-y divide-slate-200 text-left text-sm">
            <thead className="bg-slate-50 text-xs uppercase text-slate-500">
              <tr>
                <th className="px-4 py-2.5">Field Name</th>
                <th className="px-4 py-2.5">Label</th>
                <th className="px-4 py-2.5">Type</th>
                <th className="px-4 py-2.5">Required</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100 bg-white">
              {fields.map((field) => (
                <tr key={field.fieldName}>
                  <td className="px-4 py-2 font-mono text-xs text-slate-800">{field.fieldName}</td>
                  <td className="px-4 py-2 text-slate-700">{field.label}</td>
                  <td className="px-4 py-2">
                    <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">
                      {field.type}
                    </span>
                  </td>
                  <td className="px-4 py-2 text-slate-700">{field.required ? 'Yes' : 'No'}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      <div>
        <h3 className="mb-2 text-sm font-semibold uppercase tracking-wide text-slate-600">
          Sample Records ({records.length})
        </h3>
        {records.length === 0 ? (
          <p className="text-sm text-slate-500">No sample records on this page.</p>
        ) : (
          <div className="overflow-x-auto rounded-lg border border-slate-200">
            <table className="min-w-full divide-y divide-slate-200 text-left text-sm">
              <thead className="bg-slate-50 text-xs uppercase text-slate-500">
                <tr>
                  {fields.map((field) => (
                    <th key={field.fieldName} className="px-4 py-2.5">
                      {field.label || field.fieldName}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100 bg-white">
                {records.map((record, idx) => (
                  <tr key={idx}>
                    {fields.map((field) => (
                      <td key={field.fieldName} className="px-4 py-2 text-slate-700">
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
