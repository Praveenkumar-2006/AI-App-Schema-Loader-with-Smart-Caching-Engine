import { useState } from 'react';
import ErrorMessage from './ErrorMessage.jsx';

const FIELD_TYPES = ['text', 'number', 'date', 'boolean', 'email', 'select'];

export default function PageEditor({
  page,
  onSave,
  onCancel,
  onReload,
  saving,
  error,
  conflictDetected,
}) {
  const existingFields = Array.isArray(page.schemaJson?.fields) ? page.schemaJson.fields : [];
  const [pageName, setPageName] = useState(page.pageName || '');
  const [changeSummary, setChangeSummary] = useState('');
  const [fields, setFields] = useState(
    existingFields.map((f) => ({
      fieldName: f.fieldName || '',
      label: f.label || '',
      type: f.type || 'text',
      required: Boolean(f.required),
    }))
  );

  const handleFieldChange = (index, key, value) => {
    setFields((prev) =>
      prev.map((field, idx) => (idx === index ? { ...field, [key]: value } : field))
    );
  };

  const handleAddField = () => {
    setFields((prev) => [
      ...prev,
      { fieldName: '', label: '', type: 'text', required: false },
    ]);
  };

  const handleRemoveField = (index) => {
    if (fields.length <= 1) {
      return;
    }
    setFields((prev) => prev.filter((_, idx) => idx !== index));
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    const cleanedFields = fields.map((f) => ({
      fieldName: f.fieldName.trim(),
      label: f.label.trim(),
      type: f.type,
      required: Boolean(f.required),
    }));

    const nextSchemaJson = {
      ...(page.schemaJson || {}),
      fields: cleanedFields,
      records: Array.isArray(page.schemaJson?.records) ? page.schemaJson.records : [],
    };

    await onSave(page.id, {
      pageName: pageName.trim(),
      schemaJson: nextSchemaJson,
      version: page.version,
      changeSummary: changeSummary.trim() || null,
    });
  };

  return (
    <section className="space-y-5 rounded-xl border border-indigo-200 bg-white p-6 shadow-sm dark:border-indigo-800 dark:bg-slate-900">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 pb-4 dark:border-slate-800">
        <div>
          <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
            Edit Page: {page.pageName}
          </h2>
          <p className="text-xs text-slate-500 dark:text-slate-400">
            Version v{page.version} · Optimistic lock enabled
          </p>
        </div>
        <button
          type="button"
          onClick={onCancel}
          disabled={saving}
          className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
        >
          Cancel
        </button>
      </div>

      {conflictDetected ? (
        <div
          role="alert"
          data-testid="version-conflict-alert"
          className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-amber-300 bg-amber-50 p-4 text-sm text-amber-900 dark:border-amber-700 dark:bg-amber-950/60 dark:text-amber-200"
        >
          <span>This page changed since you loaded it. Reload to get the latest version.</span>
          {onReload && (
            <button
              type="button"
              data-testid="reload-page-btn"
              onClick={onReload}
              className="rounded-lg bg-amber-600 px-3 py-1.5 text-xs font-semibold text-white transition hover:bg-amber-700"
            >
              Reload Page
            </button>
          )}
        </div>
      ) : (
        error && <ErrorMessage message={error} />
      )}

      <form onSubmit={handleSubmit} className="space-y-4">
        <div>
          <label
            htmlFor="editor-page-title"
            className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300"
          >
            Page Title
          </label>
          <input
            id="editor-page-title"
            data-testid="editor-page-title"
            type="text"
            value={pageName}
            onChange={(e) => setPageName(e.target.value)}
            disabled={saving}
            required
            className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
          />
        </div>

        <div>
          <label
            htmlFor="editor-change-summary"
            className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300"
          >
            Change Summary (optional)
          </label>
          <input
            id="editor-change-summary"
            type="text"
            placeholder="e.g., Added insurance number field"
            value={changeSummary}
            onChange={(e) => setChangeSummary(e.target.value)}
            disabled={saving}
            className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
          />
        </div>

        <div className="space-y-2">
          <div className="flex items-center justify-between">
            <label className="text-xs font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300">
              Field Definitions ({fields.length})
            </label>
            <button
              type="button"
              onClick={handleAddField}
              disabled={saving}
              className="rounded-lg bg-slate-100 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-200 dark:bg-slate-800 dark:text-slate-200 dark:hover:bg-slate-700"
            >
              + Add Field
            </button>
          </div>

          <div className="space-y-2">
            {fields.map((field, index) => (
              <div
                key={index}
                className="grid grid-cols-1 gap-2 rounded-lg border border-slate-200 bg-slate-50 p-3 sm:grid-cols-12 sm:items-center dark:border-slate-700 dark:bg-slate-800/60"
              >
                <input
                  type="text"
                  placeholder="fieldName"
                  aria-label={`Field ${index + 1} name`}
                  value={field.fieldName}
                  onChange={(e) => handleFieldChange(index, 'fieldName', e.target.value)}
                  disabled={saving}
                  required
                  className="rounded border border-slate-300 bg-white px-2.5 py-1.5 font-mono text-xs sm:col-span-3 dark:border-slate-600 dark:bg-slate-900 dark:text-slate-100"
                />
                <input
                  type="text"
                  placeholder="Label"
                  aria-label={`Field ${index + 1} label`}
                  value={field.label}
                  onChange={(e) => handleFieldChange(index, 'label', e.target.value)}
                  disabled={saving}
                  required
                  className="rounded border border-slate-300 bg-white px-2.5 py-1.5 text-xs sm:col-span-3 dark:border-slate-600 dark:bg-slate-900 dark:text-slate-100"
                />
                <select
                  aria-label={`Field ${index + 1} type`}
                  value={field.type}
                  onChange={(e) => handleFieldChange(index, 'type', e.target.value)}
                  disabled={saving}
                  className="rounded border border-slate-300 bg-white px-2 py-1.5 text-xs sm:col-span-3 dark:border-slate-600 dark:bg-slate-900 dark:text-slate-100"
                >
                  {FIELD_TYPES.map((t) => (
                    <option key={t} value={t}>
                      {t}
                    </option>
                  ))}
                </select>
                <label className="flex items-center gap-1.5 text-xs text-slate-700 sm:col-span-2 dark:text-slate-300">
                  <input
                    type="checkbox"
                    checked={field.required}
                    onChange={(e) => handleFieldChange(index, 'required', e.target.checked)}
                    disabled={saving}
                  />
                  Required
                </label>
                <button
                  type="button"
                  onClick={() => handleRemoveField(index)}
                  disabled={saving || fields.length <= 1}
                  className="text-xs font-medium text-rose-600 hover:text-rose-800 disabled:text-slate-300 dark:text-rose-400 dark:disabled:text-slate-600 sm:col-span-1"
                >
                  Remove
                </button>
              </div>
            ))}
          </div>
        </div>

        <div className="flex items-center gap-3 pt-2">
          <button
            type="submit"
            data-testid="save-page-btn"
            disabled={saving}
            className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-indigo-700 disabled:bg-indigo-300"
          >
            {saving ? 'Saving...' : 'Save Changes'}
          </button>
          <button
            type="button"
            onClick={onCancel}
            disabled={saving}
            className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
          >
            Cancel
          </button>
        </div>
      </form>
    </section>
  );
}
