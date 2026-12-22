import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';
import i18n from '../../../i18n';
import ActiveFilterChip from './ActiveFilterChip';

function RemoveHarness() {
  const [filters, setFilters] = useState(['Palermo', 'Nafta']);
  return (
    <ul>
      {filters.map((f) => (
        <ActiveFilterChip key={f} label={f} onRemove={() => setFilters((all) => all.filter((x) => x !== f))} />
      ))}
    </ul>
  );
}

describe('ActiveFilterChip', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testRemoveButtonRemovesItsFilter', () => {
    // 1.Arrange
    render(<RemoveHarness />);

    // 2.Act
    fireEvent.click(screen.getByRole('button', { name: 'Quitar filtro: Palermo' }));

    // 3.Assert
    expect(screen.queryByText('Palermo')).not.toBeInTheDocument();
    expect(screen.getByText('Nafta')).toBeInTheDocument();
  });
});
