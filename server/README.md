# Owly backend

Parental-control link layer — account + pairing code + data sync
+ live command channel (WebSocket). Python + FastAPI + SQLite. No external database needed.

On the cloud VPS it runs on a separate port from the port2port relay (443) and the stats page (8443).

## Install on the server

SSH into the server, then:

```bash
cd /opt
git clone https://github.com/sammirr/Owly.git owly-src   # first time
# (for later updates:  cd /opt/owly-src && git pull)
cd owly-src/server
sudo bash deploy.sh
```

This runs the backend as a systemd service (`owly-backend`) at `http://<SERVER-IP>:8700`.
Check it:

```bash
curl http://127.0.0.1:8700/health
# {"ok":true,"service":"owly-backend"}
```

Useful commands:
```bash
systemctl status owly-backend      # status
journalctl -u owly-backend -f      # live logs
systemctl restart owly-backend     # restart
```

## API (short)

Parent:
- `POST /parent/register` {username,password} → {token}
- `POST /parent/login` {username,password} → {token}
- `POST /parent/pair/new`  (header: Authorization: <token>) → {code}
- `GET  /parent/children`
- `GET  /parent/child/{id}/usage`
- `GET  /parent/child/{id}/apps`
- `POST /parent/child/{id}/command` {type,payload}

Child device:
- `POST /child/bind` {code,device_name} → {child_id,device_token}
- `POST /child/usage` {device_token,date,total_ms,apps}
- `POST /child/location` {device_token,lat,lng,ts}
- `POST /child/apps` {device_token,apps}
- `GET  /child/commands?device_token=...`  (fallback path)
- `WS   /child/ws?token=<device_token>`  (live commands)

## Next step: HTTPS (important)

`http://IP:8700` is fine for a first test. But because sensitive data such as the
child's location is transmitted, **HTTPS** must be set up before real use — an
`owly.nxy.io` subdomain + a Let's Encrypt certificate. Claude will walk through
this in a later step.
