import { describe, expect, it } from 'vitest';
import { picturesToGalleryMedia } from './galleryMedia';
import type { PictureDto } from './types';

const IMAGE = { kind: 'image', contentType: 'image/jpeg', links: { self: '/cars/1/pictures/2' } } as unknown as PictureDto;
const VIDEO = { kind: 'video', contentType: 'video/mp4', links: { self: '/cars/1/pictures/3' } } as unknown as PictureDto;

describe('picturesToGalleryMedia', () => {
  it('testActiveCarLinksTheReducedCopyDirectly', () => {
    // 1.Arrange / 2.Act
    const [image] = picturesToGalleryMedia([IMAGE], 'active');

    // 3.Assert
    expect(image.withToken).toBe(false);
    expect(image.previewUrl).toContain('size=medium');
  });

  it.each(['paused', 'admin_paused'] as const)('testNonActiveCarFlagsEveryItemToBeFetchedWithTheToken_%s', (status) => {
    // 1.Arrange / 2.Act
    const items = picturesToGalleryMedia([IMAGE, VIDEO], status);

    // 3.Assert
    expect(items.map((i) => i.withToken)).toEqual([true, true]);
    expect(items.map((i) => i.video)).toEqual([false, true]);
    expect(items[0].previewUrl).toBeUndefined();
  });

  it('testAnActiveCarLeavesEveryItemPublic', () => {
    // 1.Arrange / 2.Act
    const items = picturesToGalleryMedia([IMAGE, VIDEO], 'active');

    // 3.Assert
    expect(items.map((i) => i.withToken)).toEqual([false, false]);
  });
});
