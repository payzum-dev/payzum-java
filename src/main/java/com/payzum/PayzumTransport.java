package com.payzum;

/**
 * The seam between the SDK and the network.
 *
 * <p>Exists so callers can supply their own HTTP stack — a proxy, an instrumented
 * client, an existing connection pool — and so tests run without sockets. A
 * payment SDK with no runtime dependencies is a smaller supply-chain surface,
 * which matters more here than a fluent HTTP library.
 */
@FunctionalInterface
public interface PayzumTransport {

    /**
     * Perform the request and return the raw response.
     *
     * @param request the request to send
     * @return the raw response
     * @throws PayzumTransportException when no response came back at all
     */
    PayzumResponse send(PayzumRequest request);
}
