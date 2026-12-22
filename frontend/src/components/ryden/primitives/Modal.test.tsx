import { fireEvent, render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it } from 'vitest';
import i18n from '../../../i18n';
import Modal from './Modal';
import { wrapTabTarget } from './focusTrap';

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

  it('Tab on the last control goes back to the first one', () => {
    const { close, confirm } = renderOpenModal();
    confirm.focus();
    fireEvent.keyDown(document, { key: 'Tab' });
    expect(document.activeElement).toBe(close);
  });

  it('Shift+Tab on the first control goes to the last one', () => {
    const { close, confirm } = renderOpenModal();
    close.focus();
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true });
    expect(document.activeElement).toBe(confirm);
  });

  it('Shift+Tab from the dialog itself, focused on open, stays inside', () => {
    const { confirm, dialog } = renderOpenModal();
    expect(document.activeElement).toBe(dialog);
    fireEvent.keyDown(document, { key: 'Tab', shiftKey: true });
    expect(document.activeElement).toBe(confirm);
  });

  it('pulls focus back in when it is outside the dialog', () => {
    const { close } = renderOpenModal();
    screen.getByRole('button', { name: 'Outside', hidden: true }).focus();
    fireEvent.keyDown(document, { key: 'Tab' });
    expect(document.activeElement).toBe(close);
  });
});

describe('wrapTabTarget', () => {
  function container(html: string) {
    const el = document.createElement('div');
    el.innerHTML = html;
    document.body.appendChild(el);
    return el;
  }

  it('lets the browser move focus between inner controls', () => {
    const el = container('<button>a</button><button>b</button><button>c</button>');
    const [, middle] = Array.from(el.querySelectorAll('button'));
    expect(wrapTabTarget(el, middle, false)).toBeNull();
    expect(wrapTabTarget(el, middle, true)).toBeNull();
  });

  it('skips disabled, hidden and tabindex -1 controls', () => {
    const el = container(
      '<button>a</button><button disabled>b</button><span tabindex="-1">c</span><div hidden><button>d</button></div>',
    );
    const first = el.querySelector('button');
    expect(wrapTabTarget(el, first, false)).toBe(first);
  });

  it('keeps focus on the container when there is nothing focusable', () => {
    const el = container('<p>text</p>');
    expect(wrapTabTarget(el, el, false)).toBe(el);
  });
});
