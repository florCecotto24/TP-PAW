package ar.edu.itba.paw.services.car;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.FavoriteValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.persistence.car.FavCarDao;

/**
 * Business rules of the favorite-cars feature: ownership checks, allowed status filter, and
 * favorite resources consumed by controllers. Reads/writes go through {@link FavCarDao}; the
 * owner check delegates to {@link CarService} so we don't bypass the car aggregate.
 */
@Service
public class FavCarServiceImpl implements FavCarService {

    /**
     * Cars in any other status are hidden from "Mis favoritos" (e.g. deactivated, lacking docs). One that only ran
     * out of days stays: it comes back by itself once its owner publishes new ones.
     */
    private static final Set<Car.Status> FAVORITES_VISIBLE_STATUSES =
            EnumSet.of(Car.Status.ACTIVE, Car.Status.PAUSED, Car.Status.UNAVAILABLE);

    private final FavCarDao favCarDao;
    private final CarService carService;
    private final CarMarketInsightService carMarketInsightService;
    private final Clock clock;

    @Autowired
    public FavCarServiceImpl(
            final FavCarDao favCarDao,
            final CarService carService,
            final CarMarketInsightService carMarketInsightService,
            final Clock clock) {
        this.favCarDao = favCarDao;
        this.carService = carService;
        this.carMarketInsightService = carMarketInsightService;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isFavorited(final long carId, final long userId) {
        return favCarDao.isFavorited(carId, userId);
    }

    @Override
    @Transactional
    public FavCar addFavorite(final long carId, final long userId) {
        requireFavoriteTarget(carId, userId);
        if (favCarDao.isFavorited(carId, userId)) {
            throw new FavoriteValidationException(MessageKeys.FAV_CAR_ALREADY_FAVORITED);
        }
        try {
            favCarDao.addFavorite(carId, userId, OffsetDateTime.now(clock));
        } catch (final DataIntegrityViolationException ex) {
            // Concurrent request inserted the same (car, user) pair first: same 409 as above.
            throw FavoriteValidationException.wrapping(ex, MessageKeys.FAV_CAR_ALREADY_FAVORITED);
        }
        return favCarDao.findFavorite(carId, userId, FAVORITES_VISIBLE_STATUSES)
                .orElseThrow(() -> new FavoriteValidationException(MessageKeys.FAV_CAR_NOT_FOUND));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<FavCar> findFavorite(final long carId, final long userId) {
        return favCarDao.findFavorite(carId, userId, FAVORITES_VISIBLE_STATUSES);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<FavCar> findFavorites(final long userId, final int page, final int pageSize) {
        return favCarDao.findFavorites(userId, FAVORITES_VISIBLE_STATUSES, page, pageSize);
    }

    @Override
    @Transactional
    public void removeFavorite(final long carId, final long userId) {
        if (favCarDao.isFavorited(carId, userId)) {
            favCarDao.removeFavorite(carId, userId);
            return;
        }
        if (carService.getCarById(carId).isEmpty()) {
            throw new FavoriteValidationException(MessageKeys.FAV_CAR_NOT_FOUND);
        }
    }

    @Override
    @Transactional
    public void removeAllFavoritesOf(final long userId) {
        favCarDao.removeAllFavoritesOf(userId);
    }

    private void requireFavoriteTarget(final long carId, final long userId) {
        final Car car = carService.getCarById(carId)
                .orElseThrow(() -> new FavoriteValidationException(MessageKeys.FAV_CAR_NOT_FOUND));
        if (car.getOwner().getId() == userId) {
            throw new FavoriteValidationException(MessageKeys.FAV_CAR_CANNOT_FAV_OWN);
        }
        // Only listed cars owned by unblocked users can become favorites. A hidden car (paused,
        // deactivated, blocked owner, ...) gets the same error as a missing one.
        if (car.getStatus() != Car.Status.ACTIVE || car.getOwner().isBlocked()) {
            throw new FavoriteValidationException(MessageKeys.FAV_CAR_NOT_FOUND);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CarCardWithMarket> findMyFavorites(final long userId, final int page, final int pageSize) {
        final Page<CarCard> favorites =
                favCarDao.findFavoriteCarCards(userId, FAVORITES_VISIBLE_STATUSES, page, pageSize);
        return CarCardWithMarket.page(
                favorites, carMarketInsightService.resolveConsumerPriceMarketContexts(favorites.getContent()));
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> filterFavoritedCarIds(final long userId, final Collection<Long> carIds) {
        return favCarDao.filterFavoritedCarIds(userId, carIds);
    }
}
