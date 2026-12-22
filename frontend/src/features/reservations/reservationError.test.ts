import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { ApiError } from '../../api/client';
import { receiptUploadError, reservationActionError, reservationListError } from './reservationError';

describe('reservation errors', () => {
  let previousLanguage: string;

  beforeEach(async () => {
    previousLanguage = i18n.language;
    await i18n.changeLanguage('es');
  });

  afterEach(async () => {
    await i18n.changeLanguage(previousLanguage);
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

  it('testAnOwnerWithoutPaymentDetailsIsNamedInsteadOfTheGenericConflict', () => {
    // 1.Arrange
    const err = new ApiError(409, {
      status: 409,
      code: 'reservation.rider.ownerPaymentDetailsUnavailable',
      message: 'server text',
    });

    // 2.Act
    const message = reservationActionError(i18n.t, err, 'new');

    // 3.Assert
    expect(message).toBe(
      'No pudimos encontrar los detalles de pago de este auto. Por favor, intentá de nuevo más tarde.',
    );
  });

  it('testAForbiddenActionSaysSoInItsSection', () => {
    // 1.Arrange
    const err = new ApiError(403, { status: 403, code: 'forbidden' });

    // 2.Act / 3.Assert
    expect(reservationActionError(i18n.t, err, 'detail')).toBe(i18n.t('res.detail.actionError.forbidden'));
  });

  it('testAReceiptThatTheServerRejectsWithoutACodeSaysTheUploadFailed', () => {
    // 1.Arrange
    const err = new ApiError(500, { status: 500 });

    // 2.Act / 3.Assert
    expect(receiptUploadError(i18n.t, err)).toBe(i18n.t('res.confirmation.uploadError'));
  });

  it('testAListTheApiRejectsWithAKnownCodeSaysWhy', () => {
    // 1.Arrange
    const err = new ApiError(400, { status: 400, code: 'error.unknownSort', message: 'server text' });

    // 2.Act
    const message = reservationListError(i18n.t, err);

    // 3.Assert
    expect(message).toBe('Ese orden no está disponible para este listado.');
  });

  it.each([
    ['an error code with no translation', new ApiError(500, { status: 500, code: 'not.a.known.code', message: 'x' })],
    ['a network failure', new TypeError('Failed to fetch')],
  ])('testAListThatFailsWith %s KeepsTheListMessage', (_case, err) => {
    // 2.Act
    const message = reservationListError(i18n.t, err);

    // 3.Assert
    expect(message).toBe('No se pudieron cargar las reservas.');
  });
});
