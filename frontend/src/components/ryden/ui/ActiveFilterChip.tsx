import { useTranslation } from 'react-i18next';

export interface ActiveFilterChipProps {
  label: string;
  onRemove: () => void;
  /** Bootstrap Icons name without the {@code bi-} prefix (e.g. {@code geo-alt}). */
  icon?: string;
}

/** An applied filter with its remove button; it is an {@code <li>}, so it goes inside the active-filters list. */
export default function ActiveFilterChip({ label, onRemove, icon }: ActiveFilterChipProps) {
  const { t } = useTranslation();
  return (
    <li className="ry-active-chip">
      {icon ? <i className={`bi bi-${icon} ry-active-chip__icon`} aria-hidden="true"></i> : null}
      <span>{label}</span>
      <button
        type="button"
        className="ry-active-chip__remove"
        aria-label={t('filterChip.remove', { label })}
        onClick={onRemove}
      >
        <i className="bi bi-x-lg" aria-hidden="true"></i>
      </button>
    </li>
  );
}
