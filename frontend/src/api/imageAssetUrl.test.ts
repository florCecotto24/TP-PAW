import { describe, expect, it } from 'vitest';

import { imageAssetUrl, profilePictureAssetUrl } from './uri';

describe('imageAssetUrl', () => {
  it('testAddsTheSizeParamToAnAbsoluteLink', () => {
    // 1.Arrange
    const link = 'http://api.example/paw-2026a-08/api/cars/3/pictures/7';
    // 2.Act
    const url = imageAssetUrl(link, 'thumb');
    // 3.Assert
    expect(url).toBe('http://api.example/paw-2026a-08/api/cars/3/pictures/7?size=thumb');
  });

  it('testAddsTheSizeParamToARelativeLink', () => {
    // 1.Arrange
    const link = '/cars/3/pictures/7';
    // 2.Act
    const url = imageAssetUrl(link, 'medium');
    // 3.Assert — still the API's own path, only the documented param is added
    expect(url).toMatch(/\/api\/cars\/3\/pictures\/7\?size=medium$/);
  });

  it('testKeepsTheQueryTheLinkAlreadyHas', () => {
    // 1.Arrange
    const link = 'http://api.example/api/reviews/5/image?v=2';
    // 2.Act
    const url = new URL(imageAssetUrl(link, 'thumb'));
    // 3.Assert
    expect(url.searchParams.get('v')).toBe('2');
  });

  it('testProfilePicturesAreAlwaysRequestedAsThumbs', () => {
    // 1.Arrange
    const links = { profilePicture: 'http://api.example/api/users/9/profile-picture' };
    // 2.Act
    const url = profilePictureAssetUrl(links);
    // 3.Assert
    expect(url).toBe('http://api.example/api/users/9/profile-picture?size=thumb');
  });
});
