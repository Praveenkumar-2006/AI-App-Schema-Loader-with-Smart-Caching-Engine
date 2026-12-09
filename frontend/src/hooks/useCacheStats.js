import { useCallback, useEffect, useState } from 'react';
import { getCachePages, getCacheStats, resizeCacheCapacity } from '../services/cacheService.js';

export function useCacheStats() {
  const [stats, setStats] = useState(null);
  const [cachedPages, setCachedPages] = useState([]);
  const [cacheError, setCacheError] = useState('');
  const [resizing, setResizing] = useState(false);

  const refreshCache = useCallback(async () => {
    try {
      const [statsRes, pagesRes] = await Promise.all([getCacheStats(), getCachePages()]);
      setStats(statsRes);
      setCachedPages(pagesRes?.pages || []);
      setCacheError('');
    } catch (err) {
      setCacheError(err.message || 'Failed to load cache state');
    }
  }, []);

  const updateCapacity = useCallback(async (capacity) => {
    setResizing(true);
    setCacheError('');
    try {
      const updatedStats = await resizeCacheCapacity(capacity);
      setStats(updatedStats);
      const pagesRes = await getCachePages();
      setCachedPages(pagesRes?.pages || []);
      return true;
    } catch (err) {
      setCacheError(err.message || 'Failed to update cache capacity');
      return false;
    } finally {
      setResizing(false);
    }
  }, []);

  useEffect(() => {
    refreshCache();
  }, [refreshCache]);

  return {
    stats,
    cachedPages,
    cacheError,
    resizing,
    refreshCache,
    updateCapacity,
  };
}
