import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { openBinaryLink } from '../api';

export default function ReservationReceiptCard({
  title,
  downloadUri,
}: {
  title: string;
  downloadUri: string | null;
}) {
  const { t } = useTranslation();
  const [openFailed, setOpenFailed] = useState(false);

  const open = async (uri: string) => {
    setOpenFailed(false);
    const opened = await openBinaryLink(uri).catch(() => false);
    if (!opened) setOpenFailed(true);
  };

  return (
    <section className="card ry-glass-flat rounded-4 mb-4">
      <div className="card-body p-4">
        <div className="d-flex flex-wrap align-items-center justify-content-between gap-2">
          <h2 className="h6 fw-semibold mb-0">{title}</h2>
          {downloadUri ? (
            <button
              type="button"
              className="btn btn-outline-primary"
              onClick={() => void open(downloadUri)}
            >
              <i className="bi bi-file-earmark-text me-2" aria-hidden="true"></i>
              {t('res.detail.viewReceipt')}
            </button>
          ) : null}
        </div>
        {openFailed ? (
          <p className="text-danger small mt-2 mb-0" role="alert">{t('res.detail.receiptOpenError')}</p>
        ) : null}
      </div>
    </section>
  );
}
