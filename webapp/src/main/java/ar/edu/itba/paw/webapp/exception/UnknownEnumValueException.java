package ar.edu.itba.paw.webapp.exception;

/**
 * A request named a value outside a REST enum (a car category, a reservation status...). It stays an
 * {@link IllegalArgumentException}, so the constraint validators that parse the same tokens keep reading it as an
 * invalid value; a request that reaches a resource with it gets a 400.
 */
public final class UnknownEnumValueException extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private UnknownEnumValueException(final Class<? extends Enum<?>> type) {
        super("Unknown " + type.getSimpleName() + " value");
    }

    public static UnknownEnumValueException of(final Class<? extends Enum<?>> type) {
        return new UnknownEnumValueException(type);
    }
}
