import { fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { beforeAll, describe, expect, it, vi } from 'vitest';
import i18n from '../../../i18n';
import PriceMarketInsightCard from './PriceMarketInsightCard';

const INSIGHT = { minPrice: 10_000.5, maxPrice: 20_000, averagePrice: 14_333.33 };

function PricePicker() {
  const [price, setPrice] = useState(15_000);
  return <PriceMarketInsightCard insight={INSIGHT} value={price} onPriceChange={setPrice} />;
}

describe('PriceMarketInsightCard', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  it('testTheMarketAverageIsRoundedAndThePublishedPricesAreNot', () => {
    // 1.Arrange / 2.Act
    render(<PriceMarketInsightCard insight={INSIGHT} />);

    // 3.Assert
    expect(screen.getByTitle('$14.333')).toBeInTheDocument();
    expect(screen.getByTitle('$10.000,50')).toBeInTheDocument();
  });

  it('testDraggingTheMarkerPicksAPriceInWholePesos', () => {
    // 1.Arrange
    render(<PricePicker />);
    const marker = screen.getByRole('slider');
    vi.spyOn(marker.parentElement as HTMLElement, 'getBoundingClientRect').mockReturnValue({
      left: 0,
      width: 300,
    } as DOMRect);

    // 2.Act
    fireEvent(marker, new MouseEvent('pointerdown', { bubbles: true, clientX: 100 }));

    // 3.Assert
    expect(marker).toHaveAttribute('aria-valuenow', '13334');
  });

  it('testTheMinimumButtonKeepsTheCentsOfThePublishedPrice', () => {
    // 1.Arrange
    render(<PricePicker />);

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: '$10.000,50' }));

    // 3.Assert
    expect(screen.getByRole('slider')).toHaveAttribute('aria-valuenow', '10000.5');
  });
});
