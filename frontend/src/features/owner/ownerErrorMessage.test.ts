import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { ApiError } from '../../api/client';
import { ownerErrorMessage } from './ownerErrorMessage';

describe('ownerErrorMessage', () => {
  let previousLanguage: string;

  beforeEach(async () => {
    previousLanguage = i18n.language;
    await i18n.changeLanguage('es');
  });

  afterEach(async () => {
    await i18n.changeLanguage(previousLanguage);
  });

  it.each([
    [413, 'image.file.tooLarge', 'La imagen supera el tamaño máximo permitido.'],
    [413, 'car.gallery.video.tooLarge', 'El video supera el tamaño máximo permitido.'],
    [413, 'car.insurance.tooLarge', 'El archivo del seguro supera el tamaño máximo permitido.'],
    [413, 'error.payloadTooLarge', 'Los datos enviados son demasiado grandes.'],
    [400, 'car.gallery.tooManyItems', 'La galería del auto tiene más fotos y videos de los permitidos.'],
  ])('testPublishingExplainsA%dWithCode %s', (status, code, expected) => {
    // 1.Arrange
    const err = new ApiError(status, { status, code, message: 'server text' });

    // 2.Act
    const message = ownerErrorMessage(i18n.t, err, 'owner.publish.errors.failed');

    // 3.Assert
    expect(message).toBe(expected);
  });

  it('testAnUploadOverTheWholeRequestLimitIsNamedInEnglishToo', () => {
    // 1.Arrange
    const err = new ApiError(413, { status: 413, code: 'error.payloadTooLarge', message: 'server text' });

    // 2.Act
    const message = ownerErrorMessage(i18n.getFixedT('en'), err, 'owner.publish.errors.failed');

    // 3.Assert
    expect(message).toBe('The submitted data is too large.');
  });

  it('testATooManyAttemptsErrorSaysItsMinutes', () => {
    // 1.Arrange
    const err = new ApiError(
      429,
      { status: 429, code: 'user.otp.attemptsExceeded' },
      new Headers({ 'Retry-After': '120' }),
    );

    // 2.Act / 3.Assert
    expect(ownerErrorMessage(i18n.t, err, 'owner.publish.errors.failed')).toBe(
      'Demasiados intentos. Probá de nuevo en 2 minutos.',
    );
  });

  it('testAValidationTemplateOfTheServerIsWordedWithItsLimits', () => {
    // 1.Arrange
    const err = new ApiError(400, {
      status: 400,
      code: 'error.validation',
      errors: [{ field: 'plate', message: '{validation.plate.size}' }],
    });

    // 2.Act / 3.Assert
    expect(ownerErrorMessage(i18n.t, err, 'owner.publish.errors.failed')).toBe(
      'La patente debe tener entre 6 y 10 caracteres (solo letras y números).',
    );
  });

  it('testAConflictWithoutItsOwnTextIsTheOwnersConflictText', () => {
    // 1.Arrange
    const err = new ApiError(409, { status: 409, code: 'something.unmapped' });

    // 2.Act / 3.Assert
    expect(ownerErrorMessage(i18n.t, err, 'owner.publish.errors.failed')).toBe(
      i18n.t('owner.errors.conflict'),
    );
  });
});
