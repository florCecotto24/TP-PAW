package ar.edu.itba.paw.webapp.support;

import java.net.URI;
import java.util.List;
import java.util.Optional;
import javax.ws.rs.BadRequestException;
import javax.ws.rs.NotAcceptableException;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriBuilder;
import javax.ws.rs.core.UriInfo;
import javax.ws.rs.core.Variant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import ar.edu.itba.paw.exception.car.CarNotFoundException;
import ar.edu.itba.paw.models.domain.car.Car;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.car.CarCard;
import ar.edu.itba.paw.models.dto.car.CarCardWithMarket;
import ar.edu.itba.paw.models.dto.car.CarWithCover;
import ar.edu.itba.paw.services.car.CarSearchService;
import ar.edu.itba.paw.services.car.CarService;
import ar.edu.itba.paw.services.car.FavCarService;
import ar.edu.itba.paw.services.reservation.ReservationAvailabilityService;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.config.properties.AppPaginationProperties;
import ar.edu.itba.paw.webapp.form.car.CarListQueryForm;
import ar.edu.itba.paw.webapp.security.auth.userdetails.RydenUserDetails;

@ExtendWith(MockitoExtension.class)
class CarListSupportTest {

    private static final int PAGE = 1;
    private static final MediaType CAR_SUMMARY = MediaType.valueOf(VndMediaType.CAR_SUMMARY_LIST_V1_JSON);
    private static final MediaType CAR_PRIVATE = MediaType.valueOf(VndMediaType.CAR_PRIVATE_LIST_V1_JSON);
    private static final List<Variant> ADMIN_CATALOG_VARIANTS =
            Variant.mediaTypes(CAR_SUMMARY, CAR_PRIVATE).build();
    private static final List<Variant> SUMMARY_ONLY_VARIANTS = Variant.mediaTypes(CAR_SUMMARY).build();
    private static final List<Variant> PRIVATE_ONLY_VARIANTS = Variant.mediaTypes(CAR_PRIVATE).build();

    @Mock
    private CarService carService;
    @Mock
    private CarSearchService carSearchService;
    @Mock
    private AdminService adminService;
    @Mock
    private ReservationService reservationService;

    @Mock
    private ReservationAvailabilityService reservationAvailabilityService;
    @Mock
    private FavCarService favCarService;
    @Mock
    private Request request;
    @Mock
    private UriInfo uriInfo;

    private CarListSupport support;
    private int pageSize;
    private int similarPageSize;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        final AppPaginationProperties paginationProperties = new AppPaginationProperties(new MockEnvironment());
        pageSize = paginationProperties.getUiPageSize();
        similarPageSize = paginationProperties.getSimilarCarsPageSize();
        support = new CarListSupport(
                carService,
                carSearchService,
                adminService,
                new CarResourceAccess(carService, reservationService, reservationAvailabilityService),
                new PaginationSupport(paginationProperties),
                favCarService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testAdminCatalogReturnsPrivateRepresentationWhenAcceptIsPrivate() {
        // 1.Arrange
        stubAdminCatalogWithOneCar(List.of());
        Mockito.when(request.selectVariant(ADMIN_CATALOG_VARIANTS))
                .thenReturn(new Variant(CAR_PRIVATE, (String) null, null));

        // 2.Act
        final Response response = listCars("status", List.of("all"), null);

        // 3.Assert
        Assertions.assertEquals(CAR_PRIVATE, response.getMediaType());
    }

    @Test
    void testAdminCatalogReturnsSummaryRepresentationWhenAcceptIsSummary() {
        // 1.Arrange
        stubAdminRequest();
        final CarCard card = CarCard.builder().carId(42L).ownerId(7L).status(Car.Status.ACTIVE).build();
        Mockito.when(adminService.listCarCards(List.of(), 0, pageSize))
                .thenReturn(new Page<>(List.of(new CarCardWithMarket(card, null)), 0, pageSize, 1L));
        Mockito.when(request.selectVariant(ADMIN_CATALOG_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));

        // 2.Act
        final Response response = listCars("status", List.of("all"), null);

        // 3.Assert
        Assertions.assertEquals(CAR_SUMMARY, response.getMediaType());
    }

    @Test
    void testAdminCatalogFiltersByRequestedStatus() {
        // 1.Arrange
        stubAdminCatalogWithOneCar(List.of(Car.Status.PAUSED));
        Mockito.when(request.selectVariant(ADMIN_CATALOG_VARIANTS))
                .thenReturn(new Variant(CAR_PRIVATE, (String) null, null));

        // 2.Act
        final Response response = listCars("status", List.of("paused"), null);

        // 3.Assert
        Assertions.assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
    }



    @Test
    void testPublicBrowseRejectsAnUnknownRepresentation() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS)).thenReturn(null);
        Mockito.when(request.selectVariant(PRIVATE_ONLY_VARIANTS)).thenReturn(null);

        // 2.Act / 3.Assert
        Assertions.assertThrows(NotAcceptableException.class, () -> listCars("q", null, null));
    }

    @Test
    void testPublicBrowseForbidsThePrivateRepresentation() {
        // 1.Arrange
        stubPrivateAccept();

        // 2.Act / 3.Assert
        Assertions.assertThrows(AccessDeniedException.class, () -> listCars("q", null, null));
    }

    @Test
    void testTheCarsOfAnotherOwnerForbidThePrivateRepresentation() {
        // 1.Arrange
        stubPrivateAccept();

        // 2.Act / 3.Assert
        Assertions.assertThrows(AccessDeniedException.class, () -> listCars("owner", "/users/7", viewer(5L)));
    }

    @Test
    void testTheCarsOfTheViewerDoNotOfferThePrivateRepresentation() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS)).thenReturn(null);

        // 2.Act / 3.Assert
        Assertions.assertThrows(NotAcceptableException.class, () -> listCars("owner", "/users/7", viewer(7L)));
    }

    @Test
    void testSimilarToReturnsNoContentWhenThereAreNoSimilarCars() {
        // 1.Arrange
        final Car car = Car.builder()
                .id(42L)
                .owner(User.identities(7L, "owner@test.com", "Owner", "User"))
                .plate("AAA000")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(Car.Status.ACTIVE)
                .build();
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));
        Mockito.when(carService.getCarById(42L)).thenReturn(Optional.of(car));
        Mockito.when(carSearchService.findSimilarCarCards(42L, 0, similarPageSize))
                .thenReturn(new Page<>(List.of(), 0, similarPageSize, 0L));

        // 2.Act
        final Response response = listSimilarTo("http://localhost/paw-2026a-08/api/cars/42");

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testSimilarToRejectsAnInvalidCarUrn() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));

        // 2.Act / 3.Assert
        Assertions.assertThrows(BadRequestException.class,
                () -> listSimilarTo("http://localhost/paw-2026a-08/api/users/42"));
    }

    @Test
    void testSimilarToHidesACarThatDoesNotExist() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));
        Mockito.when(carService.getCarById(42L)).thenReturn(Optional.empty());

        // 2.Act / 3.Assert
        Assertions.assertThrows(CarNotFoundException.class,
                () -> listSimilarTo("http://localhost/paw-2026a-08/api/cars/42"));
    }

    @Test
    void testFavoriteOfListsTheViewersOwnFavorites() {
        // 1.Arrange
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_SUMMARY, (String) null, null));
        Mockito.when(favCarService.findMyFavorites(5L, 0, pageSize))
                .thenReturn(new Page<>(List.of(), 0, pageSize, 0L));

        // 2.Act
        final Response response = listFavoriteOf("http://localhost/paw-2026a-08/api/users/5", viewer(5L));

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }



    @Test
    void testAdminCatalogReturnsNoContentPastTheLastPage() {
        // 1.Arrange
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(
                "admin@example.com", "x", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        Mockito.when(request.selectVariant(ADMIN_CATALOG_VARIANTS))
                .thenReturn(new Variant(CAR_PRIVATE, (String) null, null));
        Mockito.when(adminService.listCars(List.of(), 0, pageSize))
                .thenReturn(new Page<>(List.of(), 0, pageSize, 3L));
        Mockito.when(uriInfo.getRequestUri()).thenReturn(URI.create("http://localhost/api/cars?status=all"));

        // 2.Act
        final Response response = listCars("status", List.of("all"), null);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    private Response listFavoriteOf(final String userUrn, final RydenUserDetails viewer) {
        return listCars("favoriteOf", userUrn, viewer);
    }

    private static RydenUserDetails viewer(final long userId) {
        return RydenUserDetails.builder().userId(userId).email("u@example.com").authorities(List.of()).build();
    }

    private Response listSimilarTo(final String carUrn) {
        return listCars("similarTo", carUrn, null);
    }

    private void stubAdminCatalogWithOneCar(final List<Car.Status> statuses) {
        stubAdminRequest();
        final User owner = User.identities(7L, "owner@test.com", "Owner", "User");
        final Car car = Car.builder()
                .id(42L)
                .owner(owner)
                .plate("AAA000")
                .powertrain(Car.Powertrain.GASOLINE)
                .transmission(Car.Transmission.MANUAL)
                .status(statuses.isEmpty() ? Car.Status.ACTIVE : statuses.get(0))
                .build();
        Mockito.when(adminService.listCars(statuses, 0, pageSize))
                .thenReturn(new Page<>(List.of(new CarWithCover(car, null)), 0, pageSize, 1L));
    }

    private void stubPrivateAccept() {
        Mockito.when(request.selectVariant(SUMMARY_ONLY_VARIANTS)).thenReturn(null);
        Mockito.when(request.selectVariant(PRIVATE_ONLY_VARIANTS))
                .thenReturn(new Variant(CAR_PRIVATE, (String) null, null));
    }

    private void stubAdminRequest() {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken(
                "admin@example.com", "x", List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        Mockito.when(uriInfo.getRequestUri())
                .thenReturn(URI.create("http://localhost/paw-2026a-08/api/cars?status=all"));
    }

    private Response listCars(final String param, final Object value, final RydenUserDetails viewer) {
        final CarListQueryForm query = new CarListQueryForm();
        ReflectionTestUtils.setField(query, "page", PAGE);
        ReflectionTestUtils.setField(query, param, value);
        return support.listCars(query, viewer, request, uriInfo);
    }
}
