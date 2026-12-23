import { afterEach, describe, expect, it, vi } from 'vitest';

import { uploadInsurance } from './api';
import type { CarDto } from './types';

const CAR = { links: { self: '/cars/33', insurance: '/cars/33/insurance' } } as unknown as CarDto;

describe('uploadInsurance', () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it.each([
    ['an en dash', 'seguro – 2026.pdf'],
    ['a decomposed accent', 'po\u0301liza.pdf'],
  ])('testSendsTheFileWithoutItsNameWhenItHas_%s', async (_case, name) => {
    // 1.Arrange
    const file = new File(['%PDF-1.4'], name, { type: 'application/pdf' });
    const sent: RequestInit[] = [];
    vi.stubGlobal('fetch', async (_url: string, init: RequestInit) => {
      sent.push(init);
      return new Response(null, { status: 204 });
    });

    // 2.Act
    await uploadInsurance(CAR, file);

    // 3.Assert
    const headers = new Headers(sent[0].headers);
    expect(sent[0].method).toBe('PUT');
    expect(sent[0].body).toBe(file);
    expect(headers.get('Content-Type')).toBe('application/pdf');
    expect(headers.has('X-Ryden-Filename')).toBe(false);
  });
});
