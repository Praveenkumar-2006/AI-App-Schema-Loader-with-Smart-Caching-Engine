export default function PageSidebar({ pages, selectedPageId, onSelectPage, disabled }) {
  return (
    <aside className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm transition-colors dark:border-slate-800 dark:bg-slate-900">
      <div className="mb-3 flex items-center justify-between">
        <h2 className="text-sm font-semibold uppercase tracking-wide text-slate-600 dark:text-slate-300">
          Pages
        </h2>
        <span className="rounded-full bg-slate-100 px-2 py-0.5 text-xs font-medium text-slate-600 dark:bg-slate-800 dark:text-slate-300">
          {pages.length}
        </span>
      </div>

      {pages.length === 0 ? (
        <p className="text-sm text-slate-500 dark:text-slate-400">
          Generate a blueprint to list its 10 pages.
        </p>
      ) : (
        <nav aria-label="Application pages" className="space-y-1">
          {pages.map((page, index) => {
            const active = page.pageId === selectedPageId;
            return (
              <button
                key={page.pageId}
                type="button"
                disabled={disabled}
                onClick={() => onSelectPage(page.pageId)}
                className={`flex w-full items-center justify-between rounded-lg px-3 py-2 text-left text-sm transition ${
                  active
                    ? 'bg-indigo-600 font-medium text-white shadow-sm'
                    : 'text-slate-700 hover:bg-slate-100 dark:text-slate-200 dark:hover:bg-slate-800'
                } disabled:cursor-wait`}
              >
                <span className="truncate">
                  {index + 1}. {page.pageName}
                </span>
                <span
                  className={`ml-2 text-xs ${
                    active ? 'text-indigo-100' : 'text-slate-400 dark:text-slate-500'
                  }`}
                >
                  {page.pageId}
                </span>
              </button>
            );
          })}
        </nav>
      )}
    </aside>
  );
}
