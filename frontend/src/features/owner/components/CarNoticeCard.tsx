interface CarNoticeCardProps {
  title: string;
  hint: string;
}

/** Stands in for a section of the car that cannot be used yet, and says why. */
export default function CarNoticeCard({ title, hint }: CarNoticeCardProps) {
  return (
    <article className="card ry-glass-flat rounded-4 mb-4">
      <div className="card-body p-4 d-flex flex-column align-items-center text-center gap-3">
        <i className="bi bi-clock-history fs-2 text-info-emphasis" aria-hidden="true" />
        <div>
          <p className="fw-semibold mb-1">{title}</p>
          <p className="small text-secondary mb-0">{hint}</p>
        </div>
      </div>
    </article>
  );
}
