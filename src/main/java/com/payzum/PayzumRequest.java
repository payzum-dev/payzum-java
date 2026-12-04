package com.payzum;

import java.util.Collections;
import java.util.Map;

/** A request to send. */
public final class PayzumRequest {

    private final String method;

    private final String url;

    private final Map<String, String> headers;

    private final String body;

    private final java.time.Duration timeout;

    /**
     * Creates a request.
     *
     * @param method  HTTP method
     * @param url     absolute URL, query string included
     * @param headers headers to send
     * @param body    encoded JSON body, or null
     * @param timeout the deadline this attempt must respect, body read included
     */
    public PayzumRequest(
            final String method,
            final String url,
            final Map<String, String> headers,
            final String body,
            final java.time.Duration timeout) {
        this.method = method;
        this.url = url;
        this.headers = Collections.unmodifiableMap(headers);
        this.body = body;
        this.timeout = timeout;
    }

    /**
     * HTTP method.
     *
     * @return the method
     */
    public String method() {
        return method;
    }

    /**
     * Absolute URL, query string included.
     *
     * @return the URL
     */
    public String url() {
        return url;
    }

    /**
     * Headers to send.
     *
     * @return the headers
     */
    public Map<String, String> headers() {
        return headers;
    }

    /**
     * Encoded JSON body, or null.
     *
     * @return the body
     */
    public String body() {
        return body;
    }

    /**
     * The deadline this attempt must respect, body read included.
     *
     * <p>The client owns the policy, so the transport is told the limit instead of
     * holding one of its own: a client configured for two seconds must time out
     * after two seconds even when the transport was built for thirty.
     *
     * @return the timeout
     */
    public java.time.Duration timeout() {
        return timeout;
    }
}
