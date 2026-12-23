import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, beforeAll, describe, expect, it } from 'vitest';

import i18n from '../../../i18n';
import { useSearchDatePickers } from './useSearchDatePickers';

function Harness({ initialUntil }: { initialUntil: string }) {
  const [from, setFrom] = useState('');
  const [until, setUntil] = useState(initialUntil);
  useSearchDatePickers('test', from, until, setFrom, setUntil);
  return (
    <>
      <input id="search_from_picker_test" aria-label="from" />
      <input id="search_until_picker_test" aria-label="until" />
    </>
  );
}

/** flatpickr hides the labelled input and shows a sibling text input with the same name. */
function visibleInput(label: string): Element {
  return screen.getByRole('textbox', { name: label });
}

function chooseFromDay() {
  fireEvent.focus(visibleInput('from'));
  const days = document.querySelectorAll(
    '.flatpickr-calendar.open .flatpickr-day:not(.flatpickr-disabled):not(.prevMonthDay):not(.nextMonthDay)',
  );
  fireEvent.click(days[days.length - 1]);
}

function isOpen(label: string): boolean {
  return visibleInput(label).classList.contains('active');
}

describe('useSearchDatePickers', () => {
  beforeAll(async () => {
    await i18n.changeLanguage('es');
  });

  afterEach(() => {
    cleanup();
  });

  it('testChoosingFromOpensUntil', () => {
    // 1.Arrange
    render(<Harness initialUntil="" />);

    // 2.Act
    chooseFromDay();

    // 3.Assert
    expect(isOpen('until')).toBe(true);
  });

  it('testChoosingFromKeepsAChosenUntilClosed', () => {
    // 1.Arrange
    render(<Harness initialUntil="2099-01-20" />);

    // 2.Act
    chooseFromDay();

    // 3.Assert
    expect(isOpen('until')).toBe(false);
  });
});
