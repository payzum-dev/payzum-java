# Changelog

All notable changes to the Payzum Java SDK are documented here.
This project follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [0.1.0] — 2026-12-04

### Published
- Maven Central coordinates `io.github.payzum-hq:payzum-java:0.1.0`. The
  `io.github.payzum-hq` namespace is the one verified for this account; a
  `com.payzum` groupId would need a DNS TXT record on payzum.com and group ids are
  permanent, so the verified namespace wins. The Java package stays `com.payzum`;
  only the coordinates differ.

### Added
- `PayzumClient` on Java 11's `java.net.http`, with an injectable
  `PayzumTransport`, an injectable sleeper and a per-request deadline the client
  owns and passes to whatever transport it is given.
- `payments()` (`create`, `get`, `list`), `invoices().status()`,
  `currencies()` (cached, `find`, `onChain`) and `rates()`.
- `WebhookVerifier` for the three signature families, with a bidirectional 600 s
  replay window, raw-byte HMAC, `MessageDigest.isEqual` comparison and
  deduplication on the event id inside the signed body.
- Exact decimal handling in both directions with a hand-written JSON reader and
  writer, so the SDK has **zero runtime dependencies** and no monetary value
  passes through `double` or `BigDecimal`.
- Retry policy matching the API: three retryable codes, `Retry-After` honoured
  and clamped, creates never retried without an idempotency key, and a 60-second
  consistency-window floor when one is supplied.
- 66 JUnit 5 tests and a conformance runner covering the same 49 checks as the
  PHP, Go, Ruby and C# SDKs.
