import { getClientConfig } from '../../api/clientConfig';
import type { ReservationDto } from './types';

const CHAT_STATUSES = new Set(['accepted', 'started', 'finished']);

/**
 * Réplica de {@link ar.edu.itba.paw.policy.ReservationChatPolicy#isChatAvailable}.
 * El chat solo está activo en ACCEPTED/STARTED y FINISHED dentro del período de gracia.
 */
export function isChatAvailable(
  reservation: ReservationDto,
  now = new Date(),
  graceDaysAfterFinished = getClientConfig().chat.graceDaysAfterFinished,
): boolean {
  const status = reservation.status;
  if (!CHAT_STATUSES.has(status)) return false;
  if (status !== 'finished') return true;
  const end = new Date(reservation.endDate);
  if (Number.isNaN(end.getTime())) return false;
  const graceEnd = new Date(end);
  graceEnd.setDate(graceEnd.getDate() + graceDaysAfterFinished);
  return now < graceEnd;
}
