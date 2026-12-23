import { cleanup, fireEvent, render, waitFor } from '@testing-library/react';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import { sessionClient, useSessionStore } from '../../../session/sessionStore';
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
    useSessionStore.setState({ status: 'anonymous' });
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

  it('testAPhotoTheApiRefusesToAPlainLinkIsFetchedWithTheSession', async () => {
    // 1.Arrange
    useSessionStore.setState({ status: 'authenticated' });
    URL.createObjectURL = () => 'blob:medium-copy';
    URL.revokeObjectURL = () => {};
    vi.mocked(sessionClient.getBlob).mockImplementation((async (path: string) =>
      path === '/cars/1/pictures/2' ? new Blob(['bytes']) : null) as never);
    const { container } = render(
      <CarDetailGalleryGrid modalId="m" mediaItems={[{ url: '/cars/1/pictures/2' }]} />,
    );

    // 2.Act
    fireEvent.error(container.querySelector('img')!);

    // 3.Assert
    await waitFor(() => expect(container.querySelector('img[src^="blob:"]')).not.toBeNull());
  });

  it('testAVideoTheApiRefusesToAPlainLinkIsFetchedWithTheSession', async () => {
    // 1.Arrange
    useSessionStore.setState({ status: 'authenticated' });
    URL.createObjectURL = () => 'blob:video';
    URL.revokeObjectURL = () => {};
    vi.mocked(sessionClient.getBlob).mockImplementation((async (path: string) =>
      path === '/cars/1/pictures/3' ? new Blob(['bytes']) : null) as never);
    const { container } = render(
      <CarDetailGalleryGrid modalId="m" mediaItems={[{ url: '/cars/1/pictures/3', video: true }]} />,
    );

    // 2.Act
    fireEvent.error(container.querySelector('video')!);

    // 3.Assert
    await waitFor(() => expect(container.querySelector('video[src^="blob:"]')).not.toBeNull());
  });

  it('testAVisitorKeepsThePlainLinkOfAVideoThatFails', () => {
    // 1.Arrange
    const { container } = render(
      <CarDetailGalleryGrid modalId="m" mediaItems={[{ url: '/cars/1/pictures/3', video: true }]} />,
    );

    // 2.Act
    fireEvent.error(container.querySelector('video')!);

    // 3.Assert
    expect(container.querySelector('video')?.getAttribute('src')).toContain('/cars/1/pictures/3');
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
