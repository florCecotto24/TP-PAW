package ar.edu.itba.paw.services.car;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.car.FavoriteValidationException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarPriceMarketInsight;
import ar.edu.itba.paw.models.dto.car.ConsumerCarCardMarketContext;
import ar.edu.itba.paw.persistence.car.FavCarDao;

@ExtendWith(MockitoExtension.class)
class FavCarServiceImplTest {

    private static final long CAR_ID = 7L;
    private static final long OWNER_ID = 11L;
    private static final long OTHER_USER_ID = 22L;
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-05-01T12:00:00Z");

    @Mock
    private FavCarDao favCarDao;

    @Mock
    private CarService carService;

    @Mock
    private CarMarketInsightService carMarketInsightService;

    private FavCarServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new FavCarServiceImpl(
                favCarDao, carService, carMarketInsightService, Clock.fixed(NOW.toInstant(), ZoneOffset.UTC));
    }

    private Car carOwnedBy(final long ownerUserId) {
        final User owner = User.identities(ownerUserId, "owner@test.com", "Owner", "User");
        return Car.builder()
                .id(CAR_ID)
                .owner(owner)
                .plate("AAA000")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
    }

    @Test
    void testAddFavoriteRejectsACarThatIsAlreadyAFavorite() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(carOwnedBy(OWNER_ID)));
        Mockito.when(favCarDao.isFavorited(CAR_ID, OTHER_USER_ID)).thenReturn(true);

        // 2. Act
        final FavoriteValidationException ex = Assertions.assertThrows(FavoriteValidationException.class,
                () -> service.addFavorite(CAR_ID, OTHER_USER_ID));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.FAV_CAR_ALREADY_FAVORITED, ex.getMessageCode());
    }

    @Test
    void testIsFavoritedReturnsTrueWhenDaoReportsFavorited() {
        // 1. Arrange
        Mockito.when(favCarDao.isFavorited(CAR_ID, OTHER_USER_ID)).thenReturn(true);

        // 2. Act
        final boolean result = service.isFavorited(CAR_ID, OTHER_USER_ID);

        // 3. Assert
        Assertions.assertTrue(result);
    }

    @Test
    void testIsFavoritedReturnsFalseWhenDaoReportsNotFavorited() {
        // 1. Arrange
        Mockito.when(favCarDao.isFavorited(CAR_ID, OTHER_USER_ID)).thenReturn(false);

        // 2. Act
        final boolean result = service.isFavorited(CAR_ID, OTHER_USER_ID);

        // 3. Assert
        Assertions.assertFalse(result);
    }

    @Test
    void testAddFavoriteThrowsNotFoundWhenCarDoesNotExist() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.empty());

        // 2. Act + 3. Assert
        final FavoriteValidationException ex = Assertions.assertThrows(
                FavoriteValidationException.class,
                () -> service.addFavorite(CAR_ID, OTHER_USER_ID));
        Assertions.assertEquals(MessageKeys.FAV_CAR_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    void testAddFavoriteThrowsNotFoundWhenTheCarIsHidden() {
        // 1. Arrange: the car exists but is paused, so it is not listed
        final Car paused = carOwnedBy(OWNER_ID);
        paused.setStatus(Car.Status.PAUSED);
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(paused));
        // Lenient: only reached if the hidden car were accepted (then the favorite would be created).
        Mockito.lenient().when(favCarDao.findFavorite(
                CAR_ID, OTHER_USER_ID, EnumSet.of(Car.Status.ACTIVE, Car.Status.PAUSED))).thenReturn(Optional.of(new FavCar(
                paused, User.identities(OTHER_USER_ID, "rider@test.com", "Rider", "User"), OffsetDateTime.now())));

        // 2. Act + 3. Assert: the same error as a car that does not exist
        final FavoriteValidationException ex = Assertions.assertThrows(
                FavoriteValidationException.class,
                () -> service.addFavorite(CAR_ID, OTHER_USER_ID));
        Assertions.assertEquals(MessageKeys.FAV_CAR_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    void testAddFavoriteThrowsCannotFavOwnWhenUserOwnsCar() {
        // 1. Arrange
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(carOwnedBy(OWNER_ID)));

        // 2. Act + 3. Assert
        final FavoriteValidationException ex = Assertions.assertThrows(
                FavoriteValidationException.class,
                () -> service.addFavorite(CAR_ID, OWNER_ID));
        Assertions.assertEquals(MessageKeys.FAV_CAR_CANNOT_FAV_OWN, ex.getMessageCode());
    }

    @Test
    void testAddFavoriteAnswersAlreadyFavoritedWhenAConcurrentRequestInsertsFirst() {
        // 1. Arrange — the check sees no favorite, but the insert hits the (car, user) primary key.
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(carOwnedBy(OWNER_ID)));
        Mockito.when(favCarDao.isFavorited(CAR_ID, OTHER_USER_ID)).thenReturn(false);
        Mockito.doThrow(new DataIntegrityViolationException("fav_cars primary key"))
                .when(favCarDao).addFavorite(CAR_ID, OTHER_USER_ID, NOW);

        // 2. Act
        final FavoriteValidationException ex = Assertions.assertThrows(FavoriteValidationException.class,
                () -> service.addFavorite(CAR_ID, OTHER_USER_ID));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.FAV_CAR_ALREADY_FAVORITED, ex.getMessageCode());
    }

    @Test
    void testFindMyFavoritesReturnsTheCardsWithTheirMarketContextInTheSamePage() {
        // 1. Arrange
        final CarCard card = CarCard.builder()
                .carId(CAR_ID)
                .brand("Toyota")
                .model("Etios")
                .status(Car.Status.ACTIVE)
                .dayPrice(new BigDecimal("50"))
                .build();
        final ConsumerCarCardMarketContext context = ConsumerCarCardMarketContext.fromInsight(
                new CarPriceMarketInsight(BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN, 3), card.getDayPrice()).orElseThrow();
        final Page<CarCard> daoPage = new Page<>(List.of(card), 0, 10, 1L);
        Mockito.when(favCarDao.findFavoriteCarCards(
                OTHER_USER_ID, java.util.EnumSet.of(Car.Status.ACTIVE, Car.Status.PAUSED), 0, 10))
                .thenReturn(daoPage);
        Mockito.when(carMarketInsightService.resolveConsumerPriceMarketContexts(List.of(card)))
                .thenReturn(Map.of(CAR_ID, context));

        // 2. Act
        final Page<CarCardWithMarket> page = service.findMyFavorites(OTHER_USER_ID, 0, 10);

        // 3. Assert
        Assertions.assertEquals(List.of(new CarCardWithMarket(card, context)), page.getContent());
        Assertions.assertEquals(1L, page.getTotalItems());
        Assertions.assertEquals(0, page.getCurrentPage());
        Assertions.assertEquals(10, page.getPageSize());
    }

    @Test
    void testAddFavoriteThrowsNotFoundWhenCarOwnerIsBlocked() {
        // 1. Arrange
        final Car car = carOwnedBy(OWNER_ID);
        car.getOwner().block(UserBlockReason.ADMIN);
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.of(car));

        // 2. Act
        final FavoriteValidationException ex = Assertions.assertThrows(
                FavoriteValidationException.class,
                () -> service.addFavorite(CAR_ID, OTHER_USER_ID));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.FAV_CAR_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    void testFindFavoriteFiltersByVisibleStatuses() {
        // 1. Arrange
        final Car car = carOwnedBy(OWNER_ID);
        final FavCar expected = new FavCar(
                car, User.identities(OTHER_USER_ID, "rider@test.com", "Rider", "User"), OffsetDateTime.now());
        Mockito.when(favCarDao.findFavorite(
                CAR_ID, OTHER_USER_ID, EnumSet.of(Car.Status.ACTIVE, Car.Status.PAUSED)))
                .thenReturn(Optional.of(expected));

        // 2. Act
        final Optional<FavCar> result = service.findFavorite(CAR_ID, OTHER_USER_ID);

        // 3. Assert
        Assertions.assertTrue(result.isPresent());
        Assertions.assertSame(expected, result.get());
    }

    @Test
    void testRemoveFavoriteRemovesExistingFavoriteOfPausedCar() {
        // 1. Arrange
        Mockito.when(favCarDao.isFavorited(CAR_ID, OTHER_USER_ID)).thenReturn(true);

        // 2. Act + 3. Assert
        Assertions.assertDoesNotThrow(() -> service.removeFavorite(CAR_ID, OTHER_USER_ID));
    }

    @Test
    void testRemoveFavoriteThrowsNotFoundWhenFavoriteAndCarAreMissing() {
        // 1. Arrange
        Mockito.when(favCarDao.isFavorited(CAR_ID, OTHER_USER_ID)).thenReturn(false);
        Mockito.when(carService.getCarById(CAR_ID)).thenReturn(Optional.empty());

        // 2. Act
        final FavoriteValidationException ex = Assertions.assertThrows(
                FavoriteValidationException.class,
                () -> service.removeFavorite(CAR_ID, OTHER_USER_ID));

        // 3. Assert
        Assertions.assertEquals(MessageKeys.FAV_CAR_NOT_FOUND, ex.getMessageCode());
    }

    @Test
    void testFilterFavoritedCarIdsReturnsDaoResult() {
        // 1. Arrange
        final List<Long> requestedIds = List.of(1L, 2L, 3L);
        final Set<Long> favoritedIds = Set.of(1L, 3L);
        Mockito.when(favCarDao.filterFavoritedCarIds(OTHER_USER_ID, requestedIds))
                .thenReturn(favoritedIds);

        // 2. Act
        final Set<Long> result = service.filterFavoritedCarIds(OTHER_USER_ID, requestedIds);

        // 3. Assert
        Assertions.assertEquals(favoritedIds, result);
    }
}
