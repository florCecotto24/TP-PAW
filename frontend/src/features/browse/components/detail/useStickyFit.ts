import { useLayoutEffect, useRef } from 'react';

const GAP_PX = 16;

/**
 * Sticky offset of a column panel: under the header when it fits the window; when it is taller, a
 * negative top that lets it scroll until its bottom (the CTA) shows, and keeps it there.
 */
export function useStickyFit<T extends HTMLElement>() {
  const ref = useRef<T>(null);

  useLayoutEffect(() => {
    const el = ref.current;
    if (!el) return undefined;
    const update = () => {
      const navbar = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--ryden-navbar-h')) || 0;
      const underHeader = navbar + GAP_PX;
      const top = Math.min(underHeader, window.innerHeight - el.offsetHeight - GAP_PX);
      el.style.setProperty('--booking-sticky-top', `${top}px`);
    };
    update();
    window.addEventListener('resize', update);
    const observer = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(update);
    observer?.observe(el);
    return () => {
      window.removeEventListener('resize', update);
      observer?.disconnect();
    };
  }, []);

  return ref;
}
