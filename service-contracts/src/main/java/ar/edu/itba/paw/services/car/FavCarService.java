package ar.edu.itba.paw.services.car;

import java.util.Optional;

import ar.edu.itba.paw.exception.car.FavoriteValidationException;
import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.Page;

/**
 * Read/write operations behind the "Favorite cars" feature. All business rules (e.g. a user
 * cannot favorite their own car, and only ACTIVE / PAUSED cars surface in "Mis favoritos")
 * are enforced here so controllers stay declarative.
 */
public interface FavCarService {

    /**
     * Marks {@code carId} as favorited by {@code userId} and returns the new favorite.
     *
     * @throws FavoriteValidationException when the car does not exist, {@code userId} owns it,
     *     or it is already favorited ({@code favCar.alreadyFavorited}).
     */
    FavCar addFavorite(long carId, long userId);

    /** The favorite mark of {@code userId} on {@code carId}, if present. */
    Optional<FavCar> findFavorite(long carId, long userId);

    /**
     * Paginated favorite marks of {@code userId}, most recent first; same visibility rule as
     * {@link #findMyFavorites} (only {@code ACTIVE} or {@code PAUSED} cars).
     */
    Page<FavCar> findFavorites(long userId, int page, int pageSize);

    /**
     * Idempotently removes the favorite mark for the (car, user) pair. Without a mark it does nothing, whether the
     * car exists or not, so it never tells that a hidden car exists.
     */
    void removeFavorite(long carId, long userId);

    /** Removes every favorite mark of {@code userId}, for an account being deleted. */
    void removeAllFavoritesOf(long userId);

    /**
     * Paginated "Mis favoritos" listing for {@code userId}, ordered by favorited-at timestamp
     * (most recent first). Only cars in {@code ACTIVE} or {@code PAUSED} status are returned.
     */
    Page<CarCardWithMarket> findMyFavorites(long userId, int page, int pageSize);
}
