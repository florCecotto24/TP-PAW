import { describe, expect, it } from 'vitest';
import { wrapTabTarget } from './focusTrap';

function container(html: string) {
  const el = document.createElement('div');
  el.innerHTML = html;
  document.body.appendChild(el);
  return el;
}

describe('wrapTabTarget', () => {
  it('testTheBrowserMovesFocusBetweenInnerControls', () => {
    // 1.Arrange
    const el = container('<button>a</button><button>b</button><button>c</button>');
    const [, middle] = Array.from(el.querySelectorAll('button'));

    // 2.Act / 3.Assert
    expect(wrapTabTarget(el, middle, false)).toBeNull();
    expect(wrapTabTarget(el, middle, true)).toBeNull();
  });

  it('testDisabledHiddenAndNegativeTabindexControlsAreSkipped', () => {
    // 1.Arrange
    const el = container(
      '<button>a</button><button disabled>b</button><span tabindex="-1">c</span><div hidden><button>d</button></div>',
    );
    const first = el.querySelector('button');

    // 2.Act / 3.Assert
    expect(wrapTabTarget(el, first, false)).toBe(first);
  });

  it('testFocusStaysOnTheContainerWhenNothingIsFocusable', () => {
    // 1.Arrange
    const el = container('<p>text</p>');

    // 2.Act / 3.Assert
    expect(wrapTabTarget(el, el, false)).toBe(el);
  });
});
