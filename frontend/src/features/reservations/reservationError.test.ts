import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../i18n';
import { ApiError } from '../../api/client';
import { reservationListError } from './reservationError';

describe('reservationListError', () => {
  let previousLanguage: string;

  beforeEach(async () => {
    previousLanguage = i18n.language;
    await i18n.changeLanguage('es');
  });

  afterEach(async () => {
    await i18n.changeLanguage(previousLanguage);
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
