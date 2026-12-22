import { getClientConfig } from '../../api/clientConfig';
import type { ReservationDto } from './types';

const CHAT_STATUSES = new Set(['accepted', 'started', 'finished']);

/**
 * Same rule as {@link ar.edu.itba.paw.policy.ReservationChatPolicy#isChatAvailable}: the chat is open while the
 * reservation is ACCEPTED or STARTED, and while FINISHED until the grace days of the client config have passed.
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
