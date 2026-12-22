import { describe, expect, it } from 'vitest';

import { formatFileSize, isAllowedChatFile, validateChatFile } from './chatAttachment';

const MAX_MB = 1;

function fileOf(name: string, type: string, size: number): File {
  const file = new File(['x'], name, { type });
  Object.defineProperty(file, 'size', { value: size });
  return file;
}

describe('validateChatFile', () => {
  it('testNoFileIsAnInvalidType', () => {
    // 2.Act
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
    { name: 'scan', type: 'image/heic', expected: true },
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
  it.each<{ bytes: number; expected: string }>([
    { bytes: 512, expected: '512 B' },
    { bytes: 1536, expected: '1.5 KB' },
    { bytes: 5 * 1024 * 1024, expected: '5.0 MB' },
    { bytes: -1, expected: '' },
  ])('testFormats $bytes bytes as $expected', ({ bytes, expected }) => {
    // 2.Act
    const label = formatFileSize(bytes);

    // 3.Assert
    expect(label).toBe(expected);
  });
});
