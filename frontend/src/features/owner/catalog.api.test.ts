import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { useApiDiscoveryStore } from '../../api/apiDiscovery';
import type { BrandDto } from '../admin/types';
import { createModel, fetchBrands } from './api';

const BRANDS = 'http://localhost/api/brands';
const LAST_PAGE = `${BRANDS}?page=2&pageSize=8`;

describe('fetchBrands', () => {
  beforeEach(() => {
    useApiDiscoveryStore.setState({
      ready: true,
      index: { links: { self: 'http://localhost/api/' }, resources: { brands: { href: BRANDS } } },
    });
  });

  afterEach(() => {
    vi.unstubAllGlobals();
    useApiDiscoveryStore.setState({ ready: false, index: null });
  });

  it('testGathersEveryPageWithoutAskingForASize', async () => {
    // 1.Arrange — a server that rejects any size the client picks
    vi.stubGlobal('fetch', async (url: string) => {
      if (url === LAST_PAGE) return new Response(JSON.stringify([{ name: 'Volvo' }]));
      if (url.includes('pageSize')) return new Response(null, { status: 400 });
      return new Response(JSON.stringify([{ name: 'Audi' }, { name: 'Fiat' }]), {
        headers: { Link: `<${LAST_PAGE}>; rel="next"` },
      });
    });

    // 2.Act
    const { data } = await fetchBrands();

    // 3.Assert
    expect(data.map((brand) => brand.name)).toEqual(['Audi', 'Fiat', 'Volvo']);
  });
});

describe('createModel', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('testPostsTheModelToTheModelsLinkOfItsBrand', async () => {
    // 1.Arrange
    const models = `${BRANDS}/3/models`;
    const brand = { name: 'Fiat', validated: true, links: { self: `${BRANDS}/3`, models } } as BrandDto;
    vi.stubGlobal('fetch', async (url: string, init: RequestInit) =>
      new Response(JSON.stringify({ name: 'Cronos', links: { self: `${url}/7` }, sent: JSON.parse(String(init.body)) }), {
        status: init.method === 'POST' ? 201 : 405,
      }));

    // 2.Act
    const { data } = await createModel(brand, 'Cronos', 'sedan');

    // 3.Assert
    expect(data).toEqual({
      name: 'Cronos',
      links: { self: `${models}/7` },
      sent: { name: 'Cronos', type: 'sedan' },
    });
  });
});
