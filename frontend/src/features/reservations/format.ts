// Helpers de presentación compartidos por las páginas del área.
import { formatCurrency } from '../../api/format';
import i18n from '../../i18n';
import {
  formatDateTime as formatDateTimeForLocale,
  formatWallTime as formatWallTimeForLocale,
} from '../../i18n/dateFormat';
import type { ReservationStatus } from './types';

// Re-export del formateador de moneda centralizado para call sites del área.
export { formatCurrency };

/** I18n key of a status label: the list's own, except the rider's cancellation, whose role word differs on purpose. */
export function statusLabelKey(status: ReservationStatus): string {
  return status === 'cancelled_by_rider' ? 'res.status.cancelled_by_rider' : `enum.reservation.status.${status}`;
}

/** Formatea un date-time ISO según el idioma activo; tolera valores vacíos/inválidos. */
export function formatDateTime(value: string | null | undefined): string {
  return formatDateTimeForLocale(value, i18n.language);
}

export function formatHandoverTime(value: string | null | undefined): string {
  return formatWallTimeForLocale(value, i18n.language);
}

/** Formatea un precio total como moneda de la app (ARS). Delega en formatCurrency. */
export function formatPrice(value: number | null | undefined): string {
  return formatCurrency(value);
}
