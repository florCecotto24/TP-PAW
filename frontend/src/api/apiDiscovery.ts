import { create } from 'zustand';

import type { HypermediaClient } from './client';
import { useClientConfigStore } from './clientConfig';
import { MediaTypes } from './mediaTypes';
import { hrefToRelativeApiPath } from './uri';

export interface ApiIndexResourceDescriptor {
  /** Absolute href of a top-level resource. */
  href?: string;
  /** Where a nested resource is; the links of its parent carry it already filled in. */
  hrefTemplate?: string;
  /** RFC 6570-style canonical item URI template published by the API index. */
  itemTemplate?: string;
  queryParams?: string[];
  /** Query params of a GET on `itemTemplate`, if it takes any. */
  itemQueryParams?: string[];
  /** Body MIME types by verb: POST and PUT on `href`, PATCH on `itemTemplate`. */
  accepts?: Record<string, string[]>;
  /** MIME types of each part of a multipart POST. */
  formParts?: Record<string, string[]>;
  /** MIME types a GET on `href` can answer. */
  representations?: string[];
  /** MIME types a GET on `itemTemplate` can answer. */
  itemRepresentations?: string[];
}

/** Relations of {@code GET /api/} ({@code ApiIndexLinks} in openapi.yaml). */
export interface ApiIndexLinks {
  self: string;
  config?: string;
  users?: string;
  cars?: string;
  reservations?: string;
  reviews?: string;
  brands?: string;
  neighborhoods?: string;
}

export interface ApiIndexDto {
  links: ApiIndexLinks;
  resources: Record<string, ApiIndexResourceDescriptor>;
}

/** Collection names published by {@code GET /api/} {@code resources}. */
export type ApiCollectionName =
  | 'cars'
  | 'brands'
  | 'neighborhoods'
  | 'reservations'
  | 'users'
  | 'reviews';

interface ApiDiscoveryState {
  ready: boolean;
  index: ApiIndexDto | null;
  load: (client: HypermediaClient) => Promise<void>;
  collectionPath: (name: ApiCollectionName) => string;
  itemTemplate: (name: ApiCollectionName) => string | null;
}

export const useApiDiscoveryStore = create<ApiDiscoveryState>((set, get) => ({
  ready: false,
  index: null,
  load: async (client) => {
    // ready means a successful discovery load; failures stay !ready so callers can retry
    // and the shell can gate routes until templates exist.
    if (get().ready && get().index != null) {
      return;
    }
    try {
      const res = await client.get<ApiIndexDto>('/', {
        accept: MediaTypes.api,
        anonymous: true,
      });
      set({ index: res.data, ready: true });
      void useClientConfigStore.getState().load(client, res.data?.links?.config);
    } catch {
      set({ index: null, ready: false });
    }
  },
  collectionPath: (name) => {
    const index = get().index;
    const href = index?.resources?.[name]?.href ?? index?.links?.[name];
    if (!href) {
      throw new Error(`api.discovery.missingCollection:${name}`);
    }
    return hrefToRelativeApiPath(href);
  },
  itemTemplate: (name) => get().index?.resources?.[name]?.itemTemplate ?? null,
}));

/** Synchronous accessor for modules that cannot subscribe to the store. */
export function getCollectionPath(name: ApiCollectionName): string {
  return useApiDiscoveryStore.getState().collectionPath(name);
}

/**
 * Expands an item template explicitly published by API discovery. Route IDs are
 * only used for bookmark/deep-link recovery; normal navigation must keep
 * following the item's {@code links.self}.
 */
export function expandItemTemplate(name: ApiCollectionName, id: string): string {
  const template = useApiDiscoveryStore.getState().itemTemplate(name);
  if (!template || !template.includes('{id}')) {
    throw new Error(`api.discovery.missingItemTemplate:${name}`);
  }
  return template.replace(/\{id\}/g, encodeURIComponent(id));
}

export function collectionQueryPath(
  name: ApiCollectionName,
  params: Record<string, string | undefined | null> = {},
): string {
  const base = getCollectionPath(name);
  const search = new URLSearchParams();
  for (const [key, value] of Object.entries(params)) {
    if (value != null && value !== '') {
      search.set(key, value);
    }
  }
  const qs = search.toString();
  return qs ? `${base}?${qs}` : base;
}
