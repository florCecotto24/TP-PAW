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
    let stored: BodyInit | null | undefined;
    vi.stubGlobal('fetch', async (url: string, init: RequestInit) => {
      const headers = new Headers(init.headers);
      if (!url.endsWith('/cars/33/insurance') || init.method !== 'PUT') return new Response(null, { status: 404 });
      if (headers.get('Content-Type') !== 'application/pdf') return new Response(null, { status: 415 });
      if (headers.has('X-Ryden-Filename')) return new Response(null, { status: 400 });
      stored = init.body;
      return new Response(null, { status: 204 });
    });

    // 2.Act
    await uploadInsurance(CAR, file);

    // 3.Assert
    expect(stored).toBe(file);
  });
});
