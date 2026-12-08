import CacheStatsCards from './CacheStatsCards.jsx';
import CachePageList from './CachePageList.jsx';
import ErrorMessage from './ErrorMessage.jsx';

export default function CacheInspector({ stats, cachedPages, error }) {
  return (
    <aside className="space-y-4 rounded-xl border border-slate-200 bg-white p-4 shadow-sm transition-colors dark:border-slate-800 dark:bg-slate-900">
      <div className="flex items-center justify-between">
        <h2 className="text-sm font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300">
          Cache Inspector
        </h2>
        <span className="rounded-full bg-slate-100 px-2 py-0.5 text-[11px] font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300">
          LRU
        </span>
      </div>

      {error && <ErrorMessage message={error} />}

      <CacheStatsCards stats={stats} />
      <CachePageList pages={cachedPages} />
    </aside>
  );
}
