package ar.edu.itba.paw.persistence.reservation;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.domain.reservation.ReservationMessage;
import ar.edu.itba.paw.models.dto.reservation.ReservationMessageProjection;

public interface ReservationMessageDao {

    ReservationMessage create(long reservationId, long senderUserId, String body);

    ReservationMessage create(long reservationId, long senderUserId, String body, Long attachmentFileId);

    /** One page (zero-based {@code page}) of the chat of a reservation, oldest first. */
    List<ReservationMessageProjection> findProjectedByReservationIdOrderByCreatedAtAsc(
            long reservationId, int page, int pageSize);

    List<ReservationMessageProjection> findProjectedByReservationIdAfterIdOrderByCreatedAtAsc(
            long reservationId, long afterMessageId, int limit);

    long countByReservationId(long reservationId);

    /**
     * The bytes, type and name of the attachment of a message of the reservation, without loading the message
     * or its sender. Empty when the message is not in the reservation or has no attachment.
     */
    Optional<BinaryContent> findAttachmentContent(long messageId, long reservationId);

    Optional<ReservationMessageProjection> findProjectedByIdAndReservationId(long messageId, long reservationId);

    /**
     * Up to {@code limit} unseen, not yet notified messages with {@code id > afterId} (use {@code null} or
     * {@code 0} to start), ordered by id ascending: keyset paging for the digest job.
     */
    List<ReservationMessage> findPendingEmailNotificationAfter(Long afterId, int limit);

    /** Marks the messages that, once locked, are still unseen and not notified. Returns how many changed. */
    int markEmailNotified(Collection<Long> messageIds);

    /**
     * Marks as seen every message of the reservation sent to {@code recipientUserId} with id up to
     * {@code upToMessageId} ("read up to here"). Returns how many changed.
     */
    int markSeenByRecipient(long reservationId, long recipientUserId, long upToMessageId);
}
