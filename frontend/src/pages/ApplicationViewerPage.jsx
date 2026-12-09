import { useCallback, useEffect, useState } from 'react';
import { getApplication, listApplicationSchemas } from '../services/applicationService.js';
import { getSchema, restoreSchemaVersion, updateSchema } from '../services/schemaService.js';
import PageSidebar from '../components/PageSidebar.jsx';
import PageViewer from '../components/PageViewer.jsx';
import PageEditor from '../components/PageEditor.jsx';
import VersionHistoryPanel from '../components/VersionHistoryPanel.jsx';
import CacheInspector from '../components/CacheInspector.jsx';
import ErrorMessage from '../components/ErrorMessage.jsx';
import LoadingSpinner from '../components/LoadingSpinner.jsx';

export default function ApplicationViewerPage({
  applicationId,
  onBack,
  cacheState,
}) {
  const [app, setApp] = useState(null);
  const [pages, setPages] = useState([]);
  const [loadingApp, setLoadingApp] = useState(true);
  const [appError, setAppError] = useState('');

  const [selectedPageId, setSelectedPageId] = useState(null);
  const [selectedPage, setSelectedPage] = useState(null);
  const [cacheMeta, setCacheMeta] = useState(null);
  const [loadingPage, setLoadingPage] = useState(false);
  const [pageError, setPageError] = useState('');

  const [editing, setEditing] = useState(false);
  const [savingPage, setSavingPage] = useState(false);
  const [saveError, setSaveError] = useState('');
  const [conflictDetected, setConflictDetected] = useState(false);
  const [saveMessage, setSaveMessage] = useState('');

  const [showHistory, setShowHistory] = useState(false);
  const [historyRefreshToken, setHistoryRefreshToken] = useState(0);
  const [redoVersion, setRedoVersion] = useState(null);
  const [restoring, setRestoring] = useState(false);
  const [restoreError, setRestoreError] = useState('');
  const [restoreConflict, setRestoreConflict] = useState(false);

  const loadAppAndSummaries = useCallback(async () => {
    setLoadingApp(true);
    setAppError('');
    try {
      const [appData, summaries] = await Promise.all([
        getApplication(applicationId),
        listApplicationSchemas(applicationId),
      ]);
      setApp(appData);
      setPages(summaries || []);
    } catch (err) {
      setAppError(err.message || 'Failed to load application');
    } finally {
      setLoadingApp(false);
    }
  }, [applicationId]);

  useEffect(() => {
    setSelectedPageId(null);
    setSelectedPage(null);
    setCacheMeta(null);
    setEditing(false);
    setShowHistory(false);
    setRedoVersion(null);
    setRestoreError('');
    setRestoreConflict(false);
    loadAppAndSummaries();
  }, [loadAppAndSummaries]);

  const loadSelectedPage = useCallback(async (pageId) => {
    setSelectedPageId(pageId);
    setLoadingPage(true);
    setPageError('');
    try {
      const result = await getSchema(pageId);
      setSelectedPage(result.page);
      setCacheMeta({
        cacheStatus: result.cacheStatus,
        dbMillis: result.dbMillis,
        simulatedDelayMillis: result.simulatedDelayMillis,
      });
    } catch (err) {
      setSelectedPage(null);
      setCacheMeta(null);
      setPageError(err.message || 'Failed to load page schema');
    } finally {
      setLoadingPage(false);
      await cacheState.refreshCache();
    }
  }, [cacheState]);

  const handleSelectPage = async (pageId) => {
    setEditing(false);
    setSaveError('');
    setConflictDetected(false);
    setSaveMessage('');
    setRedoVersion(null);
    setRestoreError('');
    setRestoreConflict(false);
    await loadSelectedPage(pageId);
  };

  const handleSavePage = async (pageId, payload) => {
    setSavingPage(true);
    setSaveError('');
    setConflictDetected(false);
    setSaveMessage('');
    try {
      await updateSchema(pageId, payload);
      setEditing(false);
      setRedoVersion(null);
      setRestoreError('');
      setRestoreConflict(false);
      const summaries = await listApplicationSchemas(applicationId);
      setPages(summaries || []);
      await loadSelectedPage(pageId);
      setHistoryRefreshToken((n) => n + 1);
      setSaveMessage('Page updated in PostgreSQL and cache entry invalidated.');
    } catch (err) {
      if (err.status === 409) {
        setConflictDetected(true);
      }
      setSaveError(err.message || 'Failed to save page changes');
    } finally {
      setSavingPage(false);
    }
  };

  const performRestore = async (targetVersion, isRedo = false) => {
    if (!selectedPage) {
      return;
    }
    setRestoring(true);
    setRestoreError('');
    setRestoreConflict(false);
    setSaveMessage('');
    try {
      const res = await restoreSchemaVersion(selectedPage.id, targetVersion, {
        version: selectedPage.version,
      });
      setRedoVersion(isRedo ? null : res.previousVersion);
      const summaries = await listApplicationSchemas(applicationId);
      setPages(summaries || []);
      await loadSelectedPage(selectedPage.id);
      setHistoryRefreshToken((n) => n + 1);
      setSaveMessage(`Restored version v${res.restoredFromVersion} as new version v${res.version}.`);
    } catch (err) {
      if (err.status === 409) {
        setRestoreConflict(true);
        setRestoreError(
          err.message || 'This page changed elsewhere or the restored name collides with another page. Reload to get the latest version.'
        );
      } else {
        setRestoreError(err.message || 'Failed to restore version');
      }
    } finally {
      setRestoring(false);
    }
  };

  const handleReloadAfterConflict = async () => {
    if (!selectedPageId) {
      return;
    }
    setConflictDetected(false);
    setSaveError('');
    setRestoreConflict(false);
    setRestoreError('');
    setRedoVersion(null);
    setEditing(false);
    await loadSelectedPage(selectedPageId);
  };

  if (loadingApp) {
    return (
      <div className="flex min-h-[300px] items-center justify-center rounded-xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
        <LoadingSpinner label="Loading application..." />
      </div>
    );
  }

  if (appError) {
    return (
      <div className="space-y-4 rounded-xl border border-slate-200 bg-white p-6 dark:border-slate-800 dark:bg-slate-900">
        <ErrorMessage message={appError} />
        <button
          type="button"
          onClick={onBack}
          className="rounded-lg border border-slate-300 px-3 py-1.5 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200"
        >
          ← Back to My Applications
        </button>
      </div>
    );
  }

  return (
    <div className="space-y-6">
      {app && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white px-5 py-4 shadow-sm dark:border-slate-800 dark:bg-slate-900">
          <div className="space-y-0.5">
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                data-testid="back-to-apps-btn"
                onClick={onBack}
                className="rounded-lg border border-slate-300 px-2.5 py-1 text-xs font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
              >
                ← My Applications
              </button>
              <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">
                {app.name}
              </h2>
              {app.category && (
                <span className="rounded-full bg-indigo-50 px-2.5 py-0.5 text-xs font-medium text-indigo-700 dark:bg-indigo-950 dark:text-indigo-300">
                  {app.category}
                </span>
              )}
            </div>
            {app.description && (
              <p className="text-sm text-slate-600 dark:text-slate-300">{app.description}</p>
            )}
          </div>
          <span className="rounded-full bg-indigo-50 px-3 py-1 text-xs font-medium text-indigo-700 dark:bg-indigo-950 dark:text-indigo-300">
            {pages.length} pages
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

        <div className="space-y-6 lg:col-span-6">
          {editing && selectedPage ? (
            <PageEditor
              key={`${selectedPage.id}-${selectedPage.version}`}
              page={selectedPage}
              onSave={handleSavePage}
              onCancel={() => {
                setEditing(false);
                setSaveError('');
                setConflictDetected(false);
              }}
              onReload={handleReloadAfterConflict}
              saving={savingPage}
              error={saveError}
              conflictDetected={conflictDetected}
            />
          ) : (
            <PageViewer
              page={selectedPage}
              cacheMeta={cacheMeta}
              loading={loadingPage}
              error={pageError}
              onEdit={selectedPage ? () => setEditing(true) : null}
              onUndo={selectedPage ? () => performRestore(selectedPage.version - 1, false) : null}
              onRedo={selectedPage ? () => performRestore(redoVersion, true) : null}
              canUndo={Boolean(selectedPage && selectedPage.version > 1)}
              canRedo={redoVersion != null}
              restoring={restoring}
              restoreError={restoreError}
              restoreConflict={restoreConflict}
              onReloadPage={handleReloadAfterConflict}
              onToggleHistory={selectedPage ? () => setShowHistory((v) => !v) : null}
              showHistory={showHistory}
              saveMessage={saveMessage}
            />
          )}

          {showHistory && selectedPage && (
            <VersionHistoryPanel
              schemaId={selectedPage.id}
              currentPage={selectedPage}
              refreshToken={historyRefreshToken}
              onRestoreVersion={(targetVersion) => performRestore(targetVersion, false)}
              restoring={restoring}
            />
          )}
        </div>

        <div className="lg:col-span-3">
          <CacheInspector
            stats={cacheState.stats}
            cachedPages={cacheState.cachedPages}
            error={cacheState.cacheError}
            onResizeCapacity={cacheState.updateCapacity}
            resizing={cacheState.resizing}
          />
        </div>
      </div>
    </div>
  );
}
