package ar.edu.itba.paw.services.reservation;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import ar.edu.itba.paw.models.domain.reservation.Reservation;
import ar.edu.itba.paw.models.dto.Page;
import ar.edu.itba.paw.models.dto.file.BinaryContent;
import ar.edu.itba.paw.models.dto.reservation.ReservationMessageDto;

/**
 * The chat of a reservation. Listing its messages, and everything a participant does in it, throws
 * {@link ar.edu.itba.paw.exception.reservation.ReservationNotFoundException} when the reservation does not exist.
 */
public interface ReservationMessageService {

    boolean isChatAvailable(Reservation reservation);

    /** How many messages the chat shows at a time, and the most a batch after a message brings. */
    int getHistoryPageSize();

    /** One page (zero-based {@code page}) of the chat, oldest first; empty past the last one. */
    Page<ReservationMessageDto> getMessagesForParticipant(
            long viewerUserId, long reservationId, int page, int pageSize);

    List<ReservationMessageDto> pollMessagesForParticipant(
            long viewerUserId, long reservationId, long afterMessageId);

    /**
     * The recipient marks {@code messageId} as seen, together with every earlier message they received
     * in the reservation ("read up to here"), and gets the message back. Empty when the message is not
     * in the reservation. Must not be folded into GET/poll (REST: GET must not mutate).
     *
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the viewer is not a
     *     participant or sent that message
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when the chat is closed
     */
    Optional<ReservationMessageDto> markSeenUpTo(long viewerUserId, long reservationId, long messageId);

    ReservationMessageDto postMessage(long senderUserId, long reservationId, String body);

    ReservationMessageDto postMessageWithAttachment(
            long senderUserId,
            long reservationId,
            String body,
            String fileName,
            String contentType,
            byte[] data);

    /**
     * The attachment of a message, for a participant of the reservation while its chat is open. Empty when the
     * message is not in the reservation or has no attachment.
     *
     * @throws ar.edu.itba.paw.exception.reservation.ReservationAccessDeniedException when the viewer is not a
     *     participant
     * @throws ar.edu.itba.paw.exception.reservation.ReservationConflictException when the chat is closed
     */
    Optional<BinaryContent> findMessageAttachmentContentForParticipant(
            long viewerUserId, long reservationId, long messageId);

    /**
     * Admin download of a chat attachment without participant scoping (caller enforces admin ACL).
     */
    Optional<BinaryContent> findMessageAttachmentContentForAdmin(long reservationId, long messageId);

    int dispatchChatDigestEmails();

    /**
     * Atomically marks unseen messages as email-notified. Returns how many rows were updated.
     * Used by the digest job after grouping by recipient.
     */
    int markEmailNotified(Collection<Long> messageIds);

    // -----------------------------------------------------------------------------------------------------------
    // Admin-orchestrated read of chat messages.
    //
    // Exists so that {@link AdminService} can audit reservation chats without bypassing the layering rule
    // "each service may only call its own DAO". Unlike {@link #getMessagesForParticipant}, no participant
    // check is performed: the caller (admin facade) decides who is allowed to read.
    // -----------------------------------------------------------------------------------------------------------

    /** Admin-only: one page (zero-based {@code page}) of the chat of a reservation, no participant check applied. */
    List<ReservationMessageDto> getAdminChatMessages(long reservationId, int page, int pageSize);

    /** Admin-only: messages with id greater than {@code afterMessageId}, ascending, capped at {@code limit}. */
    List<ReservationMessageDto> findMessagesAfter(long reservationId, long afterMessageId, int limit);

    /** Total number of chat messages for a reservation. */
    long countMessages(long reservationId);

    /** Participant-scoped message fetch for {@code GET .../messages/{messageId}}. */
    Optional<ReservationMessageDto> getMessageForParticipant(
            long viewerUserId, long reservationId, long messageId);

    /** Admin-scoped message DTO fetch (no participant gate). */
    Optional<ReservationMessageDto> findMessageDtoForAdmin(long reservationId, long messageId);
}
