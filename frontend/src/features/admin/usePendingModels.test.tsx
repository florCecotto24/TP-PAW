import { type ReactNode } from 'react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { act, renderHook, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../api/client';
import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import { usePendingModels } from './usePendingModels';

vi.mock('../../session/sessionStore', () => ({
  sessionClient: { get: vi.fn(), follow: vi.fn() },
}));

vi.mock('../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/apiDiscovery')>()),
  collectionQueryPath: (name: string, params: Record<string, string> = {}) =>
    `/${name}?${new URLSearchParams(params).toString()}`,
}));

const BRANDS_URL = '/brands?pendingModels=true&page=1&pageSize=8';

function answer<T>(data: T, page = {}) {
  return { data, status: 200, page, location: null, headers: new Headers() };
}

function brand(id: number) {
  return { name: `Brand ${id}`, validated: true, links: { self: `/brands/${id}`, models: `/brands/${id}/models` } };
}

function model(brandId: number, id: number) {
  return { name: `Model ${id}`, validated: false, links: { self: `/brands/${brandId}/models/${id}` } };
}

/** Serves the brands with pending models and the pending models of each brand, as the API would. */
function serve(brandIds: number[], modelsOf: Record<string, unknown>) {
  vi.mocked(sessionClient.get).mockImplementation((async (url: string) =>
    url === BRANDS_URL
      ? answer(brandIds.map(brand), { total: brandIds.length })
      : Promise.reject(new Error(`unexpected ${url}`))) as never);
  vi.mocked(sessionClient.follow).mockImplementation((async (url: string, options: unknown) =>
    JSON.stringify(options) === JSON.stringify({ accept: MediaTypes.modelList, query: { validated: false } })
    && url in modelsOf
      ? answer(modelsOf[url])
      : Promise.reject(new ApiError(404))) as never);
}

function wrapper() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>{children}</QueryClientProvider>
  );
}

describe('usePendingModels', () => {
  beforeEach(() => {
    vi.mocked(sessionClient.get).mockReset();
    vi.mocked(sessionClient.follow).mockReset();
  });

  it('testGathersThePendingModelsOfEveryBrandOfThePage', async () => {
    // 1.Arrange
    serve([1, 2], { '/brands/1/models': [model(1, 7), model(1, 8)], '/brands/2/models': [model(2, 9)] });

    // 2.Act
    const { result } = renderHook(() => usePendingModels(1), { wrapper: wrapper() });

    // 3.Assert
    await waitFor(() => expect(result.current.items.map((m) => m.name)).toEqual(['Model 7', 'Model 8', 'Model 9']));
    expect(result.current.page.total).toBe(2);
    expect(result.current.loading).toBe(false);
  });

  it('testWithoutBrandsThereIsNothingToLoad', async () => {
    // 1.Arrange
    serve([], {});

    // 2.Act
    const { result } = renderHook(() => usePendingModels(1), { wrapper: wrapper() });

    // 3.Assert
    await waitFor(() => expect(result.current.page.total).toBe(0));
    expect(result.current.items).toEqual([]);
    expect(result.current.loading).toBe(false);
  });

  it('testReloadReadsTheModelsAgainAlthoughTheBrandsAreTheSame', async () => {
    // 1.Arrange
    serve([1], { '/brands/1/models': [model(1, 7), model(1, 8)] });
    const { result } = renderHook(() => usePendingModels(1), { wrapper: wrapper() });
    await waitFor(() => expect(result.current.items).toHaveLength(2));
    serve([1], { '/brands/1/models': [model(1, 8)] });

    // 2.Act
    act(() => result.current.reload());

    // 3.Assert
    await waitFor(() => expect(result.current.items.map((m) => m.name)).toEqual(['Model 8']));
  });

  it('testAFailureReadingTheModelsIsReported', async () => {
    // 1.Arrange
    serve([1], {});

    // 2.Act
    const { result } = renderHook(() => usePendingModels(1), { wrapper: wrapper() });

    // 3.Assert
    await waitFor(() => expect(result.current.error).toBeInstanceOf(ApiError));
  });
});
