import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSessionStore } from '../../session/sessionStore';
import type { UserDto } from '../../api/types';
import { LoadingBlock } from '../../components/ryden';
import { fetchUser } from './api';
import { hasCbu, useApiErrorMessage } from './hooks';
import type { CarDto } from './types';
import PublishCarForm from './publish/PublishCarForm';
import PublishPrerequisites from './publish/PublishPrerequisites';
import PublishResult from './publish/PublishResult';

// =============================================================================
// Coordinador: decide entre (1) prerequisitos, (2) formulario, (3) resultado.
// Cada paso vive en `publish/`.
// =============================================================================
// Un usuario cumple los prerequisitos de publicación cuando tiene identidad
// cargada (identityUploaded) o validada por admin (identityValidated), y un CBU.
// Tras N-01 el self-upload deja validated=false; identityUploaded cubre ese caso.
export default function PublishCarPage() {
  const { t } = useTranslation();
  const errorMessage = useApiErrorMessage();
  const userUri = useSessionStore((s) => s.currentUserUri);
  const sessionUser = useSessionStore((s) => s.currentUser);

  const [user, setUser] = useState<UserDto | null>(sessionUser);
  const [loading, setLoading] = useState(true);
  const [published, setPublished] = useState<{ car: CarDto; newCatalogEntry: boolean } | null>(null);

  // Releemos el usuario para tener cbu/identityValidated frescos (el del store
  // puede estar desactualizado tras cargar documento/cbu en otra pantalla).
  useEffect(() => {
    if (!userUri) { setLoading(false); return; }
    let active = true;
    setLoading(true);
    fetchUser(userUri)
      .then((res) => { if (active) setUser(res.data); })
      .catch(() => { if (active) setUser(sessionUser); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [userUri]);

  if (!userUri) {
    return (
      <main className="container py-5">
        <div className="alert alert-warning" role="alert">{t('owner.errors.notAuthenticated')}</div>
      </main>
    );
  }

  if (loading) {
    return (
      <main className="container py-5">
        <LoadingBlock variant="page" className="py-4" />
      </main>
    );
  }

  // (3) Resultado tras publicar.
  if (published) {
    return <PublishResult car={published.car} user={user} newCatalogEntry={published.newCatalogEntry} />;
  }

  const cbuOk = hasCbu(user);
  const identityOk = !!user?.identityValidated || !!user?.identityUploaded;

  // (1) Prerequisitos no cumplidos.
  if (!cbuOk || !identityOk) {
    return (
      <PublishPrerequisites
        user={user}
        cbuOk={cbuOk}
        identityOk={identityOk}
        errorMessage={errorMessage}
        onUserUpdated={(u) => setUser(u)}
      />
    );
  }

  // (2) Formulario de publicación.
  return (
    <PublishCarForm
      onPublished={(car, newCatalogEntry) => {
        setPublished({ car, newCatalogEntry });
        window.scrollTo({ top: 0 });
      }}
    />
  );
}
