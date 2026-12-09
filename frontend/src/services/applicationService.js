import { apiRequest } from './api.js';

export function listApplications() {
  return apiRequest('/api/applications');
}

export function getApplication(id) {
  return apiRequest(`/api/applications/${encodeURIComponent(id)}`);
}

export function generateApplication(payload) {
  return apiRequest('/api/applications/generate', {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}

export function listApplicationSchemas(applicationId) {
  return apiRequest(`/api/applications/${encodeURIComponent(applicationId)}/schemas`);
}
