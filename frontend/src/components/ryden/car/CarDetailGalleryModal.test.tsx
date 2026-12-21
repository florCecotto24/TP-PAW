import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeAll, describe, expect, it, vi } from 'vitest';

import i18n from '../../../i18n';
import CarDetailGalleryModal from './CarDetailGalleryModal';

const ITEMS = [
  { url: '/api/cars/1/pictures/1', previewUrl: '/api/cars/1/pictures/1?size=medium' },
  { url: '/api/cars/1/pictures/2', previewUrl: '/api/cars/1/pictures/2?size=medium' },
  { url: '/api/cars/1/pictures/3', previewUrl: '/api/cars/1/pictures/3?size=medium' },
];

describe('CarDetailGalleryModal', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('en');
  });

  afterEach(() => {
    cleanup();
  });

  it('testShowsTheRequestedPhotoIndexWhenOpened', () => {
    // 1.Arrange / 2.Act
    render(
      <CarDetailGalleryModal
        open
        activeIndex={2}
        onSelectIndex={vi.fn()}
        onClose={vi.fn()}
        mediaItems={ITEMS}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 3.Assert
    expect(screen.getByAltText('Photo 3 of Toyota Corolla')).toHaveAttribute(
      'src',
      '/api/cars/1/pictures/3',
    );
  });

  it.each([
    ['Previous', 0],
    ['Next', 2],
  ])('testNavigationButton_%sSelectsAdjacentPhoto', (label, expectedIndex) => {
    // 1.Arrange
    let selected: number | null = null;
    render(
      <CarDetailGalleryModal
        open
        activeIndex={1}
        onSelectIndex={(idx) => {
          selected = idx;
        }}
        onClose={vi.fn()}
        mediaItems={ITEMS}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: label }));

    // 3.Assert
    expect(selected).toBe(expectedIndex);
  });

  it.each([
    ['ArrowLeft', 0],
    ['ArrowRight', 2],
  ])('testArrowKey_%sStepsToAdjacentPhoto', (key, expectedIndex) => {
    // 1.Arrange
    let selected: number | null = null;
    render(
      <CarDetailGalleryModal
        open
        activeIndex={1}
        onSelectIndex={(idx) => {
          selected = idx;
        }}
        onClose={vi.fn()}
        mediaItems={ITEMS}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 2.Act
    fireEvent.keyDown(window, { key });

    // 3.Assert
    expect(selected).toBe(expectedIndex);
  });

  it('testCloseButtonCallsOnClose', () => {
    // 1.Arrange
    let closed = false;
    render(
      <CarDetailGalleryModal
        open
        activeIndex={0}
        onSelectIndex={vi.fn()}
        onClose={() => {
          closed = true;
        }}
        mediaItems={ITEMS}
        vehicleLabel="Toyota Corolla"
      />,
    );

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Close' }));

    // 3.Assert
    expect(closed).toBe(true);
  });
});
