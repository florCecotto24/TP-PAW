import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { describe, expect, it } from 'vitest';
import en from './locales/en.json';
import es from './locales/es.json';

const BUNDLE_DIR = resolve(
  dirname(fileURLToPath(import.meta.url)),
  '../../../webapp/src/main/resources/messages/exception',
);

const BUNDLES = ['exception-messages.properties', 'exception-messages_es.properties'];

const CODES_OUTSIDE_THE_BUNDLE = [
  'invalid_credentials',
  'invalid_token',
  'token_expired',
  'password_reset_required',
  'login_rate_limited',
  'otp_rate_limited',
  'bad_request',
];

// Generic status slugs of WebApplicationExceptionMapper: each screen words them by status.
const STATUS_SLUGS = [
  'forbidden',
  'method_not_allowed',
  'not_acceptable',
  'unsupported_media_type',
  'internal_server_error',
];

function bundleCodes(): string[] {
  const codes = BUNDLES.flatMap((bundle) =>
    readFileSync(resolve(BUNDLE_DIR, bundle), 'utf8')
      .split('\n')
      .filter((line) => line.includes('=') && !line.startsWith('#'))
      .map((line) => line.slice(0, line.indexOf('=')).trim()),
  );
  return [...new Set(codes)];
}

function bundleText(bundle: string, code: string): string | undefined {
  return readFileSync(resolve(BUNDLE_DIR, bundle), 'utf8')
    .split(/\r?\n/)
    .find((line) => line.startsWith(`${code}=`))
    ?.slice(code.length + 1);
}

function byCodeOf(catalog: unknown): Record<string, string> {
  return (catalog as { error: { byCode: Record<string, string> } }).error.byCode;
}

describe('error codes the API sends', () => {
  it.each([
    ['es', es],
    ['en', en],
  ])('testEveryBundleCodeHasItsTextInTheSpa%s', (_lang, catalog) => {
    // 1.Arrange
    const byCode = byCodeOf(catalog);

    // 2.Act
    const missing = bundleCodes().filter((code) => !byCode[code]);

    // 3.Assert
    expect(missing).toEqual([]);
  });

  it.each([
    ['es', es],
    ['en', en],
  ])('testEveryCodeOutsideTheBundleHasItsTextInTheSpa%s', (_lang, catalog) => {
    // 1.Arrange
    const byCode = byCodeOf(catalog);

    // 2.Act
    const missing = CODES_OUTSIDE_THE_BUNDLE.filter((code) => !byCode[code]);

    // 3.Assert
    expect(missing).toEqual([]);
  });

  it.each([
    ['es', es, 'exception-messages_es.properties', /se levanta/],
    ['en', en, 'exception-messages.properties', /is lifted/],
  ])('testTheRefusalToUnblockADebtorPromisesNoAutomaticUnblock%s', (_lang, catalog, bundle, promise) => {
    // 1.Arrange — a block set by an admin stays after the receipts are uploaded
    const code = 'admin.unblock.refundsOverdue';

    // 2.Act
    const shown = byCodeOf(catalog)[code];

    // 3.Assert
    expect(shown).not.toMatch(promise);
    expect(shown).toBe(bundleText(bundle, code));
  });

  it.each([
    ['es', 'admin.promote.notAdmin', es, 'exception-messages_es.properties', /promover/],
    ['en', 'admin.promote.notAdmin', en, 'exception-messages.properties', /promote/],
    ['es', 'admin.pause.cannotPauseAdminCar', es, 'exception-messages_es.properties', /otro/],
    ['en', 'admin.pause.cannotPauseAdminCar', en, 'exception-messages.properties', /another/],
  ])('testTheAdminRefusalFitsEveryRequestThatGetsIt_%s_%s', (_lang, code, catalog, bundle, tooNarrow) => {
    // 1.Arrange — one answers any change only an admin makes; the other, also a pause of the admin's own car
    const byCode = byCodeOf(catalog);

    // 2.Act
    const texts = [byCode[code], bundleText(bundle, code)];

    // 3.Assert
    for (const text of texts) {
      expect(text).toBeTruthy();
      expect(text).not.toMatch(tooNarrow);
    }
  });

  it.each([
    ['es', es],
    ['en', en],
  ])('testStatusSlugsKeepTheTextOfTheirScreen%s', (_lang, catalog) => {
    // 1.Arrange
    const byCode = byCodeOf(catalog);

    // 2.Act
    const worded = STATUS_SLUGS.filter((code) => byCode[code]);

    // 3.Assert
    expect(worded).toEqual([]);
  });
});
