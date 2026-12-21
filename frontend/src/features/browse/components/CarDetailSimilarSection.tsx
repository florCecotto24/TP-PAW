import { useTranslation } from 'react-i18next';
import { LoadingBlock, SimilarVehiclesHeader } from '../../../components/ryden';
import BrowseCarCard from './BrowseCarCard';
import type { CarSummaryDto } from '../types';

export interface CarDetailSimilarSectionProps {
  seeAllHref: string;
  cars: CarSummaryDto[];
  isLoading: boolean;
}

export default function CarDetailSimilarSection({
  seeAllHref,
  cars,
  isLoading,
}: CarDetailSimilarSectionProps) {
  const { t } = useTranslation();

  return (
    <section
      className="similarVehiclesSection mt-5 pt-5 border-top border-secondary-subtle"
      id="similarVehiclesSection"
    >
      <SimilarVehiclesHeader seeAllHref={seeAllHref} />
      {isLoading ? <LoadingBlock variant="grid" /> : null}
      {cars.length === 0 && !isLoading ? (
        <p className="text-secondary text-center mb-0">{t('carDetail.similarCarsWhenAvailable')}</p>
      ) : (
        <div className="row row-cols-1 row-cols-md-2 row-cols-lg-4 g-3">
          {cars.map((similar) => (
            <div className="col d-flex justify-content-center" key={similar.links.self}>
              <BrowseCarCard car={similar} />
            </div>
          ))}
        </div>
      )}
    </section>
  );
}
