import { useTranslation } from 'react-i18next';
import { paths } from '../../../routes/paths';
import Button from '../primitives/Button';

export interface SimilarVehiclesHeaderProps {
  seeAllHref?: string;
  title?: string;
  subtitle?: string;
  titleId?: string;
}

/** Title, subtitle and "See all" of the similar vehicles row of the car detail. */
export default function SimilarVehiclesHeader({
  seeAllHref = paths.search,
  title,
  subtitle,
  titleId,
}: SimilarVehiclesHeaderProps) {
  const { t } = useTranslation();

  return (
    <div className="ry-similar__header">
      <div className="ry-similar__heading">
        <h2 className="ry-similar__title" id={titleId}>
          {title ?? t('similarVehicles.defaultTitle')}
        </h2>
        <p className="ry-similar__subtitle">{subtitle ?? t('similarVehicles.defaultSubtitle')}</p>
      </div>
      <Button variant="secondary" withArrow href={seeAllHref}>
        {t('common.seeAll')}
      </Button>
    </div>
  );
}
