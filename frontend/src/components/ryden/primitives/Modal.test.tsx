import { fireEvent, render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../../i18n';
import Modal from './Modal';

function renderOpenModal() {
  render(
    <>
      <button type="button">Outside</button>
      <Modal id="m" title="Delete" open cancelLabel="Cancel" confirmLabel="Confirm" onOpenChange={() => {}}>
        <input aria-label="Reason" />
      </Modal>
    </>,
  );
  return {
    close: screen.getByRole('button', { name: 'Close' }),
    confirm: screen.getByRole('button', { name: 'Confirm' }),
    dialog: screen.getByRole('dialog'),
  };
}

describe('Modal focus trap', () => {
  beforeEach(async () => {
    await i18n.changeLanguage('en');
  });

  it('testTabOnTheLastControlGoesBackToTheFirst', () => {
    // 1.Arrange
    const { close, confirm } = renderOpenModal();
    confirm.focus();

    // 2.Act
    fireEvent.keyDown(document, { key: 'Tab' });

    // 3.Assert
    expect(document.activeElement).toBe(close);
  });

  it('testShiftTabOnTheFirstControlGoesToTheLast', () => {
    // 1.Arrange
    const { close, confirm } = renderOpenModal();
    close.focus();

    // 2.Act
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true });

    // 3.Assert
    expect(document.activeElement).toBe(confirm);
  });

  it('testShiftTabFromTheDialogFocusedOnOpenStaysInside', () => {
    // 1.Arrange
    const { confirm, dialog } = renderOpenModal();
    expect(document.activeElement).toBe(dialog);

    // 2.Act
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true });

    // 3.Assert
    expect(document.activeElement).toBe(confirm);
  });

  it('testTabPullsFocusBackInWhenItIsOutsideTheDialog', () => {
    // 1.Arrange
    const { close } = renderOpenModal();
    screen.getByRole('button', { name: 'Outside', hidden: true }).focus();

    // 2.Act
    fireEvent.keyDown(document, { key: 'Tab' });

    // 3.Assert
    expect(document.activeElement).toBe(close);
  });
});
