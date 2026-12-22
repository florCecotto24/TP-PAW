import type { ReactNode } from 'react';
import { ConsumerCarCard } from '../../components/ryden';
import CarCardImage from '../../components/CarCardImage';
import { useBrowseCarFavorite } from '../browse/hooks';
import { carDetailHref, carDtoToConsumerCard } from '../browse/carCardAdapter';
import type { CarSummaryDto } from '../browse/types';

/** Tarjeta de auto en favoritos/perfil público — delega en tag {@code carCard}. */
export default function CarCard({
  car,
  action,
}: {
  car: CarSummaryDto;
  action?: ReactNode;
}) {
  const href = carDetailHref(car);
  const { favoritable, favorited, favoriteBusy, favoriteError, onToggleFavorite } = useBrowseCarFavorite(car);

  return (
    <ConsumerCarCard
      card={{
        ...carDtoToConsumerCard(car),
        favoritable,
        favorited,
      }}
      href={href}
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
      overlay={action}
      imageSlot={<CarCardImage coverUri={car.links.cover} authenticated={favoritable} />}
    />
  );
}
