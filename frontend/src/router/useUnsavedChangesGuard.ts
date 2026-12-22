import { useCallback, useEffect } from 'react';
import { useBlocker, type BlockerFunction } from 'react-router-dom';
import { useSessionStore } from '../session/sessionStore';

/**
 * While `dirty`, holds any in-app navigation that leaves the page until the screen answers with `stay` or
 * `leave`, and asks with the browser's own dialog before a reload or a closed tab.
 */
export function useUnsavedChangesGuard(dirty: boolean) {
  const shouldBlock = useCallback<BlockerFunction>(
    ({ currentLocation, nextLocation }) =>
      dirty
      && currentLocation.pathname !== nextLocation.pathname
      // Signing out navigates before this screen unmounts: without a session there is nothing to stay for.
      && useSessionStore.getState().status === 'authenticated',
    [dirty],
  );
  const blocker = useBlocker(shouldBlock);

  useEffect(() => {
    if (!dirty) return;
    const onBeforeUnload = (e: BeforeUnloadEvent) => {
      e.preventDefault();
      e.returnValue = '';
    };
    window.addEventListener('beforeunload', onBeforeUnload);
    return () => window.removeEventListener('beforeunload', onBeforeUnload);
  }, [dirty]);

  return {
    leaving: blocker.state === 'blocked',
    stay: () => { if (blocker.state === 'blocked') blocker.reset(); },
    leave: () => { if (blocker.state === 'blocked') blocker.proceed(); },
  };
}
