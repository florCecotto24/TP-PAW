import { beforeEach, describe, expect, it, vi } from 'vitest';
import { MediaTypes } from '../../api/mediaTypes';
import { sessionClient } from '../../session/sessionStore';
import { fetchAdminUserLinks, patchCarStatus } from './api';

vi.mock('../../session/sessionStore', () => ({
  sessionClient: { patch: vi.fn(), follow: vi.fn() },
}));

vi.mock('../../api/apiDiscovery', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../api/apiDiscovery')>()),
  collectionQueryPath: (name: string, params: Record<string, string> = {}) =>
    `/${name}?${new URLSearchParams(params).toString()}`,
}));

function response<T>(data: T, next?: string) {
  return { data, status: 200, page: { next }, location: null, headers: new Headers() };
}

describe('admin api', () => {
  beforeEach(() => {
    vi.mocked(sessionClient.patch).mockReset();
    vi.mocked(sessionClient.follow).mockReset();
  });

  it('testPatchCarStatusReturnsThePrivateCarRepresentation', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.patch).mockImplementation((async (url: string, body: unknown, options: unknown) =>
      url === '/cars/7'
      && JSON.stringify(body) === JSON.stringify({ status: 'admin_paused' })
      && JSON.stringify(options) === JSON.stringify({ accept: MediaTypes.carPrivate, contentType: MediaTypes.car })
        ? response({ status: 'admin_paused' })
        : Promise.reject(new Error('unexpected patch'))) as never);

    // 2.Act
    const res = await patchCarStatus('/cars/7', 'admin_paused');

    // 3.Assert
    expect(res.data).toEqual({ status: 'admin_paused' });
  });

  it('testFetchAdminUserLinksGathersEveryPage', async () => {
    // 1.Arrange
    const firstPage = response([{ links: { self: '/users/1' } }], '/users?role=admin&page=2');
    const lastPage = response([{ links: { self: '/users/2' } }]);
    vi.mocked(sessionClient.follow).mockImplementation((async (url: string, options: unknown) => {
      if (JSON.stringify(options) !== JSON.stringify({ accept: MediaTypes.userPrivateList })) {
        return Promise.reject(new Error('unexpected accept'));
      }
      if (url === '/users?role=admin') return firstPage;
      if (url === '/users?role=admin&page=2') return lastPage;
      return Promise.reject(new Error('unexpected follow'));
    }) as never);

    // 2.Act
    const links = await fetchAdminUserLinks();

    // 3.Assert
    expect(links).toEqual(['/users/1', '/users/2']);
  });
});
