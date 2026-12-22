import type { ButtonHTMLAttributes, ReactNode } from 'react';
import { Link, type To } from 'react-router-dom';

export interface RydenButtonProps {
  /** Button text. */
  children?: ReactNode;
  text?: string;
  /** Primary: blue pill; secondary: glass pill. Without a variant the classes come from {@code cssClass}. */
  variant?: 'primary' | 'secondary';
  size?: 'sm' | 'md' | 'lg';
  /** Round arrow badge at the end of the pill (a CTA that leads to another screen). */
  withArrow?: boolean;
  onClick?: ButtonHTMLAttributes<HTMLButtonElement>['onClick'];
  href?: string;
  /** Internal destination with its router state; wins over {@code href}. */
  to?: To;
  state?: unknown;
  type?: 'button' | 'submit';
  ariaLabel?: string;
  /** Bootstrap Icons class of the arrow badge. */
  icon?: string;
  /** Class of the label span when {@code withArrow}. */
  labelClass?: string;
  disabled?: boolean;
  id?: string;
  cssClass?: string;
}

/**
 * Mirror of {@code ryden:button}: a link when there is an {@code href} and it is enabled, a button
 * otherwise. Classes: {@code btn btn-{size}}, the variant and {@code cssClass}.
 */
export default function Button({
  children,
  text,
  variant,
  size = 'md',
  withArrow = false,
  onClick,
  href,
  to,
  state,
  type = 'button',
  ariaLabel,
  icon = 'bi-arrow-right',
  labelClass,
  disabled = false,
  id,
  cssClass = '',
}: RydenButtonProps) {
  const label = children ?? text ?? '';
  const classes = [
    'btn',
    `btn-${size}`,
    variant ? `btn-${variant}` : '',
    withArrow ? 'ry-btn-arrow' : '',
    cssClass,
  ]
    .filter(Boolean)
    .join(' ');
  const content = withArrow ? (
    <>
      <span className={labelClass}>{label}</span>
      <span className="ry-btn-arrow__badge" aria-hidden="true">
        <i className={`bi ${icon}`}></i>
      </span>
    </>
  ) : (
    label
  );

  if (to !== undefined && !disabled) {
    return (
      <Link
        to={to}
        state={state}
        className={classes}
        id={id}
        aria-label={ariaLabel}
        onClick={onClick as never}
      >
        {content}
      </Link>
    );
  }

  if (href && !disabled) {
    const isInternal = href.startsWith('/') && !href.startsWith('//');
    if (isInternal) {
      return (
        <Link to={href} className={classes} id={id} aria-label={ariaLabel} onClick={onClick as never}>
          {content}
        </Link>
      );
    }
    return (
      <a href={href} className={classes} id={id} aria-label={ariaLabel} onClick={onClick as never}>
        {content}
      </a>
    );
  }

  return (
    <button
      type={type}
      className={classes}
      id={id}
      aria-label={ariaLabel}
      onClick={onClick}
      disabled={disabled}
    >
      {content}
    </button>
  );
}
