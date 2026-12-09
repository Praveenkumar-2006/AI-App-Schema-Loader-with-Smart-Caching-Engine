export default function CachePageList({ pages }) {
  return (
    <div>
      <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500 dark:text-slate-400">
        Cached Pages (MRU → LRU)
      </h3>

      {!pages || pages.length === 0 ? (
        <p className="rounded-lg border border-dashed border-slate-200 px-3 py-3 text-xs text-slate-500 dark:border-slate-700 dark:text-slate-400">
          Cache is currently empty.
        </p>
      ) : (
        <ul className="space-y-1.5" data-testid="cache-page-list">
          {pages.map((entry) => {
            const badgeClass =
              entry.position === 'MRU'
                ? 'bg-emerald-100 text-emerald-800 dark:bg-emerald-950 dark:text-emerald-300'
                : entry.position === 'LRU'
                  ? 'bg-rose-100 text-rose-800 dark:bg-rose-950 dark:text-rose-300'
                  : 'bg-slate-100 text-slate-700 dark:bg-slate-800 dark:text-slate-300';

            const label = entry.applicationName
              ? `${entry.applicationName} / ${entry.pageName}`
              : entry.pageName;

            return (
              <li
                key={entry.pageId}
                className="flex items-center justify-between rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs dark:border-slate-700 dark:bg-slate-800/70"
              >
                <div className="min-w-0">
                  <div className="truncate font-medium text-slate-900 dark:text-slate-100" title={label}>
                    {label}
                  </div>
                  <div className="truncate font-mono text-[11px] text-slate-400 dark:text-slate-500">
                    {entry.pageId}
                  </div>
                </div>
                <span className={`ml-2 shrink-0 rounded px-2 py-0.5 font-semibold ${badgeClass}`}>
                  {entry.position}
                </span>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
