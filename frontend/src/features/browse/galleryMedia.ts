import type { GalleryMediaItem } from '../../components/ryden';
import { apiAssetUrl, imageAssetUrl } from '../../api/uri';
import type { CarStatus, PictureDto } from './types';

/**
 * Gallery items for a car's pictures. The binaries of a car that is not active answer 404 to a plain
 * `<img src>` (no JWT), so those items are flagged to be fetched with the session token.
 */
export function picturesToGalleryMedia(
  pictures: PictureDto[],
  carStatus: CarStatus | undefined,
): GalleryMediaItem[] {
  const withToken = carStatus != null && carStatus !== 'active';
  return pictures.map((pic) => {
    const video = pic.kind === 'video';
    return {
      url: apiAssetUrl(pic.links.self),
      previewUrl: video || withToken ? undefined : imageAssetUrl(pic.links.self, 'medium'),
      video,
      contentType: pic.contentType,
      withToken,
    };
  });
}
