import { TextPlaceholder } from '../../../components/ryden';
import { useReservationCarName } from '../../reservations/hooks/useReservationCarName';

/** Cell of the reservations table with the brand and model of the car, read from `links.car`. */
export default function AdminReservationCarCell({ carUri }: { carUri: string | undefined }) {
  const carName = useReservationCarName(carUri);
  return (
    <td className="admin-table__main" title={carName ?? undefined}>
      {carName ?? <TextPlaceholder />}
    </td>
  );
}
