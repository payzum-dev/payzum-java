package com.payzum;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The default transport: {@code java.net.http}, which is in the JDK since 11.
 */
public final class HttpTransport implements PayzumTransport {

    private static final int MAX_BODY_BYTES = 8 * 1024 * 1024;

    private final HttpClient client;

    private final Duration timeout;

    /** Creates a transport with a 30-second request timeout. */
    public HttpTransport() {
        this(Duration.ofSeconds(30));
    }

    /**
     * Creates a transport.
     *
     * @param timeout per-request timeout, which also covers reading the body
     */
    public HttpTransport(final Duration timeout) {
        this.timeout = timeout;
        this.client = HttpClient.newBuilder()
                // Never follow redirects: a redirect on an authenticated API call
                // would replay the API key at whatever host the redirect names.
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(timeout)
                .build();
    }

    @Override
    public PayzumResponse send(final PayzumRequest request) {
        final Duration deadline = request.timeout() == null ? timeout : request.timeout();

        final HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(request.url()))
                .timeout(deadline);

        for (final Map.Entry<String, String> header : request.headers().entrySet()) {
            builder.header(header.getKey(), header.getValue());
        }

        if (request.body() == null) {
            builder.method(request.method(), HttpRequest.BodyPublishers.noBody());
        } else {
            builder.method(request.method(), HttpRequest.BodyPublishers.ofString(request.body()));
        }

        try {
            final HttpResponse<InputStream> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());

            final Map<String, String> headers = new LinkedHashMap<>();
            for (final Map.Entry<String, List<String>> header : response.headers().map().entrySet()) {
                headers.put(header.getKey(), String.join(", ", header.getValue()));
            }

            final String body = readCapped(response.body());

            return new PayzumResponse(response.statusCode(), body, headers);
        } catch (final IOException exception) {
            throw new PayzumTransportException(
                    "payzum: " + request.method() + " " + request.url() + ": " + exception.getMessage(), exception);
        } catch (final InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new PayzumTransportException(
                    "payzum: " + request.method() + " " + request.url() + " interrupted: " + exception.getMessage(),
                    exception);
        }
    }

    private static String readCapped(final InputStream stream) throws IOException {
        try (InputStream input = stream) {
            final java.io.ByteArrayOutputStream collected = new java.io.ByteArrayOutputStream();
            final byte[] buffer = new byte[8192];
            int total = 0;
            int read;

            while ((read = input.read(buffer)) != -1) {
                total += read;

                if (total > MAX_BODY_BYTES) {
                    throw new PayzumTransportException("payzum: response body exceeds 8 MiB", null);
                }

                collected.write(buffer, 0, read);
            }

            // Decoded once, from the whole body: decoding chunk by chunk would
            // corrupt a multi-byte character that straddles a boundary.
            return collected.toString(java.nio.charset.StandardCharsets.UTF_8);
        }
    }
}
