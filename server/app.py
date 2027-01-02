"""
Owly backend — connection layer for the parental-control app.

Transparent, protective monitoring: account + pairing code + data sync
+ live command channel (WebSocket). No hidden camera/mic.

Python 3 + FastAPI + SQLite (no external DB required).
Runs as a systemd service on the VPS, on its own port (separate from
the port2port relay).

Note: user-facing error messages are returned in Azerbaijani on purpose,
because the parent app displays them directly to the user.
"""

import hashlib
import json
import os
import secrets
import sqlite3
import time
from contextlib import closing
from typing import Optional

from fastapi import FastAPI, HTTPException, Header, WebSocket, WebSocketDisconnect
from pydantic import BaseModel

DB_PATH = os.environ.get("OWLY_DB", "/opt/owly/owly.db")

app = FastAPI(title="Owly backend")


# ----------------------------- DB -----------------------------

def db():
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA journal_mode=WAL")
    return conn


def init_db():
    os.makedirs(os.path.dirname(DB_PATH), exist_ok=True)
    with closing(db()) as c:
        c.executescript(
            """
            CREATE TABLE IF NOT EXISTS parents(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT UNIQUE NOT NULL,
                salt TEXT NOT NULL,
                pass_hash TEXT NOT NULL,
                token TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS pair_codes(
                code TEXT PRIMARY KEY,
                parent_id INTEGER NOT NULL,
                expires INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS children(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                parent_id INTEGER NOT NULL,
                name TEXT NOT NULL,
                device_token TEXT NOT NULL,
                last_seen INTEGER DEFAULT 0,
                last_lat REAL, last_lng REAL, last_loc_ts INTEGER
            );
            CREATE TABLE IF NOT EXISTS usage(
                child_id INTEGER NOT NULL,
                date TEXT NOT NULL,
                data TEXT NOT NULL,
                PRIMARY KEY(child_id, date)
            );
            CREATE TABLE IF NOT EXISTS apps(
                child_id INTEGER PRIMARY KEY,
                data TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS commands(
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                child_id INTEGER NOT NULL,
                type TEXT NOT NULL,
                payload TEXT NOT NULL,
                status TEXT DEFAULT 'pending',
                created INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS blobs(
                child_id INTEGER NOT NULL,
                kind TEXT NOT NULL,
                data TEXT NOT NULL,
                PRIMARY KEY(child_id, kind)
            );
            CREATE TABLE IF NOT EXISTS blocked(
                child_id INTEGER PRIMARY KEY,
                data TEXT NOT NULL
            );
            """
        )
        c.commit()
        # Migration: parent protection PIN (uninstall / settings lock).
        try:
            c.execute("ALTER TABLE parents ADD COLUMN pin TEXT DEFAULT ''")
            c.commit()
        except Exception:
            pass  # column already exists
        # Migration: live-screen request flag per child.
        try:
            c.execute("ALTER TABLE children ADD COLUMN screen_on INTEGER DEFAULT 0")
            c.commit()
        except Exception:
            pass
        # Migration: live-screen is now a TTL (expiry epoch) that the parent keeps
        # fresh only while actively viewing; it self-expires so the child's consent
        # dialog never lingers when the parent isn't watching.
        try:
            c.execute("ALTER TABLE children ADD COLUMN screen_until INTEGER DEFAULT 0")
            c.commit()
        except Exception:
            pass
        # Migration: remote lock, find-device ring, per-app daily limits, and a
        # command revision counter. `rev` is bumped on every parent command so the
        # child's long-poll (/child/wait) can return the instant a command arrives,
        # instead of waiting for the next periodic config fetch.
        # Migration: device status reported by the child — battery level (%),
        # charging flag, and the name (SSID) of the Wi-Fi network it is on.
        # `status_ts` is when the child last reported these, separate from
        # `last_seen` so the parent can show how fresh the reading is.
        for stmt in (
            "ALTER TABLE children ADD COLUMN locked INTEGER DEFAULT 0",
            "ALTER TABLE children ADD COLUMN ring_at INTEGER DEFAULT 0",
            "ALTER TABLE children ADD COLUMN app_limits TEXT DEFAULT ''",
            "ALTER TABLE children ADD COLUMN rev INTEGER DEFAULT 0",
            "ALTER TABLE children ADD COLUMN battery INTEGER DEFAULT -1",
            "ALTER TABLE children ADD COLUMN charging INTEGER DEFAULT 0",
            "ALTER TABLE children ADD COLUMN wifi TEXT DEFAULT ''",
            "ALTER TABLE children ADD COLUMN status_ts INTEGER DEFAULT 0",
        ):
            try:
                c.execute(stmt)
                c.commit()
            except Exception:
                pass


# --------------------------- helpers ---------------------------

def hash_pw(password: str, salt: str) -> str:
    return hashlib.pbkdf2_hmac("sha256", password.encode(), salt.encode(), 120_000).hex()


def parent_by_token(token: Optional[str]) -> sqlite3.Row:
    if not token:
        raise HTTPException(401, "missing token")
    with closing(db()) as c:
        row = c.execute("SELECT * FROM parents WHERE token=?", (token,)).fetchone()
    if not row:
        raise HTTPException(401, "invalid token")
    return row


def child_by_devtoken(token: Optional[str]) -> sqlite3.Row:
    if not token:
        raise HTTPException(401, "missing device token")
    with closing(db()) as c:
        row = c.execute("SELECT * FROM children WHERE device_token=?", (token,)).fetchone()
    if not row:
        raise HTTPException(401, "invalid device token")
    return row


# --------------------------- models ---------------------------

class ParentAuth(BaseModel):
    username: str
    password: str

class BindReq(BaseModel):
    code: str
    device_name: str = "Uşağın telefonu"

class UsageReq(BaseModel):
    device_token: str
    date: str
    total_ms: int
    apps: list

class LocationReq(BaseModel):
    device_token: str
    lat: float
    lng: float
    ts: int

class AppsReq(BaseModel):
    device_token: str
    apps: list

class StatusReq(BaseModel):
    device_token: str
    battery: int = -1          # 0..100, or -1 when unknown
    charging: bool = False
    wifi: str = ""             # current Wi-Fi SSID, "" when not on Wi-Fi

class CommandReq(BaseModel):
    type: str
    payload: dict = {}

class ListReq(BaseModel):
    device_token: str
    items: list

class BlockedReq(BaseModel):
    packages: list

class RenameReq(BaseModel):
    name: str

class PinReq(BaseModel):
    pin: str

class ScreenReq(BaseModel):
    device_token: str
    img: str
    ts: int = 0

class ScreenToggle(BaseModel):
    on: bool

class LimitsReq(BaseModel):
    # { "com.app.pkg": minutes_per_day, ... }
    limits: dict


def _store_blob(child_id: int, kind: str, items: list):
    with closing(db()) as c:
        c.execute(
            "INSERT OR REPLACE INTO blobs(child_id,kind,data) VALUES(?,?,?)",
            (child_id, kind, json.dumps(items)),
        )
        c.execute("UPDATE children SET last_seen=? WHERE id=?", (int(time.time()), child_id))
        c.commit()


def _read_blob(child_id: int, kind: str) -> list:
    with closing(db()) as c:
        row = c.execute("SELECT data FROM blobs WHERE child_id=? AND kind=?", (child_id, kind)).fetchone()
    return json.loads(row["data"]) if row else []


def _append_blob(child_id: int, kind: str, items: list, cap: int = 300):
    """Prepend new items to a rolling feed blob (newest first), capped. Used for
    notifications, which stream in over time rather than being re-sent whole."""
    existing = _read_blob(child_id, kind)
    merged = (items or []) + existing
    merged = merged[:cap]
    _store_blob(child_id, kind, merged)


# --- Accumulating feeds (calls / messages / notifications) ------------------
# These feeds PERSIST on the server: once an item is seen it stays even if the
# child deletes it from the phone, so deleted calls/SMS remain visible to the
# parent. The parent can prune them (delete selected or clear all). Two guards
# keep parent deletions from being resurrected by the child's next sync (which
# re-sends the phone's current call log/SMS): a per-key tombstone set, and a
# clear_before timestamp (items at or before it are ignored on ingest).

FEED_KINDS = {"calls", "messages", "notifications"}


def _item_key(kind: str, it: dict) -> str:
    if not isinstance(it, dict):
        return str(it)
    ts = it.get("ts", "")
    if kind == "calls":
        return "%s|%s|%s" % (it.get("number", ""), ts, it.get("type", ""))
    if kind == "messages":
        return "%s|%s|%s" % (it.get("number", ""), ts, it.get("type", ""))
    if kind == "notifications":
        return "%s|%s|%s" % (it.get("pkg", ""), ts, it.get("title", ""))
    return str(ts)


def _read_meta(child_id: int, kind: str) -> dict:
    v = _read_blob(child_id, kind + "__meta")
    return v if isinstance(v, dict) else {}


def _write_meta(child_id: int, kind: str, meta: dict):
    _store_blob(child_id, kind + "__meta", meta)


def _ingest_feed(child_id: int, kind: str, incoming: list, cap: int = 500):
    """Merge newly-synced items into the persistent feed: de-duplicate by key,
    skip anything the parent tombstoned or cleared, keep newest first."""
    existing = _read_blob(child_id, kind)
    meta = _read_meta(child_id, kind)
    clear_before = int(meta.get("clear_before", 0) or 0)
    tomb = set(meta.get("tomb", []))
    seen = set(_item_key(kind, it) for it in existing if isinstance(it, dict))
    add = []
    for it in (incoming or []):
        if not isinstance(it, dict):
            continue
        k = _item_key(kind, it)
        try:
            ts = int(it.get("ts", 0) or 0)
        except Exception:
            ts = 0
        if ts and clear_before and ts <= clear_before:
            continue
        if k in seen or k in tomb:
            continue
        seen.add(k)
        add.append(it)
    merged = add + existing
    merged.sort(key=lambda x: int(x.get("ts", 0) or 0) if isinstance(x, dict) else 0, reverse=True)
    _store_blob(child_id, kind, merged[:cap])


def _keyed(kind: str, items: list) -> list:
    """Attach a stable `key` to each item so the parent can reference it when
    deleting. Non-destructive: returns shallow copies."""
    out = []
    for it in items or []:
        if isinstance(it, dict):
            d = dict(it)
            d["key"] = _item_key(kind, it)
            out.append(d)
    return out


def _feed_delete(child_id: int, kind: str, keys: list):
    kset = set(keys or [])
    existing = _read_blob(child_id, kind)
    remaining = [it for it in existing if _item_key(kind, it) not in kset]
    _store_blob(child_id, kind, remaining)
    meta = _read_meta(child_id, kind)
    tomb = set(meta.get("tomb", [])) | kset
    meta["tomb"] = list(tomb)[-3000:]  # cap tombstones
    _write_meta(child_id, kind, meta)


def _feed_clear(child_id: int, kind: str):
    _store_blob(child_id, kind, [])
    meta = _read_meta(child_id, kind)
    meta["clear_before"] = int(time.time() * 1000)  # ms, matches item ts
    meta["tomb"] = []  # superseded by clear_before
    _write_meta(child_id, kind, meta)


# --------------------------- parent ---------------------------

@app.post("/parent/register")
def parent_register(body: ParentAuth):
    salt = secrets.token_hex(8)
    token = secrets.token_hex(24)
    with closing(db()) as c:
        if c.execute("SELECT 1 FROM parents WHERE username=?", (body.username,)).fetchone():
            raise HTTPException(409, "username already exists")
        c.execute(
            "INSERT INTO parents(username,salt,pass_hash,token) VALUES(?,?,?,?)",
            (body.username, salt, hash_pw(body.password, salt), token),
        )
        c.commit()
    return {"token": token}


@app.post("/parent/login")
def parent_login(body: ParentAuth):
    with closing(db()) as c:
        row = c.execute("SELECT * FROM parents WHERE username=?", (body.username,)).fetchone()
    if not row or row["pass_hash"] != hash_pw(body.password, row["salt"]):
        raise HTTPException(401, "wrong username or password")
    return {"token": row["token"]}


@app.post("/parent/pair/new")
def pair_new(authorization: str = Header(None)):
    """Returns the parent's permanent pairing code (one stable code per parent,
    reusable and never expiring). Creates it on first call."""
    parent = parent_by_token(authorization)
    with closing(db()) as c:
        row = c.execute("SELECT code FROM pair_codes WHERE parent_id=?", (parent["id"],)).fetchone()
        if row:
            code = row["code"]
        else:
            code = "".join(secrets.choice("0123456789") for _ in range(6))
            # expires=0 means "never expires"
            c.execute(
                "INSERT INTO pair_codes(code,parent_id,expires) VALUES(?,?,?)",
                (code, parent["id"], 0),
            )
            c.commit()
    return {"code": code, "expires_in": 0}


def _parent_pin(parent: sqlite3.Row) -> str:
    try:
        return parent["pin"] or ""
    except (IndexError, KeyError):
        return ""


@app.post("/parent/pin")
def parent_set_pin(body: PinReq, authorization: str = Header(None)):
    """Sets the protection PIN (digits only). Empty string disables protection."""
    parent = parent_by_token(authorization)
    # Allow letters + digits, any length up to 32. Empty disables protection.
    pin = body.pin.strip()[:32]
    with closing(db()) as c:
        c.execute("UPDATE parents SET pin=? WHERE id=?", (pin, parent["id"]))
        # Bump every child of this parent so their long-poll wakes and re-locks
        # with the new PIN at once.
        c.execute("UPDATE children SET rev = COALESCE(rev,0) + 1 WHERE parent_id=?", (parent["id"],))
        c.commit()
    return {"ok": True, "pin": pin}


@app.get("/parent/pin")
def parent_get_pin(authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    return {"pin": _parent_pin(parent)}


def bump_rev(c, child_id: int):
    """Increment a child's command revision so its long-poll (/child/wait) wakes
    immediately. Call inside an open db() transaction, before commit()."""
    c.execute("UPDATE children SET rev = COALESCE(rev,0) + 1 WHERE id=?", (child_id,))


def _config_for(child: sqlite3.Row, touch_seen: bool = True) -> dict:
    """Build the child's command/config payload (shared by /child/config and
    /child/wait). Re-reads the child row so `rev`/TTL are current."""
    with closing(db()) as c:
        fresh = c.execute("SELECT * FROM children WHERE id=?", (child["id"],)).fetchone()
        prow = c.execute("SELECT pin FROM parents WHERE id=?", (child["parent_id"],)).fetchone()
        if touch_seen:
            c.execute("UPDATE children SET last_seen=? WHERE id=?", (int(time.time()), child["id"]))
            c.commit()
    child = fresh if fresh is not None else child
    pin = (prow["pin"] if prow and prow["pin"] else "")
    def col(name, default):
        try:
            v = child[name]
            return v if v is not None else default
        except (IndexError, KeyError):
            return default
    # Live screen is ON only while its TTL is still in the future — i.e. while the
    # parent is actively viewing and keeping it fresh.
    screen_on = int(col("screen_until", 0) or 0) > int(time.time())
    raw_limits = col("app_limits", "") or ""
    try:
        limits = json.loads(raw_limits) if raw_limits else {}
    except Exception:
        limits = {}
    return {
        "pin": pin, "protect": bool(pin), "screen_on": screen_on,
        "locked": bool(col("locked", 0)), "ring_at": int(col("ring_at", 0) or 0),
        "limits": limits, "rev": int(col("rev", 0) or 0),
    }


@app.get("/child/config")
def child_config(device_token: str):
    """The child reads its protection PIN and whether live screen is requested."""
    child = child_by_devtoken(device_token)
    return _config_for(child)


@app.get("/child/wait")
def child_wait(device_token: str, rev: int = 0):
    """Long-poll: block until this child's command revision differs from `rev`
    (a parent command arrived) or ~25s pass, then return the full config. The
    child reconnects immediately with the returned `rev`, so parent commands
    reach it in about one network round-trip instead of a polling interval."""
    child = child_by_devtoken(device_token)
    cid = child["id"]
    cur = rev
    now0 = time.time()
    deadline = now0 + 25.0
    last_seen_at = 0.0
    while time.time() < deadline:
        with closing(db()) as c:
            r = c.execute("SELECT rev FROM children WHERE id=?", (cid,)).fetchone()
            cur = int((r["rev"] if r and r["rev"] is not None else 0))
            # Refresh the online/offline heartbeat at most every 5s while holding,
            # to avoid constant writes that would contend with parent commands.
            nowt = time.time()
            if nowt - last_seen_at >= 5.0:
                c.execute("UPDATE children SET last_seen=? WHERE id=?", (int(nowt), cid))
                c.commit()
                last_seen_at = nowt
        if cur != rev:
            break
        time.sleep(0.25)
    return _config_for(child, touch_seen=True)


@app.post("/child/screen")
def child_screen(body: ScreenReq):
    """The child uploads its latest screen frame (base64 JPEG)."""
    child = child_by_devtoken(body.device_token)
    ts = body.ts or int(time.time())
    with closing(db()) as c:
        c.execute("INSERT OR REPLACE INTO blobs(child_id,kind,data) VALUES(?,?,?)",
                  (child["id"], "screen", json.dumps({"img": body.img, "ts": ts})))
        c.execute("UPDATE children SET last_seen=? WHERE id=?", (int(time.time()), child["id"]))
        c.commit()
    return {"ok": True}


SCREEN_TTL = 12   # seconds the live-screen stays on after the last parent heartbeat


@app.get("/parent/child/{child_id}/screen")
def parent_screen(child_id: int, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        # Fetching a frame IS the heartbeat: the parent only polls this while the
        # live view is open, so keep the TTL fresh here. When they close it the
        # polling stops and the TTL expires within SCREEN_TTL seconds.
        c.execute("UPDATE children SET screen_until=? WHERE id=?", (int(time.time()) + SCREEN_TTL, child_id))
        c.commit()
        row = c.execute("SELECT data FROM blobs WHERE child_id=? AND kind='screen'", (child_id,)).fetchone()
    return json.loads(row["data"]) if row else {"img": "", "ts": 0}


@app.post("/parent/child/{child_id}/screen_request")
def parent_screen_request(child_id: int, body: ScreenToggle, authorization: str = Header(None)):
    """Parent starts/stops live screen. ON sets a short TTL (kept fresh by the frame
    poll); OFF clears it immediately so the child stops at once."""
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    until = (int(time.time()) + SCREEN_TTL) if body.on else 0
    with closing(db()) as c:
        c.execute("UPDATE children SET screen_until=?, screen_on=? WHERE id=?",
                  (until, 1 if body.on else 0, child_id))
        bump_rev(c, child_id)
        c.commit()
    return {"ok": True, "on": body.on}


@app.post("/parent/child/{child_id}/lock")
def parent_lock(child_id: int, body: ScreenToggle, authorization: str = Header(None)):
    """Parent remotely locks (on) / unlocks (off) the child device."""
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        c.execute("UPDATE children SET locked=? WHERE id=?", (1 if body.on else 0, child_id))
        bump_rev(c, child_id)
        c.commit()
    return {"ok": True, "locked": body.on}


@app.post("/parent/child/{child_id}/ring")
def parent_ring(child_id: int, authorization: str = Header(None)):
    """Parent makes the child device ring loudly (find device)."""
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    now = int(time.time())
    with closing(db()) as c:
        c.execute("UPDATE children SET ring_at=? WHERE id=?", (now, child_id))
        bump_rev(c, child_id)
        c.commit()
    return {"ok": True, "ring_at": now}


@app.get("/parent/child/{child_id}/limits")
def parent_get_limits(child_id: int, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        row = c.execute("SELECT app_limits FROM children WHERE id=?", (child_id,)).fetchone()
    raw = (row["app_limits"] if row and row["app_limits"] else "")
    try:
        limits = json.loads(raw) if raw else {}
    except Exception:
        limits = {}
    return {"limits": limits}


@app.post("/parent/child/{child_id}/limits")
def parent_set_limits(child_id: int, body: LimitsReq, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    # A per-app limit is either a positive integer (legacy: daily minutes) or an
    # object that may carry a daily-minute cap AND/OR a time window:
    #   {"min": 60, "win": 1, "days": [0,1,4], "start": "18:00", "end": "19:00"}
    # days are 0=Mon .. 6=Sun; an empty/absent days list means "every day".
    import re as _re
    def _valid_hm(s):
        if not isinstance(s, str):
            return None
        if _re.match(r"^\d{1,2}:\d{2}$", s):
            h, mm = s.split(":")
            h, mm = int(h), int(mm)
            if 0 <= h <= 23 and 0 <= mm <= 59:
                return "%02d:%02d" % (h, mm)
        return None
    def _clean_val(v):
        # Legacy plain minutes.
        if isinstance(v, bool):
            return None
        if isinstance(v, (int, float)):
            m = int(v)
            return m if m > 0 else None
        if isinstance(v, dict):
            out = {}
            try:
                m = int(v.get("min") or 0)
            except Exception:
                m = 0
            if m > 0:
                out["min"] = m
            vs, ve = _valid_hm(v.get("start")), _valid_hm(v.get("end"))
            if vs and ve:
                days = []
                raw = v.get("days")
                if isinstance(raw, list):
                    for d in raw:
                        try:
                            di = int(d)
                        except Exception:
                            continue
                        if 0 <= di <= 6 and di not in days:
                            days.append(di)
                out.update({"win": 1, "start": vs, "end": ve, "days": sorted(days)})
            return out or None
        return None
    clean = {}
    for k, v in (body.limits or {}).items():
        cv = _clean_val(v)
        if cv is not None:
            clean[str(k)] = cv
    with closing(db()) as c:
        c.execute("UPDATE children SET app_limits=? WHERE id=?", (json.dumps(clean), child_id))
        bump_rev(c, child_id)
        c.commit()
    return {"ok": True, "limits": clean}


@app.get("/parent/children")
def parent_children(authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    with closing(db()) as c:
        rows = c.execute(
            "SELECT id,name,last_seen,last_lat,last_lng,last_loc_ts,locked,battery,charging,wifi,status_ts FROM children WHERE parent_id=?",
            (parent["id"],),
        ).fetchall()
    return {"children": [dict(r) for r in rows]}


def _owned_child(parent_id: int, child_id: int) -> sqlite3.Row:
    with closing(db()) as c:
        row = c.execute(
            "SELECT * FROM children WHERE id=? AND parent_id=?", (child_id, parent_id)
        ).fetchone()
    if not row:
        raise HTTPException(404, "child not found")
    return row


@app.post("/parent/child/{child_id}/rename")
def parent_rename(child_id: int, body: RenameReq, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    name = body.name.strip() or "Uşaq"
    with closing(db()) as c:
        c.execute("UPDATE children SET name=? WHERE id=?", (name, child_id))
        c.commit()
    return {"ok": True, "name": name}


@app.delete("/parent/child/{child_id}")
def parent_delete_child(child_id: int, authorization: str = Header(None)):
    """Removes a child device and all of its stored data."""
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        for t in ("usage", "apps", "blobs", "blocked", "commands"):
            c.execute(f"DELETE FROM {t} WHERE child_id=?", (child_id,))
        c.execute("DELETE FROM children WHERE id=?", (child_id,))
        c.commit()
    return {"ok": True}


@app.get("/parent/child/{child_id}/usage")
def parent_usage(child_id: int, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        rows = c.execute(
            "SELECT date,data FROM usage WHERE child_id=? ORDER BY date DESC LIMIT 14", (child_id,)
        ).fetchall()
    return {"usage": [{"date": r["date"], **json.loads(r["data"])} for r in rows]}


@app.get("/parent/child/{child_id}/apps")
def parent_apps(child_id: int, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        row = c.execute("SELECT data FROM apps WHERE child_id=?", (child_id,)).fetchone()
    return {"apps": json.loads(row["data"]) if row else []}


@app.post("/parent/child/{child_id}/command")
async def parent_command(child_id: int, body: CommandReq, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        cur = c.execute(
            "INSERT INTO commands(child_id,type,payload,created) VALUES(?,?,?,?)",
            (child_id, body.type, json.dumps(body.payload), int(time.time())),
        )
        c.commit()
        cmd_id = cur.lastrowid
    # If a live connection exists, push immediately
    await push_command(child_id, {"id": cmd_id, "type": body.type, "payload": body.payload})
    return {"id": cmd_id, "status": "queued"}


# --------------------------- child ---------------------------

@app.post("/child/bind")
def child_bind(body: BindReq):
    now = int(time.time())
    with closing(db()) as c:
        row = c.execute("SELECT * FROM pair_codes WHERE code=?", (body.code,)).fetchone()
        # expires==0 means permanent; a positive value in the past means expired
        if not row or (row["expires"] != 0 and row["expires"] < now):
            raise HTTPException(400, "invalid code")
        device_token = secrets.token_hex(24)
        cur = c.execute(
            "INSERT INTO children(parent_id,name,device_token,last_seen) VALUES(?,?,?,?)",
            (row["parent_id"], body.device_name, device_token, now),
        )
        # The code is permanent and reusable, so it is NOT deleted after binding.
        c.commit()
        child_id = cur.lastrowid
    return {"child_id": child_id, "device_token": device_token}


@app.post("/child/usage")
def child_usage(body: UsageReq):
    child = child_by_devtoken(body.device_token)
    with closing(db()) as c:
        c.execute(
            "INSERT OR REPLACE INTO usage(child_id,date,data) VALUES(?,?,?)",
            (child["id"], body.date, json.dumps({"total_ms": body.total_ms, "apps": body.apps})),
        )
        c.execute("UPDATE children SET last_seen=? WHERE id=?", (int(time.time()), child["id"]))
        c.commit()
    return {"ok": True}


@app.post("/child/location")
def child_location(body: LocationReq):
    child = child_by_devtoken(body.device_token)
    with closing(db()) as c:
        c.execute(
            "UPDATE children SET last_lat=?,last_lng=?,last_loc_ts=?,last_seen=? WHERE id=?",
            (body.lat, body.lng, body.ts, int(time.time()), child["id"]),
        )
        c.commit()
    return {"ok": True}


@app.post("/child/status")
def child_status(body: StatusReq):
    # Battery level, charging flag and current Wi-Fi name, reported by the child.
    child = child_by_devtoken(body.device_token)
    batt = body.battery if -1 <= body.battery <= 100 else -1
    wifi = (body.wifi or "")[:64]
    with closing(db()) as c:
        c.execute(
            "UPDATE children SET battery=?,charging=?,wifi=?,status_ts=?,last_seen=? WHERE id=?",
            (batt, 1 if body.charging else 0, wifi, int(time.time()), int(time.time()), child["id"]),
        )
        c.commit()
    return {"ok": True}


@app.post("/child/apps")
def child_apps(body: AppsReq):
    child = child_by_devtoken(body.device_token)
    with closing(db()) as c:
        c.execute(
            "INSERT OR REPLACE INTO apps(child_id,data) VALUES(?,?)",
            (child["id"], json.dumps(body.apps)),
        )
        c.commit()
    return {"ok": True}


@app.post("/child/calls")
def child_calls(body: ListReq):
    child = child_by_devtoken(body.device_token)
    _ingest_feed(child["id"], "calls", body.items)
    return {"ok": True}


@app.post("/child/messages")
def child_messages(body: ListReq):
    child = child_by_devtoken(body.device_token)
    _ingest_feed(child["id"], "messages", body.items)
    return {"ok": True}


@app.post("/child/notifications")
def child_notifications(body: ListReq):
    child = child_by_devtoken(body.device_token)
    _ingest_feed(child["id"], "notifications", body.items)
    return {"ok": True}


@app.get("/parent/child/{child_id}/notifications")
def parent_notifications(child_id: int, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    return {"notifications": _keyed("notifications", _read_blob(child_id, "notifications"))}


class KeysReq(BaseModel):
    keys: list = []


@app.post("/parent/child/{child_id}/feed/{kind}/delete")
def parent_feed_delete(child_id: int, kind: str, body: KeysReq, authorization: str = Header(None)):
    """Delete selected items (by key) from a persistent feed. Tombstoned so the
    child's next sync doesn't bring them back. Only affects the parent's copy."""
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    if kind not in FEED_KINDS:
        raise HTTPException(400, "invalid kind")
    _feed_delete(child_id, kind, body.keys)
    return {"ok": True}


@app.post("/parent/child/{child_id}/feed/{kind}/clear")
def parent_feed_clear(child_id: int, kind: str, authorization: str = Header(None)):
    """Clear a whole feed and ignore anything at/older than now on re-sync."""
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    if kind not in FEED_KINDS:
        raise HTTPException(400, "invalid kind")
    _feed_clear(child_id, kind)
    return {"ok": True}


@app.get("/child/blocked")
def child_blocked(device_token: str):
    """The child app reads which packages the parent has blocked."""
    child = child_by_devtoken(device_token)
    with closing(db()) as c:
        row = c.execute("SELECT data FROM blocked WHERE child_id=?", (child["id"],)).fetchone()
    return {"packages": json.loads(row["data"]) if row else []}


@app.get("/parent/child/{child_id}/calls")
def parent_calls(child_id: int, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    return {"calls": _keyed("calls", _read_blob(child_id, "calls"))}


@app.get("/parent/child/{child_id}/messages")
def parent_messages(child_id: int, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    return {"messages": _keyed("messages", _read_blob(child_id, "messages"))}


@app.get("/parent/child/{child_id}/blocked")
def parent_get_blocked(child_id: int, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        row = c.execute("SELECT data FROM blocked WHERE child_id=?", (child_id,)).fetchone()
    return {"packages": json.loads(row["data"]) if row else []}


@app.post("/parent/child/{child_id}/blocked")
def parent_set_blocked(child_id: int, body: BlockedReq, authorization: str = Header(None)):
    parent = parent_by_token(authorization)
    _owned_child(parent["id"], child_id)
    with closing(db()) as c:
        c.execute("INSERT OR REPLACE INTO blocked(child_id,data) VALUES(?,?)", (child_id, json.dumps(body.packages)))
        c.commit()
    return {"ok": True, "packages": body.packages}


@app.get("/child/commands")
def child_commands(device_token: str):
    """REST fallback: when the WebSocket is not connected, the child app
    pulls pending commands from here."""
    child = child_by_devtoken(device_token)
    with closing(db()) as c:
        rows = c.execute(
            "SELECT id,type,payload FROM commands WHERE child_id=? AND status='pending'", (child["id"],)
        ).fetchall()
        ids = [r["id"] for r in rows]
        if ids:
            c.executemany("UPDATE commands SET status='sent' WHERE id=?", [(i,) for i in ids])
            c.commit()
    return {"commands": [{"id": r["id"], "type": r["type"], "payload": json.loads(r["payload"])} for r in rows]}


# --------------------------- live channel (WebSocket) ---------------------------

# child_id -> open WebSocket
live: dict[int, WebSocket] = {}


async def push_command(child_id: int, cmd: dict):
    ws = live.get(child_id)
    if ws is not None:
        try:
            await ws.send_text(json.dumps(cmd))
            with closing(db()) as c:
                c.execute("UPDATE commands SET status='sent' WHERE id=?", (cmd["id"],))
                c.commit()
        except Exception:
            live.pop(child_id, None)


@app.websocket("/child/ws")
async def child_ws(ws: WebSocket, token: str):
    try:
        child = child_by_devtoken(token)
    except HTTPException:
        await ws.close(code=4401)
        return
    await ws.accept()
    live[child["id"]] = ws
    try:
        # On connect, flush pending commands
        with closing(db()) as c:
            rows = c.execute(
                "SELECT id,type,payload FROM commands WHERE child_id=? AND status='pending'",
                (child["id"],),
            ).fetchall()
        for r in rows:
            await ws.send_text(json.dumps({"id": r["id"], "type": r["type"], "payload": json.loads(r["payload"])}))
        while True:
            # The child app may send results / heartbeats
            msg = await ws.receive_text()
            try:
                data = json.loads(msg)
                if "done" in data:
                    with closing(db()) as c:
                        c.execute("UPDATE commands SET status='done' WHERE id=?", (data["done"],))
                        c.commit()
            except Exception:
                pass
    except WebSocketDisconnect:
        pass
    finally:
        if live.get(child["id"]) is ws:
            live.pop(child["id"], None)


@app.get("/health")
def health():
    return {"ok": True, "service": "owly-backend"}


init_db()
