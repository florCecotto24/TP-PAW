import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import {
  collectionQueryPath,
  expandItemTemplate,
  getCollectionPath,
  useApiDiscoveryStore,
  type ApiIndexDto,
} from './apiDiscovery';
import type { HypermediaClient } from './client';
import { useClientConfigStore } from './clientConfig';
import { apiBasePath } from './uri';

function clientReturning(data: ApiIndexDto): HypermediaClient {
  return {
    get: async () => ({ data, page: {}, status: 200, headers: new Headers() }),
  } as unknown as HypermediaClient;
}

const OTHER_INDEX: ApiIndexDto = {
  links: {
    self: `http://localhost${apiBasePath()}/`,
    cars: `http://localhost${apiBasePath()}/other-cars`,
  },
  resources: {},
};

const SAMPLE_INDEX: ApiIndexDto = {
  links: {
    self: `http://localhost${apiBasePath()}/`,
    cars: `http://localhost${apiBasePath()}/cars-from-links`,
    reviews: `http://localhost${apiBasePath()}/reviews`,
  },
  resources: {
    cars: {
      href: `http://localhost${apiBasePath()}/cars`,
      itemTemplate: `http://localhost${apiBasePath()}/cars/{id}`,
    },
    brands: {
      href: `http://localhost${apiBasePath()}/brands`,
    },
  },
};

describe('apiDiscovery', () => {
  beforeEach(() => {
    useApiDiscoveryStore.setState({ ready: false, index: null });
    useClientConfigStore.setState({ ready: false, config: null });
  });

  afterEach(() => {
    useApiDiscoveryStore.setState({ ready: false, index: null });
    useClientConfigStore.setState({ ready: false, config: null });
  });

  it('testLoadPopulatesIndexAndSkipsRefetchWhenReady', async () => {
    // 1.Arrange
    const firstClient = clientReturning(SAMPLE_INDEX);
    const secondClient = clientReturning(OTHER_INDEX);

    // 2.Act
    await useApiDiscoveryStore.getState().load(firstClient);
    await useApiDiscoveryStore.getState().load(secondClient);

    // 3.Assert
    expect(useApiDiscoveryStore.getState().ready).toBe(true);
    expect(useApiDiscoveryStore.getState().index).toEqual(SAMPLE_INDEX);
  });

  it('testLoadKeepsReadyFalseWhenRequestFails', async () => {
    // 1.Arrange
    const failingClient = {
      get: async () => {
        throw new Error('offline');
      },
    } as unknown as HypermediaClient;

    // 2.Act
    await useApiDiscoveryStore.getState().load(failingClient);

    // 3.Assert
    expect(useApiDiscoveryStore.getState().ready).toBe(false);
    expect(useApiDiscoveryStore.getState().index).toBeNull();
  });

  it('testGetCollectionPathPrefersResourceHrefOverLinks', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({ ready: true, index: SAMPLE_INDEX });

    // 2.Act / 3.Assert
    expect(getCollectionPath('cars')).toBe('/cars');
  });

  it('testGetCollectionPathFallsBackToLinks', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({ ready: true, index: SAMPLE_INDEX });

    // 2.Act / 3.Assert
    expect(getCollectionPath('reviews')).toBe('/reviews');
  });

  it('testGetCollectionPathThrowsWhenCollectionIsMissing', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({ ready: true, index: SAMPLE_INDEX });

    // 2.Act / 3.Assert
    expect(() => getCollectionPath('users')).toThrow('api.discovery.missingCollection:users');
  });

  it('testCollectionQueryPathReturnsBarePathWithoutParams', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({ ready: true, index: SAMPLE_INDEX });

    // 2.Act / 3.Assert
    expect(collectionQueryPath('cars')).toBe('/cars');
  });

  it('testCollectionQueryPathOmitsBlankAndNullishParams', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({ ready: true, index: SAMPLE_INDEX });

    // 2.Act / 3.Assert
    expect(collectionQueryPath('cars', { q: '', status: undefined, sort: null })).toBe('/cars');
  });

  it('testCollectionQueryPathEncodesPresentParamsOnly', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({ ready: true, index: SAMPLE_INDEX });

    // 2.Act
    const path = collectionQueryPath('cars', { q: 'fiat cronos', status: '', page: '2', sort: undefined });

    // 3.Assert
    expect(path).toBe('/cars?q=fiat+cronos&page=2');
  });

  it('testExpandItemTemplateEncodesId', () => {
    // 1.Arrange
    useApiDiscoveryStore.setState({ ready: true, index: SAMPLE_INDEX });

    // 2.Act
    const expanded = expandItemTemplate('cars', 'a/b c');

    // 3.Assert
    expect(expanded).toBe(`http://localhost${apiBasePath()}/cars/a%2Fb%20c`);
  });

  it.each(['brands', 'users'] as const)(
    'testExpandItemTemplateThrowsWhenTemplateIsMissingFor_%s',
    (collection) => {
      // 1.Arrange
      useApiDiscoveryStore.setState({ ready: true, index: SAMPLE_INDEX });

      // 2.Act / 3.Assert
      expect(() => expandItemTemplate(collection, '1')).toThrow(
        `api.discovery.missingItemTemplate:${collection}`,
      );
    },
  );
});
