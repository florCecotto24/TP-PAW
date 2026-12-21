import { useTranslation } from 'react-i18next';
import { NotFoundPanel } from '../components/ryden';
import { paths } from '../routes/paths';

export default function NotFoundPage() {
  const { t } = useTranslation();
  return (
    <NotFoundPanel
      title={t('notFound.title')}
      message={t('notFound.message')}
      backLabel={t('notFound.back')}
      backHref={paths.home}
    />
  );
}
