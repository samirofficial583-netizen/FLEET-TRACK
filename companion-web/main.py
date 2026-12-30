"""
FleetTrack Companion Web Server (FastAPI + SQLite)
Windows Run Command:
    pip install fastapi uvicorn python-multipart
    python -m uvicorn main:app --host 0.0.0.0 --port 8000

Endpoints:
    GET  /                       -> Admin Live Map Dashboard (index.html)
    GET  /driver/{driver_id}     -> Mobile Driver Page with Mark Delivered + browser GPS
    GET  /api/traccar            -> OsmAnd query params (?id=...&lat=...&lon=...&speed=...&batt=...)
    POST /api/traccar            -> POST form data OR modern Traccar Client JSON payload
    GET  /api/drivers            -> List all drivers + active delivery telemetry
    POST /api/drivers            -> Add a new driver / vehicle
    GET  /api/deliveries         -> Recent delivery log
    POST /api/deliveries         -> Assign a delivery to a driver
    POST /api/drivers/{id}/deliver -> Mark active delivery as Delivered
"""

import html
import re
import sqlite3
from datetime import datetime, timezone
from pathlib import Path
from typing import Optional

from fastapi import FastAPI, HTTPException, Request
from fastapi.responses import FileResponse, HTMLResponse, JSONResponse
from pydantic import BaseModel, Field

BASE_DIR = Path(__file__).resolve().parent
DB_PATH = BASE_DIR / "tracker.db"
INDEX_HTML = BASE_DIR / "index.html"
ID_REGEX = re.compile(r"^[a-zA-Z0-9_-]{1,40}$")

app = FastAPI(title="FleetTrack Ahmedabad Live Tracker")


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M:%S UTC")


def sanitize_id(raw: str) -> str:
    cleaned = re.sub(r"[^a-zA-Z0-9_-]+", "_", (raw or "").strip().lower()).strip("_")
    return cleaned[:40]


def get_conn() -> sqlite3.Connection:
    conn = sqlite3.connect(DB_PATH)
    conn.row_factory = sqlite3.Row
    return conn


def init_db() -> None:
    with get_conn() as conn:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS drivers (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                vehicle_type TEXT NOT NULL DEFAULT 'other',
                latitude REAL NOT NULL DEFAULT 23.0225,
                longitude REAL NOT NULL DEFAULT 72.5714,
                speed_kmh REAL NOT NULL DEFAULT 0.0,
                battery_pct INTEGER NOT NULL DEFAULT 100,
                last_ping TEXT,
                active_delivery_id INTEGER,
                party_name TEXT DEFAULT '',
                area TEXT DEFAULT '',
                challan_no TEXT DEFAULT '',
                delivery_status TEXT DEFAULT 'idle'
            )
            """
        )
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS deliveries (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                driver_id TEXT NOT NULL,
                driver_name TEXT NOT NULL,
                party_name TEXT NOT NULL,
                area TEXT NOT NULL,
                challan_no TEXT NOT NULL,
                status TEXT NOT NULL DEFAULT 'pending',
                assigned_at TEXT NOT NULL,
                delivered_at TEXT,
                FOREIGN KEY (driver_id) REFERENCES drivers (id)
            )
            """
        )
        # Pre-populate Manoj (Auto) and Aaryan (Two-Wheeler) in Ahmedabad
        conn.execute(
            """
            INSERT OR IGNORE INTO drivers (id, name, vehicle_type, latitude, longitude)
            VALUES (?, ?, ?, ?, ?)
            """,
            ("manoj", "Manoj", "auto", 23.0365, 72.5611),
        )
        conn.execute(
            """
            INSERT OR IGNORE INTO drivers (id, name, vehicle_type, latitude, longitude)
            VALUES (?, ?, ?, ?, ?)
            """,
            ("aaryan", "Aaryan", "two_wheeler", 23.0258, 72.5074),
        )
        conn.commit()


@app.on_event("startup")
def on_startup() -> None:
    init_db()


def save_ping(
    driver_id: str,
    lat: float,
    lon: float,
    speed_kmh: float,
    battery_pct: int,
) -> dict:
    clean_id = sanitize_id(driver_id)
    if not clean_id or not ID_REGEX.match(clean_id):
        raise HTTPException(status_code=400, detail="Invalid device id")
    if not (-90.0 <= lat <= 90.0 and -180.0 <= lon <= 180.0):
        raise HTTPException(status_code=400, detail="Coordinates out of bounds")

    speed_clamped = round(max(0.0, min(300.0, float(speed_kmh))), 1)
    batt_clamped = max(0, min(100, int(round(battery_pct))))
    now_str = utc_now_iso()

    with get_conn() as conn:
        existing = conn.execute("SELECT id FROM drivers WHERE id = ?", (clean_id,)).fetchone()
        if not existing:
            conn.execute(
                """
                INSERT INTO drivers (id, name, vehicle_type, latitude, longitude, speed_kmh, battery_pct, last_ping)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (clean_id, clean_id.replace("_", " ").title(), "other", lat, lon, speed_clamped, batt_clamped, now_str),
            )
        else:
            conn.execute(
                """
                UPDATE drivers
                SET latitude = ?, longitude = ?, speed_kmh = ?, battery_pct = ?, last_ping = ?
                WHERE id = ?
                """,
                (lat, lon, speed_clamped, batt_clamped, now_str, clean_id),
            )
        conn.commit()

    return {
        "ok": True,
        "id": clean_id,
        "latitude": lat,
        "longitude": lon,
        "speed_kmh": speed_clamped,
        "battery_pct": batt_clamped,
        "last_ping": now_str,
    }


def parse_osmand_mapping(params: dict) -> tuple[str, float, float, float, int]:
    raw_id = str(params.get("id") or params.get("device_id") or "").strip()
    if not raw_id:
        raise HTTPException(status_code=400, detail="Missing 'id' parameter")
    try:
        lat = float(params.get("lat") or params.get("latitude"))
        lon = float(params.get("lon") or params.get("longitude"))
    except (TypeError, ValueError):
        raise HTTPException(status_code=400, detail="Missing or invalid lat/lon")

    raw_speed = params.get("speed")
    try:
        speed_knots = max(0.0, float(raw_speed)) if raw_speed is not None else 0.0
    except (TypeError, ValueError):
        speed_knots = 0.0
    speed_kmh = speed_knots * 1.852  # OsmAnd sends speed in knots

    raw_batt = params.get("batt") or params.get("battery")
    try:
        batt = int(round(float(raw_batt))) if raw_batt is not None else 100
    except (TypeError, ValueError):
        batt = 100

    return raw_id, lat, lon, speed_kmh, batt


def parse_traccar_json(payload: dict) -> tuple[str, float, float, float, int]:
    raw_id = str(payload.get("device_id") or payload.get("id") or "").strip()
    if not raw_id:
        raise HTTPException(status_code=400, detail="Missing device_id")

    location = payload.get("location") if isinstance(payload.get("location"), dict) else payload
    coords = location.get("coords") if isinstance(location.get("coords"), dict) else location

    try:
        lat = float(coords.get("latitude", coords.get("lat")))
        lon = float(coords.get("longitude", coords.get("lon")))
    except (TypeError, ValueError):
        raise HTTPException(status_code=400, detail="Missing or invalid coords latitude/longitude")

    raw_speed = coords.get("speed", 0.0)
    try:
        speed_ms = max(0.0, float(raw_speed))
    except (TypeError, ValueError):
        speed_ms = 0.0
    speed_kmh = speed_ms * 3.6  # Modern Traccar JSON sends m/s

    battery_obj = location.get("battery")
    if isinstance(battery_obj, dict) and "level" in battery_obj:
        try:
            lvl = float(battery_obj["level"])
            batt = int(round(lvl * 100)) if lvl <= 1.0 else int(round(lvl))
        except (TypeError, ValueError):
            batt = 100
    else:
        raw_batt = location.get("batt", payload.get("batt", 100))
        try:
            batt = int(round(float(raw_batt)))
        except (TypeError, ValueError):
            batt = 100

    return raw_id, lat, lon, speed_kmh, batt


@app.get("/api/traccar")
async def traccar_get(request: Request):
    params = dict(request.query_params)
    raw_id, lat, lon, speed_kmh, batt = parse_osmand_mapping(params)
    return JSONResponse(save_ping(raw_id, lat, lon, speed_kmh, batt))


@app.post("/api/traccar")
async def traccar_post(request: Request):
    content_type = (request.headers.get("content-type") or "").lower()
    if "application/json" in content_type:
        payload = await request.json()
        raw_id, lat, lon, speed_kmh, batt = parse_traccar_json(payload)
    elif "application/x-www-form-urlencoded" in content_type or "multipart/form-data" in content_type:
        form = await request.form()
        raw_id, lat, lon, speed_kmh, batt = parse_osmand_mapping(dict(form))
    elif request.query_params:
        raw_id, lat, lon, speed_kmh, batt = parse_osmand_mapping(dict(request.query_params))
    else:
        body = (await request.body()).decode("utf-8", errors="ignore").strip()
        if body.startswith("{"):
            import json
            raw_id, lat, lon, speed_kmh, batt = parse_traccar_json(json.loads(body))
        else:
            from urllib.parse import parse_qsl
            raw_id, lat, lon, speed_kmh, batt = parse_osmand_mapping(dict(parse_qsl(body)))

    return JSONResponse(save_ping(raw_id, lat, lon, speed_kmh, batt))


class CreateDriverRequest(BaseModel):
    name: str = Field(..., min_length=1, max_length=60)
    id: Optional[str] = Field(None, max_length=40)
    vehicle_type: str = Field("two_wheeler", pattern="^(auto|two_wheeler|van|other)$")


class AssignDeliveryRequest(BaseModel):
    driver_id: str = Field(..., min_length=1, max_length=40)
    party_name: str = Field(..., min_length=1, max_length=100)
    area: str = Field(..., min_length=1, max_length=100)
    challan_no: str = Field(..., min_length=1, max_length=40)


@app.get("/api/drivers")
def list_drivers():
    with get_conn() as conn:
        rows = conn.execute("SELECT * FROM drivers ORDER BY name ASC").fetchall()
        return [dict(r) for r in rows]


@app.post("/api/drivers")
def create_driver(req: CreateDriverRequest):
    driver_id = sanitize_id(req.id or req.name)
    if not driver_id:
        raise HTTPException(status_code=400, detail="Invalid driver id")
    with get_conn() as conn:
        existing = conn.execute("SELECT id FROM drivers WHERE id = ?", (driver_id,)).fetchone()
        if existing:
            raise HTTPException(status_code=409, detail="Driver ID already exists")
        conn.execute(
            """
            INSERT INTO drivers (id, name, vehicle_type, latitude, longitude)
            VALUES (?, ?, ?, 23.0225, 72.5714)
            """,
            (driver_id, req.name.strip(), req.vehicle_type),
        )
        conn.commit()
        row = conn.execute("SELECT * FROM drivers WHERE id = ?", (driver_id,)).fetchone()
        return dict(row)


@app.get("/api/deliveries")
def list_deliveries():
    with get_conn() as conn:
        rows = conn.execute("SELECT * FROM deliveries ORDER BY id DESC LIMIT 50").fetchall()
        return [dict(r) for r in rows]


@app.post("/api/deliveries")
def assign_delivery(req: AssignDeliveryRequest):
    clean_id = sanitize_id(req.driver_id)
    now_str = utc_now_iso()
    with get_conn() as conn:
        driver = conn.execute("SELECT * FROM drivers WHERE id = ?", (clean_id,)).fetchone()
        if not driver:
            raise HTTPException(status_code=404, detail="Driver not found")
        cur = conn.execute(
            """
            INSERT INTO deliveries (driver_id, driver_name, party_name, area, challan_no, status, assigned_at)
            VALUES (?, ?, ?, ?, ?, 'pending', ?)
            """,
            (clean_id, driver["name"], req.party_name.strip(), req.area.strip(), req.challan_no.strip(), now_str),
        )
        delivery_id = cur.lastrowid
        conn.execute(
            """
            UPDATE drivers
            SET active_delivery_id = ?, party_name = ?, area = ?, challan_no = ?, delivery_status = 'pending'
            WHERE id = ?
            """,
            (delivery_id, req.party_name.strip(), req.area.strip(), req.challan_no.strip(), clean_id),
        )
        conn.commit()
    return {"ok": True, "delivery_id": delivery_id}


@app.post("/api/drivers/{driver_id}/deliver")
def mark_delivered(driver_id: str):
    clean_id = sanitize_id(driver_id)
    now_str = utc_now_iso()
    with get_conn() as conn:
        driver = conn.execute("SELECT * FROM drivers WHERE id = ?", (clean_id,)).fetchone()
        if not driver:
            raise HTTPException(status_code=404, detail="Driver not found")
        if driver["active_delivery_id"]:
            conn.execute(
                """
                UPDATE deliveries SET status = 'delivered', delivered_at = ?
                WHERE id = ?
                """,
                (now_str, driver["active_delivery_id"]),
            )
        conn.execute(
            "UPDATE drivers SET delivery_status = 'delivered' WHERE id = ?",
            (clean_id,),
        )
        conn.commit()
    return {"ok": True, "driver_id": clean_id, "status": "delivered", "delivered_at": now_str}


@app.get("/", response_class=FileResponse)
def admin_dashboard():
    return FileResponse(INDEX_HTML)


@app.get("/driver/{driver_id}", response_class=HTMLResponse)
def driver_mobile_page(driver_id: str):
    clean_id = sanitize_id(driver_id)
    with get_conn() as conn:
        driver = conn.execute("SELECT * FROM drivers WHERE id = ?", (clean_id,)).fetchone()
    if not driver:
        raise HTTPException(status_code=404, detail="Driver not found")

    name_esc = html.escape(driver["name"])
    party_esc = html.escape(driver["party_name"] or "No active delivery yet")
    area_esc = html.escape(driver["area"] or "—")
    challan_esc = html.escape(driver["challan_no"] or "—")
    status = driver["delivery_status"] or "idle"
    status_label = "Delivered" if status == "delivered" else ("Pending Delivery" if status == "pending" else "Idle")
    status_color = "#16a34a" if status == "delivered" else ("#d97706" if status == "pending" else "#64748b")
    btn_disabled = "disabled" if status != "pending" else ""

    page = f"""<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>{name_esc} — FleetTrack Driver</title>
  <style>
    * {{ box-sizing: border-box; font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", sans-serif; }}
    body {{ margin: 0; padding: 18px; background: #f8fafc; color: #0f172a; }}
    .wrap {{ max-width: 460px; margin: 0 auto; }}
    .header {{ display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }}
    .title {{ font-size: 24px; font-weight: 800; color: #0f3d5e; margin: 0; }}
    .pill {{ padding: 5px 12px; border-radius: 999px; color: #fff; font-size: 12px; font-weight: 700; background: {status_color}; }}
    .card {{ background: #fff; border: 1px solid #e2e8f0; border-radius: 18px; padding: 18px; box-shadow: 0 4px 16px rgba(15,23,42,0.06); margin-bottom: 14px; }}
    .lbl {{ font-size: 11px; color: #64748b; text-transform: uppercase; letter-spacing: 0.5px; margin-bottom: 2px; }}
    .val {{ font-size: 22px; font-weight: 800; margin-bottom: 14px; color: #0f172a; }}
    .btn-deliver {{ width: 100%; border: none; border-radius: 16px; padding: 20px; background: #16a34a; color: #fff; font-size: 21px; font-weight: 800; cursor: pointer; }}
    .btn-deliver:disabled {{ background: #94a3b8; cursor: not-allowed; }}
    .btn-gps {{ width: 100%; border: 1px solid #0284c7; border-radius: 14px; padding: 14px; background: #e0f2fe; color: #0f3d5e; font-size: 15px; font-weight: 700; cursor: pointer; }}
    .msg {{ font-size: 13px; color: #334155; text-align: center; margin-top: 10px; }}
  </style>
</head>
<body>
  <div class="wrap">
    <div class="header">
      <h1 class="title">{name_esc}</h1>
      <span id="statusPill" class="pill">{status_label}</span>
    </div>
    <div class="card">
      <div class="lbl">Party Name</div>
      <div id="party" class="val">{party_esc}</div>
      <div class="lbl">Area</div>
      <div id="area" class="val">{area_esc}</div>
      <div class="lbl">Challan / Bill No.</div>
      <div id="challan" class="val">{challan_esc}</div>
      <button id="deliverBtn" class="btn-deliver" {btn_disabled} onclick="markDelivered()">✓ Mark Delivered</button>
      <div id="deliverMsg" class="msg"></div>
    </div>
    <div class="card">
      <button id="gpsBtn" class="btn-gps" onclick="toggleGps()">Start Mobile Browser GPS Sharing</button>
      <div id="gpsMsg" class="msg">Shares your live mobile location every few seconds.</div>
    </div>
  </div>
  <script>
    const driverId = "{clean_id}";
    let watchId = null;

    async function markDelivered() {{
      const btn = document.getElementById("deliverBtn");
      btn.disabled = true;
      const res = await fetch("/api/drivers/" + driverId + "/deliver", {{ method: "POST" }});
      if (res.ok) {{
        const pill = document.getElementById("statusPill");
        pill.textContent = "Delivered";
        pill.style.background = "#16a34a";
        document.getElementById("deliverMsg").textContent = "Updated! Admin map notified in real time.";
      }} else {{
        btn.disabled = false;
        document.getElementById("deliverMsg").textContent = "Error updating status.";
      }}
    }}

    function toggleGps() {{
      const btn = document.getElementById("gpsBtn");
      const msg = document.getElementById("gpsMsg");
      if (watchId !== null) {{
        navigator.geolocation.clearWatch(watchId);
        watchId = null;
        btn.textContent = "Start Mobile Browser GPS Sharing";
        msg.textContent = "GPS sharing stopped.";
        return;
      }}
      if (!navigator.geolocation) {{
        msg.textContent = "Geolocation not supported on this browser.";
        return;
      }}
      btn.textContent = "Stop GPS Sharing";
      watchId = navigator.geolocation.watchPosition(
        async (pos) => {{
          const lat = pos.coords.latitude;
          const lon = pos.coords.longitude;
          const speedKnots = pos.coords.speed ? (pos.coords.speed * 1.94384) : 0;
          await fetch(`/api/traccar?id=${{encodeURIComponent(driverId)}}&lat=${{lat}}&lon=${{lon}}&speed=${{speedKnots.toFixed(2)}}&batt=100`);
          msg.textContent = `Live ping sent (${{lat.toFixed(5)}}, ${{lon.toFixed(5)}})`;
        }},
        (err) => {{ msg.textContent = "GPS error: " + err.message; }},
        {{ enableHighAccuracy: true, maximumAge: 3000, timeout: 10000 }}
      );
    }}

    setInterval(async () => {{
      const res = await fetch("/api/drivers");
      if (!res.ok) return;
      const list = await res.json();
      const me = list.find(d => d.id === driverId);
      if (!me) return;
      document.getElementById("party").textContent = me.party_name || "No active delivery yet";
      document.getElementById("area").textContent = me.area || "—";
      document.getElementById("challan").textContent = me.challan_no || "—";
      const pill = document.getElementById("statusPill");
      const btn = document.getElementById("deliverBtn");
      if (me.delivery_status === "pending") {{
        pill.textContent = "Pending Delivery"; pill.style.background = "#d97706"; btn.disabled = false;
      }} else if (me.delivery_status === "delivered") {{
        pill.textContent = "Delivered"; pill.style.background = "#16a34a"; btn.disabled = true;
      }} else {{
        pill.textContent = "Idle"; pill.style.background = "#64748b"; btn.disabled = true;
      }}
    }}, 5000);
  </script>
</body>
</html>"""
    return HTMLResponse(page)
