#!/bin/bash
set -eu
cd /home/flow/moodle

avail=$(df -Pk / | awk 'NR==2 {print $4}')
echo "DISK_AVAIL_KB $avail"
if [ "$avail" -lt 10485760 ]; then
  echo "DISK_LOW"
  exit 1
fi

if [ ! -f moodle.env ]; then
  umask 077
  dbpass=$(openssl rand -hex 18)
  rootpass=$(openssl rand -hex 18)
  adminpass=$(openssl rand -hex 12)
  printf 'MOODLE_DB_PASSWORD=%s\nMOODLE_DB_ROOT_PASSWORD=%s\nMOODLE_ADMIN_PASSWORD=%s\nMOODLE_ADMIN_EMAIL=admin@example.invalid\n' \
    "$dbpass" "$rootpass" "$adminpass" > moodle.env
  chmod 600 moodle.env
  unset dbpass rootpass adminpass
  echo "ENV_CREATED"
else
  echo "ENV_EXISTS"
fi

mkdir -p html moodledata db secrets
if [ ! -w html ]; then
  sudo chown -R "$(id -u):$(id -g)" html
fi

if [ ! -f html/version.php ]; then
  echo "DOWNLOAD_MOODLE"
  ok=0
  for attempt in 1 2 3 4 5 6; do
    echo "DOWNLOAD_ATTEMPT $attempt"
    rm -f /tmp/moodle-src.tgz
    if curl -fsSL --http1.1 --connect-timeout 20 --max-time 900 --retry 2 --retry-all-errors \
      -x "http://127.0.0.1:7890" -o /tmp/moodle-src.tgz \
      "https://codeload.github.com/moodle/moodle/tar.gz/refs/heads/MOODLE_405_STABLE"; then
      if gzip -t /tmp/moodle-src.tgz; then
        ok=1
        break
      fi
      echo "GZIP_BAD_DELETE"
      rm -f /tmp/moodle-src.tgz
    else
      echo "CURL_INCOMPLETE"
    fi
    if [ -f /tmp/moodle-src.tgz ]; then
      echo "DOWNLOAD_BYTES $(wc -c < /tmp/moodle-src.tgz)"
    fi
    sleep 2
  done
  if [ "$ok" != "1" ]; then
    echo "DOWNLOAD_FAILED"
    exit 1
  fi
  echo "DOWNLOAD_BYTES $(wc -c < /tmp/moodle-src.tgz)"
  rm -rf /tmp/moodle-src
  mkdir -p /tmp/moodle-src
  tar -xzf /tmp/moodle-src.tgz -C /tmp/moodle-src
  src=$(find /tmp/moodle-src -mindepth 1 -maxdepth 1 -type d | head -n 1)
  cp -a "$src"/. html/
  rm -rf /tmp/moodle-src /tmp/moodle-src.tgz
  echo "MOODLE_EXTRACTED"
else
  echo "MOODLE_PRESENT"
fi

sudo chown -R 33:33 html moodledata secrets
sudo chmod 755 html moodledata secrets
chmod -R a+rX local_teachingagent setup-teaching-agent.php patch-sslproxy.py
if [ ! -e .env ]; then
  ln -s moodle.env .env
fi

avail=$(df -Pk / | awk 'NR==2 {print $4}')
echo "DISK_AFTER_CODE_KB $avail"
if [ "$avail" -lt 8388608 ]; then
  echo "DISK_LOW"
  exit 1
fi

docker compose --env-file ./moodle.env pull
avail=$(df -Pk / | awk 'NR==2 {print $4}')
echo "DISK_AFTER_PULL_KB $avail"
if [ "$avail" -lt 8388608 ]; then
  echo "DISK_LOW"
  exit 1
fi

docker compose --env-file ./moodle.env up -d
echo "COMPOSE_UP"

ready=0
for i in $(seq 1 60); do
  if docker compose exec -T db sh -c 'mariadb-admin ping -h 127.0.0.1 -uroot -p"$MARIADB_ROOT_PASSWORD" --silent'; then
    ready=1
    break
  fi
  sleep 2
done
if [ "$ready" != "1" ]; then
  echo "DB_NOT_READY"
  exit 1
fi
echo "DB_READY"

install_moodle() {
  docker compose --env-file ./moodle.env exec -T -u www-data web sh -c "php admin/cli/install.php --non-interactive --agree-license --lang=en --wwwroot=https://omega.fin-degree.ts.net:8445 --dataroot=/var/www/moodledata --dbtype=$1 --dbhost=db --dbname=moodle --dbuser=moodle --dbpass=\"\$MOODLE_DB_PASSWORD\" --fullname=\"Teaching Agent\" --shortname=teaching --adminuser=admin --adminpass=\"\$MOODLE_ADMIN_PASSWORD\" --adminemail=\"\$MOODLE_ADMIN_EMAIL\""
}

if [ ! -f html/config.php ]; then
  echo "INSTALL_START"
  if ! install_moodle mariadb; then
    echo "INSTALL_RETRY_MYSQLI"
    install_moodle mysqli
  fi
  echo "INSTALL_DONE"
else
  echo "INSTALL_SKIP"
fi
if [ ! -f html/config.php ]; then
  echo "INSTALL_NO_CONFIG"
  exit 1
fi

sudo python3 /home/flow/moodle/patch-sslproxy.py

docker compose exec -T -u www-data web php admin/cli/upgrade.php --non-interactive
docker compose exec -T -u www-data web php /setup-teaching-agent.php
docker compose restart web
echo "WEB_RESTARTED"

umask 077
docker compose exec -T -u root web cat /var/moodle-secrets/token > /home/flow/teaching-agent/moodle.env.token
token=$(cat /home/flow/teaching-agent/moodle.env.token)
printf 'MOODLE_TOKEN=%s\n' "$token" > /home/flow/teaching-agent/moodle.env
chmod 600 /home/flow/teaching-agent/moodle.env
rm -f /home/flow/teaching-agent/moodle.env.token
unset token
echo "TOKEN_INSTALLED"

sudo -n tailscale serve --bg --https=8445 --yes http://127.0.0.1:18481
sudo -n tailscale serve status
avail=$(df -Pk / | awk 'NR==2 {print $4}')
echo "DISK_FINAL_KB $avail"
echo "BOOTSTRAP_DONE"
