import { useCallback, useState } from 'react';
import { getPageById, getPages } from '../services/pageService.js';

export function usePages() {
  const [pages, setPages] = useState([]);
  const [selectedPageId, setSelectedPageId] = useState(null);
  const [selectedPage, setSelectedPage] = useState(null);
  const [loadingPage, setLoadingPage] = useState(false);
  const [pageError, setPageError] = useState('');
  const [lastElapsedMs, setLastElapsedMs] = useState(null);

  const loadPages = useCallback(async () => {
    try {
      const list = await getPages();
      setPages(list || []);
      return list || [];
    } catch (err) {
      if (err.status === 404) {
        setPages([]);
        return [];
      }
      setPageError(err.message || 'Failed to load page list');
      return [];
    }
  }, []);

  const selectPage = useCallback(async (pageId) => {
    setSelectedPageId(pageId);
    setLoadingPage(true);
    setPageError('');
    const start = performance.now();
    try {
      const page = await getPageById(pageId);
      setLastElapsedMs(performance.now() - start);
      setSelectedPage(page);
      return page;
    } catch (err) {
      setLastElapsedMs(performance.now() - start);
      setSelectedPage(null);
      if (err.status === 404) {
        setPageError(`Page "${pageId}" was not found (404).`);
      } else {
        setPageError(err.message || 'Network error while fetching page.');
      }
      return null;
    } finally {
      setLoadingPage(false);
    }
  }, []);

  const resetSelection = useCallback(() => {
    setSelectedPageId(null);
    setSelectedPage(null);
    setPageError('');
    setLastElapsedMs(null);
  }, []);

  return {
    pages,
    setPages,
    selectedPageId,
    selectedPage,
    loadingPage,
    pageError,
    lastElapsedMs,
    loadPages,
    selectPage,
    resetSelection,
  };
}
