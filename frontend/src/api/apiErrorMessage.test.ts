import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import i18n from '../i18n';
import { reservationActionError } from '../features/reservations/reservationError';
import { resolveApiErrorMessage } from './apiErrorMessage';
import { ApiError } from './client';

describe('errors of an upload the server rejects', () => {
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
    const message = resolveApiErrorMessage(i18n.t, err, 'owner.publish.errors.failed');

    // 3.Assert
    expect(message).toBe(expected);
  });

  it('testAnUploadOverTheWholeRequestLimitIsNamedInEnglishToo', () => {
    // 1.Arrange
    const err = new ApiError(413, { status: 413, code: 'error.payloadTooLarge', message: 'server text' });

    // 2.Act
    const message = resolveApiErrorMessage(i18n.getFixedT('en'), err, 'owner.publish.errors.failed');

    // 3.Assert
    expect(message).toBe('The submitted data is too large.');
  });

  it('testAReceiptOverTheLimitSaysSoInsteadOfTheGenericActionError', () => {
    // 1.Arrange
    const err = new ApiError(413, {
      status: 413,
      code: 'reservation.paymentReceipt.tooLarge',
      message: 'server text',
    });

    // 2.Act
    const message = reservationActionError(i18n.t, err, 'detail');

    // 3.Assert
    expect(message).toBe('El comprobante supera el tamaño máximo permitido.');
  });

  it.each([
    ['reservation.paymentReceipt.required', 'Subí el comprobante de pago antes de confirmar la reserva.'],
    ['reservation.accept.notPending', 'Solo se puede confirmar una reserva pendiente.'],
  ])('testConfirmingThePaymentExplainsTheConflict %s', (code, expected) => {
    // 1.Arrange
    const err = new ApiError(409, { status: 409, code, message: 'server text' });

    // 2.Act
    const message = reservationActionError(i18n.t, err, 'detail');

    // 3.Assert
    expect(message).toBe(expected);
  });

  it.each([
    ['error.invalidPage', 'La página tiene que ser 1 o mayor.'],
    ['error.unknownSort', 'Ese orden no está disponible para este listado.'],
  ])('testAListRequestTheServerRejectsExplainsWhy %s', (code, expected) => {
    // 1.Arrange
    const err = new ApiError(400, { status: 400, code, message: 'server text' });

    // 2.Act
    const message = resolveApiErrorMessage(i18n.t, err, 'res.list.error');

    // 3.Assert
    expect(message).toBe(expected);
  });
});
