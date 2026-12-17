import asyncio
import os
import tempfile
from typing import Any, Callable, Dict, List, Optional, Tuple

import httpx
import pytest

if "DATABASE_URL" not in os.environ:
    _tmp = tempfile.NamedTemporaryFile(suffix=".db", delete=False)
    _tmp.close()
    os.environ["DATABASE_URL"] = f"sqlite:///{_tmp.name}"

from fastapi.testclient import TestClient

from app import barcode_proxy
from app.config import settings
from app.main import app

client = TestClient(app)


class FakeResponse:
    def __init__(self, status_code: int = 200, json_data: Any = None, text: str = ""):
        self.status_code = status_code
        self._json_data = json_data
        self.text = text

    def json(self) -> Any:
        if isinstance(self._json_data, Exception):
            raise self._json_data
        if self._json_data is not None:
            return self._json_data
        import json as _json

        return _json.loads(self.text)


class FakeAsyncClient:
    def __init__(self, handler: Callable[[str, str, Dict[str, Any]], Any], calls: List[Tuple[str, str, Dict[str, Any]]]):
        self._handler = handler
        self._calls = calls

    async def __aenter__(self) -> "FakeAsyncClient":
        return self

    async def __aexit__(self, exc_type, exc, tb) -> None:
        return None

    async def post(self, url: str, **kwargs: Any) -> Any:
        self._calls.append(("POST", url, kwargs))
        res = self._handler("POST", url, kwargs)
        if isinstance(res, BaseException):
            raise res
        return res

    async def get(self, url: str, **kwargs: Any) -> Any:
        self._calls.append(("GET", url, kwargs))
        res = self._handler("GET", url, kwargs)
        if isinstance(res, BaseException):
            raise res
        return res


@pytest.fixture(autouse=True)
def _reset_proxy_state(monkeypatch):
    barcode_proxy._TOKEN_CACHE.clear()
    monkeypatch.setattr(settings, "fatsecret_client_id", "")
    monkeypatch.setattr(settings, "fatsecret_client_secret", "")
    yield
    barcode_proxy._TOKEN_CACHE.clear()


def _install_mock_http(monkeypatch, handler: Callable[[str, str, Dict[str, Any]], Any]):
    calls: List[Tuple[str, str, Dict[str, Any]]] = []

    def _factory(*args, **kwargs):
        return FakeAsyncClient(handler, calls)

    monkeypatch.setattr(barcode_proxy.httpx, "AsyncClient", _factory)
    return calls


# ==================== 1. /status CONFIGURATION ====================


def test_fatsecret_status_unconfigured_vs_configured(monkeypatch):
    calls = _install_mock_http(
        monkeypatch,
        lambda method, url, kw: FakeResponse(
            200,
            {"access_token": "tok-live", "scope": "premier barcode localization", "expires_in": 3600},
        ),
    )

    # Unconfigured env vars and no headers -> configured: false, zero HTTP calls
    res_unconf = client.get("/api/v1/nutrition/fatsecret/status")
    assert res_unconf.status_code == 200
    body = res_unconf.json()
    assert body["configured"] is False
    assert body["connected"] is False
    assert body["barcode_scope"] is False
    assert len(calls) == 0

    # Also /search and /barcode return 503 when unconfigured
    assert client.get("/api/v1/nutrition/fatsecret/search", params={"q": "oats"}).status_code == 503
    assert client.get("/api/v1/nutrition/fatsecret/barcode/5000112637922").status_code == 503

    # Configured via settings -> configured: true, connected: true, barcode_scope: true
    monkeypatch.setattr(settings, "fatsecret_client_id", "env-client-id")
    monkeypatch.setattr(settings, "fatsecret_client_secret", "env-client-secret")
    res_conf = client.get("/api/v1/nutrition/fatsecret/status")
    assert res_conf.status_code == 200
    body_conf = res_conf.json()
    assert body_conf["configured"] is True
    assert body_conf["connected"] is True
    assert body_conf["barcode_scope"] is True
    assert body_conf["granted_scope"] == "premier barcode localization"
    # One call for the main token, plus one probe each for the "nlp" and "image-recognition" add-on scopes
    assert len(calls) == 3
    # ...all of which are cached, so asking again costs nothing
    assert client.get("/api/v1/nutrition/fatsecret/status").json()["connected"] is True
    assert len(calls) == 3


# ==================== 2. TOKEN CACHE ISOLATION ====================


def test_token_cache_isolates_by_client_secret(monkeypatch):
    def handler(method: str, url: str, kw: Dict[str, Any]):
        assert url == "https://oauth.fatsecret.com/connect/token"
        cid, secret = kw["auth"]
        if secret == "secret-alpha":
            return FakeResponse(200, {"access_token": "tok-alpha", "scope": "barcode", "expires_in": 3600})
        if secret == "secret-beta":
            return FakeResponse(200, {"access_token": "tok-beta", "scope": "barcode", "expires_in": 3600})
        return FakeResponse(401, {"error": "invalid_client"})

    calls = _install_mock_http(monkeypatch, handler)

    tok1 = asyncio.run(barcode_proxy._get_fatsecret_token("shared-cid", "secret-alpha"))
    assert tok1 == ("tok-alpha", "barcode")
    assert len(calls) == 1

    # Same client_id + same client_secret hits cache (no second HTTP call)
    tok1_cached = asyncio.run(barcode_proxy._get_fatsecret_token("shared-cid", "secret-alpha"))
    assert tok1_cached == ("tok-alpha", "barcode")
    assert len(calls) == 1

    # Same client_id + DIFFERENT client_secret MUST NOT reuse tok-alpha
    tok2 = asyncio.run(barcode_proxy._get_fatsecret_token("shared-cid", "secret-beta"))
    assert tok2 == ("tok-beta", "barcode")
    assert len(calls) == 2


# ==================== 3. OAUTH SCOPE FALLBACK ====================


def test_oauth_scope_fallback_succeeds_on_secondary_scope(monkeypatch):
    attempted_scopes: List[str] = []

    def handler(method: str, url: str, kw: Dict[str, Any]):
        scope = kw["data"]["scope"]
        attempted_scopes.append(scope)
        if scope in ("premier barcode localization", "premier barcode"):
            return FakeResponse(400, {"error": "invalid_scope"})
        if scope == "barcode":
            return FakeResponse(200, {"access_token": "tok-fallback-barcode", "scope": "barcode", "expires_in": 1800})
        return FakeResponse(400, {"error": "invalid_scope"})

    _install_mock_http(monkeypatch, handler)

    res = client.get(
        "/api/v1/nutrition/fatsecret/status",
        headers={"X-FatSecret-Client-Id": "cid", "X-FatSecret-Client-Secret": "sec"},
    )
    assert res.status_code == 200
    data = res.json()
    assert data["configured"] is True
    assert data["connected"] is True
    assert data["granted_scope"] == "barcode"
    assert data["barcode_scope"] is True
    # Main token falls back down the list; the two add-on scopes are then probed once each
    assert attempted_scopes[:3] == ["premier barcode localization", "premier barcode", "barcode"]
    assert sorted(attempted_scopes[3:]) == ["image-recognition", "nlp"]
    assert data["nlp_scope"] is False
    assert data["image_scope"] is False


# ==================== 4. UPSTREAM RESILIENCE (NO HTTP 500s) ====================


def test_upstream_timeout_http500_html_invalid_json_and_non_int_expires_in(monkeypatch):
    headers = {"X-FatSecret-Client-Id": "cid", "X-FatSecret-Client-Secret": "sec"}

    # Case A: httpx.TimeoutException everywhere -> never 500
    _install_mock_http(monkeypatch, lambda m, u, kw: httpx.ReadTimeout("upstream timed out"))
    st = client.get("/api/v1/nutrition/fatsecret/status", headers=headers)
    assert st.status_code == 200
    assert st.json()["connected"] is False
    sr = client.get("/api/v1/nutrition/fatsecret/search", params={"q": "chicken"}, headers=headers)
    assert sr.status_code == 200
    assert sr.json() == {"items": []}
    bc = client.get("/api/v1/nutrition/fatsecret/barcode/5000112637922", headers=headers)
    assert bc.status_code == 404

    # Case B: HTTP 500 with HTML body -> degrades cleanly
    barcode_proxy._TOKEN_CACHE.clear()
    _install_mock_http(
        monkeypatch,
        lambda m, u, kw: FakeResponse(500, text="<html><body>500 Bad Gateway</body></html>"),
    )
    assert client.get("/api/v1/nutrition/fatsecret/status", headers=headers).json()["connected"] is False
    assert client.get("/api/v1/nutrition/fatsecret/search", params={"q": "chicken"}, headers=headers).json() == {"items": []}
    assert client.get("/api/v1/nutrition/fatsecret/barcode/5000112637922", headers=headers).status_code == 404

    # Case C: HTTP 200 with invalid JSON body -> degrades cleanly (no 500)
    barcode_proxy._TOKEN_CACHE.clear()
    _install_mock_http(
        monkeypatch,
        lambda m, u, kw: FakeResponse(200, text="not-valid-json{{{"),
    )
    assert client.get("/api/v1/nutrition/fatsecret/status", headers=headers).json()["connected"] is False
    assert client.get("/api/v1/nutrition/fatsecret/barcode/5000112637922", headers=headers).status_code == 404

    # Case D: Non-integer expires_in in OAuth response + invalid JSON on search/barcode upstream
    barcode_proxy._TOKEN_CACHE.clear()

    def non_int_expires_handler(method: str, url: str, kw: Dict[str, Any]):
        if "oauth.fatsecret.com" in url:
            return FakeResponse(200, {"access_token": "tok-weird-exp", "scope": "barcode", "expires_in": "not-an-int"})
        # Upstream API returns HTTP 200 with malformed JSON
        return FakeResponse(200, text="<<<broken>>>")

    _install_mock_http(monkeypatch, non_int_expires_handler)
    st_ok = client.get("/api/v1/nutrition/fatsecret/status", headers=headers)
    assert st_ok.status_code == 200
    assert st_ok.json()["connected"] is True
    assert st_ok.json()["granted_scope"] == "barcode"

    # Search and barcode gracefully handle malformed 200 JSON from FatSecret without 500
    sr_bad = client.get("/api/v1/nutrition/fatsecret/search", params={"q": "oats"}, headers=headers)
    assert sr_bad.status_code == 200
    assert sr_bad.json() == {"items": []}
    bc_bad = client.get("/api/v1/nutrition/fatsecret/barcode/5000112637922", headers=headers)
    assert bc_bad.status_code == 404


# ==================== 5. BARCODE NORMALIZATION & REGION ====================


def test_barcode_normalization_upce_ascii_digits_and_region_fallback(monkeypatch):
    # Direct helper checks
    assert barcode_proxy._clean_ascii_digits("٥٠١٢٣٤٥٦") == ""
    assert barcode_proxy._clean_ascii_digits("５０１２") == ""
    assert barcode_proxy._clean_ascii_digits(" 0425-2614 ") == "04252614"

    # UPC-E expansion across all d6 branches
    assert barcode_proxy._expand_upce_to_upca("01234505") == "012000003455"
    assert barcode_proxy._expand_upce_to_upca("04252614") == "042100005264"
    assert barcode_proxy._expand_upce_to_upca("01234531") == "012300000451"
    assert barcode_proxy._expand_upce_to_upca("01234543") == "012340000053"
    assert barcode_proxy._expand_upce_to_upca("01234565") == "012345000065"
    assert barcode_proxy._expand_upce_to_upca("04252615") is None

    # Region normalization
    assert barcode_proxy.normalize_region("INVALID") == "GB"
    assert barcode_proxy.normalize_region("") == "GB"
    assert barcode_proxy.normalize_region("us") == "US"
    assert barcode_proxy.normalize_region(" gb ") == "GB"

    # End-to-end route test: 8-digit UPC-E expands to 13-digit GTIN-13 & invalid region falls back to GB
    seen_barcode_params: List[Dict[str, Any]] = []

    def handler(method: str, url: str, kw: Dict[str, Any]):
        if "oauth.fatsecret.com" in url:
            return FakeResponse(200, {"access_token": "tok-bc", "scope": "barcode", "expires_in": 3600})
        if "find-by-id/v2" in url:
            seen_barcode_params.append(dict(kw.get("params") or {}))
            return FakeResponse(
                200,
                {
                    "food": {
                        "food_id": "555",
                        "food_name": "Expanded UPC-E Cola",
                        "servings": {"serving": {"calories": "0"}},
                    }
                },
            )
        return FakeResponse(404)

    calls = _install_mock_http(monkeypatch, handler)
    headers = {"X-FatSecret-Client-Id": "cid", "X-FatSecret-Client-Secret": "sec"}

    res = client.get("/api/v1/nutrition/fatsecret/barcode/04252614", params={"region": "ZZ"}, headers=headers)
    assert res.status_code == 200
    assert res.json()["food"]["food_name"] == "Expanded UPC-E Cola"
    assert len(seen_barcode_params) == 1
    assert seen_barcode_params[0]["barcode"] == "0042100005264"
    assert seen_barcode_params[0]["region"] == "GB"

    # Non-ASCII Arabic-Indic digits are filtered to empty -> 404 without hitting upstream
    calls_before = len(calls)
    res_non_ascii = client.get("/api/v1/nutrition/fatsecret/barcode/٥٠١٢٣٤٥٦", headers=headers)
    assert res_non_ascii.status_code == 404
    assert len(calls) == calls_before


# ==================== 6. UPCITEMDB -> FATSECRET BRIDGE ====================


def test_upcitemdb_bridge_deduplicates_gtin13_vs_upca_and_accepts_matching_title(monkeypatch):
    # Direct candidate deduplication check
    assert barcode_proxy._build_upcitemdb_candidates("0049000042566", "0049000042566") == ["049000042566"]
    assert barcode_proxy._build_upcitemdb_candidates("049000042566", "049000042566") == ["049000042566"]

    upc_calls: List[str] = []

    def handler(method: str, url: str, kw: Dict[str, Any]):
        if "oauth.fatsecret.com" in url:
            # Grant basic scope only -> triggers UPCitemdb -> FatSecret bridge
            if kw["data"]["scope"] == "basic":
                return FakeResponse(200, {"access_token": "tok-basic", "scope": "basic", "expires_in": 3600})
            return FakeResponse(400, {"error": "invalid_scope"})
        if "api.upcitemdb.com" in url:
            upc_calls.append(kw["params"]["upc"])
            return FakeResponse(
                200,
                {
                    "items": [
                        {
                            "brand": "Optimum Nutrition",
                            "title": "Gold Standard 100% Whey Protein Double Rich Chocolate 908g",
                        }
                    ]
                },
            )
        if "foods/search/v1" in url:
            return FakeResponse(
                200,
                {
                    "foods": {
                        "food": [
                            {
                                "food_id": "111",
                                "brand_name": "OtherBrand",
                                "food_name": "Strawberry Cheesecake Slice",
                            },
                            {
                                "food_id": "222",
                                "brand_name": "Optimum Nutrition",
                                "food_name": "Gold Standard Whey Protein Chocolate",
                            },
                        ]
                    }
                },
            )
        if "rest/food/v4" in url:
            assert kw["params"]["food_id"] == "222"
            return FakeResponse(
                200,
                {
                    "food": {
                        "food_id": "222",
                        "food_name": "Gold Standard Whey Protein Chocolate",
                        "brand_name": "Optimum Nutrition",
                        "servings": {"serving": {"calories": "120", "protein": "24"}},
                    }
                },
            )
        return FakeResponse(404)

    _install_mock_http(monkeypatch, handler)
    headers = {"X-FatSecret-Client-Id": "cid", "X-FatSecret-Client-Secret": "sec"}

    res = client.get("/api/v1/nutrition/fatsecret/barcode/0049000042566", headers=headers)
    assert res.status_code == 200
    body = res.json()
    assert body["matched_via"] == "fatsecret_upc_bridge"
    assert body["food"]["food_id"] == "222"
    assert upc_calls == ["049000042566"]


def test_upcitemdb_bridge_dedup_on_miss_and_rejects_unrelated_fatsecret_candidate(monkeypatch):
    upc_calls: List[str] = []
    detail_calls: List[str] = []

    def handler(method: str, url: str, kw: Dict[str, Any]):
        if "oauth.fatsecret.com" in url:
            if kw["data"]["scope"] == "basic":
                return FakeResponse(200, {"access_token": "tok-basic", "scope": "basic", "expires_in": 3600})
            return FakeResponse(400, {"error": "invalid_scope"})
        if "api.upcitemdb.com" in url:
            upc_code = kw["params"]["upc"]
            upc_calls.append(upc_code)
            if upc_code == "049000042566":
                # Simulate UPCitemdb miss to confirm no duplicate 0-prefixed call is made
                return FakeResponse(200, {"items": []})
            return FakeResponse(
                200,
                {"items": [{"brand": "Coca-Cola", "title": "Coca-Cola Zero Sugar 330ml Can"}]},
            )
        if "foods/search/v1" in url:
            return FakeResponse(
                200,
                {
                    "foods": {
                        "food": [
                            {
                                "food_id": "999",
                                "brand_name": "Heinz",
                                "food_name": "Baked Beans in Tomato Sauce",
                            }
                        ]
                    }
                },
            )
        if "rest/food/v4" in url:
            detail_calls.append(kw["params"]["food_id"])
            return FakeResponse(200, {"food": {"food_id": kw["params"]["food_id"]}})
        return FakeResponse(404)

    _install_mock_http(monkeypatch, handler)
    headers = {"X-FatSecret-Client-Id": "cid", "X-FatSecret-Client-Secret": "sec"}

    # 1. Miss on 0-prefixed GTIN-13 calls UPCitemdb ONCE (with 12-digit UPC-A), never twice!
    res_miss = client.get("/api/v1/nutrition/fatsecret/barcode/0049000042566", headers=headers)
    assert res_miss.status_code == 404
    assert upc_calls == ["049000042566"]

    # 2. Completely unrelated FatSecret search candidate is rejected -> 404 and never fetches food/v4!
    res_unrel = client.get("/api/v1/nutrition/fatsecret/barcode/5449000131805", headers=headers)
    assert res_unrel.status_code == 404
    assert detail_calls == []


def test_fatsecret_search_route_fetches_v4_details(monkeypatch):
    def handler(method: str, url: str, kw: Dict[str, Any]):
        if "oauth.fatsecret.com" in url:
            return FakeResponse(200, {"access_token": "tok-search", "scope": "basic", "expires_in": 3600})
        if "foods/search/v1" in url:
            return FakeResponse(
                200,
                {
                    "foods": {
                        "food": [
                            {"food_id": "10", "food_name": "Chicken Breast"},
                            {"food_id": "20", "food_name": "Chicken Thigh"},
                        ]
                    }
                },
            )
        if "rest/food/v4" in url:
            fid = kw["params"]["food_id"]
            return FakeResponse(
                200,
                {"food": {"food_id": fid, "food_name": f"Food {fid}", "servings": {"serving": {"calories": "165"}}}},
            )
        return FakeResponse(404)

    _install_mock_http(monkeypatch, handler)
    res = client.get(
        "/api/v1/nutrition/fatsecret/search",
        params={"q": "chicken", "limit": 2},
        headers={"X-FatSecret-Client-Id": "cid", "X-FatSecret-Client-Secret": "sec"},
    )
    assert res.status_code == 200
    items = res.json()["items"]
    assert len(items) == 2
    assert {item["food"]["food_id"] for item in items} == {"10", "20"}
