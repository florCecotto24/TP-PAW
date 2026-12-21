import { useState } from 'react';

// An edit is dropped once the URL leaves the value it started from (an apply, Back): then the URL shows.
export function useUrlDraft<T>(applied: T, appliedKey: string = String(applied)): [T, (next: T) => void] {
  const [draft, setDraft] = useState<{ value: T; over: string } | null>(null);
  const current = draft !== null && draft.over === appliedKey;
  if (draft !== null && !current) setDraft(null);
  const edit = (value: T) => setDraft({ value, over: appliedKey });
  return [current ? draft.value : applied, edit];
}
