package ar.edu.itba.paw.webapp.support;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.ws.rs.core.Response;
import javax.ws.rs.core.UriInfo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import ar.edu.itba.paw.exception.MessageKeys;
import ar.edu.itba.paw.exception.user.UserNotFoundException;
import ar.edu.itba.paw.models.domain.user.User;
import ar.edu.itba.paw.models.domain.user.UserBlockReason;
import ar.edu.itba.paw.services.reservation.ReservationService;
import ar.edu.itba.paw.services.review.ReviewService;
import ar.edu.itba.paw.services.user.UserService;
import ar.edu.itba.paw.webapp.api.common.VndMediaType;
import ar.edu.itba.paw.webapp.dto.rest.UserContactDto;
import ar.edu.itba.paw.webapp.dto.rest.UserDto;
import ar.edu.itba.paw.webapp.dto.rest.UserPrivateDto;
import ar.edu.itba.paw.webapp.util.RestUriUtils;

/** Builds the public, private and contact representations of a user, each with its own media type. */
@Component
public final class UserRepresentationSupport {

    private final UserService userService;
    private final ReviewService reviewService;
    private final ReservationService reservationService;

    @Autowired
    public UserRepresentationSupport(
            final UserService userService,
            final ReviewService reviewService,
            final ReservationService reservationService) {
        this.userService = userService;
        this.reviewService = reviewService;
        this.reservationService = reservationService;
    }

    public Response getPublicResponse(final long userId, final UriInfo uriInfo) {
        return Response.ok(toPublicDto(requireUser(userId), uriInfo))
                .type(VndMediaType.USER_V1_JSON)
                .build();
    }

    public Response getPrivateResponse(final long userId, final UriInfo uriInfo) {
        return Response.ok(toPrivateDto(requireUser(userId), uriInfo))
                .type(VndMediaType.USER_PRIVATE_V1_JSON)
                .build();
    }

    public Response getContactResponse(final long userId, final UriInfo uriInfo) {
        return Response.ok(UserContactDto.from(requireUser(userId), uriInfo))
                .type(VndMediaType.USER_CONTACT_V1_JSON)
                .build();
    }

    private User requireUser(final long userId) {
        return userService.getUserById(userId)
                .orElseThrow(() -> new UserNotFoundException(MessageKeys.USER_ACCOUNT_NOT_FOUND));
    }

    /**
     * What the blocked-account banner names: the most overdue reservation ({@code overdueIds} come ordered
     * by refund deadline) and how many there are. Nothing for an admin block, which uploading receipts does
     * not clear, nor when the list is empty (race with the auto-unblock).
     */
    private static UserPrivateDto.Builder withOverdueRefundProofs(
            final UserPrivateDto.Builder builder,
            final User user,
            final List<Long> overdueIds,
            final UriInfo uriInfo) {
        if (user.getBlockReason().filter(UserBlockReason.REFUND_OVERDUE::equals).isEmpty()
                || overdueIds == null || overdueIds.isEmpty()) {
            return builder;
        }
        return builder.overdueRefundProofs(
                RestUriUtils.reservationUri(uriInfo, overdueIds.get(0)).toString(), overdueIds.size());
    }

    private List<Long> loadOverdueIdsForUser(final User user) {
        return reservationService.findOverdueRefundProofReservationIdsForOwner(user.getId());
    }

    public UserDto toPublicDto(final User user, final UriInfo uriInfo) {
        return UserDto.fromPublic(
                user,
                uriInfo,
                reviewService.getAverageRatingForCounterparty(user.getId(), true),
                reviewService.getAverageRatingForCounterparty(user.getId(), false));
    }

    public UserPrivateDto toPrivateDto(
            final User user, final UriInfo uriInfo) {
        final BigDecimal ratingAsOwner = reviewService.getAverageRatingForCounterparty(user.getId(), true);
        final BigDecimal ratingAsRider = reviewService.getAverageRatingForCounterparty(user.getId(), false);
        return withOverdueRefundProofs(
                        UserPrivateDto.builder(user, uriInfo).ratings(ratingAsOwner, ratingAsRider),
                        user, loadOverdueIdsForUser(user), uriInfo)
                .build();
    }

    public List<UserPrivateDto> toPrivateDtos(
            final List<User> users, final UriInfo uriInfo) {
        if (users.isEmpty()) {
            return List.of();
        }
        final List<Long> userIds = users.stream().map(User::getId).toList();
        final Map<Long, BigDecimal> ratingAsOwnerByUser =
                reviewService.getAverageRatingsAsOwnerForUserIds(userIds);
        final Map<Long, BigDecimal> ratingAsRiderByUser =
                reviewService.getAverageRatingsAsRiderForUserIds(userIds);
        final Map<Long, List<Long>> overdueIdsByOwner =
                reservationService.findOverdueRefundProofReservationIdsByOwnerIds(userIds);
        return users.stream()
                .map(user -> withOverdueRefundProofs(
                                UserPrivateDto.builder(user, uriInfo).ratings(
                                        ratingAsOwnerByUser.get(user.getId()),
                                        ratingAsRiderByUser.get(user.getId())),
                                user,
                                overdueIdsByOwner.getOrDefault(user.getId(), List.of()),
                                uriInfo)
                        .build())
                .collect(Collectors.toList());
    }
}
