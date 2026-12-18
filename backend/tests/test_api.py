import datetime
import os
import tempfile

_tmp = tempfile.NamedTemporaryFile(suffix=".db", delete=False)
_tmp.close()
os.environ["DATABASE_URL"] = f"sqlite:///{_tmp.name}"

from fastapi.testclient import TestClient
from app.main import app
from scripts.seed_exercises import seed_exercises

seed_exercises()
client = TestClient(app)


def test_health_and_seeded_datasets():
    res = client.get("/health")
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "ok"
    assert body["exercises_count"] >= 800
    assert body["programs_count"] >= 12
    # Same answer under the API prefix, which some clients ask for.
    assert client.get("/api/v1/health").json() == body


def test_database_connections_are_checked_before_use():
    from app.database import engine

    # Without this the first request after a database restart fails on a dead pooled connection.
    assert engine.pool._pre_ping is True


def test_community_programs_library():
    res = client.get("/api/v1/programs")
    assert res.status_code == 200
    programs = res.json()
    assert len(programs) >= 12
    assert any("PPL" in p["name"] for p in programs)
    assert any("Bro Split" in p["name"] for p in programs)
    assert any("StrongLifts" in p["name"] for p in programs)


def test_exercise_search_and_filter():
    res = client.get("/api/v1/exercises", params={"q": "Bench Press", "muscle": "chest"})
    assert res.status_code == 200
    items = res.json()
    assert len(items) > 0
    assert any("Bench Press" in item["name"] for item in items)
    assert len(items[0]["instructions"]) > 0
    assert len(items[0]["image_urls"]) > 0


def test_auth_plan_progression_measurements_and_sync():
    reg = client.post(
        "/api/v1/auth/register",
        json={"email": "lifter@example.com", "username": "IronLifter", "password": "password123"},
    )
    assert reg.status_code == 200
    token = reg.json()["access_token"]
    headers = {"Authorization": f"Bearer {token}"}

    # Generate 5-day Bro Split for muscle building
    plan_res = client.post(
        "/api/v1/plans/generate",
        headers=headers,
        json={
            "goal": "muscle_building",
            "split_type": "bro_split",
            "days_per_week": 5,
            "training_days": ["MON", "TUE", "WED", "THU", "FRI"],
            "experience_level": "intermediate",
            "equipment_profile": "full_gym",
        },
    )
    assert plan_res.status_code == 200
    plan = plan_res.json()
    assert plan["days_per_week"] == 5
    assert len(plan["routines"]) == 5
    assert len(plan["routines"][0]["exercises"]) >= 4

    # Log a workout hitting top of rep range (10 reps on 8-10)
    first_ex = plan["routines"][0]["exercises"][0]
    now = datetime.datetime.now(datetime.UTC).replace(tzinfo=None).isoformat()
    wk_res = client.post(
        "/api/v1/workouts",
        headers=headers,
        json={
            "routine_id": plan["routines"][0]["id"],
            "name": "Chest Day",
            "started_at": now,
            "finished_at": now,
            "duration_seconds": 3200,
            "avg_heart_rate": 132,
            "sets": [
                {
                    "exercise_id": first_ex["exercise_id"],
                    "exercise_name": first_ex["exercise_name"],
                    "set_number": 1,
                    "set_type": "normal",
                    "weight": 80.0,
                    "reps": 10,
                    "rpe": 8.0,
                    "rest_seconds": 90,
                    "is_pr": True,
                    "completed": True,
                },
                {
                    "exercise_id": first_ex["exercise_id"],
                    "exercise_name": first_ex["exercise_name"],
                    "set_number": 2,
                    "set_type": "normal",
                    "weight": 80.0,
                    "reps": 10,
                    "rpe": 8.5,
                    "rest_seconds": 90,
                    "is_pr": False,
                    "completed": True,
                },
            ],
        },
    )
    assert wk_res.status_code == 200
    assert wk_res.json()["total_volume"] == 1600.0

    # Check progressive overload recommendation (should bump weight +2.5 kg!)
    prog = client.get(
        f"/api/v1/exercises/{first_ex['exercise_id']}/progression",
        params={"target_reps": "8-10"},
        headers=headers,
    )
    assert prog.status_code == 200
    p_data = prog.json()
    assert p_data["recommended_weight"] == 82.5
    assert p_data["recommended_reps"] == 8
    assert "Level Up" in p_data["badge"]

    # Log body measurement
    m_res = client.post(
        "/api/v1/measurements",
        headers=headers,
        json={"body_weight": 81.2, "body_fat_pct": 15.5, "arms_cm": 39.0},
    )
    assert m_res.status_code == 200
    assert m_res.json()["body_weight"] == 81.2

    # Check analytics
    summary = client.get("/api/v1/analytics/summary", headers=headers)
    assert summary.status_code == 200
    assert summary.json()["total_workouts"] == 1
    assert summary.json()["total_prs"] == 1


def test_fitbit_air_mcp_client_and_native_mcp_server():
    import json
    import threading
    from http.server import BaseHTTPRequestHandler, HTTPServer

    # Spin up a realistic mock google-health-fitbit-mcp Streamable HTTP server
    class MockFitbitMcpHandler(BaseHTTPRequestHandler):
        def log_message(self, format, *args):
            pass

        def do_POST(self):
            length = int(self.headers.get("Content-Length", "0"))
            req = json.loads(self.rfile.read(length).decode("utf-8"))
            method = req.get("method")
            rpc_id = req.get("id")

            if method == "notifications/initialized":
                self.send_response(202)
                self.end_headers()
                return

            if method == "initialize":
                body = {
                    "jsonrpc": "2.0",
                    "id": rpc_id,
                    "result": {
                        "protocolVersion": "2025-03-26",
                        "serverInfo": {"name": "google-health-fitbit-mcp", "version": "1.0.0"},
                    },
                }
            elif method == "tools/list":
                body = {
                    "jsonrpc": "2.0",
                    "id": rpc_id,
                    "result": {
                        "tools": [
                            {"name": "google_health_connection_status"},
                            {"name": "google_health_list_paired_devices"},
                            {"name": "google_health_daily_summary"},
                        ]
                    },
                }
            elif method == "tools/call":
                tname = req["params"]["name"]
                if tname == "google_health_list_paired_devices":
                    content = {"devices": [{"displayName": "Fitbit Air", "type": "TRACKER"}]}
                elif tname == "google_health_daily_summary":
                    content = {
                        "steps": 10420,
                        "active_zone_minutes": 48,
                        "total_calories": 2650,
                        "resting_heart_rate": 56,
                        "hrv_ms": 68.5,
                        "sleep_hours": 7.75,
                        "sleep_score": 86,
                        "spo2_pct": 98.2,
                        "weightGrams": 80800,
                    }
                else:
                    content = {"connected": True, "provider": "google-health-v4"}
                body = {
                    "jsonrpc": "2.0",
                    "id": rpc_id,
                    "result": {"content": [{"type": "text", "text": json.dumps(content)}]},
                }
            else:
                body = {"jsonrpc": "2.0", "id": rpc_id, "result": {}}

            encoded = json.dumps(body).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Mcp-Session-Id", "test-session-1")
            self.send_header("Content-Length", str(len(encoded)))
            self.end_headers()
            self.wfile.write(encoded)

    server = HTTPServer(("127.0.0.1", 0), MockFitbitMcpHandler)
    port = server.server_address[1]
    t = threading.Thread(target=server.serve_forever, daemon=True)
    t.start()

    try:
        reg = client.post(
            "/api/v1/auth/register",
            json={"email": "fitbit@example.com", "username": "FitbitLifter", "password": "password123"},
        )
        assert reg.status_code == 200
        headers = {"Authorization": f"Bearer {reg.json()['access_token']}"}
        mcp_url = f"http://127.0.0.1:{port}/mcp"

        # 1. Save & Test Fitbit Air MCP connection
        put_res = client.put(
            "/api/v1/integrations/fitbit-mcp",
            headers=headers,
            json={"mcp_server_url": mcp_url, "enabled": True},
        )
        assert put_res.status_code == 200

        test_res = client.post("/api/v1/integrations/fitbit-mcp/test", headers=headers)
        assert test_res.status_code == 200
        test_data = test_res.json()
        assert test_data["connected"] is True
        assert test_data["paired_device"] == "Fitbit Air"
        assert test_data["tools_count"] == 3

        # 2. Sync Fitbit Air daily metrics via MCP
        sync_res = client.post("/api/v1/integrations/fitbit-mcp/sync", headers=headers)
        assert sync_res.status_code == 200
        m = sync_res.json()
        assert m["device_name"] == "Fitbit Air"
        assert m["steps"] == 10420
        assert m["resting_heart_rate"] == 56
        assert m["hrv_ms"] == 68.5
        assert m["sleep_hours"] == 7.75
        assert m["weight_kg"] == 80.8
        assert m["readiness_score"] >= 80

        # Confirm Fitbit weight auto-imported into Body Tracker!
        bm_res = client.get("/api/v1/measurements", headers=headers)
        assert bm_res.status_code == 200
        assert any(abs((row["body_weight"] or 0) - 80.8) < 0.05 for row in bm_res.json())

        # 3. Query IronPulse's OWN native MCP Server endpoint (/mcp)
        init_mcp = client.post(
            "/mcp",
            headers=headers,
            json={"jsonrpc": "2.0", "id": 1, "method": "initialize", "params": {}},
        )
        assert init_mcp.status_code == 200
        assert init_mcp.json()["result"]["serverInfo"]["name"] == "IronPulse MCP Server"

        call_mcp = client.post(
            "/mcp",
            headers=headers,
            json={
                "jsonrpc": "2.0",
                "id": 2,
                "method": "tools/call",
                "params": {"name": "ironpulse_get_fitbit_air_status", "arguments": {}},
            },
        )
        assert call_mcp.status_code == 200
        structured = call_mcp.json()["result"]["structuredContent"]
        assert structured["latest_metrics"]["steps"] == 10420
        assert structured["latest_metrics"]["device_name"] == "Fitbit Air"
    finally:
        server.shutdown()

