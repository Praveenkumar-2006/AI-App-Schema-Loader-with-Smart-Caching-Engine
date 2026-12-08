import { useState } from 'react';
import LoadingSpinner from './LoadingSpinner.jsx';
import ErrorMessage from './ErrorMessage.jsx';
import ThemeToggle from './ThemeToggle.jsx';

const EXAMPLE_PROMPT =
  'Generate a 10-page Hospital Management System. Include Patients, Doctors, Appointments, Billing, Departments, Staff, Pharmacy, Lab Reports, Admissions, and Dashboard. Give each page field definitions and realistic sample records. Return JSON matching the required schema.';

export default function PromptInput({
  onGenerate,
  loading,
  error,
  onClearError,
  isDark,
  onToggleTheme,
}) {
  const [prompt, setPrompt] = useState(EXAMPLE_PROMPT);

  const handleSubmit = async (e) => {
    e.preventDefault();
    if (!prompt.trim() || loading) {
      return;
    }
    await onGenerate(prompt.trim());
  };

  return (
    <section className="rounded-xl border border-slate-200 bg-white p-5 shadow-sm transition-colors dark:border-slate-800 dark:bg-slate-900">
      <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
        <div>
          <h1 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
            AI App Schema Loader with Smart Caching Engine
          </h1>
          <p className="text-sm text-slate-500 dark:text-slate-400">
            Describe an application in plain English to generate a validated 10-page JSON blueprint.
          </p>
        </div>

        <ThemeToggle isDark={isDark} onToggle={onToggleTheme} />
      </div>

      <form onSubmit={handleSubmit} className="space-y-3">
        <textarea
          rows={3}
          value={prompt}
          onChange={(e) => setPrompt(e.target.value)}
          placeholder="Describe the 10-page application you want to generate..."
          className="w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:placeholder-slate-400 dark:focus:ring-indigo-900"
          disabled={loading}
        />

        <div className="flex flex-wrap items-center gap-3">
          <button
            type="submit"
            disabled={loading || !prompt.trim()}
            className="inline-flex items-center rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-indigo-700 disabled:cursor-not-allowed disabled:bg-indigo-300 dark:disabled:bg-indigo-900"
          >
            {loading ? 'Generating...' : 'Generate Blueprint'}
          </button>

          {loading && <LoadingSpinner label="Calling Gemini and validating 10-page blueprint..." />}
        </div>
      </form>

      {error && (
        <div className="mt-3">
          <ErrorMessage message={error} onDismiss={onClearError} />
        </div>
      )}
    </section>
  );
}
