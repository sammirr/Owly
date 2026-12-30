# Owly backend

Valideyn nəzarəti üçün əlaqə qatı — hesab + pairing kodu + məlumat sinxronizasiyası
+ canlı əmr kanalı (WebSocket). Python + FastAPI + SQLite. Xarici baza lazım deyil.

keyubu VPS-də port2port relay-indən (443) və stat səhifəsindən (8443) ayrı portda işləyir.

## Serverdə quraşdırmaq

Serverə SSH ilə gir, sonra:

```bash
cd /opt
git clone https://github.com/sammirr/Owly.git owly-src   # ilk dəfə
# (sonrakı yeniləmələr üçün:  cd /opt/owly-src && git pull)
cd owly-src/server
sudo bash deploy.sh
```

Bu, backend-i `http://<SERVER-IP>:8700` ünvanında systemd servis kimi işə salır
(`owly-backend`). Yoxlamaq:

```bash
curl http://127.0.0.1:8700/health
# {"ok":true,"service":"owly-backend"}
```

Faydalı əmrlər:
```bash
systemctl status owly-backend      # vəziyyət
journalctl -u owly-backend -f      # canlı loglar
systemctl restart owly-backend     # yenidən başlat
```

## API (qısa)

Valideyn:
- `POST /parent/register` {username,password} → {token}
- `POST /parent/login` {username,password} → {token}
- `POST /parent/pair/new`  (header: Authorization: <token>) → {code}
- `GET  /parent/children`
- `GET  /parent/child/{id}/usage`
- `GET  /parent/child/{id}/apps`
- `POST /parent/child/{id}/command` {type,payload}

Uşaq cihazı:
- `POST /child/bind` {code,device_name} → {child_id,device_token}
- `POST /child/usage` {device_token,date,total_ms,apps}
- `POST /child/location` {device_token,lat,lng,ts}
- `POST /child/apps` {device_token,apps}
- `GET  /child/commands?device_token=...`  (ehtiyat yol)
- `WS   /child/ws?token=<device_token>`  (canlı əmrlər)

## Sonrakı addım: HTTPS (vacib)

İlk test üçün `http://IP:8700` kifayətdir. Amma uşağın yeri kimi həssas məlumat
daşındığı üçün real istifadədən əvvəl **HTTPS** qurulmalıdır — `owly.nxy.io`
subdomeni + Let's Encrypt sertifikatı. Bunu Claude növbəti addımda göstərəcək.
