package ar.edu.itba.paw.webapp.form.reservation;

import javax.validation.constraints.AssertTrue;
import javax.validation.constraints.NotNull;

/**
 * REST body for {@code PATCH /reservations/{id}/messages/{messageId}} ({@code MessagePatchDto} in openapi.yaml).
 * A message cannot be marked unseen.
 */
public final class ReservationMessagePatchForm {

    @NotNull(message = "{validation.reservation.message.patch.seen}")
    @AssertTrue(message = "{validation.reservation.message.patch.seen}")
    private Boolean seen;

    public Boolean getSeen() {
        return seen;
    }

    public void setSeen(final Boolean seen) {
        this.seen = seen;
    }
}
