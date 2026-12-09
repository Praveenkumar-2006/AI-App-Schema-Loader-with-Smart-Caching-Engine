import { useEffect, useState } from 'react';
import CacheStatsCards from './CacheStatsCards.jsx';
import CachePageList from './CachePageList.jsx';
import ErrorMessage from './ErrorMessage.jsx';

export default function CacheInspector({
  stats,
  cachedPages,
  error,
  onResizeCapacity,
  resizing,
}) {
  const maxCapacity = stats?.maxCapacity ?? 100;
  const [capacityInput, setCapacityInput] = useState(String(stats?.capacity ?? 4));
  const [localError, setLocalError] = useState('');

  useEffect(() => {
    if (stats?.capacity != null) {
      setCapacityInput(String(stats.capacity));
    }
  }, [stats?.capacity]);

  const handleCapacitySubmit = async (e) => {
    e.preventDefault();
    setLocalError('');
    const parsed = Number(capacityInput);
    if (!Number.isInteger(parsed) || parsed < 1 || parsed > maxCapacity) {
      setLocalError(`Capacity must be an integer between 1 and ${maxCapacity}`);
      return;
    }
    if (onResizeCapacity) {
      await onResizeCapacity(parsed);
    }
  };

  return (
    <aside className="space-y-4 rounded-xl border border-slate-200 bg-white p-4 shadow-sm transition-colors dark:border-slate-800 dark:bg-slate-900">
      <div className="flex items-start justify-between gap-2">
        <div>
          <h2 className="text-sm font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300">
            Cache Inspector
          </h2>
          <p className="text-[11px] text-slate-500 dark:text-slate-400">
            Shared global LRU cache across all applications
          </p>
        </div>
        <span className="rounded-full bg-indigo-50 px-2 py-0.5 text-[11px] font-medium text-indigo-700 dark:bg-indigo-950 dark:text-indigo-300">
          Global
        </span>
      </div>

      {(localError || error) && <ErrorMessage message={localError || error} />}

      <CacheStatsCards stats={stats} />

      {onResizeCapacity && (
        <form onSubmit={handleCapacitySubmit} className="space-y-1.5 rounded-lg border border-slate-200 bg-slate-50 p-3 dark:border-slate-800 dark:bg-slate-800/40">
          <label
            htmlFor="cache-capacity-input"
            className="block text-xs font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300"
          >
            Cache Capacity (1–{maxCapacity})
          </label>
          <div className="flex items-center gap-2">
            <input
              id="cache-capacity-input"
              data-testid="cache-capacity-input"
              type="number"
              min={1}
              max={maxCapacity}
              value={capacityInput}
              onChange={(e) => setCapacityInput(e.target.value)}
              disabled={resizing}
              className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-sm text-slate-900 focus:border-indigo-500 focus:outline-none focus:ring-2 focus:ring-indigo-200 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
            />
            <button
              type="submit"
              data-testid="cache-capacity-apply"
              disabled={resizing}
              className="shrink-0 rounded-lg bg-indigo-600 px-3 py-1.5 text-xs font-semibold text-white transition hover:bg-indigo-700 disabled:bg-indigo-300"
            >
              {resizing ? 'Applying...' : 'Apply'}
            </button>
          </div>
        </form>
      )}

      <CachePageList pages={cachedPages} />
    </aside>
  );
}
