import { useEffect } from 'react';
import { QueryClientProvider } from '@tanstack/react-query';
import { I18nextProvider } from 'react-i18next';
import i18n from './i18n';
import AppRouter from './router/AppRouter';
import { useSessionStore } from './session/sessionStore';
import { queryClient } from './queryClient';
import DiscoveryGate from './components/DiscoveryGate';

export default function App() {
  // Restores the session (tokens and user URN) from localStorage.
  useEffect(() => {
    useSessionStore.getState().loadFromStorage();
  }, []);

  return (
    <I18nextProvider i18n={i18n}>
      <QueryClientProvider client={queryClient}>
        <DiscoveryGate>
          <AppRouter />
        </DiscoveryGate>
      </QueryClientProvider>
    </I18nextProvider>
  );
}
