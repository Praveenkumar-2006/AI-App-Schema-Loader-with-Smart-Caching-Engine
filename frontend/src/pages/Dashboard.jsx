import { useEffect, useState } from 'react';
import PromptInput from '../components/PromptInput.jsx';
import PageSidebar from '../components/PageSidebar.jsx';
import PageViewer from '../components/PageViewer.jsx';
import PageEditor from '../components/PageEditor.jsx';
import CacheInspector from '../components/CacheInspector.jsx';
import { useBlueprint } from '../hooks/useBlueprint.js';
import { usePages } from '../hooks/usePages.js';
import { useCacheStats } from '../hooks/useCacheStats.js';
import { useTheme } from '../hooks/useTheme.js';
import { updatePage } from '../services/pageService.js';

export default function Dashboard() {
  const { isDark, toggleTheme } = useTheme();
  const { blueprint, generating, error, clearError, generate } = useBlueprint();
  const {
    pages,
    selectedPageId,
    selectedPage,
    loadingPage,
    pageError,
    lastElapsedMs,
    loadPages,
    selectPage,
    resetSelection,
  } = usePages();
  const {
    stats,
    cachedPages,
    cacheError,
    refreshCache,
  } = useCacheStats();

  const [editing, setEditing] = useState(false);
  const [savingPage, setSavingPage] = useState(false);
  const [saveError, setSaveError] = useState('');
  const [saveMessage, setSaveMessage] = useState('');

  useEffect(() => {
    loadPages();
  }, [loadPages]);

  const handleGenerate = async (prompt) => {
    const created = await generate(prompt);
    if (created) {
      setEditing(false);
      setSaveMessage('');
      resetSelection();
      await Promise.all([loadPages(), refreshCache()]);
    }
  };

  const handleSelectPage = async (pageId) => {
    setEditing(false);
    setSaveError('');
    setSaveMessage('');
    await selectPage(pageId);
    await refreshCache();
  };

  const handleSavePage = async (pageId, payload) => {
    setSavingPage(true);
    setSaveError('');
    setSaveMessage('');
    try {
      await updatePage(pageId, payload);
      setEditing(false);
      await loadPages();
      await selectPage(pageId);
      await refreshCache();
      setSaveMessage('Page updated, persisted to JSON, and cache entry invalidated.');
    } catch (err) {
      setSaveError(err.message || 'Failed to save page changes');
    } finally {
      setSavingPage(false);
    }
  };

  return (
    <div className="mx-auto max-w-7xl space-y-6 p-6">
      <PromptInput
        onGenerate={handleGenerate}
        loading={generating}
        error={error}
        onClearError={clearError}
        isDark={isDark}
        onToggleTheme={toggleTheme}
      />

      {blueprint && (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-slate-200 bg-white px-5 py-3 shadow-sm transition-colors dark:border-slate-800 dark:bg-slate-900">
          <div>
            <span className="text-sm font-semibold text-slate-900 dark:text-slate-100">{blueprint.appName}</span>
            <span className="mx-2 text-slate-300 dark:text-slate-700">|</span>
            <span className="text-sm text-slate-600 dark:text-slate-300">{blueprint.description}</span>
          </div>
          <span className="rounded-full bg-indigo-50 px-3 py-1 text-xs font-medium text-indigo-700 dark:bg-indigo-950 dark:text-indigo-300">
            {pages.length} pages loaded
          </span>
        </div>
      )}

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <div className="lg:col-span-3">
          <PageSidebar
            pages={pages}
            selectedPageId={selectedPageId}
            onSelectPage={handleSelectPage}
            disabled={loadingPage || savingPage}
          />
        </div>
        <div className="lg:col-span-6">
          {editing && selectedPage ? (
            <PageEditor
              key={selectedPage.pageId}
              page={selectedPage}
              onSave={handleSavePage}
              onCancel={() => {
                setEditing(false);
                setSaveError('');
              }}
              saving={savingPage}
              error={saveError}
            />
          ) : (
            <PageViewer
              page={selectedPage}
              loading={loadingPage}
              error={pageError}
              elapsedMs={lastElapsedMs}
              onEdit={selectedPage ? () => setEditing(true) : null}
              saveMessage={saveMessage}
            />
          )}
        </div>
        <div className="lg:col-span-3">
          <CacheInspector
            stats={stats}
            cachedPages={cachedPages}
            error={cacheError}
          />
        </div>
      </div>
    </div>
  );
}
