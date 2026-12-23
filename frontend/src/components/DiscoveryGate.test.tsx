import { act, cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import { useApiDiscoveryStore } from '../api/apiDiscovery';
import i18n from '../i18n';
import DiscoveryGate from './DiscoveryGate';

const load = useApiDiscoveryStore.getState().load;

/** The API index answers from that attempt on; earlier ones fail, as when the server is down. */
function apiAnsweringFromAttempt(firstAnswered: number) {
  let attempt = 0;
  useApiDiscoveryStore.setState({
    ready: false,
    index: null,
    load: async () => {
      attempt += 1;
      if (attempt >= firstAnswered) {
        useApiDiscoveryStore.setState({ ready: true, index: { links: { self: '/' }, resources: {} } });
      }
    },
  });
}

async function renderGateAndWait(ms: number) {
  render(<DiscoveryGate><p>the app</p></DiscoveryGate>);
  await act(async () => {
    await vi.advanceTimersByTimeAsync(ms);
  });
}

describe('DiscoveryGate', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    cleanup();
    vi.useRealTimers();
    useApiDiscoveryStore.setState({ ready: false, index: null, load });
  });

  it('testShowsTheAppWhenTheServerAnswersOnALaterAttempt', async () => {
    // 1.Arrange
    apiAnsweringFromAttempt(3);

    // 2.Act
    await renderGateAndWait(10_000);

    // 3.Assert
    expect(screen.getByText('the app')).toBeInTheDocument();
  });

  it('testSaysThatTheServerDoesNotAnswerInsteadOfLoadingForever', async () => {
    // 1.Arrange
    apiAnsweringFromAttempt(Number.POSITIVE_INFINITY);

    // 2.Act
    await renderGateAndWait(60_000);

    // 3.Assert
    expect(screen.getByRole('alert')).toHaveTextContent('No se pudo conectar con el servidor.');
    expect(screen.queryByRole('status')).toBeNull();
  });

  it('testRetryingShowsTheAppOnceTheServerIsBack', async () => {
    // 1.Arrange — down for the whole first round of attempts
    apiAnsweringFromAttempt(5);
    await renderGateAndWait(60_000);

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Reintentar' }));
    await act(async () => {
      await vi.advanceTimersByTimeAsync(0);
    });

    // 3.Assert
    expect(screen.getByText('the app')).toBeInTheDocument();
  });
});
