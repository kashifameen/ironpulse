from fastapi.testclient import TestClient
from app.main import app


client = TestClient(app)


def test_pwa_root_and_ios_meta_served():
    res = client.get("/")
    assert res.status_code == 200
    assert "text/html" in res.headers.get("content-type", "")
    assert "apple-mobile-web-app-capable" in res.text
    assert "/manifest.json" in res.text
    assert "/icons/apple-touch-icon.png" in res.text


def test_pwa_manifest_service_worker_and_icons():
    manifest = client.get("/manifest.json")
    assert manifest.status_code == 200
    body = manifest.json()
    assert body["short_name"] == "IronPulse"
    assert body["display"] == "standalone"
    assert any(i["src"] == "/icons/icon-192.png" for i in body["icons"])

    sw = client.get("/sw.js")
    assert sw.status_code == 200
    assert "ironpulse-pwa" in sw.text

    icon = client.get("/icons/apple-touch-icon.png")
    assert icon.status_code == 200
    assert icon.content[:4] == b"\x89PNG"


def test_clean_cooking_embedded_served_and_health_intact():
    cooking = client.get("/cooking/")
    assert cooking.status_code == 200
    assert "text/html" in cooking.headers.get("content-type", "")

    health = client.get("/health")
    assert health.status_code == 200
    assert health.json()["status"] == "ok"


def test_android_instructions_match_the_current_app():
    js = client.get("/js/app.js")
    assert js.status_code == 200
    # The old page told people to tap a button the app no longer has, on a version long gone.
    assert "v3.7.0+" not in js.text
    assert "Grant Permissions" not in js.text
    assert "Allow everything in Health Connect" in js.text


def test_website_logic_file_is_served_loaded_and_cached_for_offline():
    logic = client.get("/js/logic.js")
    assert logic.status_code == 200
    assert "IronPulseLogic" in logic.text

    # The page must load the logic before the app that uses it.
    html = client.get("/").text
    assert html.index("/js/logic.js") < html.index("/js/app.js")

    # Installed copies work offline only if the service worker keeps both files.
    sw = client.get("/sw.js").text
    assert "'/js/logic.js'" in sw and "'/js/app.js'" in sw

    app_js = client.get("/js/app.js").text
    assert "window.IronPulseLogic" in app_js

