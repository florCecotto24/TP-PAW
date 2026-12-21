import Button from '../primitives/Button';

export interface NotFoundPanelProps {
  title: string;
  message: string;
  backLabel: string;
  backHref: string;
}

/** The compass panel of a page that does not exist or a resource the viewer cannot see. */
export default function NotFoundPanel({ title, message, backLabel, backHref }: NotFoundPanelProps) {
  return (
    <section className="container py-5">
      <div className="card ry-glass-flat rounded-4 p-4 p-md-5 ryden-not-found">
        <div className="ryden-not-found__icon" aria-hidden="true">
          <i className="bi bi-compass" />
        </div>
        <h1 className="h3 fw-bold mb-2">{title}</h1>
        <p className="text-secondary mb-4">{message}</p>
        <Button text={backLabel} href={backHref} cssClass="btn-primary px-4 rounded-3" />
      </div>
    </section>
  );
}
