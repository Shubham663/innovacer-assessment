# innovacer-assessment

## Run as a container

Build the application image with the multi-stage Dockerfile, then start the service:

```shell
cp .env.example .env
# Replace the placeholder passwords in .env before starting MySQL.
docker compose up --build
```

On Windows, copy `.env.example` to `.env` in Explorer or with `Copy-Item`.
The multi-stage Docker build compiles with Maven in a builder image and ships
only the packaged application and Java runtime in the final image. The EC2
bootstrap also prunes Docker build cache after building to reduce disk use;
8 GB is still a tight limit for image layers and MySQL data.

The service listens on port 8080. On startup, member and claim records are
upserted into MySQL. `GET http://localhost:8080/api/data` returns the persisted
records from MySQL, including each member's `member_id` and mapped `member_keys`,
and each claim's `member_id`. The database uses a Docker volume, and port 3306
is not published to the host.
Health and Kubernetes-style probes are available at
`GET http://localhost:8080/actuator/health`,
`GET http://localhost:8080/actuator/health/liveness`, and
`GET http://localhost:8080/actuator/health/readiness`. Readiness includes the
database health check.
`GET http://localhost:8080/api/members/SYN-M-494176` resolves the source key
through `member_keys` and returns the associated member record.
The initial schema seeds a `tenants` table with `Cascadia`, and imported members
store that tenant's ID as a foreign key.
`POST http://localhost:8080/api/data/ingest` rereads the bundled JSON resources
and replays the same upsert import used at startup. Replaying unchanged data is
idempotent; the fractional `weeks_since_last_contact` snapshot refreshes on import.
The response includes processed counts, `failures_recorded`, and an
`ingestion_run_id`.
`GET http://localhost:8080/api/admin/status` returns one status response with
completed run count, cumulative processed member/claim counts, cumulative
failure count, and the last run's ID, timestamp, status, and counts. Replayed
duplicates count as processed records; no duplicate-detection pass is performed.
These counters reset when the service restarts.
`GET http://localhost:8080/api/admin/failures` returns all stored failure
records as a plain JSON list, newest first.
Invalid member or claim records are stored in `ingestion_failures` with their
record type, source resource and row index, raw JSON payload, failure reason,
run ID, and timestamp. The payload is raw text so malformed JSON can be preserved
too. Valid records in the same import continue to be ingested.
`GET http://localhost:8080/api/members?care_manager=Huang%20J.` returns members
assigned to the specified care manager in the Cascadia tenant, ordered by
`risk_score * open_gaps_count + fractional_weeks_since_last_contact`, descending,
with at most 12 results. The indexed ranking key is the equivalent
time-independent value `risk_score * open_gaps_count - last_contact_epoch / 604800`;
the current-time component is common to every member and therefore does not
change their ordering. The key is stored with decimal precision and refreshed
when the member's ranking inputs are ingested or updated, so no query-time score
or rank calculation is needed. The initial schema defines the week snapshot and
ranking key as decimal columns.
An optional exact full-name filter is available for bookmarked member lists:
`GET http://localhost:8080/api/members?care_manager=Huang%20J.&name=Malik%20Nakashima`.
Members are deduplicated by a normalized phone key while the original phone is
stored as text. `member_keys` maps each source `member_key` to a `member_id`,
and claims store both values with a foreign key enforcing that mapping.

## Launch on EC2

`ec2-user-data.sh` is an Amazon Linux 2023 EC2 user-data script. Make sure the
repository contains the version you want to deploy, then paste the script into
the instance's **Advanced details → User data** when launching it. Update
`REPO_URL` in the script if the repository URL differs. It installs Docker and
Docker Compose, generates local database passwords, builds the image on the
instance, and starts the service. Java and Maven run only inside the temporary
builder image. Allow inbound port 8080 from trusted client IPs in the instance's
security group.

## Architecture

For up to 5 million small records per tenant and 10,000 tenants, a single SQL
database without sharding could work well. At 1 KB per record, that is
5 million × 10,000 × 1 KB = 50 billion KB, or about 50 TB of raw data, before
indexes, replicas, and other database overhead.

For greater scale, we can evaluate sharding or NoSQL stores, while also
considering how to support the required queries. When all records are already
available, batches can be sent through a queue to decouple file reading from
database load and provide better retry and dead-letter-queue mechanisms.

