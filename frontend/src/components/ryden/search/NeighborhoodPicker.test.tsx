import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../i18n';
import NeighborhoodPicker from './NeighborhoodPicker';

function renderInForm() {
  render(
    <form>
      <NeighborhoodPicker
        pickerId="test"
        neighborhoodList={[{ id: 1, name: 'Palermo' }]}
        anyLabel="Cualquiera"
        searchPlaceholder="Buscar barrio"
        selectFieldLabel="Barrio"
        toggleAriaLabel="Barrio"
        allowMultiple={false}
      />
    </form>,
  );
}

describe('NeighborhoodPicker', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testEnterInTheSearchDoesNotSubmitTheSurroundingForm', () => {
    // 1.Arrange
    renderInForm();
    const search = screen.getByRole('searchbox', { name: 'Buscar barrio', hidden: true });

    // 2.Act — false means the default action, the implicit submission, was prevented
    const submits = fireEvent.keyDown(search, { key: 'Enter' });

    // 3.Assert
    expect(submits).toBe(false);
  });
});
