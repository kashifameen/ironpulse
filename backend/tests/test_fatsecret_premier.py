import asyncio
import os
import tempfile
import uuid
from typing import Any, Callable, Dict, List, Tuple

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

OWN_KEYS = {"X-FatSecret-Client-Id": "cid", "X-FatSecret-Client-Secret": "sec"}
TOKEN_URL = "https://oauth.fatsecret.com/connect/token"
SEARCH_V3_URL = "https://platform.fatsecret.com/rest/foods/search/v3"
AUTOCOMPLETE_URL = "https://platform.fatsecret.com/rest/food/autocomplete/v2"
NLP_URL = "https://platform.fatsecret.com/rest/natural-language-processing/v1"
IMAGE_URL = "https://platform.fatsecret.com/rest/image-recognition/v2"

# A tiny but valid base64 payload (the bytes do not need to be a real image: FatSecret is mocked)
TINY_IMAGE_B64 = "aGVsbG8gd29ybGQ="


class FakeResponse:
    def __init__(self, status_code: int = 200, json_data: Any = None, text: str = ""):
        self.status_code = status_code
        self._json_data = json_data
        self.text = text

    def json(self) -> Any:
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


def _oauth(kw: Dict[str, Any], main_scope: str = "barcode premier", addons: Tuple[str, ...] = ()) -> FakeResponse:
    """FatSecret's token endpoint: the main scope ladder, plus whichever add-on scopes the plan has."""
    requested = kw["data"]["scope"]
    if requested in barcode_proxy.ADDON_SCOPES:
        if requested in addons:
            return FakeResponse(200, {"access_token": f"tok-{requested}", "scope": requested, "expires_in": 3600})
        return FakeResponse(400, {"error": "invalid_scope"})
    if set(requested.split()) <= set(main_scope.split()):
        return FakeResponse(200, {"access_token": "tok-main", "scope": main_scope, "expires_in": 3600})
    return FakeResponse(400, {"error": "invalid_scope"})


def _register() -> Dict[str, str]:
    tag = uuid.uuid4().hex[:8]
    res = client.post(
        "/api/v1/auth/register",
        json={"email": f"{tag}@example.com", "username": f"user{tag}", "password": "password123"},
    )
    assert res.status_code == 200, res.text
    return {"Authorization": f"Bearer {res.json()['access_token']}"}


def _urls(calls: List[Tuple[str, str, Dict[str, Any]]]) -> List[str]:
    return [url for _, url, _ in calls]


V3_FOODS = [
    {
        "food_id": "4881",
        "food_name": "Porridge Oats",
        "brand_name": "Quaker",
        "food_type": "Brand",
        "servings": {
            "serving": [
                {"serving_id": "1", "serving_description": "40 g", "calories": "150", "is_default": "1"},
                {"serving_id": "2", "serving_description": "100 g", "calories": "374"},
            ]
        },
    },
    {
        "food_id": "38821",
        "food_name": "Oatmeal",
        "food_type": "Generic",
        "servings": {"serving": [{"serving_id": "9", "serving_description": "1 cup", "calories": "166"}]},
    },
]


# ==================== 1. SEARCH ====================


def test_search_uses_v3_with_premier_scope_and_keeps_food_envelope(monkeypatch):
    def handler(method: str, url: str, kw: Dict[str, Any]):
        if url == TOKEN_URL:
            return _oauth(kw)
        if url == SEARCH_V3_URL:
            return FakeResponse(200, {"foods_search": {"max_results": "20", "results": {"food": V3_FOODS}}})
        raise AssertionError(f"unexpected upstream call: {method} {url}")

    calls = _install_mock_http(monkeypatch, handler)
    res = client.get(
        "/api/v1/nutrition/fatsecret/search",
        params={"q": "oats", "limit": 20, "region": "gb"},
        headers=OWN_KEYS,
    )
    assert res.status_code == 200
    items = res.json()["items"]
    # Same envelope as the old food/v4 path, so app versions already installed keep parsing it
    assert [set(item.keys()) for item in items] == [{"food"}, {"food"}]
    assert items[0]["food"]["food_id"] == "4881"
    assert items[0]["food"]["brand_name"] == "Quaker"
    assert len(items[0]["food"]["servings"]["serving"]) == 2
    assert items[1]["food"]["food_name"] == "Oatmeal"

    v3_calls = [kw for _, url, kw in calls if url == SEARCH_V3_URL]
    assert len(v3_calls) == 1
    assert v3_calls[0]["params"] == {
        "search_expression": "oats",
        "max_results": "20",
        "format": "json",
        "flag_default_serving": "true",
        "region": "GB",
        "language": "en",
    }
    assert v3_calls[0]["headers"] == {"Authorization": "Bearer tok-main"}
    # No v1 search and no per-food detail calls
    assert not any("foods/search/v1" in url or "rest/food/v4" in url for url in _urls(calls))


def test_search_v3_single_result_and_no_region_for_old_callers(monkeypatch):
    def handler(method: str, url: str, kw: Dict[str, Any]):
        if url == TOKEN_URL:
            return _oauth(kw)
        if url == SEARCH_V3_URL:
            # FatSecret collapses a one-element array into a bare object
            return FakeResponse(200, {"foods_search": {"results": {"food": V3_FOODS[1]}}})
        raise AssertionError(f"unexpected upstream call: {method} {url}")

    calls = _install_mock_http(monkeypatch, handler)
    res = client.get("/api/v1/nutrition/fatsecret/search", params={"q": "oatmeal"}, headers=OWN_KEYS)
    assert res.status_code == 200
    assert res.json() == {"items": [{"food": V3_FOODS[1]}]}

    params = next(kw for _, url, kw in calls if url == SEARCH_V3_URL)["params"]
    assert "region" not in params and "language" not in params
    assert params["max_results"] == "6"

    # The limit is capped at 20
    assert client.get("/api/v1/nutrition/fatsecret/search", params={"q": "oats", "limit": 21}, headers=OWN_KEYS).status_code == 422
    found = asyncio.run(barcode_proxy.search_fatsecret_foods("oatmeal", "cid", "sec", max_results=500))
    assert found == [{"food": V3_FOODS[1]}]
    assert calls[-1][2]["params"]["max_results"] == "20"


def _v1_handler(main_scope: str, v3_response: Any = None):
    def handler(method: str, url: str, kw: Dict[str, Any]):
        if url == TOKEN_URL:
            return _oauth(kw, main_scope=main_scope)
        if url == SEARCH_V3_URL:
            if v3_response is None:
                raise AssertionError("v3 search must not be called without the premier scope")
            return v3_response
        if "foods/search/v1" in url:
            return FakeResponse(
                200,
                {"foods": {"food": [{"food_id": "10", "food_name": "Chicken Breast"}, {"food_id": "20", "food_name": "Chicken Thigh"}]}},
            )
        if "rest/food/v4" in url:
            fid = kw["params"]["food_id"]
            return FakeResponse(
                200,
                {"food": {"food_id": fid, "food_name": f"Food {fid}", "servings": {"serving": {"calories": "165"}}}},
            )
        return FakeResponse(404)

    return handler


def test_search_falls_back_to_v1_when_scope_is_basic(monkeypatch):
    calls = _install_mock_http(monkeypatch, _v1_handler("basic"))
    res = client.get("/api/v1/nutrition/fatsecret/search", params={"q": "chicken", "region": "GB"}, headers=OWN_KEYS)
    assert res.status_code == 200
    items = res.json()["items"]
    assert [item["food"]["food_id"] for item in items] == ["10", "20"]
    assert SEARCH_V3_URL not in _urls(calls)
    assert sum("rest/food/v4" in url for url in _urls(calls)) == 2


@pytest.mark.parametrize(
    "v3_response",
    [
        FakeResponse(500, text="<html>Bad Gateway</html>"),
        FakeResponse(200, text="not json{{"),
        FakeResponse(200, {"error": {"code": 14, "message": "Missing scope: scope 'premier' is required"}}),
        FakeResponse(200, {"foods_search": {"total_results": "0"}}),
        httpx.ReadTimeout("slow"),
    ],
    ids=["http500", "bad-json", "error-payload", "empty", "timeout"],
)
def test_search_falls_back_to_v1_when_v3_fails(monkeypatch, v3_response):
    calls = _install_mock_http(monkeypatch, _v1_handler("barcode premier", v3_response=v3_response))
    res = client.get("/api/v1/nutrition/fatsecret/search", params={"q": "chicken"}, headers=OWN_KEYS)
    assert res.status_code == 200
    assert [item["food"]["food_id"] for item in res.json()["items"]] == ["10", "20"]
    assert _urls(calls).count(SEARCH_V3_URL) == 1


def test_search_v3_retries_without_region_when_region_is_refused(monkeypatch):
    def handler(method: str, url: str, kw: Dict[str, Any]):
        if url == TOKEN_URL:
            return _oauth(kw)
        if url == SEARCH_V3_URL:
            if "region" in kw["params"]:
                return FakeResponse(200, {"error": {"code": 14, "message": "Missing scope"}})
            return FakeResponse(200, {"foods_search": {"results": {"food": V3_FOODS}}})
        raise AssertionError(f"unexpected upstream call: {method} {url}")

    calls = _install_mock_http(monkeypatch, handler)
    res = client.get("/api/v1/nutrition/fatsecret/search", params={"q": "oats", "region": "GB"}, headers=OWN_KEYS)
    assert [item["food"]["food_id"] for item in res.json()["items"]] == ["4881", "38821"]
    assert _urls(calls).count(SEARCH_V3_URL) == 2


# ==================== 2. AUTOCOMPLETE ====================


def test_autocomplete_parses_list_and_single_string(monkeypatch):
    def handler(method: str, url: str, kw: Dict[str, Any]):
        if url == TOKEN_URL:
            return _oauth(kw)
        if url == AUTOCOMPLETE_URL:
            if kw["params"]["expression"] == "chic":
                return FakeResponse(200, {"suggestions": {"suggestion": ["chicken", "chicken breast", " chicken ", "", 7]}})
            if kw["params"]["expression"] == "weetab":
                return FakeResponse(200, {"suggestions": {"suggestion": "weetabix"}})
            return FakeResponse(200, {"suggestions": None})
        raise AssertionError(f"unexpected upstream call: {method} {url}")

    calls = _install_mock_http(monkeypatch, handler)

    res = client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "chic", "limit": 4, "region": "us"}, headers=OWN_KEYS)
    assert res.status_code == 200
    assert res.json() == {"suggestions": ["chicken", "chicken breast"]}
    sent = next(kw for _, url, kw in calls if url == AUTOCOMPLETE_URL)
    assert sent["params"] == {"expression": "chic", "max_results": "4", "format": "json", "region": "US"}

    single = client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "weetab"}, headers=OWN_KEYS)
    assert single.json() == {"suggestions": ["weetabix"]}
    assert "region" not in calls[-1][2]["params"]
    assert calls[-1][2]["params"]["max_results"] == "6"

    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "zzzz"}, headers=OWN_KEYS).json() == {"suggestions": []}

    # Under two characters never reaches FatSecret
    before = len(calls)
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "c"}, headers=OWN_KEYS).json() == {"suggestions": []}
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", headers=OWN_KEYS).json() == {"suggestions": []}
    assert len(calls) == before

    # max_results is clamped to FatSecret's 1..10
    asyncio.run(barcode_proxy.autocomplete_fatsecret("chic", "cid", "sec", max_results=99))
    assert calls[-1][2]["params"]["max_results"] == "10"
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "chic", "limit": 11}, headers=OWN_KEYS).status_code == 422


def test_autocomplete_returns_empty_on_failure_and_without_premier(monkeypatch):
    for bad in (
        FakeResponse(500, text="oops"),
        FakeResponse(200, text="<<<"),
        FakeResponse(200, {"error": {"code": 12, "message": "Too many actions"}}),
        httpx.ConnectError("down"),
    ):
        barcode_proxy._TOKEN_CACHE.clear()
        _install_mock_http(monkeypatch, lambda m, u, kw, bad=bad: _oauth(kw) if u == TOKEN_URL else bad)
        res = client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "chic"}, headers=OWN_KEYS)
        assert res.status_code == 200
        assert res.json() == {"suggestions": []}

    # Token endpoint itself down -> still an empty list, not a 500
    barcode_proxy._TOKEN_CACHE.clear()
    _install_mock_http(monkeypatch, lambda m, u, kw: httpx.ReadTimeout("slow"))
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "chic"}, headers=OWN_KEYS).json() == {"suggestions": []}

    # A basic key has no autocomplete: answer straight away without calling the API
    barcode_proxy._TOKEN_CACHE.clear()
    calls = _install_mock_http(monkeypatch, lambda m, u, kw: _oauth(kw, main_scope="basic"))
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "chic"}, headers=OWN_KEYS).json() == {"suggestions": []}
    assert AUTOCOMPLETE_URL not in _urls(calls)


# ==================== 3. STATUS FLAGS & SCOPED TOKENS ====================


def test_status_reports_premier_and_addon_scopes(monkeypatch):
    # Nothing configured -> every flag false, no HTTP
    calls = _install_mock_http(monkeypatch, lambda m, u, kw: _oauth(kw, addons=("nlp",)))
    body = client.get("/api/v1/nutrition/fatsecret/status").json()
    assert body["configured"] is False
    assert (body["premier_scope"], body["nlp_scope"], body["image_scope"]) == (False, False, False)
    assert calls == []

    # Premier + barcode + the NLP add-on, but no image recognition
    body = client.get("/api/v1/nutrition/fatsecret/status", headers=OWN_KEYS).json()
    assert body == {
        "configured": True,
        "connected": True,
        "granted_scope": "barcode premier",
        "barcode_scope": True,
        "basic_search": True,
        "premier_scope": True,
        "nlp_scope": True,
        "image_scope": False,
    }

    # Everything (the refusal included) is cached: a second status makes no further calls
    before = len(calls)
    assert client.get("/api/v1/nutrition/fatsecret/status", headers=OWN_KEYS).json()["nlp_scope"] is True
    assert len(calls) == before

    # A basic key: connected, nothing extra
    other = {"X-FatSecret-Client-Id": "basic-cid", "X-FatSecret-Client-Secret": "basic-sec"}
    _install_mock_http(monkeypatch, lambda m, u, kw: _oauth(kw, main_scope="basic"))
    body = client.get("/api/v1/nutrition/fatsecret/status", headers=other).json()
    assert body["connected"] is True
    assert (body["barcode_scope"], body["premier_scope"], body["nlp_scope"], body["image_scope"]) == (False, False, False, False)

    # Not connected -> flags present and false
    barcode_proxy._TOKEN_CACHE.clear()
    _install_mock_http(monkeypatch, lambda m, u, kw: FakeResponse(401, {"error": "invalid_client"}))
    body = client.get("/api/v1/nutrition/fatsecret/status", headers=OWN_KEYS).json()
    assert body["configured"] is True and body["connected"] is False
    assert (body["premier_scope"], body["nlp_scope"], body["image_scope"]) == (False, False, False)


def test_scoped_token_is_cached_per_key_and_scope_including_refusals(monkeypatch):
    calls = _install_mock_http(monkeypatch, lambda m, u, kw: _oauth(kw, addons=("nlp",)))

    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "sec", "nlp")) == "tok-nlp"
    assert calls[-1][2]["data"] == {"grant_type": "client_credentials", "scope": "nlp"}
    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "sec", "nlp")) == "tok-nlp"
    assert len(calls) == 1

    # Refused scope: asked once, then remembered
    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "sec", "image-recognition")) is None
    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "sec", "image-recognition")) is None
    assert len(calls) == 2

    # ...for about ten minutes
    real_time = barcode_proxy.time.time
    monkeypatch.setattr(barcode_proxy.time, "time", lambda: real_time() + 601)
    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "sec", "image-recognition")) is None
    assert len(calls) == 3
    monkeypatch.setattr(barcode_proxy.time, "time", real_time)

    # Another key does not share the cache
    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "other-secret", "nlp")) == "tok-nlp"
    assert len(calls) == 4

    # A token that comes back for a different scope is not accepted as the add-on
    barcode_proxy._TOKEN_CACHE.clear()
    _install_mock_http(monkeypatch, lambda m, u, kw: FakeResponse(200, {"access_token": "tok-x", "scope": "basic", "expires_in": 3600}))
    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "sec", "nlp")) is None

    # Unknown scope names are never sent anywhere
    quiet = _install_mock_http(monkeypatch, lambda m, u, kw: _oauth(kw))
    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "sec", "premier")) is None
    assert quiet == []


# ==================== 4. DESCRIBE / PHOTO ====================


EGGS = {
    "food_id": 3092,
    "food_entry_name": "2 large eggs",
    "eaten": {
        "food_name_singular": "egg",
        "units": 2.0,
        "metric_description": "g",
        "total_metric_amount": 100.0,
        "per_unit_metric_amount": 50.0,
        "total_nutritional_content": {
            "calories": "147",
            "carbohydrate": "0.77",
            "protein": "12.58",
            "fat": "9.94",
            "saturated_fat": "3.1",
            "fiber": "0",
            "sugar": "0.77",
            "sodium": "140",
        },
    },
    "suggested_serving": {"serving_id": 1, "serving_description": "1 large", "number_of_units": "2"},
    "food": {"food_id": "3092", "food_name": "Egg", "food_type": "Generic"},
}


def _addon_handler(addons: Tuple[str, ...], api_response: Any):
    def handler(method: str, url: str, kw: Dict[str, Any]):
        if url == TOKEN_URL:
            return _oauth(kw, addons=addons)
        if url in (NLP_URL, IMAGE_URL):
            assert method == "POST"
            return api_response
        raise AssertionError(f"unexpected upstream call: {method} {url}")

    return handler


def test_describe_normalises_string_numbers_and_missing_fields(monkeypatch):
    food_response = [
        EGGS,
        # Branded, numbers as real numbers, one unit, no fibre/sugar/sodium
        {
            "food_id": "55",
            "food_entry_name": "protein bar",
            "eaten": {
                "total_metric_amount": "60",
                "metric_description": "g",
                "total_nutritional_content": {"calories": 210, "carbohydrate": 20.5, "protein": 20, "fat": 7},
            },
            "suggested_serving": {"serving_description": "1 bar", "number_of_units": 1},
            "food": {"brand_name": "Grenade"},
        },
        # No entry name and no suggested serving: falls back to eaten.food_name_singular and "<amount> <unit>"
        {
            "eaten": {
                "food_name_singular": "semi-skimmed milk",
                "total_metric_amount": 250,
                "metric_description": "ml",
                "total_nutritional_content": {"calories": "125", "protein": "9", "carbohydrate": "12", "fat": "4.5", "sodium": "n/a"},
            },
        },
        # Totals missing: rebuilt from the suggested serving of the full food object
        {
            "food_id": 77,
            "food_entry_name": "toast",
            "suggested_serving": {"serving_id": 5, "serving_description": "1 slice", "number_of_units": "1.5"},
            "food": {
                "servings": {
                    "serving": [
                        {"serving_id": "4", "calories": "999"},
                        {"serving_id": "5", "calories": "80", "carbohydrate": "15", "protein": "3", "fat": "1"},
                    ]
                }
            },
        },
        # Skipped: no name
        {"food_id": 1, "eaten": {"total_nutritional_content": {"calories": "50"}}},
        # Skipped: every macro is zero
        {"food_id": 2, "food_entry_name": "water", "eaten": {"total_nutritional_content": {"calories": "0", "protein": "0"}}},
        # Skipped: nothing usable
        {"food_id": 3, "food_entry_name": "mystery"},
        "not-a-dict",
        None,
    ]
    calls = _install_mock_http(monkeypatch, _addon_handler(("nlp",), FakeResponse(200, {"food_response": food_response})))

    res = client.post(
        "/api/v1/nutrition/fatsecret/describe",
        json={"text": "  2 large eggs, a protein bar, a glass of milk and toast  ", "region": "us"},
        headers=OWN_KEYS,
    )
    assert res.status_code == 200, res.text
    items = res.json()["items"]
    assert items[0] == {
        "food_id": "3092",
        "name": "2 large eggs",
        "brand": "",
        "serving_label": "2 × 1 large",
        "grams": 100.0,
        "calories": 147.0,
        "protein": 12.58,
        "carbs": 0.77,
        "fat": 9.94,
        "fiber": 0.0,
        "sugar": 0.77,
        "saturated_fat": 3.1,
        "sodium_mg": 140.0,
    }
    assert items[1] == {
        "food_id": "55",
        "name": "protein bar",
        "brand": "Grenade",
        "serving_label": "1 bar",
        "grams": 60.0,
        "calories": 210.0,
        "protein": 20.0,
        "carbs": 20.5,
        "fat": 7.0,
        "fiber": 0.0,
        "sugar": 0.0,
        "saturated_fat": 0.0,
        "sodium_mg": 0.0,
    }
    assert items[2]["food_id"] == ""
    assert items[2]["name"] == "semi-skimmed milk"
    assert items[2]["serving_label"] == "250 ml"
    assert items[2]["grams"] == 250.0
    assert items[2]["sodium_mg"] == 0.0
    assert items[3]["name"] == "toast"
    assert items[3]["serving_label"] == "1.5 × 1 slice"
    assert (items[3]["calories"], items[3]["carbs"], items[3]["protein"], items[3]["fat"]) == (120.0, 22.5, 4.5, 1.5)
    assert items[3]["grams"] == 0.0
    assert len(items) == 4
    for item in items:
        assert set(item.keys()) == set(items[0].keys())
        assert all(isinstance(item[k], float) for k in ("grams", "calories", "protein", "carbs", "fat", "fiber", "sugar", "saturated_fat", "sodium_mg"))

    method, url, sent = calls[-1]
    assert (method, url) == ("POST", NLP_URL)
    assert sent["headers"] == {"Authorization": "Bearer tok-nlp"}
    assert sent["json"] == {
        "user_input": "2 large eggs, a protein bar, a glass of milk and toast",
        "include_food_data": True,
        "region": "US",
        "language": "en",
    }
    # Only the "nlp" token was requested: describing a meal does not need the main token
    assert [kw["data"]["scope"] for _, u, kw in calls if u == TOKEN_URL] == ["nlp"]


def test_describe_single_object_response_truncation_and_default_region(monkeypatch):
    # A lone result may arrive as a bare object instead of a one-element array
    calls = _install_mock_http(monkeypatch, _addon_handler(("nlp",), FakeResponse(200, {"food_response": EGGS})))
    res = client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "e" * 1500}, headers=OWN_KEYS)
    assert res.status_code == 200
    assert [item["name"] for item in res.json()["items"]] == ["2 large eggs"]
    sent = calls[-1][2]["json"]
    assert len(sent["user_input"]) == 1000
    assert sent["region"] == "GB"

    # Unknown region -> GB, like the barcode route
    client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "eggs", "region": "ZZ"}, headers=OWN_KEYS)
    assert calls[-1][2]["json"]["region"] == "GB"


def test_describe_rejects_empty_text(monkeypatch):
    calls = _install_mock_http(monkeypatch, _addon_handler(("nlp",), FakeResponse(200, {"food_response": [EGGS]})))
    for body in ({"text": ""}, {"text": "   \n "}, {}, {"text": "x" * 4001}):
        res = client.post("/api/v1/nutrition/fatsecret/describe", json=body, headers=OWN_KEYS)
        assert res.status_code == 422, body
    assert calls == []


def test_describe_and_photo_return_501_when_scope_is_missing(monkeypatch):
    calls = _install_mock_http(monkeypatch, _addon_handler((), FakeResponse(200, {"food_response": [EGGS]})))

    described = client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}, headers=OWN_KEYS)
    assert described.status_code == 501
    assert described.json()["detail"].startswith("This FatSecret plan does not include")

    photo = client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}, headers=OWN_KEYS)
    assert photo.status_code == 501
    assert photo.json()["detail"].startswith("This FatSecret plan does not include")

    # The refusals are cached: repeating both requests does not ask FatSecret again
    before = len(calls)
    assert client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}, headers=OWN_KEYS).status_code == 501
    assert client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}, headers=OWN_KEYS).status_code == 501
    assert len(calls) == before
    assert NLP_URL not in _urls(calls) and IMAGE_URL not in _urls(calls)


def test_describe_501_when_api_reports_missing_scope_despite_token(monkeypatch):
    _install_mock_http(
        monkeypatch,
        _addon_handler(("nlp",), FakeResponse(200, {"error": {"code": 14, "message": "Missing scope: nlp"}})),
    )
    res = client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}, headers=OWN_KEYS)
    assert res.status_code == 501


@pytest.mark.parametrize(
    "api_response",
    [
        FakeResponse(500, text="<html>Bad Gateway</html>"),
        FakeResponse(200, text="not json"),
        FakeResponse(200, {"error": {"code": 12, "message": "Too many actions"}}),
        FakeResponse(200, ["unexpected"]),
        httpx.ReadTimeout("slow"),
    ],
    ids=["http500", "bad-json", "error-payload", "wrong-type", "timeout"],
)
def test_describe_and_photo_return_502_when_fatsecret_fails_after_token(monkeypatch, api_response):
    _install_mock_http(monkeypatch, _addon_handler(("nlp", "image-recognition"), api_response))
    assert client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}, headers=OWN_KEYS).status_code == 502
    assert client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}, headers=OWN_KEYS).status_code == 502


def test_token_endpoint_outage_is_502_not_501(monkeypatch):
    # FatSecret being down must not be reported as "your plan does not include this"
    _install_mock_http(monkeypatch, lambda m, u, kw: httpx.ConnectError("down"))
    assert client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}, headers=OWN_KEYS).status_code == 502
    assert asyncio.run(barcode_proxy._get_fatsecret_scoped_token("cid", "sec", "nlp")) is None


def test_no_food_detected_is_an_empty_list(monkeypatch):
    _install_mock_http(
        monkeypatch,
        _addon_handler(("nlp", "image-recognition"), FakeResponse(200, {"error": {"code": 211, "message": "No food item detected"}})),
    )
    described = client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "asdf qwerty"}, headers=OWN_KEYS)
    assert (described.status_code, described.json()) == (200, {"items": []})
    photo = client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}, headers=OWN_KEYS)
    assert (photo.status_code, photo.json()) == (200, {"items": []})


def test_photo_sends_cleaned_image_with_image_scope_token(monkeypatch):
    calls = _install_mock_http(monkeypatch, _addon_handler(("image-recognition",), FakeResponse(200, {"food_response": [EGGS]})))

    # Data-URL prefix and the line breaks Android's Base64.DEFAULT inserts are removed before forwarding
    wrapped = "data:image/jpeg;base64,aGVsbG8g\nd29ybGQ=\n"
    res = client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": wrapped, "region": "GB"}, headers=OWN_KEYS)
    assert res.status_code == 200, res.text
    assert [item["name"] for item in res.json()["items"]] == ["2 large eggs"]
    assert res.json()["items"][0]["serving_label"] == "2 × 1 large"

    method, url, sent = calls[-1]
    assert (method, url) == ("POST", IMAGE_URL)
    assert sent["headers"] == {"Authorization": "Bearer tok-image-recognition"}
    assert sent["json"] == {"image_b64": TINY_IMAGE_B64, "include_food_data": True, "region": "GB", "language": "en"}

    # Not base64 at all / empty
    for bad in ("this is not base64 !!!", "", "   "):
        assert client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": bad}, headers=OWN_KEYS).status_code == 422
    assert client.post("/api/v1/nutrition/fatsecret/photo", json={}, headers=OWN_KEYS).status_code == 422


def test_photo_rejects_oversized_image_with_413(monkeypatch):
    calls = _install_mock_http(monkeypatch, _addon_handler(("image-recognition",), FakeResponse(200, {"food_response": [EGGS]})))

    too_big = client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": "A" * 1_500_001}, headers=OWN_KEYS)
    assert too_big.status_code == 413

    # Above FatSecret's own 999,982-character limit is refused here too, without an upstream call
    over_upstream_limit = client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": "A" * 1_000_000}, headers=OWN_KEYS)
    assert over_upstream_limit.status_code == 413
    assert calls == []

    # FatSecret complaining about the size itself (error 109) is also a 413
    _install_mock_http(
        monkeypatch,
        _addon_handler(("image-recognition",), FakeResponse(200, {"error": {"code": 109, "message": "Character limit exceeded"}})),
    )
    assert client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}, headers=OWN_KEYS).status_code == 413


# ==================== 5. CREDENTIAL RULES ====================


def test_new_endpoints_return_503_when_not_configured(monkeypatch):
    calls = _install_mock_http(monkeypatch, lambda m, u, kw: _oauth(kw, addons=("nlp", "image-recognition")))
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "oats"}).status_code == 503
    assert client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}).status_code == 503
    assert client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}).status_code == 503
    assert calls == []


def test_new_endpoints_need_login_for_server_keys(monkeypatch):
    monkeypatch.setattr(settings, "fatsecret_client_id", "server-id")
    monkeypatch.setattr(settings, "fatsecret_client_secret", "server-secret")

    def handler(method: str, url: str, kw: Dict[str, Any]):
        if url == TOKEN_URL:
            assert kw["auth"] == ("server-id", "server-secret")
            return _oauth(kw, addons=("nlp", "image-recognition"))
        if url == AUTOCOMPLETE_URL:
            return FakeResponse(200, {"suggestions": {"suggestion": ["oats"]}})
        if url in (NLP_URL, IMAGE_URL):
            return FakeResponse(200, {"food_response": [EGGS]})
        raise AssertionError(f"unexpected upstream call: {method} {url}")

    calls = _install_mock_http(monkeypatch, handler)

    # Anonymous: 401 on every new endpoint, nothing sent upstream
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "oats"}).status_code == 401
    assert client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}).status_code == 401
    assert client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}).status_code == 401
    bad = {"Authorization": "Bearer not-a-real-token"}
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "oats"}, headers=bad).status_code == 401
    assert client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}, headers=bad).status_code == 401
    assert client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}, headers=bad).status_code == 401
    assert calls == []

    # Signed in: the server's keys are used
    auth = _register()
    assert client.get("/api/v1/nutrition/fatsecret/autocomplete", params={"q": "oats"}, headers=auth).json() == {"suggestions": ["oats"]}
    described = client.post("/api/v1/nutrition/fatsecret/describe", json={"text": "2 eggs"}, headers=auth)
    assert described.status_code == 200
    assert described.json()["items"][0]["calories"] == 147.0
    photo = client.post("/api/v1/nutrition/fatsecret/photo", json={"image_b64": TINY_IMAGE_B64}, headers=auth)
    assert photo.status_code == 200
    assert len(photo.json()["items"]) == 1

    # /status stays public and now carries the add-on flags
    status = client.get("/api/v1/nutrition/fatsecret/status").json()
    assert (status["premier_scope"], status["nlp_scope"], status["image_scope"]) == (True, True, True)
