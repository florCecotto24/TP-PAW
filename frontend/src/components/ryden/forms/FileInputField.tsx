import type { Ref } from 'react';
import { useTranslation } from 'react-i18next';

export interface FileInputFieldProps {
  id: string;
  /** Names of the files already chosen; the field shows them instead of the prompt. */
  fileNames?: string[];
  accept?: string;
  multiple?: boolean;
  disabled?: boolean;
  invalid?: boolean;
  /** Text of the prompt; defaults to the app-language "Choose file…". */
  chooseLabel?: string;
  ariaLabel?: string;
  /** Error shown next to the field. */
  error?: string | null;
  className?: string;
  inputRef?: Ref<HTMLInputElement>;
  onFiles: (files: File[]) => void;
}

/**
 * File picker with the app's own button text: the native input is stretched invisibly over a
 * field that shows the prompt or the chosen names, so the browser's locale never leaks in.
 */
export default function FileInputField({
  id,
  fileNames = [],
  accept,
  multiple = false,
  disabled = false,
  invalid = false,
  chooseLabel,
  ariaLabel,
  error,
  className,
  inputRef,
  onFiles,
}: FileInputFieldProps) {
  const { t } = useTranslation();
  const errorId = `${id}-error`;
  const hasNames = fileNames.length > 0;
  const prompt = chooseLabel ?? t(multiple ? 'fileInput.chooseMany' : 'fileInput.choose');
  const shown = hasNames ? fileNames.join(', ') : prompt;
  const isInvalid = invalid || Boolean(error);

  return (
    <div className={className ? `${className} min-w-0` : 'min-w-0'}>
      <label
        className={`form-control d-flex align-items-center mb-0 position-relative ryden-file-input${
          isInvalid ? ' is-invalid' : ''
        }${disabled ? ' ryden-file-input--disabled' : ''}`}
      >
        <i className="bi bi-paperclip me-2 flex-shrink-0" aria-hidden="true" />
        <span
          className={`text-truncate flex-grow-1 min-w-0${hasNames ? '' : ' text-muted'}`}
          title={hasNames ? shown : undefined}
          aria-live="polite"
        >
          {shown}
        </span>
        <input
          ref={inputRef}
          id={id}
          type="file"
          className="position-absolute top-0 start-0 w-100 h-100 opacity-0 ryden-file-input__native"
          accept={accept}
          multiple={multiple}
          disabled={disabled}
          aria-label={ariaLabel}
          aria-invalid={isInvalid || undefined}
          aria-describedby={error ? errorId : undefined}
          onChange={(e) => onFiles(e.target.files ? Array.from(e.target.files) : [])}
        />
      </label>
      {error ? (
        <div id={errorId} className="text-danger d-block small mt-1" role="alert">
          {error}
        </div>
      ) : null}
    </div>
  );
}
