import { useCallback, useEffect, useState } from 'react';
import { getCachePages, getCacheStats } from '../services/cacheService.js';

export function useCacheStats() {
  const [stats, setStats] = useState(null);
  const [cachedPages, setCachedPages] = useState([]);
  const [cacheError, setCacheError] = useState('');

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

  useEffect(() => {
    refreshCache();
  }, [refreshCache]);

  return {
    stats,
    cachedPages,
    cacheError,
    refreshCache,
  };
}
