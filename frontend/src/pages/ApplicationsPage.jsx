import { useCallback, useEffect, useState } from 'react';
import { listApplications } from '../services/applicationService.js';
import CreateApplicationModal from '../components/CreateApplicationModal.jsx';
import CacheInspector from '../components/CacheInspector.jsx';
import ErrorMessage from '../components/ErrorMessage.jsx';
import LoadingSpinner from '../components/LoadingSpinner.jsx';

export default function ApplicationsPage({
  onOpenApp,
  cacheState,
}) {
  const [applications, setApplications] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [modalOpen, setModalOpen] = useState(false);

  const loadApplications = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const data = await listApplications();
      setApplications(data || []);
    } catch (err) {
      setError(err.message || 'Failed to load applications');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    loadApplications();
  }, [loadApplications]);

  const handleCreated = async (newAppId) => {
    setModalOpen(false);
    await loadApplications();
    onOpenApp(newAppId);
  };

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
      <div className="space-y-4 lg:col-span-8">
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white px-5 py-4 shadow-sm dark:border-slate-800 dark:bg-slate-900">
          <div>
            <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
              My Applications
            </h2>
            <p className="text-xs text-slate-500 dark:text-slate-400">
              Select an application to browse its 10 schemas, edit fields, or inspect version history.
            </p>
          </div>
          <button
            type="button"
            data-testid="create-app-btn"
            onClick={() => setModalOpen(true)}
            className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white transition hover:bg-indigo-700"
          >
            + Create Application
          </button>
        </div>

        {loading ? (
          <div className="flex min-h-[240px] items-center justify-center rounded-xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
            <LoadingSpinner label="Loading applications..." />
          </div>
        ) : error ? (
          <div className="space-y-3 rounded-xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
            <ErrorMessage message={error} />
            <button
              type="button"
              onClick={loadApplications}
              className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
            >
              Retry
            </button>
          </div>
        ) : applications.length === 0 ? (
          <div className="rounded-xl border border-dashed border-slate-300 bg-white p-8 text-center dark:border-slate-700 dark:bg-slate-900">
            <h3 className="text-base font-medium text-slate-800 dark:text-slate-200">
              No Applications Yet
            </h3>
            <p className="mt-1 text-sm text-slate-500 dark:text-slate-400">
              Create your first 10-page application using Gemini AI.
            </p>
          </div>
        ) : (
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2" data-testid="applications-grid">
            {applications.map((app) => (
              <article
                key={app.id}
                data-testid={`app-card-${app.id}`}
                className="flex flex-col justify-between rounded-xl border border-slate-200 bg-white p-5 shadow-sm transition hover:border-indigo-300 dark:border-slate-800 dark:bg-slate-900 dark:hover:border-indigo-700"
              >
                <div className="space-y-2">
                  <div className="flex items-start justify-between gap-2">
                    <h3 className="text-base font-semibold text-slate-900 dark:text-slate-100">
                      {app.name}
                    </h3>
                    {app.category && (
                      <span className="shrink-0 rounded-full bg-indigo-50 px-2.5 py-0.5 text-xs font-medium text-indigo-700 dark:bg-indigo-950 dark:text-indigo-300">
                        {app.category}
                      </span>
                    )}
                  </div>
                  <p className="line-clamp-3 text-sm text-slate-600 dark:text-slate-300">
                    {app.description || 'No description provided.'}
                  </p>
                </div>

                <div className="mt-4 flex items-center justify-between border-t border-slate-100 pt-3 text-xs text-slate-500 dark:border-slate-800 dark:text-slate-400">
                  <div>
                    <span className="font-medium text-slate-700 dark:text-slate-200">
                      {app.pageCount} pages
                    </span>
                    {app.lastUpdated && (
                      <span className="ml-2">
                        · {new Date(app.lastUpdated).toLocaleDateString()}
                      </span>
                    )}
                  </div>
                  <button
                    type="button"
                    data-testid={`open-app-${app.name}`}
                    onClick={() => onOpenApp(app.id)}
                    className="rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white transition hover:bg-indigo-700"
                  >
                    Open
                  </button>
                </div>
              </article>
            ))}
          </div>
        )}
      </div>

      <div className="lg:col-span-4">
        <CacheInspector
          stats={cacheState.stats}
          cachedPages={cacheState.cachedPages}
          error={cacheState.cacheError}
          onResizeCapacity={cacheState.updateCapacity}
          resizing={cacheState.resizing}
        />
      </div>

      <CreateApplicationModal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        onCreated={handleCreated}
      />
    </div>
  );
}
