import { useState, type FormEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router-dom';
import { Button } from 'react-bootstrap';
import { megabytesToBytes, useClientConfig } from '../../../api/clientConfig';
import { useSessionStore } from '../../../session/sessionStore';
import type { UserDto } from '../../../api/types';
import { paths } from '../../../routes/paths';
import { BreadcrumbTrail, ReceiptUploadPicker } from '../../../components/ryden';
import { fetchUser, patchCbu, uploadIdentityDocument } from '../api';

// =============================================================================
// (1) Prerequisitos: cargar CBU y subir documento de identidad.
// Checklist + acciones inline.
// =============================================================================
export default function PublishPrerequisites({
  user,
  cbuOk,
  identityOk,
  errorMessage,
  onUserUpdated,
}: {
  user: UserDto | null;
  cbuOk: boolean;
  identityOk: boolean;
  errorMessage: (err: unknown, fallbackKey?: string) => string;
  onUserUpdated: (u: UserDto) => void;
}) {
  const { t } = useTranslation();
  const userUri = useSessionStore((s) => s.currentUserUri);
  const { cbuRequiredDigits: digits, upload: { maxProfileDocumentMegabytes: maxDocumentMegabytes } } = useClientConfig();

  const [cbu, setCbu] = useState('');
  const [cbuError, setCbuError] = useState<string | null>(null);
  const [cbuBusy, setCbuBusy] = useState(false);

  const [identityError, setIdentityError] = useState<string | null>(null);
  const [identityBusy, setIdentityBusy] = useState(false);

  async function onSaveCbu(e: FormEvent) {
    e.preventDefault();
    setCbuError(null);
    const trimmed = cbu.trim();
    if (!trimmed) {
      setCbuError(t('owner.prereq.errors.cbuRequired'));
      return;
    }
    if (!new RegExp(`^\\d{${digits}}$`).test(trimmed)) {
      setCbuError(t('profile.me.cbuInvalid', { digits }));
      return;
    }
    if (!userUri) return;
    setCbuBusy(true);
    try {
      const res = await patchCbu(userUri, trimmed);
      onUserUpdated(res.data);
    } catch (err) {
      setCbuError(errorMessage(err, 'owner.prereq.errors.cbuSaveFailed'));
    } finally {
      setCbuBusy(false);
    }
  }

  async function onUploadIdentity(file: File) {
    setIdentityError(null);
    if (!user || !userUri) return;
    setIdentityBusy(true);
    try {
      await uploadIdentityDocument(user, file);
      const refreshed = await fetchUser(userUri);
      onUserUpdated(refreshed.data);
    } catch (err) {
      setIdentityError(errorMessage(err, 'owner.prereq.errors.identitySaveFailed'));
      throw err;
    } finally {
      setIdentityBusy(false);
    }
  }

  return (
    <div className="container py-5">
      <BreadcrumbTrail currentLabel={t('owner.prereq.title')} />
      <div className="row justify-content-center">
        <div className="col-md-8 col-lg-6">
          <article className="card ry-glass-flat rounded-4">
            <div className="card-body p-4 p-md-5">
              <h1 className="h4 fw-bold mb-3">{t('owner.prereq.title')}</h1>
              <p className="text-secondary mb-4">{t('owner.prereq.intro')}</p>

              <ul className="list-unstyled mb-4">
                <li className="d-flex align-items-center gap-2 mb-2">
                  <i
                    className={`bi ${cbuOk ? 'bi-check-circle-fill text-success' : 'bi-exclamation-circle-fill ry-text-warning'} fs-5`}
                    aria-hidden="true"
                  />
                  <span>{cbuOk ? t('owner.prereq.cbuDone') : t('owner.prereq.requirementCbu')}</span>
                </li>
                <li className="d-flex align-items-center gap-2">
                  <i
                    className={`bi ${identityOk ? 'bi-check-circle-fill text-success' : 'bi-exclamation-circle-fill ry-text-warning'} fs-5`}
                    aria-hidden="true"
                  />
                  <span>{identityOk ? t('owner.prereq.identityDone') : t('owner.prereq.requirementIdentity')}</span>
                </li>
              </ul>

              {!cbuOk && (
                <form onSubmit={onSaveCbu} className="border rounded-3 p-3 mb-3" noValidate>
                  <label className="form-label fw-medium" htmlFor="prereqCbu">
                    <i className="bi bi-bank me-1" aria-hidden="true" />
                    {t('owner.prereq.cbuLabel')}
                  </label>
                  <div className="d-flex gap-2">
                    <input
                      id="prereqCbu"
                      className={`form-control${cbuError ? ' is-invalid' : ''}`}
                      inputMode="numeric"
                      maxLength={digits}
                      value={cbu}
                      placeholder={t('owner.prereq.cbuPlaceholder')}
                      aria-invalid={cbuError ? true : undefined}
                      aria-describedby={cbuError ? 'prereqCbuError' : undefined}
                      onChange={(e) => {
                        setCbu(e.target.value);
                        setCbuError(null);
                      }}
                      onBlur={() => {
                        const trimmed = cbu.trim();
                        if (!trimmed) return;
                        if (!new RegExp(`^\\d{${digits}}$`).test(trimmed)) {
                          setCbuError(t('profile.me.cbuInvalid', { digits }));
                        }
                      }}
                    />
                    <Button type="submit" variant="primary" disabled={cbuBusy}>
                      {t('owner.prereq.cbuSave')}
                    </Button>
                  </div>
                  {cbuError ? (
                    <div id="prereqCbuError" className="text-danger d-block small mt-1" role="alert">
                      {cbuError}
                    </div>
                  ) : null}
                </form>
              )}

              {!identityOk && (
                <div className="border rounded-3 p-3 mb-3">
                  <label className="form-label fw-medium" htmlFor="prereqIdentity">
                    <i className="bi bi-person-vcard me-1" aria-hidden="true" />
                    {t('owner.prereq.identityLabel')}
                  </label>
                  {identityError && <div className="alert alert-danger py-2 small" role="alert">{identityError}</div>}
                  <ReceiptUploadPicker
                    id="prereqIdentity"
                    disabled={identityBusy}
                    busy={identityBusy}
                    maxBytes={megabytesToBytes(maxDocumentMegabytes)}
                    onConfirm={onUploadIdentity}
                    labels={{
                      chooseFile: t('owner.prereq.identityChooseFile'),
                      confirmUpload: t('owner.prereq.identityConfirmUpload'),
                      confirming: t('owner.prereq.identityConfirming'),
                      uploadAria: t('owner.prereq.identitySave'),
                      replaceFile: t('owner.prereq.identityReplaceFile'),
                      removeFile: t('owner.prereq.identityRemoveFile'),
                      invalidFile: t('owner.prereq.identityInvalidFile'),
                      fileTooLarge: t('owner.prereq.identityFileTooLarge', { maxMb: maxDocumentMegabytes }),
                      uploadError: t('owner.prereq.errors.identitySaveFailed'),
                    }}
                  />
                  <small className="text-muted d-block mt-2">{t('owner.prereq.identityHint')}</small>
                </div>
              )}

              <p className="text-muted small mt-3 mb-3">{t('owner.prereq.footnote')}</p>

              <div className="d-flex flex-wrap gap-2">
                <Link className="btn btn-outline-secondary" to={paths.myCars}>{t('owner.myCars.title')}</Link>
              </div>
            </div>
          </article>
        </div>
      </div>
    </div>
  );
}
