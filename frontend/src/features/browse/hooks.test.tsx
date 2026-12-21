import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, renderHook, waitFor } from '@testing-library/react';
import type { ReactNode } from 'react';
import { describe, expect, it, vi } from 'vitest';

import { patchCarStatus } from '../admin/api';
import { useAdminSetCarStatus } from './hooks';

vi.mock('../admin/api', () => ({ patchCarStatus: vi.fn() }));

describe('useAdminSetCarStatus', () => {
  it('testPausingTheCarSelfLinkReturnsTheAdminPausedCar', async () => {
    // 1.Arrange
    vi.mocked(patchCarStatus).mockImplementation((async (link: string, status: string) =>
      link === '/cars/7' && status === 'admin_paused'
        ? { data: { status: 'admin_paused' } }
        : Promise.reject(new Error('unexpected patch'))) as never);
    const client = new QueryClient();
    const wrapper = ({ children }: { children: ReactNode }) => (
      <QueryClientProvider client={client}>{children}</QueryClientProvider>
    );
    const { result } = renderHook(() => useAdminSetCarStatus(), { wrapper });

    // 2.Act
    await act(async () => {
      result.current.mutate({ carSelfLink: '/cars/7', status: 'admin_paused' });
    });

    // 3.Assert
    await waitFor(() => expect(result.current.isSuccess).toBe(true));
    expect(result.current.data).toEqual({ data: { status: 'admin_paused' } });
  });
});
