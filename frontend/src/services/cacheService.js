import { apiRequest } from './api.js';

export function getCacheStats() {
  return apiRequest('/api/cache/stats');
}

export function getCachePages() {
  return apiRequest('/api/cache/pages');
}
