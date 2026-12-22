import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { cleanup, renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';

import type { UserDto } from '../../api/types';
import { useSessionStore } from '../../session/sessionStore';
import { useCarReservationPreview } from './hooks';

const API = 'http://localhost/api';
const NEXT = `${API}/reservations?owner=5&page=2&pageSize=2`;

function reservation(id: number, startDate: string, endDate: string) {
  return { status: 'accepted', startDate, endDate, links: { self: `${API}/reservations/${id}` } };
}

function wrapper({ children }: { children: ReactNode }) {
  return (
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      {children}
    </QueryClientProvider>
  );
}

describe('useCarReservationPreview', () => {
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    useSessionStore.setState({ currentUser: null });
  });

  it('testTheSoonestReservationShowsEvenOnALaterPage', async () => {
    // 1.Arrange
    useSessionStore.setState({
      currentUser: { links: { 'owned-reservations': `${API}/reservations?owner=5` } } as unknown as UserDto,
    });
    vi.stubGlobal('fetch', async (url: string) => {
      if (url === NEXT) {
        return new Response(JSON.stringify([reservation(3, '2099-01-05T10:00', '2099-01-07T10:00')]), {
          headers: { 'X-Total-Count': '3' },
        });
      }
      if (new URL(url).searchParams.has('pageSize')) return new Response(null, { status: 400 });
      return new Response(
        JSON.stringify([
          reservation(1, '2099-03-01T10:00', '2099-03-03T10:00'),
          reservation(2, '2099-02-01T10:00', '2099-02-03T10:00'),
        ]),
        { headers: { 'X-Total-Count': '3', Link: `<${NEXT}>; rel="next"` } },
      );
    });

    // 2.Act
    const { result } = renderHook(() => useCarReservationPreview(`${API}/cars/33`), { wrapper });

    // 3.Assert
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data?.preview.map((r) => r.links.self)).toEqual([
      `${API}/reservations/3`,
      `${API}/reservations/2`,
      `${API}/reservations/1`,
    ]);
  });
});
