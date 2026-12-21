import { useTranslation } from 'react-i18next';
import CarCardImage from '../../../components/CarCardImage';
import { ConsumerCarCard } from '../../../components/ryden';
import { imageAssetUrl } from '../../../api/uri';
import { carDetailHref, carDtoToConsumerCard } from '../carCardAdapter';
import { useBrowseCarFavorite } from '../hooks';
import type { To } from 'react-router-dom';
import type { CarSummaryDto } from '../types';

/** Tarjeta de auto para home/búsqueda — delega en {@link ConsumerCarCard}. */
export default function BrowseCarCard({
  car,
  href,
  searchQuery,
}: {
  car: CarSummaryDto;
  href?: To | string | null;
  searchQuery?: Record<string, string>;
}) {
  const { t } = useTranslation();
  const card = carDtoToConsumerCard(car);
  const { favoritable, favorited, favoriteBusy, favoriteError, onToggleFavorite } = useBrowseCarFavorite(car);
  const resolvedHref = href ?? carDetailHref(car, searchQuery ? { ...searchQuery, src: 'search' } : undefined);
  const imageUrl = car.links.cover ? imageAssetUrl(car.links.cover, 'thumb') : null;

  return (
    <ConsumerCarCard
      card={{
        ...card,
        favoritable,
        favorited,
      }}
      href={resolvedHref}
      favoriteBusy={favoriteBusy}
      favoriteError={favoriteError}
      onToggleFavorite={
        favoritable
          ? () => {
              if (favoriteBusy) return;
              onToggleFavorite();
            }
          : undefined
      }
      image={imageUrl}
      imageSlot={
        <CarCardImage coverUri={car.links.cover}>
          {resolvedHref ? (
            <span className="carcard-view-chip" aria-hidden="true">
              {t('carCard.viewChip')}
            </span>
          ) : null}
        </CarCardImage>
      }
    />
  );
}
