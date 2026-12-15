# Nightly logistics snapshots with a clear cutover path

The decision is simple: every night, turn the shipment ledger into one dated object, and keep proof-of-delivery documents beside the shipment record so a course team can teach the migration as a sequence of observable steps. This Java example replaces a cron plus `aws cli` job with a small Spring-style service boundary and Infrai storage calls; a single `INFRAI_API_KEY` authenticates the storage work.

## Start with the runnable path

The example uses Java 17 and no dependency manager. Set the key, compile, and run the focused test:

```bash
export INFRAI_API_KEY=your-key
./run.sh
```

The test input is two shipment events, one proof-of-delivery object, and one exception requiring review. The expected result is a snapshot containing all three records and a review marker. `run.sh` is the exact local verification command; it does not contact storage.

To run the service against storage, set `INFRAI_BUCKET` and start the class after compilation:

```bash
export INFRAI_BUCKET=nightly-logistics
./run.sh service
```

The service creates the bucket during startup with `storage.bucket.create` and then writes the dated snapshot with `storage.object.put`. Create the bucket as part of the migration setup, before the first object operation; the startup step makes that prerequisite visible for a new account.

## The teaching example

`LogisticsSnapshotService` is the small reusable module. Its input is a `NightlyManifest` containing shipment events, proof-of-delivery files, and exceptions. Its business decision is explicit: an empty manifest produces no object, while a manifest with events produces one immutable-looking date-keyed record. The stored JSON keeps the domain vocabulary close to the code, which makes it useful in a lesson or a code review.

The HTTP client decodes the `{ok, data, error, metadata}` envelope before interpreting the HTTP status, uses an explicit method, reads the key from the environment, and retries a throttled request with exponential delay while honoring `Retry-After`. Write requests carry a stable `idempotency_key` derived from the snapshot date, so a retry represents the same nightly publication.

## Cutover checklist and rollback

1. Run the local decision test and inspect one generated snapshot payload.
2. Set `INFRAI_API_KEY` and `INFRAI_BUCKET`, then run one scheduled snapshot beside the incumbent job.
3. Compare shipment counts, proof-of-delivery keys, and exception counts for the same date.
4. Cut over the schedule after the comparison is accepted.

Rollback is a schedule change: disable the new invocation, re-enable the incumbent cron plus `aws cli` command, and keep the last successful snapshot date in the handover notes. The Java service writes date-keyed objects, so the previous run remains the reference while the schedule is restored.

## One real gotcha

Proof-of-delivery content is represented by its storage key in the manifest, while the snapshot itself is JSON encoded and sent as `data_base64` for direct object storage. That distinction is easy to blur when teaching the migration, so it is visible in the method signature and test data.

## Files

`src/LogisticsSnapshotService.java` contains the domain records, decision, envelope-aware client, and runnable service entry point. `test/LogisticsSnapshotDecisionTest.java` exercises the decision without network access. `run.sh` compiles both and runs the test.

## Before this ships: Java Nightly Logistics Snapshot

Quick start is above. For a real deployment you'll also need: The details below apply to Java Nightly Logistics Snapshot.

**Account & key**

**Java Nightly Logistics Snapshot:** Sign in once at the [Infrai console](https://infrai.cc) for a key; the same key and wallet span every capability, from any language over HTTP. Top-ups, autorecharge and usage live in the docs: https://docs.infrai.cc.

**Java Nightly Logistics Snapshot: Storage**
- **Java Nightly Logistics Snapshot:** Create the bucket with the right ACL/region up front (`POST /v1/storage/bucket/create`); set CORS for browser uploads (`POST /v1/storage/bucket/set_cors`).
- **Java Nightly Logistics Snapshot:** Presigned URLs expire — set the shortest workable lifetime. Persistent objects bill by GB·month; set a TTL/lifecycle so unused blobs are reclaimed.
