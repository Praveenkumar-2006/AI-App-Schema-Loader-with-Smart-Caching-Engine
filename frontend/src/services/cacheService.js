import { apiRequest } from './api.js';

export function getCacheStats() {
  return apiRequest('/api/cache/stats');
}

export function getCachePages() {
  return apiRequest('/api/cache/pages');
}

export function resizeCacheCapacity(capacity) {
  return apiRequest('/api/cache/capacity', {
    method: 'PUT',
    body: JSON.stringify({ capacity }),
  });
}
