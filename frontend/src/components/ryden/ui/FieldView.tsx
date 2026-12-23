export interface FieldViewProps {
  label: string;
  value: string;
  multiline?: boolean;
}

/** Read-only field (label and value) with the markup of the editable profile. */
export default function FieldView({ label, value, multiline }: FieldViewProps) {
  return (
    <div className="profile-field-view">
      <span className="profile-section-label">{label}</span>
      <span
        className={`profile-field-value ryden-text-break${
          multiline ? ' ryden-multiline-plaintext d-inline-block w-100' : ''
        }`}
      >
        {value}
      </span>
    </div>
  );
}
