/**
 * Where to go back to after signing in or up. Kept in router state while the user stays in the tab,
 * and in localStorage for the verification mail, whose button opens a new tab.
 */

const STORAGE_KEY = 'ryden.returnTo';
const TTL_MS = 2 * 60 * 60 * 1000;

interface StoredReturnTo {
  path: string;
  at: number;
}

/** Same-origin app path or null: must start with "/" and not "//" or "/\\"; no scheme. */
export function safeReturnPath(raw: unknown): string | null {
  if (typeof raw !== 'string') return null;
  const path = raw.trim();
  if (!path.startsWith('/') || path.startsWith('//') || path.startsWith('/\\')) return null;
  if ([...path].some((c) => c.charCodeAt(0) < 0x20)) return null;
  return path;
}

/** `(state as { from? }).from`, made safe. */
export function readFromState(state: unknown): string | null {
  if (state == null || typeof state !== 'object') return null;
  return safeReturnPath((state as { from?: unknown }).from);
}

/** Remembers where to go after verifying the e-mail (survives the mail's new tab). TTL 2 h. */
export function rememberReturnTo(path: string | null, now: number = Date.now()): void {
  const safe = safeReturnPath(path);
  try {
    if (safe) localStorage.setItem(STORAGE_KEY, JSON.stringify({ path: safe, at: now } satisfies StoredReturnTo));
    else localStorage.removeItem(STORAGE_KEY);
  } catch {
    // Storage disabled: the same-tab router state still works.
  }
}

/** Reads and clears it; null when missing, expired or unsafe. */
export function consumeReturnTo(now: number = Date.now()): string | null {
  let raw: string | null = null;
  try {
    raw = localStorage.getItem(STORAGE_KEY);
    localStorage.removeItem(STORAGE_KEY);
  } catch {
    return null;
  }
  if (!raw) return null;
  try {
    const stored = JSON.parse(raw) as Partial<StoredReturnTo>;
    if (typeof stored.at !== 'number' || now - stored.at > TTL_MS || now < stored.at) return null;
    return safeReturnPath(stored.path);
  } catch {
    return null;
  }
}
