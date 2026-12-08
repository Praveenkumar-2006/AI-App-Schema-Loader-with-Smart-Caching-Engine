import { useCallback, useEffect, useState } from 'react';
import { generateBlueprint, getBlueprint } from '../services/blueprintService.js';

export function useBlueprint() {
  const [blueprint, setBlueprint] = useState(null);
  const [generating, setGenerating] = useState(false);
  const [error, setError] = useState('');

  const loadExistingBlueprint = useCallback(async () => {
    try {
      const existing = await getBlueprint();
      setBlueprint(existing);
    } catch (err) {
      if (err.status !== 404) {
        setError(err.message || 'Failed to load blueprint');
      }
    }
  }, []);

  useEffect(() => {
    loadExistingBlueprint();
  }, [loadExistingBlueprint]);

  const generate = useCallback(async (prompt) => {
    setGenerating(true);
    setError('');
    try {
      const created = await generateBlueprint(prompt);
      setBlueprint(created);
      return created;
    } catch (err) {
      setError(err.message || 'Failed to generate blueprint');
      return null;
    } finally {
      setGenerating(false);
    }
  }, []);

  return {
    blueprint,
    generating,
    error,
    clearError: () => setError(''),
    generate,
    reloadBlueprint: loadExistingBlueprint,
  };
}
