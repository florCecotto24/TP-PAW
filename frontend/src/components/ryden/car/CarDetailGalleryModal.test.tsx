import { act, cleanup, render, waitFor } from '@testing-library/react';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { sessionClient } from '../../../session/sessionStore';
import CarDetailGalleryModal from './CarDetailGalleryModal';

vi.mock('../../../session/sessionStore', async (importOriginal) => {
  const original = await importOriginal<typeof import('../../../session/sessionStore')>();
  return { ...original, sessionClient: { getBlob: vi.fn() } };
});

function renderModal(mediaItems: Array<{ url: string; withToken?: boolean }>) {
  return render(<CarDetailGalleryModal modalId="m" carouselId="c" mediaItems={mediaItems} />);
}

describe('CarDetailGalleryModal', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
    URL.createObjectURL = () => 'blob:original';
    URL.revokeObjectURL = () => {};
    vi.mocked(sessionClient.getBlob).mockImplementation((async (path: string) =>
      path === '/cars/1/pictures/2' ? new Blob(['bytes']) : null) as never);
  });

  afterEach(() => {
    cleanup();
  });

  it('testTokenPicturesAreNotShownBeforeTheModalOpens', async () => {
    // 1.Arrange / 2.Act
    const { container } = renderModal([{ url: '/cars/1/pictures/2', withToken: true }]);
    await act(async () => {});

    // 3.Assert
    expect(container.querySelector('.carousel-item img')).toBeNull();
  });

  it('testTokenPicturesAreShownOnceTheModalOpens', async () => {
    // 1.Arrange
    const { container } = renderModal([{ url: '/cars/1/pictures/2', withToken: true }]);

    // 2.Act
    act(() => {
      container.querySelector('#m')?.dispatchEvent(new Event('show.bs.modal'));
    });

    // 3.Assert
    await waitFor(() => expect(container.querySelector('.carousel-item img[src^="blob:"]')).not.toBeNull());
  });

  it('testPublicPicturesStayALazyPlainImage', () => {
    // 1.Arrange / 2.Act
    const { container } = renderModal([{ url: '/cars/1/pictures/2' }]);

    // 3.Assert
    expect(container.querySelector('.carousel-item img.car-detail-carousel-img[loading="lazy"]')).not.toBeNull();
  });
});
