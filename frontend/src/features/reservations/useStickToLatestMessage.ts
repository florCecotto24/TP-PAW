import { useCallback, useEffect, useLayoutEffect, useRef, type RefObject } from 'react';

const END_TOLERANCE_PX = 48;

/**
 * Keeps the end of the thread in view until the reader scrolls up, whatever changes height: messages,
 * photos that finish loading, the composer. {@code openView} names the open window, {@code null} when closed.
 */
export function useStickToLatestMessage(
  messagesRef: RefObject<HTMLElement | null>,
  contentRef: RefObject<HTMLElement | null>,
  openView: string | null,
  messages: unknown,
) {
  const atEndRef = useRef(true);
  const lastTopRef = useRef(0);
  const lastRangeRef = useRef(0);

  const scrollToEndIfThere = useCallback(() => {
    const el = messagesRef.current;
    if (!el || !atEndRef.current) return;
    el.scrollTop = el.scrollHeight;
    lastTopRef.current = el.scrollTop;
    lastRangeRef.current = el.scrollHeight - el.clientHeight;
  }, [messagesRef]);

  const goToLatest = useCallback(() => {
    atEndRef.current = true;
    scrollToEndIfThere();
  }, [scrollToEndIfThere]);

  const onScroll = useCallback(() => {
    const el = messagesRef.current;
    if (!el) return;
    const range = el.scrollHeight - el.clientHeight;
    // Content or composer changing height also moves the scroll: only moving up in a still layout is the reader leaving.
    if (range - el.scrollTop <= END_TOLERANCE_PX) atEndRef.current = true;
    else if (range === lastRangeRef.current && el.scrollTop < lastTopRef.current) atEndRef.current = false;
    lastTopRef.current = el.scrollTop;
    lastRangeRef.current = range;
  }, [messagesRef]);

  useLayoutEffect(() => {
    if (openView) goToLatest();
  }, [openView, goToLatest]);

  useLayoutEffect(() => {
    scrollToEndIfThere();
  }, [messages, scrollToEndIfThere]);

  useEffect(() => {
    if (!openView || typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(scrollToEndIfThere);
    if (messagesRef.current) observer.observe(messagesRef.current);
    if (contentRef.current) observer.observe(contentRef.current);
    return () => observer.disconnect();
  }, [openView, messagesRef, contentRef, scrollToEndIfThere]);

  return { onScroll, goToLatest, scrollToEndIfThere };
}
