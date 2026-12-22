import { useLayoutEffect, useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { ActiveFilterChip } from '../../../../components/ryden';
import type { ActiveFilterChipModel } from '../../activeFilterChips';

export interface ActiveFiltersProps {
  chips: readonly ActiveFilterChipModel[];
  /** Whether "Limpiar filtros" shows: any filter, the query text included. */
  canClear: boolean;
  onRemove: (chip: ActiveFilterChipModel) => void;
  onClear: () => void;
  /** Where the focus goes when neither a chip nor "Limpiar filtros" is left. */
  fallbackFocusId: string;
}

/** "Filtros activos:", one removable chip per applied value, and "Limpiar filtros". */
export default function ActiveFilters({
  chips,
  canClear,
  onRemove,
  onClear,
  fallbackFocusId,
}: ActiveFiltersProps) {
  const { t } = useTranslation();
  const rowRef = useRef<HTMLDivElement>(null);
  const pendingFocus = useRef<number | null>(null);

  useLayoutEffect(() => {
    const index = pendingFocus.current;
    if (index == null) return;
    pendingFocus.current = null;
    const removeButtons =
      rowRef.current?.querySelectorAll<HTMLButtonElement>('.ry-active-chip__remove') ?? [];
    const target =
      removeButtons[index] ??
      rowRef.current?.querySelector<HTMLButtonElement>('.ry-active-filters__clear') ??
      document.getElementById(fallbackFocusId);
    target?.focus();
  });

  if (chips.length === 0 && !canClear) {
    return null;
  }

  return (
    <div className="d-flex flex-wrap align-items-center gap-2" ref={rowRef}>
      {chips.length > 0 ? (
        <>
          <span className="ry-search-muted me-1" id="search-active-filters-label">
            {t('search.activeFilters.label')}
          </span>
          <ul
            className="list-unstyled d-flex flex-wrap gap-2 m-0"
            aria-labelledby="search-active-filters-label"
          >
            {chips.map((chip, index) => (
              <ActiveFilterChip
                key={chip.key}
                label={chip.label}
                icon={chip.icon}
                onRemove={() => {
                  pendingFocus.current = index;
                  onRemove(chip);
                }}
              />
            ))}
          </ul>
        </>
      ) : null}
      {canClear ? (
        <button
          type="button"
          className="btn btn-link ry-active-filters__clear"
          onClick={() => {
            pendingFocus.current = chips.length;
            onClear();
          }}
        >
          {t('search.filters.clear')}
        </button>
      ) : null}
    </div>
  );
}
