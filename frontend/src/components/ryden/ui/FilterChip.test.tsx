import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, describe, expect, it } from 'vitest';
import FilterChip from './FilterChip';

function ToggleHarness() {
  const [on, setOn] = useState(false);
  return <FilterChip label="Nafta" pressed={on} onToggle={() => setOn((v) => !v)} />;
}

describe('FilterChip', () => {
  afterEach(() => {
    cleanup();
  });

  it('testClickTogglesPressed', () => {
    // 1.Arrange
    render(<ToggleHarness />);
    const chip = screen.getByRole('button', { name: 'Nafta' });

    // 2.Act
    fireEvent.click(chip);

    // 3.Assert
    expect(chip).toHaveAttribute('aria-pressed', 'true');
  });
});
