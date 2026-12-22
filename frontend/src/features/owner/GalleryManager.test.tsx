import { cleanup, render, screen } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import * as api from './api';
import GalleryManager from './GalleryManager';
import type { CarDto, PictureDto } from './types';

vi.mock('./api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./api')>()),
  fetchPictures: vi.fn(),
}));

const REASON = 'Un auto activo necesita al menos una foto: para quitar esta, subí otra o pausá el auto.';

function picture(id: number, kind: string): PictureDto {
  return { displayOrder: id, kind, links: { self: `/cars/7/pictures/${id}` } } as unknown as PictureDto;
}

async function renderGallery(status: string, kinds: string[]) {
  const car = { status, links: { self: '/cars/7', pictures: '/cars/7/pictures' } } as unknown as CarDto;
  vi.mocked(api.fetchPictures).mockResolvedValue({
    data: kinds.map((kind, i) => picture(i + 1, kind)),
    status: 200,
    page: {},
    location: null,
    headers: new Headers(),
  });
  render(<GalleryManager car={car} />);
  return screen.findAllByRole('button', { name: 'Quitar' });
}

describe('GalleryManager', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  beforeEach(() => {
    vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})));
  });

  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
    vi.clearAllMocks();
  });

  it('testTheLastPhotoOfAnActiveCarCannotBeRemovedAndSaysWhy', async () => {
    // 1.Arrange / 2.Act — a video does not replace the photo
    const [removePhoto, removeVideo] = await renderGallery('active', ['image', 'video']);

    // 3.Assert
    expect(removePhoto).toBeDisabled();
    expect(removePhoto).toHaveAccessibleDescription(REASON);
    expect(screen.getByText(REASON)).toBeVisible();
    expect(removeVideo).toBeEnabled();
  });

  it.each([
    ['active', ['image', 'image']],
    ['paused', ['image']],
  ])('testAPhotoCanBeRemovedWhenTheCarIs%sWithThePhotos%j', async (status, kinds) => {
    // 1.Arrange / 2.Act
    const [removePhoto] = await renderGallery(status, kinds);

    // 3.Assert
    expect(removePhoto).toBeEnabled();
    expect(screen.queryByText(REASON)).not.toBeInTheDocument();
  });
});
