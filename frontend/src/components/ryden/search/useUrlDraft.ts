import { useState } from 'react';
import { useLocation } from 'react-router-dom';

// An edit lives until the history entry changes (an apply, another filter, Back): then the URL shows.
export function useUrlDraft<T>(applied: T): [T, (next: T) => void] {
  const entry = useLocation().key;
  const [draft, setDraft] = useState<{ value: T; entry: string } | null>(null);
  const current = draft !== null && draft.entry === entry;
  if (draft !== null && !current) setDraft(null);
  const edit = (value: T) => setDraft({ value, entry });
  return [current ? draft.value : applied, edit];
}
