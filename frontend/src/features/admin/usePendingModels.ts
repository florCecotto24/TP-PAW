import { keepPreviousData, useQuery } from '@tanstack/react-query';

import { collectionQueryPath } from '../../api/apiDiscovery';
import { MediaTypes } from '../../api/mediaTypes';
import { fetchPendingModels } from './api';
import type { BrandDto, ModelDto } from './types';
import { ADMIN_PAGE_SIZE, usePagedList, type PagedList } from './usePagedList';

/**
 * The models waiting for approval. A model lives under its brand, so a page is a page of the brands that have
 * pending models (`page.total` counts those brands), with every pending model of each.
 */
export function usePendingModels(page: number): PagedList<ModelDto> {
  const brands = usePagedList<BrandDto>(
    collectionQueryPath('brands', { pendingModels: 'true' }),
    MediaTypes.brandList,
    page,
    ADMIN_PAGE_SIZE,
  );
  const models = useQuery({
    queryKey: ['admin', 'pending-models', brands.items.map((brand) => brand.links.self), brands.updatedAt],
    enabled: brands.items.length > 0,
    placeholderData: keepPreviousData,
    queryFn: async () => (await Promise.all(brands.items.map(fetchPendingModels))).flatMap((res) => res.data),
  });
  return {
    ...brands,
    items: brands.items.length > 0 ? models.data ?? [] : [],
    loading: brands.loading || models.isLoading,
    error: brands.error ?? models.error,
  };
}
