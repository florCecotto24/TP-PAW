import { describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import {
  PUBLISH_GALLERY_ERROR_KEYS,
  publishCarValidationErrors,
  publishValidationMessage,
  type PublishCarValidationInput,
} from './publishCarValidation';

const VALID: PublishCarValidationInput = {
  brandSel: 'urn:brand:1',
  modelSel: 'urn:model:1',
  newBrandName: '',
  newModelName: '',
  plate: 'AB123CD',
  year: '2020',
  description: '',
  pictures: [new File(['x'], 'car.jpg', { type: 'image/jpeg' })],
  insurance: null,
};

const EMPTY: PublishCarValidationInput = {
  ...VALID,
  brandSel: '',
  modelSel: '',
  plate: '',
  pictures: [],
};

describe('publishCarValidationErrors', () => {
  it('testValidFormHasNoErrors', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(publishCarValidationErrors(VALID)).toEqual([]);
  });

  it('testEmptyFormIncludesPhotoErrorWithFieldErrors', () => {
    // 1.Arrange / 2.Act
    const errors = publishCarValidationErrors(EMPTY);

    // 3.Assert
    expect(errors).toEqual([
      'owner.publish.errors.brandRequired',
      'owner.publish.errors.modelSelectRequired',
      'owner.publish.errors.plateRequired',
      'owner.publish.errors.picturesRequired',
    ]);
  });

  it('testVideoOnlySelectionFailsWithPhotoRequired', () => {
    // 1.Arrange
    const video = new File(['x'], 'clip.mp4', { type: 'video/mp4' });

    // 2.Act
    const errors = publishCarValidationErrors({ ...VALID, pictures: [video] });

    // 3.Assert
    expect(errors).toEqual(['owner.publish.errors.photoRequired']);
  });

  it('testPhotoErrorsAreGalleryKeys', () => {
    // 1.Arrange / 2.Act
    const [photoKey] = publishCarValidationErrors({ ...VALID, pictures: [] });

    // 3.Assert
    expect(PUBLISH_GALLERY_ERROR_KEYS.has(photoKey)).toBe(true);
  });
});

describe('publishValidationMessage', () => {
  it('testAValidationTemplateKeyIsWordedWithItsLimits', () => {
    // 1.Arrange
    const t = i18n.getFixedT('es');

    // 2.Act
    const message = publishValidationMessage(t, '{validation.description.size}');

    // 3.Assert
    expect(message).toBe('La descripción no puede superar los 200 caracteres.');
  });

  it('testAnUnknownValidationKeyHasNoWording', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(publishValidationMessage(i18n.getFixedT('es'), '{validation.unheardOf}')).toBeNull();
  });
});
