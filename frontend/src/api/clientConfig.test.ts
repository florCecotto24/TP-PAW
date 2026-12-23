import { afterEach, beforeEach, describe, expect, it } from 'vitest';

import type { HypermediaClient } from './client';
import {
  CLIENT_CONFIG_FALLBACK,
  getClientConfig,
  getMaxReceiptBytes,
  megabytesToBytes,
  useClientConfigStore,
  type ClientConfigDto,
} from './clientConfig';
import { apiBasePath } from './uri';

const REMOTE_CONFIG: ClientConfigDto = {
  ...CLIENT_CONFIG_FALLBACK,
  maxBillableDays: 45,
  upload: {
    ...CLIENT_CONFIG_FALLBACK.upload,
    maxPaymentReceiptMegabytes: 8,
  },
};

const OTHER_CONFIG: ClientConfigDto = {
  ...CLIENT_CONFIG_FALLBACK,
  maxBillableDays: 99,
};

describe('clientConfig', () => {
  beforeEach(() => {
    useClientConfigStore.setState({ ready: false, config: null });
  });

  afterEach(() => {
    useClientConfigStore.setState({ ready: false, config: null });
  });

  it('testGetClientConfigReturnsFallbackBeforeLoading', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(getClientConfig()).toEqual(CLIENT_CONFIG_FALLBACK);
  });

  it('testLoadStoresRemoteConfigAndSkipsRefetchWhenReady', async () => {
    // 1.Arrange
    const firstClient = {
      get: async () => ({ data: REMOTE_CONFIG, page: {}, status: 200, headers: new Headers() }),
    } as unknown as HypermediaClient;
    const secondClient = {
      get: async () => ({ data: OTHER_CONFIG, page: {}, status: 200, headers: new Headers() }),
    } as unknown as HypermediaClient;

    // 2.Act
    await useClientConfigStore.getState().load(firstClient, `http://localhost${apiBasePath()}/config`);
    await useClientConfigStore.getState().load(secondClient, `http://localhost${apiBasePath()}/config`);

    // 3.Assert
    expect(useClientConfigStore.getState().ready).toBe(true);
    expect(getClientConfig().maxBillableDays).toBe(45);
  });

  it('testLoadFallsBackWhenConfigLinkIsMissing', async () => {
    // 1.Arrange
    const client = { get: async () => { throw new Error('must not be called'); } } as unknown as HypermediaClient;

    // 2.Act
    await useClientConfigStore.getState().load(client, null);

    // 3.Assert
    expect(useClientConfigStore.getState().ready).toBe(false);
    expect(getClientConfig()).toEqual(CLIENT_CONFIG_FALLBACK);
  });

  it('testLoadKeepsFallbackWhenRequestFails', async () => {
    // 1.Arrange
    const client = {
      get: async () => {
        throw new Error('offline');
      },
    } as unknown as HypermediaClient;

    // 2.Act
    await useClientConfigStore.getState().load(client, '/config');

    // 3.Assert
    expect(useClientConfigStore.getState().ready).toBe(false);
    expect(getClientConfig()).toEqual(CLIENT_CONFIG_FALLBACK);
  });

  it('testMegabytesToBytesConvertsBinaryMegabytes', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(megabytesToBytes(5)).toBe(5 * 1024 * 1024);
  });

  it('testGetMaxReceiptBytesUsesFallbackBeforeLoad', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(getMaxReceiptBytes()).toBe(CLIENT_CONFIG_FALLBACK.upload.maxPaymentReceiptMegabytes * 1024 * 1024);
  });

  it('testGetMaxReceiptBytesUsesLoadedConfig', () => {
    // 1.Arrange
    useClientConfigStore.setState({ ready: true, config: REMOTE_CONFIG });

    // 2.Act / 3.Assert
    expect(getMaxReceiptBytes()).toBe(8 * 1024 * 1024);
  });
});
