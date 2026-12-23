import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest';

import i18n from '../../i18n';
import { ApiError } from '../../api/client';
import * as api from './api';
import GalleryManager from './GalleryManager';
import type { CarDto, PictureDto } from './types';

vi.mock('./api', async (importOriginal) => ({
  ...(await importOriginal<typeof import('./api')>()),
  addPicture: vi.fn(),
  deletePicture: vi.fn(),
  fetchPictures: vi.fn(),
}));

vi.mock('../../components/ryden', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../components/ryden')>()),
  AuthenticatedVideo: () => <div data-testid="video" />,
}));

const REASON = 'Un auto activo necesita al menos una foto: para quitar esta, subí otra o pausá el auto.';

function picture(id: number, kind: string): PictureDto {
  return { displayOrder: id, kind, links: { self: `/cars/7/pictures/${id}` } } as unknown as PictureDto;
}

function ok(kinds: string[]) {
  return {
    data: kinds.map((kind, i) => picture(i + 1, kind)),
    status: 200,
    page: {},
    location: null,
    headers: new Headers(),
  };
}

function mountGallery(status: string, kinds: string[], onChanged = () => {}) {
  const car = { status, links: { self: '/cars/7', pictures: '/cars/7/pictures' } } as unknown as CarDto;
  vi.mocked(api.fetchPictures).mockResolvedValue(ok(kinds));
  render(<GalleryManager car={car} onChanged={onChanged} />);
}

async function renderGallery(status: string, kinds: string[], onChanged?: () => void) {
  mountGallery(status, kinds, onChanged);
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

  it('testTheGalleryOfADeactivatedCarIsOnlyShown', async () => {
    // 1.Arrange / 2.Act
    mountGallery('deactivated', ['video']);

    // 3.Assert
    expect(await screen.findByTestId('video')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Quitar' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Agregar fotos / videos')).not.toBeInTheDocument();
  });

  it('testRemovingAPhotoTellsThePageAfterItIsGone', async () => {
    // 1.Arrange
    const kinds = ['image', 'image'];
    let photosWhenTold: number | null = null;
    const [removePhoto] = await renderGallery('active', kinds, () => { photosWhenTold = kinds.length; });
    vi.mocked(api.deletePicture).mockImplementation(async () => {
      kinds.pop();
      return ok([]);
    });

    // 2.Act
    fireEvent.click(removePhoto);
    fireEvent.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Quitar' }));

    // 3.Assert
    await waitFor(() => expect(photosWhenTold).toBe(1));
  });

  it('testTheFilesAddedBeforeTheGalleryFillsUpAreShownWithTheError', async () => {
    // 1.Arrange — the gallery has room for one of the two files
    const kinds = ['image'];
    await renderGallery('active', kinds);
    vi.mocked(api.fetchPictures).mockImplementation(async () => ok(kinds));
    vi.mocked(api.addPicture).mockImplementation(async () => {
      if (kinds.length === 2) throw new ApiError(400, { status: 400, code: 'car.gallery.tooManyItems' });
      kinds.push('image');
      return ok([]);
    });

    // 2.Act
    fireEvent.change(screen.getByLabelText('Agregar fotos / videos'), {
      target: { files: [new File(['a'], 'a.png'), new File(['b'], 'b.png')] },
    });

    // 3.Assert
    expect(await screen.findByRole('alert')).toHaveTextContent('más fotos y videos de los permitidos');
    await waitFor(() => expect(screen.getAllByRole('button', { name: 'Quitar' })).toHaveLength(2));
  });
});
