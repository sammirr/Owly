#!/usr/bin/env bash
# Installs the Owly backend on the cloud VPS (Ubuntu).
# Usage:  sudo bash deploy.sh
# Leaves the port2port relay (443) and stats page (8443) untouched — runs on its own port.
set -e

APP_DIR=/opt/owly
SRC_DIR="$(cd "$(dirname "$0")" && pwd)"
PORT="${OWLY_PORT:-8700}"

echo ">> System packages..."
apt-get update -y
apt-get install -y python3-venv python3-pip

echo ">> Copying files to $APP_DIR..."
mkdir -p "$APP_DIR"
cp "$SRC_DIR/app.py" "$APP_DIR/app.py"

echo ">> Python environment (venv)..."
python3 -m venv "$APP_DIR/venv"
"$APP_DIR/venv/bin/pip" install --upgrade pip -q
"$APP_DIR/venv/bin/pip" install -q -r "$SRC_DIR/requirements.txt"

echo ">> systemd service..."
cat > /etc/systemd/system/owly-backend.service <<UNIT
[Unit]
Description=Owly backend (parental-control link layer)
After=network.target

[Service]
WorkingDirectory=$APP_DIR
Environment=OWLY_DB=$APP_DIR/owly.db
ExecStart=$APP_DIR/venv/bin/uvicorn app:app --host 0.0.0.0 --port $PORT
Restart=always

[Install]
WantedBy=multi-user.target
UNIT

systemctl daemon-reload
systemctl enable owly-backend >/dev/null 2>&1 || true
systemctl restart owly-backend
sleep 1

# Firewall (open the port if ufw is active)
if command -v ufw >/dev/null 2>&1; then
  ufw allow "$PORT"/tcp >/dev/null 2>&1 || true
fi

echo ">> Status:"
systemctl --no-pager status owly-backend | head -6 || true
echo ""
echo ">> Check:  curl http://127.0.0.1:$PORT/health"
curl -s "http://127.0.0.1:$PORT/health" || true
echo ""
echo ">> Done. From outside:  http://<SERVER-IP>:$PORT/health"
