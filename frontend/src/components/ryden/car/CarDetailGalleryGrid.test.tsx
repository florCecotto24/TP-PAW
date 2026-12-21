import { cleanup, render, waitFor } from '@testing-library/react';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { sessionClient } from '../../../session/sessionStore';
import CarDetailGalleryGrid from './CarDetailGalleryGrid';

vi.mock('../../../session/sessionStore', async (importOriginal) => {
  const original = await importOriginal<typeof import('../../../session/sessionStore')>();
  return { ...original, sessionClient: { getBlob: vi.fn() } };
});

describe('CarDetailGalleryGrid', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testTokenItemsShowTheBlobTheSessionFetchedNotALinkToTheApi', async () => {
    // 1.Arrange
    URL.createObjectURL = () => 'blob:medium-copy';
    URL.revokeObjectURL = () => {};
    vi.mocked(sessionClient.getBlob).mockImplementation((async (path: string, options?: unknown) =>
      path === '/cars/1/pictures/2' && JSON.stringify(options) === JSON.stringify({ query: { size: 'medium' } })
        ? new Blob(['bytes'])
        : null) as never);

    // 2.Act
    const { container } = render(
      <CarDetailGalleryGrid
        modalId="m"
        mediaItems={[{ url: '/cars/1/pictures/2', withToken: true }]}
      />,
    );

    // 3.Assert
    await waitFor(() => expect(container.querySelector('img[src^="blob:"]')).not.toBeNull());
    expect(container.querySelector('img[src="/cars/1/pictures/2"]')).toBeNull();
  });

  it('testPublicItemsStayAPlainImage', () => {
    // 1.Arrange / 2.Act
    const { container } = render(
      <CarDetailGalleryGrid modalId="m" mediaItems={[{ url: '/cars/1/pictures/2' }]} />,
    );

    // 3.Assert
    expect(container.querySelector('img[src="/cars/1/pictures/2"]')).not.toBeNull();
  });
});
