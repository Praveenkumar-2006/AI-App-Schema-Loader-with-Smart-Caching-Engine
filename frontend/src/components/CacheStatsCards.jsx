export default function CacheStatsCards({ stats }) {
  if (!stats) {
    return null;
  }

  const cards = [
    {
      label: 'Hits',
      value: stats.hits,
      testId: 'cache-hits',
      tone: 'text-emerald-700 bg-emerald-50 border-emerald-200 dark:text-emerald-300 dark:bg-emerald-950/60 dark:border-emerald-800',
    },
    {
      label: 'Misses',
      value: stats.misses,
      testId: 'cache-misses',
      tone: 'text-amber-700 bg-amber-50 border-amber-200 dark:text-amber-300 dark:bg-amber-950/60 dark:border-amber-800',
    },
    {
      label: 'Hit Ratio',
      value: `${stats.hitRatio}%`,
      testId: 'cache-hit-ratio',
      tone: 'text-indigo-700 bg-indigo-50 border-indigo-200 dark:text-indigo-300 dark:bg-indigo-950/60 dark:border-indigo-800',
    },
    {
      label: 'Evictions',
      value: stats.evictions,
      testId: 'cache-evictions',
      tone: 'text-rose-700 bg-rose-50 border-rose-200 dark:text-rose-300 dark:bg-rose-950/60 dark:border-rose-800',
    },
  ];

  return (
    <div className="space-y-2.5">
      <div className="grid grid-cols-2 gap-2">
        {cards.map((card) => (
          <div key={card.label} className={`rounded-lg border px-3 py-2 ${card.tone}`}>
            <div className="text-xs font-medium opacity-80">{card.label}</div>
            <div className="mt-0.5 text-lg font-bold" data-testid={card.testId}>
              {card.value}
            </div>
          </div>
        ))}
      </div>

      <div className="space-y-1 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs text-slate-600 dark:border-slate-800 dark:bg-slate-800/60 dark:text-slate-300">
        <div className="flex justify-between">
          <span>Size / Capacity</span>
          <span className="font-semibold text-slate-900 dark:text-slate-100" data-testid="cache-size-capacity">
            {stats.currentSize} / {stats.capacity}
          </span>
        </div>
        <div className="flex justify-between">
          <span>Total Requests</span>
          <span className="font-semibold text-slate-900 dark:text-slate-100">{stats.totalRequests}</span>
        </div>
        <div className="flex justify-between">
          <span>Last Evicted</span>
          <span
            className="max-w-[150px] truncate font-semibold text-slate-900 dark:text-slate-100"
            title={stats.lastEvictedPage || 'None'}
            data-testid="cache-last-evicted"
          >
            {stats.lastEvictedPage || 'None'}
          </span>
        </div>
      </div>
    </div>
  );
}
