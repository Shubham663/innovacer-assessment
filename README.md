# innovacer-assessment

## Run as a container

Build the Spring Boot OCI image with the Maven plugin, then start the service:

```shell
./mvnw spring-boot:build-image
cp .env.example .env
# Replace the placeholder passwords in .env before starting MySQL.
docker compose up
```

On Windows, run `.\mvnw.cmd spring-boot:build-image` instead of `./mvnw`, and
copy `.env.example` to `.env` in Explorer or with `Copy-Item`.

The service listens on port 8080. `GET http://localhost:8080/api/data` returns
all member pages and recent claims loaded from the JSON resources. On startup,
the same member and claim records are upserted into MySQL tables. The database
uses a Docker volume, and port 3306 is not published to the host.
Members are deduplicated by a normalized phone key while the original phone is
stored as text. `member_keys` maps each source `member_key` to a `member_id`,
and claims store both values with a foreign key enforcing that mapping.

## Launch on EC2

`ec2-user-data.sh` is an Amazon Linux 2023 EC2 user-data script. Make sure the
repository contains the version you want to deploy, then paste the script into
the instance's **Advanced details → User data** when launching it. Update
`REPO_URL` in the script if the repository URL differs. It installs Java 25,
Docker, and Docker Compose, generates local database passwords, builds the
image on the instance, and starts the service. Allow inbound port 8080 from
trusted client IPs in the instance's security group.