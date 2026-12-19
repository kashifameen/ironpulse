import datetime
import os
import tempfile
import uuid

_tmp = tempfile.NamedTemporaryFile(suffix=".db", delete=False)
_tmp.close()
os.environ.setdefault("DATABASE_URL", f"sqlite:///{_tmp.name}")

from fastapi.testclient import TestClient

from app import config
from app.config import settings
from app.main import app

client = TestClient(app)


def _register():
    tag = uuid.uuid4().hex[:8]
    res = client.post(
        "/api/v1/auth/register",
        json={"email": f"{tag}@example.com", "username": f"user{tag}", "password": "password123"},
    )
    assert res.status_code == 200, res.text
    return {"Authorization": f"Bearer {res.json()['access_token']}"}


def test_public_default_jwt_secret_is_replaced(tmp_path, monkeypatch):
    monkeypatch.setattr(settings, "jwt_secret", "dev-secret-change-in-production")
    monkeypatch.setattr(settings, "media_dir", str(tmp_path))
    config._ensure_private_jwt_secret()
    first = settings.jwt_secret
    assert first not in config._PUBLIC_DEFAULT_SECRETS
    assert len(first) >= 32
    # Persisted, so a restart keeps users signed in.
    monkeypatch.setattr(settings, "jwt_secret", "change_this_to_a_long_random_secret_key")
    config._ensure_private_jwt_secret()
    assert settings.jwt_secret == first


def test_explicit_jwt_secret_is_kept(tmp_path, monkeypatch):
    monkeypatch.setattr(settings, "jwt_secret", "an-operator-chosen-secret-value-123456")
    monkeypatch.setattr(settings, "media_dir", str(tmp_path))
    config._ensure_private_jwt_secret()
    assert settings.jwt_secret == "an-operator-chosen-secret-value-123456"


def test_workout_id_of_another_user_cannot_be_overwritten():
    alice, bob = _register(), _register()
    now = datetime.datetime.now(datetime.UTC).replace(tzinfo=None).isoformat()
    workout_id = str(uuid.uuid4())
    body = {"id": workout_id, "name": "Alice push", "started_at": now, "finished_at": now, "sets": []}
    assert client.post("/api/v1/workouts", headers=alice, json=body).status_code == 200

    hijack = client.post("/api/v1/workouts", headers=bob, json={**body, "name": "Bob was here"})
    assert hijack.status_code == 409

    # Re-saving your own workout still works (idempotent sync).
    again = client.post("/api/v1/workouts", headers=alice, json={**body, "name": "Alice push v2"})
    assert again.status_code == 200


def test_nutrition_id_clash_does_not_touch_other_users_entry():
    alice, bob = _register(), _register()
    entry = {"id": "shared-id-1", "date_str": "2026-12-10", "name": "Oats", "calories": 300}
    assert client.post("/api/v1/nutrition/logs/sync", headers=alice, json={"entries": [entry]}).status_code == 200
    res = client.post(
        "/api/v1/nutrition/logs/sync",
        headers=bob,
        json={"entries": [{**entry, "name": "Pizza", "calories": 900}]},
    )
    assert res.status_code == 200

    alice_logs = client.get("/api/v1/nutrition/logs?days=365", headers=alice).json()
    assert [(e["name"], e["calories"]) for e in alice_logs] == [("Oats", 300)]
    bob_logs = client.get("/api/v1/nutrition/logs?days=365", headers=bob).json()
    assert [(e["name"], e["calories"]) for e in bob_logs] == [("Pizza", 900)]


def test_fatsecret_proxy_needs_login_only_for_server_keys(monkeypatch):
    monkeypatch.setattr(settings, "fatsecret_client_id", "server-id")
    monkeypatch.setattr(settings, "fatsecret_client_secret", "server-secret")

    import app.barcode_proxy as bp

    seen = {}

    async def fake_search(q, client_id, client_secret, max_results):
        seen["creds"] = (client_id, client_secret)
        return []

    monkeypatch.setattr(bp, "search_fatsecret_foods", fake_search)

    anon = client.get("/api/v1/nutrition/fatsecret/search", params={"q": "oats"})
    assert anon.status_code == 401

    own = client.get(
        "/api/v1/nutrition/fatsecret/search",
        params={"q": "oats"},
        headers={"X-FatSecret-Client-Id": "mine", "X-FatSecret-Client-Secret": "mine-secret"},
    )
    assert own.status_code == 200
    assert seen["creds"] == ("mine", "mine-secret")

    signed_in = client.get("/api/v1/nutrition/fatsecret/search", params={"q": "oats"}, headers=_register())
    assert signed_in.status_code == 200
    assert seen["creds"] == ("server-id", "server-secret")

    bad_token = client.get(
        "/api/v1/nutrition/fatsecret/search",
        params={"q": "oats"},
        headers={"Authorization": "Bearer not-a-real-token"},
    )
    assert bad_token.status_code == 401


def test_workout_with_a_custom_exercise_is_saved_and_the_exercise_stays_private():
    alice, bob = _register(), _register()
    now = datetime.datetime.now(datetime.UTC).replace(tzinfo=None).isoformat()
    custom_id = f"custom_{uuid.uuid4().hex[:8]}"
    body = {
        "id": str(uuid.uuid4()), "name": "Push", "started_at": now, "finished_at": now,
        "sets": [
            {"exercise_id": custom_id, "exercise_name": "Hammer Strength Press", "set_number": 1, "weight": 60, "reps": 10},
            {"exercise_id": custom_id, "exercise_name": "Hammer Strength Press", "set_number": 2, "weight": 60, "reps": 9},
        ],
    }
    # The sets point at an exercise the server has never seen: on Postgres that used to fail the
    # whole workout on the foreign key. The server now adds it as Alice's custom exercise.
    res = client.post("/api/v1/workouts", headers=alice, json=body)
    assert res.status_code == 200, res.text
    assert len(res.json()["sets"]) == 2
    # Saving again (sync retries) reuses the row instead of failing on a duplicate id.
    assert client.post("/api/v1/workouts", headers=alice, json=body).status_code == 200

    def library(headers=None):
        return [e["id"] for e in client.get("/api/v1/exercises", params={"q": "Hammer Strength Press"}, headers=headers or {}).json()]

    assert custom_id in library(alice)
    assert custom_id not in library(bob)
    assert custom_id not in library()
    assert custom_id not in library({"Authorization": "Bearer not-a-token"})


def test_health_counts_only_the_shared_exercise_library():
    before = client.get("/health").json()["exercises_count"]
    alice = _register()
    now = datetime.datetime.now(datetime.UTC).replace(tzinfo=None).isoformat()
    body = {"name": "Arms", "started_at": now, "finished_at": now,
            "sets": [{"exercise_id": f"custom_{uuid.uuid4().hex[:8]}", "exercise_name": "Cable thing", "set_number": 1, "weight": 10, "reps": 12}]}
    assert client.post("/api/v1/workouts", headers=alice, json=body).status_code == 200
    assert client.get("/health").json()["exercises_count"] == before


def test_food_sync_updates_edits_and_removes_what_the_device_deleted():
    alice, bob = _register(), _register()

    def sync(headers, entries, replace=None):
        body = {"entries": entries}
        if replace:
            body["replace"] = replace
        res = client.post("/api/v1/nutrition/logs/sync", headers=headers, json=body)
        assert res.status_code == 200, res.text
        return res

    def logs(headers):
        return {e["external_id"]: e for e in client.get("/api/v1/nutrition/logs?days=365", headers=headers).json()}

    window = {"external_id_prefix": "phone:", "from_date": "2026-12-10", "to_date": "2026-12-12"}
    oats = {"external_id": "phone:a", "date_str": "2026-12-11", "meal_slot": "breakfast", "name": "Oats", "calories": 300, "protein_g": 10}
    chicken = {"external_id": "phone:b", "date_str": "2026-12-11", "meal_slot": "lunch", "name": "Chicken", "calories": 400, "protein_g": 50}
    old = {"external_id": "phone:c", "date_str": "2026-12-01", "name": "Outside the window", "calories": 100}
    imported = {"external_id": "mfp_x", "date_str": "2026-12-11", "name": "From MyFitnessPal", "calories": 500, "source": "myfitnesspal_csv"}
    sync(alice, [oats, chicken, old, imported])
    sync(bob, [{**oats, "name": "Bob's oats"}])

    # Oats edited (moved to dinner, doubled), chicken deleted on the phone
    sync(alice, [{**oats, "meal_slot": "dinner", "name": "Oats (big bowl)", "calories": 600}], replace=window)
    now = logs(alice)
    assert now["phone:a"]["meal_slot"] == "dinner"
    assert now["phone:a"]["name"] == "Oats (big bowl)"
    assert now["phone:a"]["calories"] == 600
    assert "phone:b" not in now, "deleted on the phone, so deleted here"
    assert "phone:c" in now, "outside the window: untouched"
    assert "mfp_x" in now, "other sources: untouched"
    assert "phone:a" in logs(bob), "another user's foods: untouched"

    # A too-short prefix would match everything: ignored
    sync(alice, [], replace={"external_id_prefix": "p", "from_date": "2026-12-01", "to_date": "2026-12-31"})
    assert "phone:a" in logs(alice)
