import { cleanup, render, screen } from '@testing-library/react';
import { act, useState } from 'react';
import type { Instance } from 'flatpickr/dist/types/instance';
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

function picker(label: string): Instance {
  return (screen.getByLabelText(label) as HTMLInputElement & { _flatpickr: Instance })._flatpickr;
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
    act(() => {
      picker('from').setDate(new Date(2099, 0, 10), true);
    });

    // 3.Assert
    expect(picker('until').isOpen).toBe(true);
  });

  it('testChoosingFromKeepsAChosenUntilClosed', () => {
    // 1.Arrange
    render(<Harness initialUntil="2099-01-20" />);

    // 2.Act
    act(() => {
      picker('from').setDate(new Date(2099, 0, 10), true);
    });

    // 3.Assert
    expect(picker('until').isOpen).toBe(false);
  });
});
