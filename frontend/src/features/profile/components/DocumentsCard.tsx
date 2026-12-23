import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from 'react-bootstrap';
import { useMutation } from '@tanstack/react-query';
import { megabytesToBytes, useClientConfig } from '../../../api/clientConfig';
import { ConfirmModal, ReceiptUploadPicker } from '../../../components/ryden';
import { deleteDocument, openDocument, uploadDocument } from '../api';
import type { DocumentType, UserDto } from '../types';

const DOC_TYPES: DocumentType[] = ['license', 'identity'];

export default function DocumentsCard({ user, onChanged }: { user: UserDto; onChanged: () => void }) {
  const { t } = useTranslation();
  return (
    <div className="profile-card profile-card--section">
      <h2 className="profile-section-title">{t('profile.docs.title')}</h2>
      <hr className="profile-card__divider" />
      <p className="text-muted small mb-3">{t('profile.docs.sectionHint')}</p>
      <div className="profile-fields-grid">
        {DOC_TYPES.map((type) => (
          <DocumentRow key={type} user={user} type={type} onChanged={onChanged} />
        ))}
      </div>
    </div>
  );
}

function DocumentRow({
  user,
  type,
  onChanged,
}: {
  user: UserDto;
  type: DocumentType;
  onChanged: () => void;
}) {
  const { t } = useTranslation();
  const maxDocumentMegabytes = useClientConfig().upload.maxProfileDocumentMegabytes;
  const label = type === 'license' ? t('profile.docs.license') : t('profile.docs.identity');
  const validated = type === 'license' ? user.licenseValidated : user.identityValidated;
  const uploaded = type === 'license' ? user.licenseUploaded : user.identityUploaded;
  const [viewError, setViewError] = useState(false);
  const [banner, setBanner] = useState<'uploaded' | 'removed' | null>(null);
  const [showRemoveConfirm, setShowRemoveConfirm] = useState(false);
  const [showReplacePicker, setShowReplacePicker] = useState(false);

  const upload = useMutation({
    mutationFn: (file: File) => uploadDocument(user, type, file),
    onSuccess: () => {
      setBanner('uploaded');
      setShowReplacePicker(false);
      onChanged();
    },
  });
  const remove = useMutation({
    mutationFn: () => deleteDocument(user, type),
    onSuccess: () => {
      setBanner('removed');
      onChanged();
    },
  });
  const view = useMutation({
    mutationFn: () => openDocument(user, type),
    onSuccess: (ok) => setViewError(!ok),
  });

  const docPickerLabels = {
    chooseFile: t('profile.docs.chooseFile'),
    confirmUpload: t('profile.docs.confirmUpload'),
    confirming: t('profile.docs.confirming'),
    uploadAria: uploaded ? t('profile.docs.replace') : t('profile.docs.upload'),
    replaceFile: t('profile.docs.replaceFile'),
    removeFile: t('profile.docs.removeFile'),
    invalidFile: t('profile.docs.invalidFile'),
    fileTooLarge: t('profile.docs.fileTooLarge', { maxMb: maxDocumentMegabytes }),
    uploadError: t('profile.docs.uploadError'),
  };

  const onConfirmUpload = async (file: File) => {
    await upload.mutateAsync(file);
  };

  function confirmRemoveDocument() {
    setShowRemoveConfirm(false);
    remove.mutate();
  }

  return (
    <div className="mb-3">
      {uploaded ? (
        <div className="form-label">{label}</div>
      ) : (
        <label className="form-label" htmlFor={`docFile-${type}`}>{label}</label>
      )}
      <p className="small mb-2">
        {validated ? (
          <i className="bi bi-check-circle-fill text-success" aria-hidden="true"></i>
        ) : uploaded ? (
          <i className="bi bi-clock-fill profile-doc-pending" aria-hidden="true"></i>
        ) : (
          <i className="bi bi-x-circle-fill text-secondary" aria-hidden="true"></i>
        )}
        <span className="ms-1">
          {validated
            ? t('profile.docs.validated')
            : uploaded
              ? t('profile.docs.pending')
              : t('profile.docs.none')}
        </span>
      </p>
      {uploaded && (
        <>
          <p className="small mb-2">
            <i className="bi bi-check-circle-fill text-success me-1" aria-hidden="true"></i>
            <span>{t('profile.docs.uploaded')}</span>
          </p>
          <p className="small mb-2">
            <button
              type="button"
              className="btn btn-link link-primary text-break p-0 align-baseline"
              onClick={() => {
                setViewError(false);
                view.mutate();
              }}
              disabled={view.isPending}
            >
              {t('profile.docs.viewFile')}
            </button>
          </p>
          <div className="d-flex flex-wrap gap-2 mb-3">
            <Button
              type="button"
              variant="outline-danger"
              size="sm"
              onClick={() => setShowRemoveConfirm(true)}
              disabled={remove.isPending || upload.isPending}
            >
              {t('profile.docs.remove')}
            </Button>
            {!showReplacePicker && (
              <Button
                type="button"
                variant="outline-primary"
                size="sm"
                onClick={() => setShowReplacePicker(true)}
                disabled={remove.isPending || upload.isPending}
              >
                {t('profile.docs.replace')}
              </Button>
            )}
          </div>
          {showReplacePicker && (
            <div className="mb-2">
              <label className="form-label small mb-1" htmlFor={`docReplace-${type}`}>
                {t('profile.docs.replace')}
              </label>
              <ReceiptUploadPicker
                id={`docReplace-${type}`}
                disabled={upload.isPending || remove.isPending}
                busy={upload.isPending}
                maxBytes={megabytesToBytes(maxDocumentMegabytes)}
                onConfirm={onConfirmUpload}
                labels={docPickerLabels}
              />
              <Button
                type="button"
                variant="outline-secondary"
                size="sm"
                className="mt-2"
                onClick={() => setShowReplacePicker(false)}
                disabled={upload.isPending}
              >
                {t('profile.common.cancel')}
              </Button>
            </div>
          )}
        </>
      )}
      {!uploaded && (
        <ReceiptUploadPicker
          id={`docFile-${type}`}
          disabled={upload.isPending}
          busy={upload.isPending}
          maxBytes={megabytesToBytes(maxDocumentMegabytes)}
          onConfirm={onConfirmUpload}
          labels={docPickerLabels}
        />
      )}
      {banner && !upload.isError && !remove.isError && (
        <div className="alert alert-success mt-2 mb-0 py-2 small" role="alert">
          {t(banner === 'uploaded' ? 'profile.docs.uploaded' : 'profile.docs.removed')}
        </div>
      )}
      {viewError && (
        <div className="alert alert-warning mt-2 mb-0 py-2 small" role="alert">
          {t('profile.docs.viewError')}
        </div>
      )}
      {(upload.isError || remove.isError) && (
        <div className="alert alert-danger mt-2 mb-0 py-2 small" role="alert">
          {t('profile.common.error')}
        </div>
      )}

      <ConfirmModal
        id={`profileRemoveDocumentModal-${type}`}
        title={t('profile.docs.remove')}
        message={t('profile.docs.removeConfirm', { label })}
        action="#"
        cancelLabel={t('profile.common.cancel')}
        confirmLabel={t('profile.docs.remove')}
        variant="danger"
        confirmButtonClass="btn btn-danger"
        focusCancel
        busy={remove.isPending}
        open={showRemoveConfirm}
        onOpenChange={(open) => {
          if (!open) setShowRemoveConfirm(false);
        }}
        onSubmit={(e) => {
          e.preventDefault();
          confirmRemoveDocument();
        }}
      />
    </div>
  );
}
