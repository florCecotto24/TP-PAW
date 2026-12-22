import CarCardImage from '../../../components/CarCardImage';
import { ConsumerCarCard } from '../../../components/ryden';
import { imageAssetUrl } from '../../../api/uri';
import { carDetailHref, carDtoToConsumerCard } from '../carCardAdapter';
import { useBrowseCarFavorite } from '../hooks';
import type { To } from 'react-router-dom';
import type { CarDetailLocationState } from '../../../routes/navigationState';
import type { CarSummaryDto } from '../types';

/** Tarjeta de auto para home/búsqueda — delega en {@link ConsumerCarCard}. */
export default function BrowseCarCard({
  car,
  href,
  searchQuery,
  fromSearch,
}: {
  car: CarSummaryDto;
  href?: To | string | null;
  searchQuery?: Record<string, string>;
  /** Query string of the search page showing the card, handed to the detail's breadcrumb. */
  fromSearch?: string;
}) {
  const card = carDtoToConsumerCard(car);
  const { favoritable, favorited, favoriteBusy, favoriteError, onToggleFavorite } = useBrowseCarFavorite(car);
  const detailTarget = carDetailHref(car, searchQuery ? { ...searchQuery, src: 'search' } : undefined);
  const resolvedHref =
    href ??
    (detailTarget && fromSearch != null
      ? { ...detailTarget, state: { ...(detailTarget.state as CarDetailLocationState), fromSearch } }
      : detailTarget);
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
      imageSlot={<CarCardImage coverUri={car.links.cover} />}
    />
  );
}
