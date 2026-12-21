export interface SpecCardProps {
  icon: string;
  label: string;
  value: string;
}

/** One specification of a list: an icon disc, the label and its value. Render it inside a {@code ul}. */
export default function SpecCard({ icon, label, value }: SpecCardProps) {
  return (
    <li className="ry-spec">
      <span className="ry-spec__icon" aria-hidden="true">
        <i className={`bi bi-${icon}`}></i>
      </span>
      <span className="ry-spec__text">
        <span className="ry-spec__label">{label}</span>
        <span className="ry-spec__value">{value}</span>
      </span>
    </li>
  );
}
