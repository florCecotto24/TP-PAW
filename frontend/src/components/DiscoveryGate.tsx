import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';

import { useApiDiscoveryStore } from '../api/apiDiscovery';
import { sessionClient } from '../session/sessionStore';
import { LoadingBlock } from './ryden';

const AUTOMATIC_ATTEMPTS = 4;
const RETRY_DELAY_MS = 1500;

/**
 * Shows the app once the API index is loaded. It tries a few times on its own; after that it says that the server does
 * not answer and lets the user ask for another round. It sits outside the router, so it has no link home.
 */
export default function DiscoveryGate({ children }: { children: React.ReactNode }) {
  const { t } = useTranslation();
  const loaded = useApiDiscoveryStore((s) => s.ready && s.index != null);
  const [round, setRound] = useState(0);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (loaded) return;
    let cancelled = false;
    let timer: number | undefined;
    const attempt = async (attemptsLeft: number) => {
      await useApiDiscoveryStore.getState().load(sessionClient);
      if (cancelled || useApiDiscoveryStore.getState().ready) return;
      if (attemptsLeft > 1) {
        timer = window.setTimeout(() => void attempt(attemptsLeft - 1), RETRY_DELAY_MS);
      } else {
        setFailed(true);
      }
    };
    void attempt(AUTOMATIC_ATTEMPTS);
    return () => {
      cancelled = true;
      window.clearTimeout(timer);
    };
  }, [loaded, round]);

  function retry() {
    setFailed(false);
    setRound((current) => current + 1);
  }

  if (loaded) return children;

  return (
    <main className="container py-5">
      {failed ? (
        <div className="card ry-glass-flat rounded-4 p-4 p-md-5 ryden-not-found" role="alert">
          <div className="ryden-not-found__icon" aria-hidden="true">
            <i className="bi bi-exclamation-triangle" />
          </div>
          <h1 className="h3 fw-bold mb-2">{t('apiError.title')}</h1>
          <p className="text-secondary mb-4">{t('error.network')}</p>
          <div>
            <button type="button" className="btn btn-primary px-4 rounded-3" onClick={retry}>
              {t('apiError.retry')}
            </button>
          </div>
        </div>
      ) : (
        <LoadingBlock variant="page" className="py-5" />
      )}
    </main>
  );
}
