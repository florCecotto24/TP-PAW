// Chat log logic: merging messages for the incremental poll.
// Kept apart from React so it can be tested without mounting components.
import { sameResource } from '../../api/uri';
import { formatDateLong } from '../../i18n/dateFormat';
import type { MessageDto } from './types';

function createdAtMs(msg: MessageDto): number {
  const ms = Date.parse(msg.createdAt);
  return Number.isNaN(ms) ? Number.NEGATIVE_INFINITY : ms;
}

/** URN ({@code links.self}) of the newest message, or {@code undefined} when there is none: the {@code after} cursor. */
export function latestMessageUri(messages: MessageDto[]): string | undefined {
  let latest: MessageDto | undefined;
  for (const m of messages) {
    // `>=`: of two messages sent in the same instant, the later in the (server-ordered) list is newer.
    if (latest === undefined || createdAtMs(m) >= createdAtMs(latest)) latest = m;
  }
  return latest?.links?.self;
}

// Only the newest own message counts: the server marks every earlier one seen along with it.
export function awaitsSeenReceipt(messages: MessageDto[], myUri: string | null | undefined): boolean {
  let newestMine: MessageDto | undefined;
  for (const m of messages) {
    if (!sameResource(m.links?.sender, myUri)) continue;
    // `>=` as in latestMessageUri: of two sent in the same instant, the later in the list is newer.
    if (newestMine === undefined || createdAtMs(m) >= createdAtMs(newestMine)) newestMine = m;
  }
  return newestMine !== undefined && !newestMine.seen;
}

/**
 * Merges the loaded messages with the ones just polled ({@code after}).
 * - Deduplicates by {@code links.self}; an incoming copy replaces the loaded one (e.g. {@code seen} flipped).
 * - Keeps them in chronological order by {@code createdAt}; ties keep their order.
 * Returns the same array when nothing changed, so it is safe for setState.
 */
export function mergeMessages(existing: MessageDto[], incoming: MessageDto[]): MessageDto[] {
  if (incoming.length === 0) return existing;

  const bySelf = new Map<string, MessageDto>();
  for (const m of existing) bySelf.set(m.links.self, m);
  let changed = false;
  for (const m of incoming) {
    const prev = bySelf.get(m.links.self);
    if (!prev || prev.seen !== m.seen || prev.body !== m.body) changed = true;
    bySelf.set(m.links.self, m);
  }
  if (!changed && bySelf.size === existing.length) return existing;

  // Array#sort is stable, so messages of the same instant keep their order.
  return [...bySelf.values()].sort((a, b) => createdAtMs(a) - createdAtMs(b));
}

function dayKeyFromDate(d: Date): string {
  const y = d.getFullYear();
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

/** Local calendar day key (`YYYY-MM-DD`) of an ISO timestamp; '' when it is invalid. */
export function dayKey(value: string): string {
  const d = new Date(value);
  return Number.isNaN(d.getTime()) ? '' : dayKeyFromDate(d);
}

/** Readable label of a `dayKey`: "Today" or "Yesterday" (i18n), else the localized long date. */
export function formatDayLabel(
  key: string,
  t: (k: string) => string,
  locale?: string,
): string {
  if (!key) return '';
  const now = new Date();
  if (key === dayKeyFromDate(now)) return t('res.chat.today');
  const yesterday = new Date(now);
  yesterday.setDate(yesterday.getDate() - 1);
  if (key === dayKeyFromDate(yesterday)) return t('res.chat.yesterday');
  const [y, m, d] = key.split('-').map(Number);
  return formatDateLong(`${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`, locale);
}

export interface ChatDayGroup {
  dayKey: string;
  messages: MessageDto[];
}

/** Groups a list of messages, sorted ascending, into consecutive blocks by day. */
export function groupMessagesByDay(messages: MessageDto[]): ChatDayGroup[] {
  const groups: ChatDayGroup[] = [];
  for (const msg of messages) {
    const key = dayKey(msg.createdAt);
    const last = groups[groups.length - 1];
    if (last && last.dayKey === key) {
      last.messages.push(msg);
    } else {
      groups.push({ dayKey: key, messages: [msg] });
    }
  }
  return groups;
}
