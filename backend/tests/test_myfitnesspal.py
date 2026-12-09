from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def _auth_headers(username: str = "mfp_tester") -> dict:
    email = f"{username}@example.com"
    client.post(
        "/api/v1/auth/register",
        json={"email": email, "username": username, "password": "Password123!"},
    )
    res = client.post(
        "/api/v1/auth/login",
        json={"email": email, "password": "Password123!"},
    )
    assert res.status_code == 200, res.text
    token = res.json()["access_token"]
    return {"Authorization": f"Bearer {token}"}


def test_mfp_nutrition_csv_import_and_deduplication():
    headers = _auth_headers("mfp_nut_user")
    csv_text = (
        "Date,Meal,Calories,Fat (g),Saturated Fat,Polyunsaturated Fat,Monounsaturated Fat,Trans Fat,"
        "Cholesterol,Sodium (mg),Potassium,Carbohydrates (g),Fiber,Sugar,Protein (g),Note\n"
        "2026-12-09,Breakfast,520.5,14.2,3.1,0,0,0,210,480,0,48.0,6.5,8.0,45.5,\n"
        "2026-12-09,Lunch,710,22,5,0,0,0,120,690,0,62,9,5,64,\n"
        "2026-12-09,Snacks,0,0,0,0,0,0,0,0,0,0,0,0,0,\n"
    )
    r1 = client.post(
        "/api/v1/integrations/myfitnesspal/import-csv",
        headers=headers,
        json={"csv_text": csv_text, "filename": "Nutrition-Summary-2026.csv"},
    )
    assert r1.status_code == 200, r1.text
    body1 = r1.json()
    assert body1["detected_type"] == "nutrition"
    assert body1["nutrition_imported"] == 2
    assert body1["nutrition_skipped"] == 0
    assert len(body1["entries"]) == 2
    assert body1["entries"][0]["protein_g"] in (45.5, 64.0)

    # Re-importing the exact same CSV should deduplicate cleanly
    r2 = client.post(
        "/api/v1/integrations/myfitnesspal/import-csv",
        headers=headers,
        json={"csv_text": csv_text, "filename": "Nutrition-Summary-2026.csv"},
    )
    assert r2.status_code == 200
    body2 = r2.json()
    assert body2["nutrition_imported"] == 0
    assert body2["nutrition_skipped"] == 2

    # Verify GET /api/v1/nutrition/logs returns synced items
    logs = client.get("/api/v1/nutrition/logs?days=30", headers=headers)
    assert logs.status_code == 200
    assert len(logs.json()) == 2


def test_mfp_measurement_and_exercise_csv_import():
    headers = _auth_headers("mfp_meas_user")
    meas_csv = "Date,Weight\n2026-12-08,180.0\n2026-12-09,179.2\n"
    rm = client.post(
        "/api/v1/integrations/myfitnesspal/import-csv",
        headers=headers,
        json={"csv_text": meas_csv, "filename": "Measurement-Summary.csv", "weight_unit": "lb"},
    )
    assert rm.status_code == 200, rm.text
    bm = rm.json()
    assert bm["detected_type"] == "measurement"
    assert bm["measurements_imported"] == 2

    ex_csv = (
        "Date,Exercise,Type,Exercise Calories,Exercise Minutes,Sets,Reps Per Set,Kilograms,Note\n"
        "2026-12-09,Treadmill Run,Cardiovascular,350,30,,,,\n"
        "2026-12-09,Barbell Bench Press,Strength,180,25,4,8,80,\n"
    )
    re_res = client.post(
        "/api/v1/integrations/myfitnesspal/import-csv",
        headers=headers,
        json={"csv_text": ex_csv, "filename": "Exercise-Summary.csv"},
    )
    assert re_res.status_code == 200, re_res.text
    be = re_res.json()
    assert be["detected_type"] == "exercise"
    assert be["exercises_imported"] == 2


def test_apple_health_shortcut_token_and_webhook():
    headers = _auth_headers("ah_user")

    t1 = client.get("/api/v1/integrations/apple-health/token", headers=headers)
    assert t1.status_code == 200, t1.text
    tok = t1.json()["token"]
    assert tok.startswith("ip_ah_")
    assert f"token={tok}" in t1.json()["webhook_url"]

    # Reject missing/invalid token
    bad = client.post("/api/v1/integrations/apple-health/webhook", json={"calories": 2100})
    assert bad.status_code == 401

    # Valid webhook call with daily MFP totals + weight + steps
    ok = client.post(
        f"/api/v1/integrations/apple-health/webhook?token={tok}",
        json={
            "date": "2026-12-09",
            "calories": 2350,
            "protein_g": 185,
            "carbs_g": 220,
            "fat_g": 72,
            "weight_kg": 81.4,
            "steps": 9400,
            "active_calories": 580,
            "resting_heart_rate": 58,
        },
    )
    assert ok.status_code == 200, ok.text
    body = ok.json()
    assert body["status"] == "ok"
    assert body["nutrition_imported"] == 1
    assert body["weight_imported"] is True
    assert body["biometrics_updated"] is True

    # Rotate token invalidates old token
    t2 = client.post("/api/v1/integrations/apple-health/token/rotate", headers=headers)
    assert t2.status_code == 200
    assert t2.json()["token"] != tok
    old_try = client.post(f"/api/v1/integrations/apple-health/webhook?token={tok}", json={"calories": 500})
    assert old_try.status_code == 401
