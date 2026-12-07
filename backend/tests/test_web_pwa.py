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


def test_pwa_manifest_service_worker_icons_and_quotes():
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

    quotes = client.get("/data/quotes.json")
    assert quotes.status_code == 200
    assert len(quotes.json()) == 100


def test_clean_cooking_embedded_served_and_health_intact():
    cooking = client.get("/cooking/")
    assert cooking.status_code == 200
    assert "text/html" in cooking.headers.get("content-type", "")

    health = client.get("/health")
    assert health.status_code == 200
    assert health.json()["status"] == "ok"
