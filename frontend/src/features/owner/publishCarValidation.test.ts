import { describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import {
  currentCarYearMax,
  normalizePlate,
  publishValidationMessage,
  validateGalleryFiles,
  validateInsuranceFile,
  validatePublishCarYear,
  validatePublishDescription,
  validatePublishMinimumRentalDays,
  validatePublishNewBrandName,
  validatePublishNewModelName,
  validatePublishPlate,
} from './publishCarValidation';

const MEGABYTE = 1024 * 1024;

function file(name: string, type: string, size = 1): File {
  const result = new File(['x'], name, { type });
  Object.defineProperty(result, 'size', { value: size });
  return result;
}

const PHOTO = file('car.jpg', 'image/jpeg');
const VIDEO = file('clip.mp4', 'video/mp4');

describe('the fields of the publish form', () => {
  it.each([
    ['', 'plateRequired'],
    ['AB12', 'plateSize'],
    ['AB123CD', null],
    ['ab 123-cd', null],
  ])('testThePlate_%s', (plate, error) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validatePublishPlate(plate)).toBe(error && `owner.publish.errors.${error}`);
  });

  it('testAPlateKeepsOnlyItsLettersAndDigits', () => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(normalizePlate('ab 123-cd')).toBe('AB123CD');
  });

  it.each([
    ['', null],
    ['19a0', 'yearInvalid'],
    ['1885', 'yearMin'],
    ['1886', null],
    [String(currentCarYearMax()), null],
    [String(currentCarYearMax() + 1), 'yearMax'],
  ])('testTheYear_%s', (year, error) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validatePublishCarYear(year)).toBe(error && `owner.publish.errors.${error}`);
  });

  it.each([
    [' ', 'brandRequired'],
    ['T', 'brandSize'],
    ['T'.repeat(31), 'brandSize'],
    ['Tesla', null],
  ])('testTheNameOfANewBrand_%s', (name, error) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validatePublishNewBrandName(name)).toBe(error && `owner.publish.errors.${error}`);
  });

  it.each([
    [' ', 'modelRequired'],
    ['3'.repeat(31), 'modelSize'],
    ['3', null],
  ])('testTheNameOfANewModel_%s', (name, error) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validatePublishNewModelName(name)).toBe(error && `owner.publish.errors.${error}`);
  });

  it.each([
    ['', 'minimumRentalDaysInvalid'],
    ['0', 'minimumRentalDaysInvalid'],
    ['2.7', 'minimumRentalDaysInvalid'],
    ['1', null],
    ['30', null],
    ['31', 'minimumRentalDaysTooLong'],
  ])('testTheMinimumRentalDays_%s', (days, error) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validatePublishMinimumRentalDays(days)).toBe(error && `owner.publish.errors.${error}`);
  });

  it.each([
    [201, 'descriptionSize'],
    [200, null],
  ])('testTheDescription_of%iCharacters', (length, error) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validatePublishDescription('x'.repeat(length))).toBe(error && `owner.publish.errors.${error}`);
  });
});

describe('validateGalleryFiles', () => {
  it.each([
    ['no files', [], 'picturesRequired'],
    ['more files than allowed', Array.from({ length: 9 }, () => PHOTO), 'picturesMax'],
    ['a file that is not media', [file('notes.txt', 'text/plain')], 'notGalleryMedia'],
    ['a photo without a type', [file('car.jpg', '')], null],
    ['an SVG image', [PHOTO, file('logo.svg', 'image/svg+xml')], 'notGalleryMedia'],
    ['a HEIC photo', [PHOTO, file('car.heic', 'image/heic')], 'notGalleryMedia'],
    ['a BMP image', [PHOTO, file('car.bmp', 'image/bmp')], 'notGalleryMedia'],
    ['a heavy image', [file('car.jpg', 'image/jpeg', 20 * MEGABYTE + 1)], 'imageTooLarge'],
    ['a heavy video', [PHOTO, file('clip.mp4', 'video/mp4', 25 * MEGABYTE + 1)], 'videoTooLarge'],
    ['only a video', [VIDEO], 'photoRequired'],
    ['a photo and a video', [PHOTO, VIDEO], null],
  ])('testTheGallery_%s', (_case, files, error) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validateGalleryFiles(files)).toBe(error && `owner.publish.errors.${error}`);
  });
});

describe('validateInsuranceFile', () => {
  it.each([
    ['no file', null, null],
    ['a PDF', file('policy.pdf', 'application/pdf'), null],
    ['a PDF of the maximum size', file('policy.pdf', 'application/pdf', 5 * MEGABYTE), null],
    ['a photo', file('policy.webp', 'image/webp'), null],
    ['an image type the server does not take', file('policy.svg', 'image/svg+xml'), 'insuranceInvalid'],
    ['a text file', file('policy.txt', 'text/plain'), 'insuranceInvalid'],
    ['a file without a type', file('policy', ''), 'insuranceInvalid'],
    ['an empty PDF', file('policy.pdf', 'application/pdf', 0), 'insuranceEmpty'],
    ['a heavy PDF', file('policy.pdf', 'application/pdf', 5 * MEGABYTE + 1), 'insuranceTooLarge'],
  ])('testTheInsurance_%s', (_case, insurance, error) => {
    // 1.Arrange / 2.Act / 3.Assert
    expect(validateInsuranceFile(insurance)).toBe(error && `owner.publish.errors.${error}`);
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
