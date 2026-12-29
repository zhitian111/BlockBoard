#!/bin/sh
# First installation on Debian with systemd. Never replace an existing database.
set -eu
cd "$(dirname "$0")"
ip=${1:?public IPv4 needed}
test "$(id -u)" = 0
for path in /opt/blockboard /var/lib/blockboard /etc/blockboard /etc/systemd/system/blockboard.service; do
    if test -e "$path"; then echo "Already exists: $path"; exit 1; fi
done
test -s blockboard && test -s board.sqlite
if getent passwd blockboard >/dev/null; then exit 1; fi
useradd --system --user-group --no-create-home --home-dir /var/lib/blockboard --shell /usr/sbin/nologin blockboard
install -d /opt/blockboard
install -d -m 750 -g blockboard /etc/blockboard
install -d -m 700 -o blockboard -g blockboard /var/lib/blockboard
install -m 755 blockboard /opt/blockboard/
install -m 600 -o blockboard -g blockboard board.sqlite /var/lib/blockboard/
umask 077
openssl req -x509 -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes -days 365 -subj "/CN=$ip" \
    -addext "subjectAltName=IP:$ip" -addext "basicConstraints=critical,CA:FALSE" -addext "extendedKeyUsage=serverAuth" \
    -keyout /etc/blockboard/server.key -out /etc/blockboard/server.crt
chgrp blockboard /etc/blockboard/server.*
chmod 640 /etc/blockboard/server.*
install -m 644 blockboard.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now blockboard
sleep 2
systemctl is-active blockboard
openssl x509 -in /etc/blockboard/server.crt -noout -fingerprint -sha256 -enddate
ss -ltn 'sport = :10086'
