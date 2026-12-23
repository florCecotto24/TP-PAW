import { afterEach, describe, expect, it } from 'vitest';

import i18n from '../../i18n';
import { formatFileSize, isAllowedChatFile, validateChatFile } from './chatAttachment';

const MAX_MB = 1;

function fileOf(name: string, type: string, size: number): File {
  const file = new File(['x'], name, { type });
  Object.defineProperty(file, 'size', { value: size });
  return file;
}

describe('validateChatFile', () => {
  it('testNoFileIsAnInvalidType', () => {
    // 1.Arrange / 2.Act
    const error = validateChatFile(null, MAX_MB);

    // 3.Assert
    expect(error).toBe('invalidType');
  });

  it('testAFileOverTheLimitIsTooLarge', () => {
    // 1.Arrange
    const file = fileOf('photo.png', 'image/png', 1024 * 1024 + 1);

    // 2.Act
    const error = validateChatFile(file, MAX_MB);

    // 3.Assert
    expect(error).toBe('tooLarge');
  });

  it('testAFileOfExactlyTheLimitIsAccepted', () => {
    // 1.Arrange
    const file = fileOf('photo.png', 'image/png', 1024 * 1024);

    // 2.Act
    const error = validateChatFile(file, MAX_MB);

    // 3.Assert
    expect(error).toBeNull();
  });

  it('testAFileOfNoBytesIsEmpty', () => {
    // 1.Arrange
    const file = fileOf('contract.pdf', 'application/pdf', 0);

    // 2.Act
    const error = validateChatFile(file, MAX_MB);

    // 3.Assert
    expect(error).toBe('empty');
  });

  it('testAnExecutableIsAnInvalidType', () => {
    // 1.Arrange
    const file = fileOf('setup.exe', 'application/x-msdownload', 10);

    // 2.Act
    const error = validateChatFile(file, MAX_MB);

    // 3.Assert
    expect(error).toBe('invalidType');
  });
});

describe('isAllowedChatFile', () => {
  it.each<{ name: string; type: string; expected: boolean }>([
    { name: 'contract.PDF', type: '', expected: true },
    { name: 'photo', type: 'image/webp', expected: true },
    { name: 'photo.webp', type: 'application/octet-stream', expected: true },
    { name: 'report.docx', type: '', expected: true },
    { name: 'prices.xlsx', type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', expected: true },
    { name: 'scan.heic', type: 'image/heic', expected: false },
    { name: 'logo.svg', type: 'image/svg+xml', expected: false },
    { name: 'a.exe', type: 'application/msword', expected: false },
    { name: 'invoice.html', type: 'text/plain', expected: false },
    { name: 'a.exe.', type: 'text/plain', expected: false },
    { name: 'receipt', type: 'application/pdf', expected: true },
    { name: 'prices.csv', type: 'application/vnd.ms-excel', expected: true },
    { name: 'photo.jpe', type: 'image/jpeg', expected: true },
    { name: 'photo.pjpeg', type: 'image/jpeg', expected: true },
    { name: 'photo.pjp', type: 'image/jpeg', expected: true },
    { name: 'photo.bmp', type: 'image/bmp', expected: false },
    { name: 'photo.bmp', type: '', expected: false },
    { name: 'page.pdf', type: 'text/html', expected: false },
    { name: 'clip', type: 'video/quicktime', expected: true },
    { name: 'notes', type: 'text/html', expected: false },
    { name: 'script.sh', type: 'application/x-sh', expected: false },
  ])('testA $name file of type $type is allowed $expected', ({ name, type, expected }) => {
    // 1.Arrange
    const file = fileOf(name, type, 10);

    // 2.Act
    const allowed = isAllowedChatFile(file);

    // 3.Assert
    expect(allowed).toBe(expected);
  });
});

describe('formatFileSize', () => {
  afterEach(async () => {
    await i18n.changeLanguage('es');
  });

  it.each<{ language: string; bytes: number; expected: string }>([
    { language: 'es', bytes: 512, expected: '512 B' },
    { language: 'es', bytes: 1536, expected: '1,5 KB' },
    { language: 'es', bytes: 5 * 1024 * 1024, expected: '5,0 MB' },
    { language: 'es', bytes: -1, expected: '' },
    { language: 'en', bytes: 1536, expected: '1.5 KB' },
    { language: 'en', bytes: 5 * 1024 * 1024, expected: '5.0 MB' },
  ])('testFormats $bytes bytes in $language as $expected', async ({ language, bytes, expected }) => {
    // 1.Arrange
    await i18n.changeLanguage(language);

    // 2.Act
    const label = formatFileSize(bytes);

    // 3.Assert
    expect(label).toBe(expected);
  });
});
