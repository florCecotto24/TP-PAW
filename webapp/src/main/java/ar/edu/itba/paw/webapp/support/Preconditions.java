package ar.edu.itba.paw.webapp.support;

import java.util.Optional;

import javax.ws.rs.ClientErrorException;
import javax.ws.rs.core.EntityTag;
import javax.ws.rs.core.Request;
import javax.ws.rs.core.Response;

import ar.edu.itba.paw.exception.MessageKeys;

/** The conditional headers of a {@code GET}, checked against the current {@link EntityTag}. */
final class Preconditions {

    private Preconditions() {
    }

    /**
     * The {@code 304} to send when {@code If-None-Match} has the current tag; empty when the body goes out. An
     * {@code If-Match} without it is a {@code 412}, thrown so that it leaves with the body of every other error.
     */
    static Optional<Response.ResponseBuilder> notModified(final Request request, final EntityTag current) {
        final Response.ResponseBuilder unmet = request.evaluatePreconditions(current);
        if (unmet == null) {
            return Optional.empty();
        }
        final Response.StatusType status = unmet.clone().build().getStatusInfo();
        if (status.getStatusCode() == Response.Status.PRECONDITION_FAILED.getStatusCode()) {
            throw new ClientErrorException(
                    MessageKeys.ERROR_PRECONDITION_FAILED, Response.Status.PRECONDITION_FAILED);
        }
        return Optional.of(unmet);
    }
}
