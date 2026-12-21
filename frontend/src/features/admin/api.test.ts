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

  it('testPatchCarStatusAsksThePrivateCarRepresentation', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.patch).mockResolvedValue(response({}) as never);

    // 2.Act
    await patchCarStatus('/cars/7', 'admin_paused');

    // 3.Assert
    expect(sessionClient.patch).toHaveBeenCalledWith(
      '/cars/7',
      { status: 'admin_paused' },
      { accept: MediaTypes.carPrivate, contentType: MediaTypes.car },
    );
  });

  it('testFetchAdminUserLinksGathersEveryPage', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.follow)
      .mockResolvedValueOnce(response([{ links: { self: '/users/1' } }], '/users?role=admin&page=2') as never)
      .mockResolvedValueOnce(response([{ links: { self: '/users/2' } }]) as never);

    // 2.Act
    const links = await fetchAdminUserLinks();

    // 3.Assert
    expect(links).toEqual(['/users/1', '/users/2']);
    expect(sessionClient.follow).toHaveBeenNthCalledWith(1, '/users?role=admin', { accept: MediaTypes.userPrivate });
  });
});
