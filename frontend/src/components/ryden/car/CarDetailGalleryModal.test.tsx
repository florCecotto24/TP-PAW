import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { sessionClient, useSessionStore } from '../../../session/sessionStore';
import CarDetailGalleryModal from './CarDetailGalleryModal';

vi.mock('../../../session/sessionStore', async (importOriginal) => {
  const original = await importOriginal<typeof import('../../../session/sessionStore')>();
  return { ...original, sessionClient: { getBlob: vi.fn() } };
});

const ITEMS = [
  { url: '/api/cars/1/pictures/1', previewUrl: '/api/cars/1/pictures/1?size=medium' },
  { url: '/api/cars/1/pictures/2', previewUrl: '/api/cars/1/pictures/2?size=medium' },
  { url: '/api/cars/1/pictures/3', previewUrl: '/api/cars/1/pictures/3?size=medium' },
];

describe('CarDetailGalleryModal', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('en');
    URL.createObjectURL = () => 'blob:original';
    URL.revokeObjectURL = () => {};
    vi.mocked(sessionClient.getBlob).mockImplementation((async (path: string) =>
      path === '/cars/1/pictures/2' ? new Blob(['bytes']) : null) as never);
  });

  afterEach(() => {
    cleanup();
    useSessionStore.setState({ status: 'anonymous' });
  });

  it('testShowsTheRequestedPhotoIndexWhenOpened', () => {
    // 1.Arrange / 2.Act
    render(
      <CarDetailGalleryModal
        open
        activeIndex={2}
        onSelectIndex={vi.fn()}
        onClose={vi.fn()}
        mediaItems={ITEMS}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 3.Assert
    expect(screen.getByAltText('Photo 3 of Toyota Corolla')).toHaveAttribute(
      'src',
      '/api/cars/1/pictures/3',
    );
  });

  it('testAPhotoTheApiRefusesToAPlainLinkIsFetchedWithTheSession', async () => {
    // 1.Arrange
    useSessionStore.setState({ status: 'authenticated' });
    render(
      <CarDetailGalleryModal
        open
        activeIndex={0}
        onSelectIndex={vi.fn()}
        onClose={vi.fn()}
        mediaItems={[{ url: '/cars/1/pictures/2' }]}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 2.Act
    fireEvent.error(screen.getByAltText('Photo 1 of Toyota Corolla'));

    // 3.Assert
    await waitFor(() =>
      expect(screen.getByAltText('Photo 1 of Toyota Corolla')).toHaveAttribute('src', 'blob:original'),
    );
  });

  it.each([
    ['Previous', 0],
    ['Next', 2],
  ])('testNavigationButton_%sSelectsAdjacentPhoto', (label, expectedIndex) => {
    // 1.Arrange
    let selected: number | null = null;
    render(
      <CarDetailGalleryModal
        open
        activeIndex={1}
        onSelectIndex={(idx) => {
          selected = idx;
        }}
        onClose={vi.fn()}
        mediaItems={ITEMS}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: label }));

    // 3.Assert
    expect(selected).toBe(expectedIndex);
  });

  it.each([
    ['ArrowLeft', 0],
    ['ArrowRight', 2],
  ])('testArrowKey_%sStepsToAdjacentPhoto', (key, expectedIndex) => {
    // 1.Arrange
    let selected: number | null = null;
    render(
      <CarDetailGalleryModal
        open
        activeIndex={1}
        onSelectIndex={(idx) => {
          selected = idx;
        }}
        onClose={vi.fn()}
        mediaItems={ITEMS}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 2.Act
    fireEvent.keyDown(window, { key });

    // 3.Assert
    expect(selected).toBe(expectedIndex);
  });

  it('testCloseButtonCallsOnClose', () => {
    // 1.Arrange
    let closed = false;
    render(
      <CarDetailGalleryModal
        open
        activeIndex={0}
        onSelectIndex={vi.fn()}
        onClose={() => {
          closed = true;
        }}
        mediaItems={ITEMS}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Close' }));

    // 3.Assert
    expect(closed).toBe(true);
  });

  it('testTokenPicturesAreNotShownBeforeTheModalOpens', async () => {
    // 1.Arrange / 2.Act
    render(
      <CarDetailGalleryModal
        open={false}
        activeIndex={0}
        onSelectIndex={vi.fn()}
        onClose={vi.fn()}
        mediaItems={[{ url: '/cars/1/pictures/2', withToken: true }]}
      />,
    );
    await act(async () => {});

    // 3.Assert
    expect(document.querySelector('.carousel-item img')).toBeNull();
  });

  it('testTokenPicturesAreShownOnceTheModalOpens', async () => {
    // 1.Arrange
    const { rerender } = render(
      <CarDetailGalleryModal
        open={false}
        activeIndex={0}
        onSelectIndex={vi.fn()}
        onClose={vi.fn()}
        mediaItems={[{ url: '/cars/1/pictures/2', withToken: true }]}
      />,
    );

    // 2.Act
    rerender(
      <CarDetailGalleryModal
        open
        activeIndex={0}
        onSelectIndex={vi.fn()}
        onClose={vi.fn()}
        mediaItems={[{ url: '/cars/1/pictures/2', withToken: true }]}
      />,
    );

    // 3.Assert
    await waitFor(() =>
      expect(document.querySelector('.carousel-item img[src^="blob:"]')).not.toBeNull(),
    );
  });

  it('testPublicPicturesStayALazyPlainImage', () => {
    // 1.Arrange / 2.Act
    render(
      <CarDetailGalleryModal
        open
        activeIndex={0}
        onSelectIndex={vi.fn()}
        onClose={vi.fn()}
        mediaItems={[{ url: '/cars/1/pictures/2' }]}
      />,
    );

    // 3.Assert
    expect(
      document.querySelector('.carousel-item img.car-detail-carousel-img[loading="lazy"]'),
    ).not.toBeNull();
  });
});
