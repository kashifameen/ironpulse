import datetime
import os
import tempfile

# Use isolated temp SQLite DB for tests
_tmp = tempfile.NamedTemporaryFile(suffix=".db", delete=False)
_tmp.close()
os.environ["DATABASE_URL"] = f"sqlite:///{_tmp.name}"

from fastapi.testclient import TestClient
from app.main import app
from scripts.seed_exercises import seed_exercises

seed_exercises()
client = TestClient(app)


def test_health_and_seeded_exercises():
    res = client.get("/health")
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "ok"
    assert body["exercises_count"] >= 800


def test_exercise_search_and_filter():
    res = client.get("/api/v1/exercises", params={"q": "Bench Press", "muscle": "chest"})
    assert res.status_code == 200
    items = res.json()
    assert len(items) > 0
    assert any("Bench Press" in item["name"] for item in items)
    assert len(items[0]["instructions"]) > 0
    assert len(items[0]["image_urls"]) > 0


def test_auth_plan_generation_and_workout_logging():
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
    assert plan["routines"][0]["day_of_week"] == "MON"
    assert len(plan["routines"][0]["exercises"]) >= 4

    # Log a workout
    first_ex = plan["routines"][0]["exercises"][0]
    now = datetime.datetime.utcnow().isoformat()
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
                    "rest_seconds": 90,
                    "is_pr": True,
                    "completed": True,
                }
            ],
        },
    )
    assert wk_res.status_code == 200
    wk = wk_res.json()
    assert wk["total_volume"] == 800.0

    # Check analytics
    summary = client.get("/api/v1/analytics/summary", headers=headers)
    assert summary.status_code == 200
    assert summary.json()["total_workouts"] == 1
    assert summary.json()["total_prs"] == 1
