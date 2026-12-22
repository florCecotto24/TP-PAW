import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter, useLocation, useNavigate, useSearchParams } from 'react-router-dom';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../i18n';
import PriceRangeFields from './PriceRangeFields';

function toNumber(value: string | null): number | undefined {
  return value != null ? Number(value) : undefined;
}

/** The fields over the URL's range, with the current URL and the browser's Back. */
function Harness() {
  const location = useLocation();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  return (
    <>
      <output aria-label="url">{location.search}</output>
      <button type="button" onClick={() => navigate(-1)}>back</button>
      <button type="button" onClick={() => navigate({ search: `${location.search}${location.search ? '&' : '?'}other=1` })}>
        other
      </button>
      <PriceRangeFields
        idPrefix="test"
        priceMin={toNumber(params.get('priceMin'))}
        priceMax={toNumber(params.get('priceMax'))}
        onApply={(priceMin, priceMax) => {
          const next = new URLSearchParams();
          if (priceMin != null) next.set('priceMin', String(priceMin));
          if (priceMax != null) next.set('priceMax', String(priceMax));
          setParams(next);
        }}
      />
    </>
  );
}

function renderAt(entry: string) {
  render(
    <MemoryRouter initialEntries={[entry]}>
      <Harness />
    </MemoryRouter>,
  );
  return {
    minimum: screen.getByLabelText('Mínimo') as HTMLInputElement,
    maximum: screen.getByLabelText('Máximo') as HTMLInputElement,
  };
}

function currentUrl(): string {
  return screen.getByLabelText('url').textContent ?? '';
}

describe('PriceRangeFields', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testMinThenMaxAppliesOnce', () => {
    // 1.Arrange
    const { minimum, maximum } = renderAt('/list');

    // 2.Act — the minimum, the move to the maximum, the maximum, and the focus leaving the pair
    fireEvent.change(minimum, { target: { value: '500' } });
    fireEvent.blur(minimum, { relatedTarget: maximum });
    fireEvent.change(maximum, { target: { value: '900' } });
    fireEvent.blur(maximum, { relatedTarget: null });
    const applied = currentUrl();
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — one history entry: a single Back returns to the list before the range
    expect([applied, currentUrl()]).toEqual(['?priceMin=500&priceMax=900', '']);
  });

  it('testMovingBetweenTheFieldsDoesNotApply', () => {
    // 1.Arrange
    const { minimum, maximum } = renderAt('/list');

    // 2.Act
    fireEvent.change(minimum, { target: { value: '500' } });
    fireEvent.blur(minimum, { relatedTarget: maximum });

    // 3.Assert
    expect(currentUrl()).toBe('');
  });

  it('testEnterAppliesTheRange', () => {
    // 1.Arrange
    const { minimum } = renderAt('/list');

    // 2.Act
    fireEvent.change(minimum, { target: { value: '500' } });
    fireEvent.keyDown(minimum, { key: 'Enter' });

    // 3.Assert
    expect(currentUrl()).toBe('?priceMin=500');
  });

  it('testBackShowsTheRangeOfTheUrl', () => {
    // 1.Arrange
    const { minimum } = renderAt('/list?priceMin=100');
    fireEvent.change(minimum, { target: { value: '500' } });
    fireEvent.keyDown(minimum, { key: 'Enter' });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'back' }));

    // 3.Assert — the field follows the URL, not what was typed
    expect(minimum.value).toBe('100');
  });

  it('testAnotherUrlChangeDropsTheUnappliedRange', () => {
    // 1.Arrange
    const { minimum } = renderAt('/list?priceMin=100');
    fireEvent.change(minimum, { target: { value: '500' } });

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'other' }));

    // 3.Assert — the typed text lived only until the URL changed
    expect(minimum.value).toBe('100');
  });
});
