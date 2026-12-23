package ar.edu.itba.paw.webapp.support;

import java.math.BigDecimal;
import java.net.URI;
import java.time.OffsetDateTime;
import java.util.List;

import javax.ws.rs.BadRequestException;
import javax.ws.rs.core.GenericEntity;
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

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.reservation.ReservationCard;
import ar.edu.itba.paw.models.util.search.SortOrder;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.user.AdminService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.ReservationSummaryDto;

@ExtendWith(MockitoExtension.class)
class ReservationListSupportTest {

    private static final long RESERVATION_ID = 42L;

    @Mock
    private ReservationService reservationService;
    @Mock
    private AdminService adminService;
    @Mock
    private UriInfo uriInfo;

    private ReservationListSupport support;

    @BeforeEach
    void setUp() {
        support = new ReservationListSupport(reservationService, adminService);
    }

    @Test
    void testPagedReservationsReturnsSummaryRepresentation() {
        // 1.Arrange
        stubUriInfo();

        // 2.Act
        final Response response = support.pagedReservations(onePage(), paging(), uriInfo);

        // 3.Assert
        Assertions.assertEquals(MediaType.valueOf(VndMediaType.RESERVATION_SUMMARY_LIST_V1_JSON), response.getMediaType());
    }

    @Test
    void testPagedReservationsEmbedsContentWithCanonicalSelfLink() {
        // 1.Arrange
        stubUriInfo();

        // 2.Act
        final Response response = support.pagedReservations(onePage(), paging(), uriInfo);

        // 3.Assert
        final ReservationSummaryDto summary = summaries(response).get(0);
        Assertions.assertEquals(new BigDecimal("100.00"), summary.getTotalPrice());
        Assertions.assertEquals(
                "http://localhost/paw-2026a-08/api/reservations/" + RESERVATION_ID,
                summary.getLinks().getSelf());
    }

    @Test
    void testASummaryLinksItsRiderAndItsOwner() {
        // 1.Arrange
        stubUriInfo();

        // 2.Act
        final Response response = support.pagedReservations(onePage(), paging(), uriInfo);

        // 3.Assert
        final ReservationSummaryDto summary = summaries(response).get(0);
        Assertions.assertEquals(
                List.of("http://localhost/paw-2026a-08/api/users/5", "http://localhost/paw-2026a-08/api/users/9"),
                List.of(summary.getLinks().getRider(), summary.getLinks().getOwner()));
    }

    @Test
    void testASummaryTellsThatTheRefundReceiptIsPending() {
        // 1.Arrange
        stubUriInfo();

        // 2.Act
        final Response response = support.pagedReservations(onePage(), paging(), uriInfo);

        // 3.Assert
        final ReservationSummaryDto summary = summaries(response).get(0);
        Assertions.assertEquals(
                List.of(true, false), List.of(summary.getPaymentRefundRequired(), summary.getHasRefundReceipt()));
    }

    @Test
    void testPagedReservationsReturnsNoContentWhenEmpty() {
        // 1.Arrange
        final Page<ReservationCard> empty = new Page<>(List.of(), 0, 10, 0L);

        // 2.Act
        final Response response = support.pagedReservations(empty, paging(), uriInfo);

        // 3.Assert
        Assertions.assertEquals(Response.Status.NO_CONTENT.getStatusCode(), response.getStatus());
    }

    @Test
    void testPagedReservationsPastTheEndLinksToTheLastPage() {
        // 1.Arrange — 15 reservations are 2 pages of 10; page 5 has none
        Mockito.when(uriInfo.getRequestUri())
                .thenReturn(URI.create("http://localhost/paw-2026a-08/api/reservations?page=5"));
        final Page<ReservationCard> pastTheEnd = new Page<>(List.of(), 4, 10, 15L);

        // 2.Act
        final Response response =
                support.pagedReservations(pastTheEnd, PaginationParams.resolve(5, null, 10, 10), uriInfo);

        // 3.Assert
        Assertions.assertTrue(response.getLink("last").getUri().getQuery().contains("page=2"));
    }

    private static Page<ReservationCard> onePage() {
        final OffsetDateTime start = OffsetDateTime.parse("2026-12-20T10:00:00-03:00");
        final ReservationCard card = new ReservationCard(
                RESERVATION_ID, 7L, 5L, 9L, new BigDecimal("100.00"), 0L,
                start, start.plusDays(2), Reservation.Status.CANCELLED_BY_OWNER, true, false);
        return new Page<>(List.of(card), 0, 10, 1L);
    }

    private static PaginationParams paging() {
        return PaginationParams.resolve(1, null, 10, 10);
    }

    private void stubUriInfo() {
        Mockito.when(uriInfo.getBaseUriBuilder())
                .thenAnswer(invocation -> UriBuilder.fromUri("http://localhost/paw-2026a-08/api/"));
        Mockito.when(uriInfo.getRequestUri())
                .thenReturn(URI.create("http://localhost/paw-2026a-08/api/reservations?riderId=5"));
    }

    @SuppressWarnings("unchecked") // the entity of a response is an Object
    private static List<ReservationSummaryDto> summaries(final Response response) {
        final Object entity = response.getEntity();
        return (List<ReservationSummaryDto>) (entity instanceof GenericEntity<?> generic
                ? generic.getEntity()
                : entity);
    }

    @Test
    void testTheOldestSortListsTheFirstCreatedFirst() {
        // 2.Act
        final SortOrder order = ReservationListSupport.toSortOrder("oldest");

        // 3.Assert
        Assertions.assertEquals(SortOrder.OLDEST, order);
    }

    @Test
    void testASortTheCollectionDoesNotDocumentIsABadRequest() {
        // 2.Act / 3.Assert
        final BadRequestException error = Assertions.assertThrows(
                BadRequestException.class, () -> ReservationListSupport.toSortOrder("rating_desc"));
        Assertions.assertEquals(MessageKeys.ERROR_UNKNOWN_SORT, error.getMessage());
    }
}
