package ar.edu.itba.paw.webapp.support;

import javax.ws.rs.BadRequestException;

import ar.edu.itba.paw.exception.MessageKeys;

/** Reads query params that Jersey would convert without rejecting a wrong value. */
public final class RestQueryParams {

    private RestQueryParams() {
    }

    /** {@code true} or {@code false} in any case, null when absent; Jersey reads every other text as false. */
    public static Boolean optionalBoolean(final String raw) {
        if (raw == null) {
            return null;
        }
        if ("true".equalsIgnoreCase(raw)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(raw)) {
            return Boolean.FALSE;
        }
        throw new BadRequestException(MessageKeys.ERROR_INVALID_REQUEST_PARAMETER);
    }
}
