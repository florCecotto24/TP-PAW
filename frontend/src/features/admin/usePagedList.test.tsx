import { type ReactNode } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import { usePagedList } from './usePagedList';

vi.mock('../../session/sessionStore', () => ({
  sessionClient: {
    get: vi.fn(),
  },
}));

function wrapper() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
}

describe('usePagedList', () => {
  beforeEach(() => {
    vi.mocked(sessionClient.get).mockReset();
  });

  it('testFetchesItemsAndPageInfoForActivePath', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.get).mockResolvedValue({
      data: [{ id: 1, name: 'Ada' }],
      status: 200,
      page: { total: 12 },
      location: null,
      headers: new Headers(),
    } as never);

    // 2.Act
    const { result } = renderHook(
      () => usePagedList<{ id: number; name: string }>('/users', MediaTypes.userPrivateList, 1),
      { wrapper: wrapper() },
    );

    // 3.Assert
    await waitFor(() => expect(result.current.loading).toBe(false));
    expect(result.current.items).toEqual([{ id: 1, name: 'Ada' }]);
    expect(result.current.page.total).toBe(12);
  });

  it('testEmptyBasePathReturnsEmptyListWithoutLoading', () => {
    // 1.Arrange
    vi.mocked(sessionClient.get).mockResolvedValue({
      data: [{ id: 99, name: 'Should not load' }],
      status: 200,
      page: { total: 1 },
      location: null,
      headers: new Headers(),
    } as never);

    // 2.Act
    const { result } = renderHook(
      () => usePagedList<{ id: number; name: string }>('', MediaTypes.userPrivateList, 1),
      { wrapper: wrapper() },
    );

    // 3.Assert
    expect(result.current.loading).toBe(false);
    expect(result.current.items).toEqual([]);
  });

  it('testReloadFetchesUpdatedServerItems', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.get)
      .mockResolvedValueOnce({
        data: [{ id: 1, name: 'Initial' }],
        status: 200,
        page: { total: 1 },
        location: null,
        headers: new Headers(),
      } as never)
      .mockResolvedValueOnce({
        data: [{ id: 1, name: 'Updated' }],
        status: 200,
        page: { total: 1 },
        location: null,
        headers: new Headers(),
      } as never);

    const { result } = renderHook(
      () => usePagedList<{ id: number; name: string }>('/users', MediaTypes.userPrivateList, 1),
      { wrapper: wrapper() },
    );
    await waitFor(() => expect(result.current.items).toEqual([{ id: 1, name: 'Initial' }]));

    // 2.Act
    act(() => {
      result.current.reload();
    });

    // 3.Assert
    await waitFor(() => expect(result.current.items).toEqual([{ id: 1, name: 'Updated' }]));
  });
});
