# T24 — Project-sweep recommendations (hardening batch)

**Status:** ✅
**Depends-on:** —
**Next:** —
**Layer:** L6

## Problem

Full-project review (2026-12-29 session, all ~12k lines of app Kotlin + manifest +
build config; libzt C++ and upstream `core` JNI bindings excluded) surfaced eight
remaining findings beyond the four fixed same-session in commit `8f4cb50`
(concurrency races, TUN thread death, chunked 411, shutdown ANR). User approved
all recommendations with one amendment: **gate** chatty logs behind the verbose
flag instead of removing them — the data can help later debugging.

## Acceptance Criteria

1. **A (log gating):** per-frame data-path logs are gated behind
   `AppLog.verbose` (TunTapAdapter frame write, ARP-miss debug); repeated
   per-packet error lines (TunTapAdapter no-route, PacketScheduler frame/wire
   failures) are rate-limited via `SendFailureLogLimiter` with counts.
2. **B (DNS negative cache):** `DnsResolver.negativeUntil` is bounded — pruned
   when it exceeds a cap; unit test proves the bound.
3. **C (runBlocking exception doc):** `kotlin.mdc` records
   `SystemProxyManager.disableBlocking` as a sanctioned main-thread
   `runBlocking` exception (same status as `BootReceiver`) — the DataStore
   write must complete before the process can die, or a stale saved proxy can
   later overwrite a user's manual proxy change.
4. **D (JSON unescape):** `WorldBlobParser.unescapeJsonString` is single-pass —
   mixed escape sequences (`\"\\\"`) no longer lose backslashes; unit test
   with mixed escapes.
5. **E (DNS truncation):** `DnsMessage.toLookupResult` treats a TC
   (truncated) response as `Failure("truncated")` instead of parsing a cut
   buffer; unit test with TC bit set.
6. **F (scheduler idle park):** `PacketScheduler` parks indefinitely when idle
   (`LockSupport.park()`); unpark permits are sticky so no wakeup is lost.
7. **G (watchdog stale pid):** `ProxyWatchdog.stop` verifies
   `/proc/$pid/cmdline` mentions our script before `kill` — a recycled pid
   is never killed.
8. **H (proxy stop closes sessions):** `HttpProxyServer.stop` closes accepted
   client sockets so in-flight sessions end immediately, not at the 60 s
   idle timeout.
9. **I (cidr-0 netmask):** `InetAddressUtils.addressToNetmask` returns a
   zero mask for cidr 0 in both families (Java `>> 32` is a no-op).
10. `make verify` green; INDEX updated.

## Execution plan

**Date:** 2026-12-29
**Codebase snapshot:** main @ `8f4cb50`
**Execute model:** [small]

### Files

- `app/src/main/java/com/brukb/zerotier/vpn/TunTapAdapter.kt` — A1
- `app/src/main/java/com/brukb/zerotier/vpn/scheduling/PacketScheduler.kt` — A2, F
- `app/src/main/java/com/brukb/zerotier/proxy/dns/DnsResolver.kt` — B
- `app/src/main/java/com/brukb/zerotier/proxy/dns/DnsMessage.kt` — E
- `app/src/main/java/com/brukb/zerotier/data/WorldBlobParser.kt` — D
- `app/src/main/java/com/brukb/zerotier/system/ProxyWatchdog.kt` — G
- `app/src/main/java/com/brukb/zerotier/proxy/http/HttpProxyServer.kt` — H
- `app/src/main/java/com/brukb/zerotier/vpn/InetAddressUtils.java` — I
- `.cursor/rules/kotlin.mdc` — C
- tests: `DnsResolverTest`, `DnsMessageTest`, `WorldBlobParserTest` additions

### Steps

1. A1 — TunTapAdapter: gate `Log.d` frame-write + ARP-miss lines behind
   `AppLog.verbose`; rate-limit "No route for destination" `Log.e` with
   `SendFailureLogLimiter(60_000)`.
2. A2/F — PacketScheduler: rate-limit both failure `Log.e` lines with
   `SendFailureLogLimiter`; `parkNanos(IDLE_PARK_NS)` → `park()`.
3. B — DnsResolver: cap `negativeUntil` (clear at 512 — entries are 5 s
   advisory); `@VisibleForTesting internal fun negativeCacheSize()`.
4. D — WorldBlobParser: single-pass `unescapeJsonString`; make it
   `internal` for the test.
5. E — DnsMessage: `isTruncated` (flags byte 2, bit 0x02) checked in
   `toLookupResult` before parsing.
6. G — ProxyWatchdog.stop: kill only after
   `tr '\0' ' ' </proc/$pid/cmdline | grep -q http_proxy`.
7. H — HttpProxyServer: concurrent client-socket set; `stop()` closes all.
8. I — InetAddressUtils: cidr == 0 → zero mask early return.
9. C — kotlin.mdc sanctioned-exception entry.
10. `make verify` → update this doc (Verification, Files Modified, Status
    History) + INDEX row ✅ → commit + push main.

### Tests to add

- `DnsResolverTest.negativeCacheBounded` — 600 distinct NxDomain hosts →
  `negativeCacheSize() <= 512`.
- `DnsMessageTest.truncatedResponseIsFailure` — TC bit set → Failure.
- `WorldBlobParserTest.unescapeMixedSequences` — `\"\\\"` round-trips.

### Risks / pitfalls

- `SendFailureLogLimiter` is `internal` in `com.brukb.zerotier.vpn` — usable
  from `vpn.scheduling` (same module); do not make it public.
- `park()` without timeout: safe only because every enqueue path calls
  `unparkScheduler()` and `LockSupport` permits are sticky; `stop()`
  interrupts + unparks. Do not remove the unpark calls.
- HttpProxyServer client set: remove entries in `finally` or the set leaks
  sockets across restarts.
- Watchdog guard must keep working when `/proc` is restricted — grep failure
  means "do not kill" (fail closed), same as today's behavior when pid is dead.

### Out of scope

- Orchestrator self-heal watchdog (T23 follow-up TODO, still deferred)
- libzt C++ / upstream JNI bindings
- Full chunked request-body relay (411 reply shipped in `8f4cb50`)

## Verification

- `make verify` (2026-12-29): `:app:lintDebug` ✓, `:app:testDebugUnitTest` ✓ (incl. new `negativeCache_bounded`, `truncatedResponse_isFailure_notParsed`, `nonTruncatedResponse_hasNoTcFlag`, `unescape_mixedSequences_keepBackslashes`, `unescape_simpleSequences`), `:core:testDebugUnitTest` NO-SOURCE, `:app:assembleDebug` ✓
- Log gating is compile-time-safe (no behavior change when verbose off — lines simply skipped); rate-limited paths reuse the T23-proven `SendFailureLogLimiter`.

## Files Modified

- `app/src/main/java/com/brukb/zerotier/vpn/TunTapAdapter.kt` — A1: verbose-gated frame/ARP-miss `Log.d`; rate-limited no-route `Log.e`.
- `app/src/main/java/com/brukb/zerotier/vpn/scheduling/PacketScheduler.kt` — A2+F: rate-limited frame/wire failure logs; idle `park()` instead of 2 ms `parkNanos` (≈500 wakeups/s → 0).
- `app/src/main/java/com/brukb/zerotier/proxy/dns/DnsResolver.kt` — B: negative cache capped at 512 (cleared, entries are 5 s advisory); `negativeCacheSize()` test accessor.
- `app/src/main/java/com/brukb/zerotier/proxy/dns/DnsMessage.kt` — E: TC bit → `Failure("truncated")` before parsing.
- `app/src/main/java/com/brukb/zerotier/data/WorldBlobParser.kt` — D: single-pass `unescapeJsonString` (now `internal` for tests).
- `app/src/main/java/com/brukb/zerotier/system/ProxyWatchdog.kt` — G: kill only when `/proc/$pid/cmdline` matches our script (fail closed).
- `app/src/main/java/com/brukb/zerotier/proxy/http/HttpProxyServer.kt` — H: `stop()` closes live client sockets; session `finally` removes them from the tracking set.
- `app/src/main/java/com/brukb/zerotier/vpn/InetAddressUtils.java` — I: cidr ≤ 0 → all-zero mask (Java `>> 32` is a no-op).
- `.cursor/rules/kotlin.mdc` — C: `SystemProxyManager.disableBlocking` recorded as sanctioned main-thread `runBlocking` exception.
- Tests: `DnsResolverTest`, `DnsMessageTest`, `WorldBlobParserTest` additions.
- `planning/phases/T24-sweep-recommendations.md`, `planning/phases/INDEX.md` — task record.

## Status History

| Date | Status | Note |
| ---- | ------ | ---- |
| 2026-12-29 | InProgress | Planned + executing same session (user approved all recommendations; logs gated not removed) |
| 2026-12-29 | ✅ | verify green; committed + pushed to main |
