import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import en from './locales/en.json';
import es from './locales/es.json';

const BUNDLE_PATH = resolve(
  dirname(fileURLToPath(import.meta.url)),
  '../../../webapp/src/main/resources/messages/exception/exception-messages_es.properties',
);

const NOT_ERROR_CODES = new Set([
  'reservation.rider.carNotFound',
  'reservation.rider.cannotReserveOwnCar',
  'reservation.form.carNameTooLong',
  'reservation.form.deliveryLocationTooLong',
  'reservation.form.datetimeTooLong',
  'publish.availabilityRow.from.notNull',
  'publish.availabilityRow.until.notNull',
  'publish.availabilityRows.size.range',
  'publish.availabilityRows.size',
  'publish.description.size',
  'publish.startPointStreet.notBlank',
]);

function bundleCodes(): string[] {
  return readFileSync(BUNDLE_PATH, 'utf8')
    .split('\n')
    .filter((line) => line.includes('=') && !line.startsWith('#'))
    .map((line) => line.slice(0, line.indexOf('=')).trim())
    .filter((code) => !NOT_ERROR_CODES.has(code));
}

describe('error codes of the exception bundle', () => {
  it.each([
    ['es', es],
    ['en', en],
  ])('testEveryBundleCodeHasItsTextInTheSpa%s', (_lang, catalog) => {
    // 1.Arrange
    const byCode = (catalog as { error: { byCode: Record<string, string> } }).error.byCode;

    // 2.Act
    const missing = bundleCodes().filter((code) => !byCode[code]);

    // 3.Assert
    expect(missing).toEqual([]);
  });
});
