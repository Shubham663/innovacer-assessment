#!/bin/bash
set -Eeuo pipefail

exec > >(tee -a /var/log/innovacer-user-data.log | logger -t innovacer-user-data -s 2>/dev/console) 2>&1

REPO_URL="${REPO_URL:-https://github.com/Shubham663/innovacer-assessment.git}"
APP_DIR="/opt/innovacer-assessment"

dnf install -y git docker java-25-amazon-corretto-devel curl openssl

case "$(uname -m)" in
    x86_64) compose_arch="x86_64" ;;
    aarch64) compose_arch="aarch64" ;;
    *)
        echo "Unsupported EC2 architecture: $(uname -m)" >&2
        exit 1
        ;;
esac

install -d /usr/local/lib/docker/cli-plugins
curl -fsSL \
    "https://github.com/docker/compose/releases/latest/download/docker-compose-linux-${compose_arch}" \
    -o /usr/local/lib/docker/cli-plugins/docker-compose
chmod +x /usr/local/lib/docker/cli-plugins/docker-compose

systemctl enable --now docker

if [[ -d "${APP_DIR}/.git" ]]; then
    git -C "${APP_DIR}" pull --ff-only
else
    git clone --depth 1 "${REPO_URL}" "${APP_DIR}"
fi

cd "${APP_DIR}"
if [[ ! -f .env ]]; then
    {
        printf 'MYSQL_ROOT_PASSWORD=%s\n' "$(openssl rand -hex 32)"
        printf 'MYSQL_PASSWORD=%s\n' "$(openssl rand -hex 32)"
    } > .env
    chmod 600 .env
fi

chmod +x mvnw
./mvnw -B spring-boot:build-image
docker compose up -d

for attempt in {1..60}; do
    if curl --fail --silent http://localhost:8080/api/data >/dev/null; then
        echo "Innovacer assessment is ready on port 8080."
        exit 0
    fi
    sleep 5
done

docker compose logs --no-color
echo "Innovacer assessment did not become ready." >&2
exit 1
