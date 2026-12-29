# T23 — VPN underlying-networks fix + UDP failure log rate-limit

**Status:** ✅
**Depends-on:** —
**Next:** —
**Layer:** L6

## Problem

Intermittent "no internet" episodes on VPN mode (device SM-X900, 192.168.69.18):

- Telegram "waiting for network", Android connectivity check fails; browser works;
  ZT data plane stays up. Toggle VPN fixes.
- Trigger: device left idle → Wi-Fi drop/re-association (new netId).

Root cause (evidence 2026-12-29, session logs in /tmp/ztb-logs):

`ZerotierBVpnService.rebuildVpn()` snapshots current non-VPN networks and calls
`setUnderlyingNetworks(snapshot)` once at TUN establish. Nothing refreshes it.
When Wi-Fi re-associates (new `Network` netId — happens on idle/sleep), the VPN
stays pinned to the dead network handle (dumpsys: `underlying{[137]}` while Wi-Fi
was netId 141). VPN network's internet status (validation / DNS fallback) then
never recovers → apps trusting `NET_CAPABILITY_VALIDATED` see no internet until
the user toggles the VPN (rebuild → fresh snapshot).

Secondary: `onSendPacketRequested` logs every UDP send failure. IPv6 roots always
fail ENETUNREACH on IPv4-only Wi-Fi; IPv4 fails during Wi-Fi-down windows.
10,278 lines / 2 days = 87% of the ring log — churns out real diagnostics.

## Acceptance Criteria

1. `rebuildVpn()` uses dynamic underlying tracking (`setUnderlyingNetworks(null)`);
   no stale snapshot, no unused `lastUnderlyingNetworkHandle`.
2. UDP send-failure logging is rate-limited (first failure + at most one line per
   window) and each emitted line carries total + suppressed counts so failure
   frequency stays visible.
3. Rate-limiter decision logic has JVM unit tests (first-failure logs, in-window
   suppressed, post-window logs with counts).
4. Orchestrator no-op path documents the deferred self-heal watchdog (E1) as a
   TODO comment.
5. `make verify` green.

## Execution plan (filled by /task-1-plan)

**Date:** 2026-12-29
**Codebase snapshot:** post-T20; T21/T22 pending (unrelated surfaces)
**Execute model:** [small]

### Context for executor

- Goal: stop VPN "no internet" episodes after Wi-Fi re-association; stop log spam.
- Files:
  - `app/src/main/java/com/brukb/zerotier/vpn/ZerotierBVpnService.kt` (A1 + D1)
  - `app/src/main/java/com/brukb/zerotier/vpn/SendFailureLogLimiter.kt` (new, D1)
  - `app/src/test/java/com/brukb/zerotier/vpn/SendFailureLogLimiterTest.kt` (new)
  - `app/src/main/java/com/brukb/zerotier/connection/ConnectionOrchestrator.kt` (E1 comment only)
- Invariants: one VPN; `protect()` on UDP stays; no orchestrator behavior change.

### Steps

1. **A1** — in `rebuildVpn()` replace the `ConnectivityManager` snapshot block
   (~lines 703–716) with `setUnderlyingNetworks(null)` + explanatory comment.
   Delete companion `lastUnderlyingNetworkHandle` (write at 714 + declaration
   ~893) — becomes unused. Delete now-unused imports
   `android.net.ConnectivityManager`, `android.net.NetworkCapabilities`.
   → verify: `./gradlew :app:compileDebugKotlin` clean.
2. **D1** — new `SendFailureLogLimiter(windowMs, clock)` in
   `com.brukb.zerotier.vpn`: `record(): Counts?` — returns counts when a line
   should be logged (first failure, or first after window expiry), else null.
   `Counts(total, suppressed)`. Atomic, CAS window start. Default clock
   `System::currentTimeMillis`.
   In `onSendPacketRequested` catch: `limiter.record()?.let { AppLog.e(TAG, "UDP send failed to $remoteAddr: ${e.message} [failures: ${it.total} total, ${it.suppressed} suppressed since last]") }`.
   Instantiate `private val udpSendFailures = SendFailureLogLimiter(60_000)` in service.
   → verify: unit tests below pass.
3. **E1 doc** — TODO comment at `ConnectionOrchestrator.applyLocked` "plan unchanged" early-return: node-OFFLINE-for-hours observed while plan unchanged; candidate watchdog (plan=VPN + node offline > N min + underlying valid → re-apply); must respect abort predicates + exclusive-stack rules. Comment only.
4. `make verify` → verify: lint + tests + assembleDebug green.

### Tests to add

`SendFailureLogLimiterTest` (fake clock):
- first failure → Counts(total=1, suppressed=0)
- failure inside window → null
- failure after window → Counts(total=3, suppressed=2) after 2 suppressed
- window restarts after a logged line (next in-window failure → null)
- windowMs=0 → every failure logs

### Verify commands

- `make verify`

### Risks / pitfalls

- `setUnderlyingNetworks(null)` semantics: system tracks current default networks
  dynamically — this is the documented default behavior; VPN is never its own
  underlying. Do not filter/snapshot.
- Keep `protect(socket)` untouched.
- Limiter must not drop the `-1` return on failure — only the log line is limited.

### Out of scope

- E1 watchdog implementation (documented only; re-evaluate after A1 soaks)
- IPv6 root skipping in JNI send path
- PROXY-mode parallel audit (parked in agent store)

## Verification

- `make verify` (2026-12-29): `:app:lintDebug` ✓, `:app:testDebugUnitTest` ✓ (incl. 5 new `SendFailureLogLimiterTest` cases), `:core:testDebugUnitTest` NO-SOURCE, `:app:assembleDebug` ✓
- First run caught a test-side boundary bug (t=60_000 exactly = window expiry → limiter correctly logs); test fixed to t=59_999.

## Files Modified

- `app/src/main/java/com/brukb/zerotier/vpn/ZerotierBVpnService.kt` — A1: `setUnderlyingNetworks(null)` replaces snapshot; removed `lastUnderlyingNetworkHandle` + unused imports. D1: rate-limited UDP send-failure log with counts.
- `app/src/main/java/com/brukb/zerotier/vpn/SendFailureLogLimiter.kt` — new.
- `app/src/test/java/com/brukb/zerotier/vpn/SendFailureLogLimiterTest.kt` — new.
- `app/src/main/java/com/brukb/zerotier/connection/ConnectionOrchestrator.kt` — E1 TODO comment only.
- `planning/phases/T23-vpn-underlying-networks-fix.md`, `planning/phases/INDEX.md` — task record.

## Status History

| Date | Status | Note |
| ---- | ------ | ---- |
| 2026-12-29 | InProgress | Planned + executed same session (user-approved A1+D1+E1-doc) |
| 2026-12-29 | ✅ | verify green; installed on 192.168.69.18 + 192.168.69.104; committed + pushed; merged to main |
