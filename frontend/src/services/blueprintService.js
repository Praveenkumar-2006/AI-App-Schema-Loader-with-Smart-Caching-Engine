import { apiRequest } from './api.js';

export function generateBlueprint(prompt) {
  return apiRequest('/api/blueprints/generate', {
    method: 'POST',
    body: JSON.stringify({ prompt }),
  });
}

export function getBlueprint() {
  return apiRequest('/api/blueprints');
}
