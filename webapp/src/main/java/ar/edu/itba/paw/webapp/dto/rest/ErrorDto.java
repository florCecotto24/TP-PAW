package ar.edu.itba.paw.webapp.dto.rest;

import ar.edu.itba.paw.webapp.api.common.VndMediaType;

/**
 * Error body ({@code openapi.yaml} {@code ErrorDto}).
 */
public final class ErrorDto {

    private int status;
    private String code;
    private String message;

    private ErrorDto() {
    }

    public static ErrorDto of(final int status, final String code, final String message) {
        final ErrorDto dto = new ErrorDto();
        dto.status = status;
        dto.code = code;
        dto.message = message;
        return dto;
    }

    public static String mediaType() {
        return VndMediaType.ERROR_V1_JSON;
    }

    public int getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }
}
