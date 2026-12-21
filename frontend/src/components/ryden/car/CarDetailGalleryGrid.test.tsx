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

  it('testTokenItemsAreFetchedWithTheSessionNotLinked', async () => {
    // 1.Arrange
    vi.mocked(sessionClient.getBlob).mockResolvedValue(null as never);

    // 2.Act
    const { container } = render(
      <CarDetailGalleryGrid
        modalId="m"
        mediaItems={[{ url: '/cars/1/pictures/2', withToken: true }]}
      />,
    );

    // 3.Assert — no plain <img src> to the API: the bytes go through getBlob
    await waitFor(() => expect(sessionClient.getBlob).toHaveBeenCalledWith('/cars/1/pictures/2', { query: { size: 'medium' } }));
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
