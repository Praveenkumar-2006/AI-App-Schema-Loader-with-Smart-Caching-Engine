export default function CachePageList({ pages }) {
  return (
    <div>
      <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-slate-500">
        Cached Pages (MRU → LRU)
      </h3>

      {!pages || pages.length === 0 ? (
        <p className="rounded-lg border border-dashed border-slate-200 px-3 py-3 text-xs text-slate-500">
          Cache is currently empty.
        </p>
      ) : (
        <ul className="space-y-1.5">
          {pages.map((entry) => {
            const badgeClass =
              entry.position === 'MRU'
                ? 'bg-emerald-100 text-emerald-800'
                : entry.position === 'LRU'
                  ? 'bg-rose-100 text-rose-800'
                  : 'bg-slate-100 text-slate-700';

            return (
              <li
                key={entry.pageId}
                className="flex items-center justify-between rounded-lg border border-slate-200 bg-white px-3 py-2 text-xs"
              >
                <div className="min-w-0">
                  <div className="truncate font-medium text-slate-900">{entry.pageName}</div>
                  <div className="truncate font-mono text-[11px] text-slate-400">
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
