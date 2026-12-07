# CEN4025 Final Project

Reservation service with a persisted FIFO waitlist, automatic promotion after cancellation, asynchronous simulated notices, API-key protection and an immutable availability view. Current source is **release 3.1.0**. Java 21, Spring Boot 4.1.1, Maven and Docker implement the application and deployment workflow.

## Build and deploy

Prerequisites: Docker running, Bash, curl, jq, shasum, patch and OpenSSL. Java and Maven run inside Docker. Run from the project root. Generate your own local credential once; do not replace an existing key without considering clients that use it:

```bash
umask 077
printf 'RESERVATION_API_KEY=%s\n' "$(openssl rand -hex 32)" > .env
bash scripts/workflow.sh
```

The single workflow command builds and tests, packages a runtime image, verifies an isolated candidate, replaces the labeled final-project service, and verifies HTTP behavior and exact image identity. Tests run during `mvn -B package` in the Docker build. A failed build stops before deployment. Output is retained in a unique `evidence/logs/<UTC-run-id>/` directory.

Application: http://localhost:8083/api/release (API application; no homepage is required). Container `cen4025-final-demo` publishes loopback port 8083 to container 8080. Named volume `cen4025-final-demo-data` retains the JSON snapshot. This deployment is separate from earlier assignments. The workflow refuses to replace an unrelated container. See `scripts/workflow.sh` for stage and recovery behavior. Post-deployment backup restoration is implemented but not tested; it does not roll back data.

Run a fresh functional verification:

```bash
bash scripts/verify-waitlist.sh
```

It creates its own booking and waiters, verifies access control, FIFO promotion, asynchronous notice processing and the queue summary, then removes its own test entries. Use a demonstration dataset with an available slot.

## API and configuration

Public GET: `/api/release`, `/api/appointments`, `/api/availability`. Other `/api` routes require `X-API-Key`, read by the scripts from ignored `.env`. The key must contain at least 24 characters. Do not print `.env` in screenshots or recordings.

Protected operations: POST `/api/reservations` (slotId and customerName), GET `/api/reservations`, GET or DELETE `/api/reservations/{id}`; POST `/api/waitlist` (slotId and customerName), GET `/api/waitlist?slotId=SLOT-001`, DELETE `/api/waitlist/{id}`, GET `/api/notifications`, and GET `/api/waitlist/summary?slotId=SLOT-001`.

Summary returns slotId, queuedCount and nextWaiterId, null when empty. Joining requires an occupied slot; duplicate trimmed names are rejected case-insensitively per slot. Names must be nonblank, at most 80 characters, without control characters. Queue capacity is 1,000 total entries. TCP is disabled. Default catalog has four slots; RESERVATION_SLOT_COUNT permits 1..10000 for controlled measurements. RESERVATION_STATE_FILE selects storage. Do not share old assignment CSV data with this new JSON snapshot format.

## Architecture and guarantees

`documentation/architecture.png` shows controllers and key filter, the locked state service, atomic snapshot store, Docker volume and bounded asynchronous executor. A successful snapshot save precedes memory publication. Reservations and queue are saved together. Availability is an immutable sorted view rebuilt on commits, then returned on reads. Notice processing starts after commit with two workers, queue 64 and CallerRunsPolicy backpressure. Recent notices are retained in a 100-entry in-memory buffer. No real email is sent.

This is one-instance shared-operator authorization, not customer identity or ownership enforcement. JSON replacement is atomic on the supporting filesystem, not a multiprocess database or power-loss durability guarantee. Notices have no durable retry/outbox. Date-relative slot generation and stable IDs need a persisted catalog before long-lived production use. Production improvements include transactional storage, durable notification delivery, individual authorization, TLS, monitoring and migration-aware recovery.

## Demonstrated initial deployment and update

Actual December 6 runs:

- `20261206T202746Z-76607`: release 3.0.0, 41 passing tests; initial deployed behavior verified.
- `20261206T212509Z-78518`: release 3.1.0, 42 passing tests; queue summary verified before and after promotion.
- `20261206T215455Z-79667`: deliberate compilation failure; working 3.1.0 container and image unchanged.
- `20261206T235516Z-84422`: release 3.1.0 rebuilt during the technical demonstration; 42 tests passed and the complete workflow passed again.

Current source already includes the update. To reproduce both versions, use a separate copy of the project. Reverse the patch only in that copy, verify the dry run, then deploy 3.0 and reapply:

```bash
patch --dry-run --batch -R -p1 < updates/queue-summary-v3.1.patch
patch --batch -R -p1 < updates/queue-summary-v3.1.patch
bash scripts/workflow.sh
bash scripts/apply-update.sh
bash scripts/workflow.sh
```

The workflow replaces the service using the same name/port, so do not run this sequence while another demonstration depends on it. The baseline summary route returns 405 (existing path with another HTTP method); the updated route returns 200 with asserted queue counts and IDs.

To demonstrate the build gate after successful deployment:

```bash
bash scripts/check-build-failure.sh
```

The script creates a temporary invalid Java source, invokes the same workflow, expects an inner nonzero exit, removes the source, and verifies unchanged deployed container/image/release. A successful outer failure check exits zero. It does not test every recovery scenario.

## Performance investigation

Read-heavy workload: GET `/api/availability`; 1,000 slots, 990 booked, 10 available; 500 warmups, five rounds of 2,000 measured requests, concurrency four. App container: one CPU and 512 MiB. Every response must be correct. Separate read-only fixture storage prevents modification of demo data.

| Metric | Baseline | Improved |
| --- | ---: | ---: |
| Measured requests / errors | 10000 / 0 | 10000 / 0 |
| Aggregate requests/s | 1818.534 | 2232.825 |
| Pooled median ms | 0.664917 | 0.576667 |
| Pooled p95 ms | 2.429625 | 2.279875 |

Observed throughput +22.78%, median latency -13.27%, p95 -6.16%. Ongoing warmup, single host and sequential phase order limit causal confidence. Five rounds in one JVM are not independent experiments. Results do not generalize to write-heavy traffic. Caching moves scan/sort work to mutations and adds memory. Full snapshots remain a write cost.

Retained raw samples, environment/image identities, summaries and frozen workload fingerprints are under `evidence/performance`. Recompute comparison without changing results:

```bash
bash scripts/compare-performance.sh
```

The benchmark scripts refuse to overwrite existing phase summaries. For deliberate remeasurement, use a separate project copy and preserve its original evidence first. Build `cen4025-final:performance-improved` from a 3.0 copy (reverse the 3.1 patch). To reconstruct the scanning baseline in another temporary build context, replace ReservationService.java with `documentation/baseline/ReservationService.java.txt`, properties with the saved baseline properties, and omit AvailabilityViewTest.java, which tests the later cache. Build that context as `cen4025-final:performance-baseline`. Then use `benchmark-baseline.sh` followed by `benchmark-improved.sh` with the same fixture and harness. Original image IDs are retained; mutable base tags may produce different digests in a fresh rebuild.

## Evidence and submission

Original screenshots: `evidence/screenshots/20261206`. Report figure mapping: `documentation/report-figure-index.txt`. Build/HTTP/workflow logs: `evidence/logs`. Selected extension and optimization diffs and the functional update patch preserve development evidence.

Submit project resources and the consolidated report separately, plus the required screen recording with your voice narration. `documentation/recording-outline.txt` suggests what to demonstrate; the recording must reflect your understanding. Significant AI assistance covered design, implementation, tests, scripts and documentation; verification included source review, automated tests, live API checks, raw measurement and workflow execution. Credentials, runtime state, build output and caches are excluded from project resources.

## Recorded technical demonstration

A 12 minute 29 second screen recording was captured on December 6, 2026. Sampled visuals show the architecture, live waitlist operations and asynchronous notice, Java tests, availability optimization diff, performance comparison, and a successful automated build/deployment. The recording contains an active audio track; narration clarity and completeness should be checked during playback before submission.

The video and consolidated Word report are separate submission artifacts, not Git resources. The video remains outside the repository. Speaking notes are in `documentation/narration-script.txt`, with commands in `documentation/recording-commands.txt`. Submit the recording directly through the course submission mechanism rather than expecting a repository link to include it.
