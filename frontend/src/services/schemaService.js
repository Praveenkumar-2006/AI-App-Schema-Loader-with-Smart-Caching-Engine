import { apiRequest, apiRequestWithHeaders } from './api.js';

export async function getSchema(id) {
  const { data, headers } = await apiRequestWithHeaders(`/api/schemas/${encodeURIComponent(id)}`);
  return {
    page: data,
    cacheStatus: headers.get('X-Cache') || 'MISS',
    dbMillis: Number(headers.get('X-DB-Millis') ?? 0),
    simulatedDelayMillis: Number(headers.get('X-Simulated-Delay-Millis') ?? 0),
  };
}

export function updateSchema(id, payload) {
  return apiRequest(`/api/schemas/${encodeURIComponent(id)}`, {
    method: 'PUT',
    body: JSON.stringify(payload),
  });
}

export function listSchemaVersions(id) {
  return apiRequest(`/api/schemas/${encodeURIComponent(id)}/versions`);
}

export function getSchemaVersion(id, versionNumber) {
  return apiRequest(`/api/schemas/${encodeURIComponent(id)}/versions/${encodeURIComponent(versionNumber)}`);
}

export function restoreSchemaVersion(id, versionNumber, payload) {
  return apiRequest(`/api/schemas/${encodeURIComponent(id)}/versions/${encodeURIComponent(versionNumber)}/restore`, {
    method: 'POST',
    body: JSON.stringify(payload),
  });
}
