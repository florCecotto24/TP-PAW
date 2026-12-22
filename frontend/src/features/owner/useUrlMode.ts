import { useCallback, useEffect, useRef } from 'react';
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom';

interface OpenedModeState {
  /** The mode this history entry opened: the entry before is the same page without it. */
  openedMode?: string;
}

/** Location state for an entry that does not come right after opening a mode. */
export function withoutOpenedMode(state: unknown): unknown {
  if (typeof state !== 'object' || state === null) return state;
  const rest: OpenedModeState & Record<string, unknown> = { ...state };
  delete rest.openedMode;
  return rest;
}

/**
 * A mode of the page kept in `param`, so it can be refreshed and shared. Opening it adds a history entry; closing it
 * goes back to the one before, or drops the param in place when the page was entered with the mode already open.
 */
export function useUrlMode(param: string) {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const value = searchParams.get(param);

  // `close` also runs after a request: by then the user may have moved to another entry or left the page.
  const latest = useRef({ navigate, location, searchParams, setSearchParams, value });
  latest.current = { navigate, location, searchParams, setSearchParams, value };
  const mounted = useRef(false);
  useEffect(() => {
    mounted.current = true;
    return () => { mounted.current = false; };
  }, []);

  const open = useCallback((next: string) => {
    const now = latest.current;
    if (now.value === next) return;
    const params = new URLSearchParams(now.searchParams);
    params.set(param, next);
    now.setSearchParams(params, {
      state: now.value === null
        ? { ...now.location.state, openedMode: param }
        : withoutOpenedMode(now.location.state),
    });
  }, [param]);

  const close = useCallback(() => {
    const now = latest.current;
    if (!mounted.current || now.value === null) return;
    if ((now.location.state as OpenedModeState | null)?.openedMode === param) {
      now.navigate(-1);
      return;
    }
    const params = new URLSearchParams(now.searchParams);
    params.delete(param);
    now.setSearchParams(params, { replace: true, state: withoutOpenedMode(now.location.state) });
  }, [param]);

  return { value, open, close };
}
