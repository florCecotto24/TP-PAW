import type { ReactNode } from 'react';

export interface FilterChipProps {
  label: string;
  pressed: boolean;
  onToggle: () => void;
  /** Number of results with this filter, when the search knows it. */
  count?: number | null;
  /** Icon before the label (e.g. the rating star). */
  lead?: ReactNode;
}

/** Toggle pill of a filter: a button with {@code aria-pressed} and a check mark when on. */
export default function FilterChip({ label, pressed, onToggle, count, lead }: FilterChipProps) {
  return (
    <button
      type="button"
      className={`ry-filter-chip${pressed ? ' ry-filter-chip--on' : ''}`}
      aria-pressed={pressed}
      onClick={onToggle}
    >
      {pressed ? <i className="bi bi-check-lg" aria-hidden="true"></i> : null}
      {lead}
      <span>{label}</span>
      {count != null ? <span className="ry-filter-chip__count">{count}</span> : null}
    </button>
  );
}
