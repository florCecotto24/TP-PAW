const FOCUSABLE = [
  'a[href]',
  'button:not([disabled])',
  'input:not([disabled]):not([type="hidden"])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]:not([tabindex="-1"])',
].join(', ');

/**
 * Where Tab (or Shift+Tab) must land so focus stays inside {@code container}: the first or last
 * focusable element when focus would leave it, or {@code null} when the browser's own move is fine.
 */
export function wrapTabTarget(
  container: HTMLElement,
  active: Element | null,
  backwards: boolean,
): HTMLElement | null {
  const items = Array.from(container.querySelectorAll<HTMLElement>(FOCUSABLE)).filter(
    (el) => !el.closest('[hidden], [inert]'),
  );
  if (items.length === 0) return container;
  const first = items[0];
  const last = items[items.length - 1];
  const inside = active != null && active !== container && container.contains(active);
  if (backwards && (!inside || active === first)) return last;
  if (!backwards && (!inside || active === last)) return first;
  return null;
}
