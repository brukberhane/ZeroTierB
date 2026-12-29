# T25 — Project-sweep polish (leftover minor items)

**Status:** ✅
**Depends-on:** T24
**Next:** —
**Layer:** L6

## Problem

The numbered nice-to-haves (#10–#13) of the 2026-12-29 sweep already shipped
inside T24. This task covers the remaining un-numbered minor observations from
the same sweep: small robustness, consistency, and hot-loop polish items that
were noted during review but not formally listed.

## Acceptance Criteria

1. **A (uplink multi-address):** `HttpProxySession.openUplink` tries every
   resolved address in order, not just the first — a dead A record no longer
   fails a host whose second address works.
2. **B (scheduler hot loop):** `PacketScheduler.processRound` no longer
   allocates a sorted copy of the network-id key set every round (cached,
   invalidated on register/unregister); drain loops break on empty queue
   instead of burning remaining `repeat` iterations on null polls.
   `PacketSchedulerFairnessTest` stays green.
3. **C (migration loss window):** `NetworkRepository.migrateStoredNetworkIds`
   upserts the normalized row **before** deleting the old one — a crash
   mid-migration can no longer lose a network (worst case: a duplicate that
   the next run converges).
4. **D (leave lock):** `ZerotierBVpnService.leaveNetwork` takes `nodeLock`
   like `joinNetworkInternal` does — JNI node calls stay consistently
   serialized.
5. **E (watchdog orphan — evaluated, skipped):** an orphaned watchdog shell
   loop after process death is low-harm (60 s `settings get` poll, shell-owned
   pid, pid-guard from T24 prevents wrong kills). Every cheap exit condition
   (marker-missing, proxy-not-ours) has a legitimate long-lived state it would
   wrongly exit from (captive-portal probe pending > grace, marker written
   only after enable). Documented, not changed.
6. `make verify` green; INDEX updated.

## Execution plan

**Date:** 2026-12-29
**Codebase snapshot:** main @ `b09fb01`
**Execute model:** [small]

### Files

- `app/src/main/java/com/brukb/zerotier/proxy/http/HttpProxyServer.kt` — A
- `app/src/main/java/com/brukb/zerotier/vpn/scheduling/PacketScheduler.kt` — B
- `app/src/main/java/com/brukb/zerotier/data/NetworkRepository.kt` — C
- `app/src/main/java/com/brukb/zerotier/vpn/ZerotierBVpnService.kt` — D

### Steps

1. A — `openUplink`: loop `target.addresses`, connect with 15 s timeout per
   address, first success wins; rethrow last failure when all fail. Keep the
   bind + debug log per attempt.
2. B — `@Volatile var sortedNetworkIdsCache` refreshed in
   `registerNetwork`/`unregisterNetwork`; `processRound` reads the cache.
   Replace `repeat { poll ?: return@repeat }` with `while` + `break`.
3. C — swap delete/upsert order in `migrateStoredNetworkIds`.
4. D — wrap `node?.leave(networkId)` in `synchronized(nodeLock)`.
5. `make verify` → update this doc + INDEX → commit + push.

### Tests

- Existing `PacketSchedulerFairnessTest` covers B behavior; A/C/D are
  socket/Room/JNI-adjacent and not extractable per `kotlin.mdc` — noted here
  deliberately.

### Risks / pitfalls

- A: do not change the ZT-side connect path (`openZeroTier`) — only uplink.
- B: cache must be refreshed on every mutation or a new network never gets
  scheduled; keep the round-robin index bounds re-check.
- C: upsert-first leaves a transient duplicate row (old + normalized) if the
  process dies between the two calls — next run deletes the old one; Room PK
  is `networkId` so no conflict.

### Out of scope

- Watchdog orphan lifetime (E — documented above)
- Orchestrator self-heal watchdog (T23 TODO)

## Verification

- `make verify` (2026-12-29): `:app:lintDebug` ✓, `:app:testDebugUnitTest` ✓ (incl. `PacketSchedulerFairnessTest` against the id cache), `:core:testDebugUnitTest` NO-SOURCE, `:app:assembleDebug` ✓
- First run failed compile: `ConcurrentHashMap.keys()` returns an `Enumeration`, not a `Set` — fixed to the `keys` property. No behavior change.

## Files Modified

- `app/src/main/java/com/brukb/zerotier/proxy/http/HttpProxyServer.kt` — A: uplink connect tries every resolved address in order.
- `app/src/main/java/com/brukb/zerotier/vpn/scheduling/PacketScheduler.kt` — B: sorted-id cache (refreshed on register/unregister/enqueue-insert/stop); drain loops `while`+`break`.
- `app/src/main/java/com/brukb/zerotier/data/NetworkRepository.kt` — C: migration upserts before delete (no loss window).
- `app/src/main/java/com/brukb/zerotier/vpn/ZerotierBVpnService.kt` — D: `leaveNetwork` under `nodeLock`.
- `planning/phases/T25-sweep-polish.md`, `planning/phases/INDEX.md` — task record.

## Status History

| Date | Status | Note |
| ---- | ------ | ---- |
| 2026-12-29 | InProgress | Planned + executing same session (user: "do the non essential and the nice to haves") |
| 2026-12-29 | ✅ | verify green; committed + pushed to main |
