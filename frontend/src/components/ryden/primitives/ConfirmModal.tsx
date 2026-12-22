import { useRef, type FormEvent, type ReactNode } from 'react';
import Modal, { type ModalSize, type ModalVariant } from './Modal';

export interface ConfirmModalProps {
  id: string;
  title: string;
  message: string;
  action: string;
  cancelLabel: string;
  confirmLabel: string;
  triggerLabel?: string;
  triggerClass?: string;
  variant?: ModalVariant;
  confirmButtonClass?: string;
  cancelButtonClass?: string;
  size?: ModalSize;
  method?: 'get' | 'post';
  open?: boolean;
  onOpenChange?: (open: boolean) => void;
  /** Opens with the focus on the cancel button instead of the dialog. */
  focusCancel?: boolean;
  /** The action is running: both buttons are disabled. */
  busy?: boolean;
  /** Campos ocultos u otros inputs dentro del formulario POST. */
  children?: ReactNode;
  onSubmit?: (e: FormEvent<HTMLFormElement>) => void;
}

/**
 * Espejo de {@code ryden:confirmModal}: compone {@link Modal} con formulario
 * (cancel + submit) y {@code showFooter=false} en el modal base.
 */
export default function ConfirmModal({
  id,
  title,
  message,
  action,
  cancelLabel,
  confirmLabel,
  triggerLabel,
  triggerClass = 'btn btn-primary',
  variant = 'default',
  confirmButtonClass = 'btn btn-primary',
  cancelButtonClass = 'btn btn-secondary',
  size = 'md',
  method = 'post',
  open,
  onOpenChange,
  focusCancel = false,
  busy = false,
  children,
  onSubmit,
}: ConfirmModalProps) {
  const cancelRef = useRef<HTMLButtonElement>(null);
  return (
    <Modal
      id={id}
      title={title}
      message={message}
      size={size}
      variant={variant}
      showFooter={false}
      triggerLabel={triggerLabel}
      triggerClass={triggerClass}
      open={open}
      onOpenChange={onOpenChange}
      initialFocusRef={focusCancel ? cancelRef : undefined}
    >
      <form method={method} action={action} onSubmit={onSubmit}>
        {children}
        <div className="d-flex justify-content-end gap-2 mt-3">
          <button
            ref={cancelRef}
            type="button"
            className={cancelButtonClass}
            disabled={busy}
            onClick={() => onOpenChange?.(false)}
          >
            {cancelLabel}
          </button>
          <button type="submit" className={confirmButtonClass} disabled={busy}>
            {confirmLabel}
          </button>
        </div>
      </form>
    </Modal>
  );
}
