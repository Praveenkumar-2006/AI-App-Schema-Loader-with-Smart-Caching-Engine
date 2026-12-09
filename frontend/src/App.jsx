import { useEffect, useState } from 'react';
import ApplicationsPage from './pages/ApplicationsPage.jsx';
import ApplicationViewerPage from './pages/ApplicationViewerPage.jsx';
import ThemeToggle from './components/ThemeToggle.jsx';
import { useTheme } from './hooks/useTheme.js';
import { useCacheStats } from './hooks/useCacheStats.js';

function parseHashRoute() {
  const hash = window.location.hash || '#/';
  const match = hash.match(/^#\/apps\/([0-9a-fA-F-]+)$/);
  if (match) {
    return { view: 'app', applicationId: match[1] };
  }
  return { view: 'list', applicationId: null };
}

export default function App() {
  const { isDark, toggleTheme } = useTheme();
  const cacheState = useCacheStats();
  const [route, setRoute] = useState(parseHashRoute);

  useEffect(() => {
    const onHashChange = () => setRoute(parseHashRoute());
    window.addEventListener('hashchange', onHashChange);
    return () => window.removeEventListener('hashchange', onHashChange);
  }, []);

  const navigateToApp = (appId) => {
    window.location.hash = `#/apps/${appId}`;
  };

  const navigateHome = () => {
    window.location.hash = '#/';
  };

  return (
    <div className="mx-auto max-w-7xl space-y-6 p-6">
      <header className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white px-5 py-4 shadow-sm transition-colors dark:border-slate-800 dark:bg-slate-900">
        <div>
          <button
            type="button"
            onClick={navigateHome}
            className="text-left text-xl font-bold tracking-tight text-slate-900 hover:text-indigo-600 dark:text-slate-100 dark:hover:text-indigo-400"
          >
            AI App Schema Loader
          </button>
          <p className="text-xs text-slate-500 dark:text-slate-400">
            PostgreSQL Multi-App Schema Engine · Global LRU Cache
          </p>
        </div>
        <ThemeToggle isDark={isDark} onToggle={toggleTheme} />
      </header>

      {route.view === 'app' && route.applicationId ? (
        <ApplicationViewerPage
          applicationId={route.applicationId}
          onBack={navigateHome}
          cacheState={cacheState}
        />
      ) : (
        <ApplicationsPage
          onOpenApp={navigateToApp}
          cacheState={cacheState}
        />
      )}
    </div>
  );
}
