export default function CacheStatsCards({ stats }) {
  if (!stats) {
    return null;
  }

  const cards = [
    { label: 'Hits', value: stats.hits, tone: 'text-emerald-700 bg-emerald-50 border-emerald-200' },
    { label: 'Misses', value: stats.misses, tone: 'text-amber-700 bg-amber-50 border-amber-200' },
    { label: 'Hit Ratio', value: `${stats.hitRatio}%`, tone: 'text-indigo-700 bg-indigo-50 border-indigo-200' },
    { label: 'Evictions', value: stats.evictions, tone: 'text-rose-700 bg-rose-50 border-rose-200' },
  ];

  return (
    <div className="space-y-2.5">
      <div className="grid grid-cols-2 gap-2">
        {cards.map((card) => (
          <div key={card.label} className={`rounded-lg border px-3 py-2 ${card.tone}`}>
            <div className="text-xs font-medium opacity-80">{card.label}</div>
            <div className="mt-0.5 text-lg font-bold">{card.value}</div>
          </div>
        ))}
      </div>

      <div className="rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 text-xs text-slate-600 space-y-1">
        <div className="flex justify-between">
          <span>Size / Capacity</span>
          <span className="font-semibold text-slate-900">
            {stats.currentSize} / {stats.capacity}
          </span>
        </div>
        <div className="flex justify-between">
          <span>Total Requests</span>
          <span className="font-semibold text-slate-900">{stats.totalRequests}</span>
        </div>
        <div className="flex justify-between">
          <span>Last Evicted</span>
          <span className="font-semibold text-slate-900 truncate max-w-[140px]">
            {stats.lastEvictedPage || 'None'}
          </span>
        </div>
      </div>
    </div>
  );
}
