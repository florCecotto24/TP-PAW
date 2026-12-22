package ar.edu.itba.paw.policy;

import java.time.OffsetDateTime;

import ar.edu.itba.paw.models.domain.reservation.Reservation;

/** Chat availability window, history paging and digest batch size for reservation messages. */
public final class ReservationChatPolicy {

    private final int graceDaysAfterFinished;
    private final int historyPageSize;
    private final int digestBatchSize;

    public static ReservationChatPolicy fromValidatedConfiguration(
            final int graceDaysAfterFinished, final int historyPageSize, final int digestBatchSize) {
        if (graceDaysAfterFinished < 0) {
            throw new IllegalArgumentException(
                    "app.reservation.chat.grace-days-after-finished must be >= 0, got " + graceDaysAfterFinished);
        }
        if (historyPageSize < 1) {
            throw new IllegalArgumentException(
                    "app.reservation.chat.history-page-size must be >= 1, got " + historyPageSize);
        }
        if (digestBatchSize < 1) {
            throw new IllegalArgumentException(
                    "app.reservation.chat.digest-batch-size must be >= 1, got " + digestBatchSize);
        }
        return new ReservationChatPolicy(graceDaysAfterFinished, historyPageSize, digestBatchSize);
    }

    private ReservationChatPolicy(
            final int graceDaysAfterFinished, final int historyPageSize, final int digestBatchSize) {
        this.graceDaysAfterFinished = graceDaysAfterFinished;
        this.historyPageSize = historyPageSize;
        this.digestBatchSize = digestBatchSize;
    }

    /** Days after the end of a finished reservation during which its chat stays open. */
    public int getGraceDaysAfterFinished() {
        return graceDaysAfterFinished;
    }

    public int getHistoryPageSize() {
        return historyPageSize;
    }

    /** How many pending messages the chat digest reads at a time. */
    public int getDigestBatchSize() {
        return digestBatchSize;
    }

    public boolean isChatAvailable(final Reservation reservation, final OffsetDateTime now) {
        if (reservation == null || now == null) {
            return false;
        }
        final Reservation.Status status = reservation.getStatus();
        if (status != Reservation.Status.ACCEPTED
                && status != Reservation.Status.STARTED
                && status != Reservation.Status.FINISHED) {
            return false;
        }
        if (status == Reservation.Status.FINISHED) {
            final OffsetDateTime graceEnd = reservation.getEndDate().plusDays(graceDaysAfterFinished);
            return now.isBefore(graceEnd);
        }
        return true;
    }
}
