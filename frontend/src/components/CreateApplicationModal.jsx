import { useEffect, useState } from 'react';
import { generateApplication } from '../services/applicationService.js';
import ErrorMessage from './ErrorMessage.jsx';

function mapGenerationError(err) {
  if (err.status === 409) {
    return err.message || 'An application with this name already exists. Choose a different name.';
  }
  if (err.status === 422) {
    return `Generated blueprint was invalid: ${err.message || 'must contain 10 distinct pages.'}`;
  }
  if (err.status === 502 || err.status === 504 || err.status === 503) {
    return `AI generation service error (${err.status}): ${err.message || 'Please try again.'}`;
  }
  return err.message || 'Failed to generate application';
}

export default function CreateApplicationModal({ open, onClose, onCreated }) {
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [category, setCategory] = useState('');
  const [generating, setGenerating] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open) {
      return;
    }
    const onKeyDown = (e) => {
      if (e.key === 'Escape' && !generating) {
        onClose();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open, generating, onClose]);

  if (!open) {
    return null;
  }

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    setGenerating(true);
    try {
      const created = await generateApplication({
        name: name.trim(),
        description: description.trim(),
        category: category.trim() || null,
      });
      setName('');
      setDescription('');
      setCategory('');
      onCreated(created.application.id);
    } catch (err) {
      setError(mapGenerationError(err));
    } finally {
      setGenerating(false);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-950/60 p-4"
      role="dialog"
      aria-modal="true"
      aria-labelledby="create-app-title"
    >
      <div className="w-full max-w-lg space-y-4 rounded-xl border border-slate-200 bg-white p-6 shadow-xl dark:border-slate-800 dark:bg-slate-900">
        <div className="flex items-center justify-between">
          <h2 id="create-app-title" className="text-lg font-semibold text-slate-900 dark:text-slate-100">
            Create Application with Gemini
          </h2>
          <button
            type="button"
            onClick={onClose}
            disabled={generating}
            className="rounded px-2 py-1 text-sm text-slate-500 hover:bg-slate-100 disabled:opacity-50 dark:text-slate-400 dark:hover:bg-slate-800"
          >
            Close
          </button>
        </div>

        {error && <ErrorMessage message={error} />}

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label
              htmlFor="app-name-input"
              className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300"
            >
              Application Name *
            </label>
            <input
              id="app-name-input"
              type="text"
              required
              maxLength={150}
              disabled={generating}
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g., Veterinary Clinic Suite"
              className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
            />
          </div>

          <div>
            <label
              htmlFor="app-category-input"
              className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300"
            >
              Category (optional)
            </label>
            <input
              id="app-category-input"
              type="text"
              maxLength={80}
              disabled={generating}
              value={category}
              onChange={(e) => setCategory(e.target.value)}
              placeholder="e.g., Healthcare"
              className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
            />
          </div>

          <div>
            <label
              htmlFor="app-description-input"
              className="mb-1 block text-xs font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300"
            >
              Description / Prompt *
            </label>
            <textarea
              id="app-description-input"
              rows={4}
              required
              disabled={generating}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Describe the 10-page application you want Gemini to generate..."
              className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100"
            />
          </div>

          {generating && (
            <p className="text-xs font-medium text-indigo-600 dark:text-indigo-400">
              Generating 10-page application with Gemini and saving to PostgreSQL... This may take several seconds.
            </p>
          )}

          <div className="flex justify-end gap-2 pt-2">
            <button
              type="button"
              onClick={onClose}
              disabled={generating}
              className="rounded-lg border border-slate-300 px-4 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 disabled:opacity-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={generating}
              className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-indigo-700 disabled:bg-indigo-400"
            >
              {generating ? 'Generating...' : 'Generate Application'}
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
