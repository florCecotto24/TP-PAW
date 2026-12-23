/** Stands for a short text that is still loading, such as a name read from another resource. */
export default function TextPlaceholder() {
  return (
    <span className="placeholder-glow" aria-hidden="true">
      <span className="placeholder rounded-pill" style={{ width: '8rem' }} />
    </span>
  );
}
