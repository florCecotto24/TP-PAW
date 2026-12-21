package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.time.OffsetDateTime;
import java.util.Optional;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.NotFoundException;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.car.FavCar;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.services.car.FavCarService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.FavoriteCreateDto;

@ExtendWith(MockitoExtension.class)
class UserFavoritesHttpSupportTest {

    private static final long USER_ID = 5L;
    private static final long CAR_ID = 42L;
    private static final String BASE = "http://localhost/paw-2026a-08/api/";

    @Mock
    private UserService userService;
    @Mock
    private FavCarService favCarService;
    @Mock
    private UriInfo uriInfo;

    private UserFavoritesHttpSupport support;
    private User user;

    @BeforeEach
    void setUp() {
        support = new UserFavoritesHttpSupport(userService, favCarService);
        user = User.identities(USER_ID, "fan@test.com", "Fan", "User");
        Mockito.when(userService.getUserById(USER_ID)).thenReturn(Optional.of(user));
    }

    @Test
    void testCreateReturnsCreatedWithTheFavoriteUrnAsLocation() {
        // 1.Arrange
        stubBaseUri();
        Mockito.when(favCarService.addFavorite(CAR_ID, USER_ID)).thenReturn(favorite());

        // 2.Act
        final Response response = support.create(USER_ID, body(BASE + "cars/" + CAR_ID), uriInfo);

        // 3.Assert
        Assertions.assertEquals(URI.create(BASE + "users/" + USER_ID + "/favorites/" + CAR_ID), response.getLocation());
    }

    @Test
    void testCreateRespondsWithTheFavoriteRepresentation() {
        // 1.Arrange
        stubBaseUri();
        Mockito.when(favCarService.addFavorite(CAR_ID, USER_ID)).thenReturn(favorite());

        // 2.Act
        final Response response = support.create(USER_ID, body(BASE + "cars/" + CAR_ID), uriInfo);

        // 3.Assert
        Assertions.assertEquals(MediaType.valueOf(VndMediaType.FAVORITE_V1_JSON), response.getMediaType());
    }

    @Test
    void testCreateRejectsABodyWithoutCar() {
        // 1.Arrange: body without the car URN

        // 2.Act / 3.Assert
        Assertions.assertThrows(BadRequestException.class, () -> support.create(USER_ID, new FavoriteCreateDto(), uriInfo));
    }

    @Test
    void testCreateRejectsAUrnThatIsNotACar() {
        // 1.Arrange: a user URN where a car URN is expected

        // 2.Act / 3.Assert
        Assertions.assertThrows(BadRequestException.class,
                () -> support.create(USER_ID, body(BASE + "users/9"), uriInfo));
    }

    @Test
    void testGetReturnsNotFoundWhenTheCarIsNotAFavorite() {
        // 1.Arrange
        Mockito.when(favCarService.findFavorite(CAR_ID, USER_ID)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(NotFoundException.class, () -> support.get(USER_ID, CAR_ID, uriInfo));
    }

    @Test
    void testListFilteredByCarReturnsNoContentWhenItIsNotAFavorite() {
        // 1.Arrange
        Mockito.when(favCarService.findFavorite(CAR_ID, USER_ID)).thenReturn(Optional.empty());

        // 2.Act
        final Response response = support.list(
                USER_ID, BASE + "cars/" + CAR_ID, PaginationParams.resolve(1, null, 10, 10), uriInfo);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    private FavCar favorite() {
        final Car car = Car.builder()
                .id(CAR_ID)
                .owner(User.identities(7L, "owner@test.com", "Owner", "User"))
                .plate("AAA000")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .build();
        return new FavCar(car, user, OffsetDateTime.parse("2026-12-17T10:00:00-03:00"));
    }

    private static FavoriteCreateDto body(final String carUrn) {
        final FavoriteCreateDto dto = new FavoriteCreateDto();
        dto.setCar(carUrn);
        return dto;
    }

    private void stubBaseUri() {
        Mockito.when(uriInfo.getBaseUriBuilder()).thenAnswer(invocation -> UriBuilder.fromUri(BASE));
    }
}
