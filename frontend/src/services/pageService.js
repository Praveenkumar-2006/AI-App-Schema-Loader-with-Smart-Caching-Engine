import { apiRequest } from './api.js';

export function getPages() {
  return apiRequest('/api/pages');
}

export function getPageById(pageId) {
  return apiRequest(`/api/pages/${encodeURIComponent(pageId)}`);
}

export function updatePage(pageId, payload) {
  return apiRequest(`/api/pages/${encodeURIComponent(pageId)}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
}
