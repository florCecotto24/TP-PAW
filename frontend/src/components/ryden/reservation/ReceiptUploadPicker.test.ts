import { describe, expect, it } from 'vitest';

import { validateReceiptFile } from './ReceiptUploadPicker';

describe('validateReceiptFile', () => {
  it.each<{ name: string; type: string; error: string | null }>([
    { name: 'receipt.pdf', type: 'application/pdf', error: null },
    { name: 'receipt.webp', type: 'image/webp', error: null },
    { name: 'receipt.jpg', type: '', error: null },
    { name: 'receipt.svg', type: 'image/svg+xml', error: 'invalidType' },
    { name: 'receipt.heic', type: 'image/heic', error: 'invalidType' },
    { name: 'receipt.bmp', type: 'image/bmp', error: 'invalidType' },
    { name: 'receipt.txt', type: 'text/plain', error: 'invalidType' },
  ])('testTheReceipt $name of type $type answers $error', ({ name, type, error }) => {
    // 1.Arrange
    const file = new File(['x'], name, { type });

    // 2.Act
    const answer = validateReceiptFile(file, 10);

    // 3.Assert
    expect(answer).toBe(error);
  });
});
