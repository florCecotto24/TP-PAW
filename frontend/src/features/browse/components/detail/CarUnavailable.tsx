import { useTranslation } from 'react-i18next';
import { NotFoundPanel } from '../../../../components/ryden';
import { paths } from '../../../../routes/paths';

/** A car the viewer cannot see: the API answers 404 for paused, deactivated and missing listings alike. */
export default function CarUnavailable() {
  const { t } = useTranslation();
  return (
    <NotFoundPanel
      title={t('browse.detail.unavailableTitle')}
      message={t('browse.detail.unavailableMessage')}
      backLabel={t('browse.detail.backToSearch')}
      backHref={paths.search}
    />
  );
}
