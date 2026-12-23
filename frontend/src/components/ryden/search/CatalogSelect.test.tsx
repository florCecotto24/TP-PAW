import 'bootstrap/dist/js/bootstrap.bundle.min.js';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it } from 'vitest';
import CatalogSelect from './CatalogSelect';

const OPTIONS = [
  { value: 'a', label: 'Fiat' },
  { value: 'b', label: 'Ford' },
];

function renderSelect() {
  render(
    <CatalogSelect
      id="brand"
      placeholder="Marca"
      searchPlaceholder="Buscar"
      pendingLabel="pendiente"
      options={OPTIONS}
      value=""
      onChange={() => {}}
    />,
  );
  return screen.getByRole('button', { name: 'Marca' });
}

describe('CatalogSelect', () => {
  afterEach(() => {
    cleanup();
  });

  it('testTheSearchFieldOfTheMenuHasAName', () => {
    // 1.Arrange
    const button = renderSelect();

    // 2.Act
    fireEvent.click(button);

    // 3.Assert
    expect(screen.getByRole('searchbox', { name: 'Buscar' })).toBeInTheDocument();
  });

  it('testEscapeClosesMenuAndReturnsFocusToButton', () => {
    // 1.Arrange
    const button = renderSelect();
    fireEvent.click(button);

    // 2.Act
    fireEvent.keyDown(screen.getByPlaceholderText('Buscar'), { key: 'Escape' });

    // 3.Assert
    expect(button).toHaveFocus();
    expect(screen.queryByPlaceholderText('Buscar')).not.toBeInTheDocument();
  });

  it('testEscapeDoesNotReachBootstrapKeyboardHandler', () => {
    // 1.Arrange
    const errors: string[] = [];
    const onError = (e: ErrorEvent) => {
      errors.push(e.message);
      e.preventDefault();
    };
    window.addEventListener('error', onError);
    fireEvent.click(renderSelect());

    // 2.Act
    fireEvent.keyDown(screen.getByPlaceholderText('Buscar'), { key: 'Escape' });
    window.removeEventListener('error', onError);

    // 3.Assert
    expect(errors).toEqual([]);
  });

  it('testArrowDownMovesFocusFromSearchToFirstOption', () => {
    // 1.Arrange
    fireEvent.click(renderSelect());
    const search = screen.getByPlaceholderText('Buscar');
    search.focus();

    // 2.Act
    fireEvent.keyDown(search, { key: 'ArrowDown' });

    // 3.Assert
    expect(screen.getByRole('button', { name: 'Fiat' })).toHaveFocus();
  });

  it('testChoosingAnOptionReturnsFocusToButton', () => {
    // 1.Arrange
    const button = renderSelect();
    fireEvent.click(button);
    const option = screen.getByRole('button', { name: 'Fiat' });
    option.focus();

    // 2.Act
    fireEvent.click(option);

    // 3.Assert
    expect(button).toHaveFocus();
  });
});
