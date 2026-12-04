package com.payzum;

/**
 * No HTTP response came back at all: DNS, TLS, timeout or reset.
 *
 * <p>The server's state is unknown, which is why a create is not retried after
 * one unless it carried an idempotency key.
 */
public final class PayzumTransportException extends PayzumException {

    private static final long serialVersionUID = 1L;

    /**
     * Creates the exception.
     *
     * @param message human-readable description
     * @param cause   the underlying network failure
     */
    public PayzumTransportException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
