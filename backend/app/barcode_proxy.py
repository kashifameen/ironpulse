import asyncio
import hashlib
import re
import time
from typing import Any, Dict, List, Optional, Set, Tuple
import httpx

# In-memory OAuth2 token cache -> (access_token, granted_scope, expires_at).
# The main token is keyed by sha256(client_id, client_secret); add-on scope tokens ("nlp",
# "image-recognition") are keyed by sha256(client_id, client_secret, scope) so each is cached on its
# own. A refused add-on scope is remembered too (empty token, marker in the scope slot) so a plan
# without that add-on does not hit FatSecret on every request.
_TOKEN_CACHE: Dict[str, Tuple[str, str, float]] = {}

ADDON_SCOPES = frozenset({"nlp", "image-recognition"})
_SCOPE_DENIED = "!denied"
_SCOPE_ERROR = "!error"
_SCOPE_DENIED_TTL = 600.0  # the key's plan does not include the scope
_SCOPE_ERROR_TTL = 60.0  # FatSecret unreachable / 5xx: retry soon

# FatSecret's own limits (platform.fatsecret.com docs for NLP v1 and image-recognition v2).
FATSECRET_NLP_MAX_CHARS = 1000
FATSECRET_IMAGE_B64_MAX_CHARS = 999_982
_FS_ERR_INVALID_TOKEN = 13
_FS_ERR_MISSING_SCOPE = 14
_FS_ERR_CHAR_LIMIT = 109
_FS_ERR_NO_FOOD = 211


class FatSecretUpstreamError(Exception):
    """FatSecret failed after (or while) a token was being used; ``code`` is its error code when it sent one."""

    def __init__(self, message: str, code: Optional[int] = None):
        super().__init__(message)
        self.code = code

ALLOWED_REGIONS = frozenset({"GB", "US", "CA", "AU", "IE", "DE", "FR", "ES", "IT", "NL", "AE", "SA"})
_TOKEN_STOPWORDS = frozenset({
    "the", "and", "with", "for", "of", "in", "to", "a", "an", "by",
    "pack", "count", "ct", "oz", "fl", "ml", "kg", "lb", "lbs",
})


def _token_cache_key(client_id: str, client_secret: str) -> str:
    return hashlib.sha256(f"{client_id}\x00{client_secret}".encode("utf-8")).hexdigest()


def _scoped_token_cache_key(client_id: str, client_secret: str, scope: str) -> str:
    return hashlib.sha256(f"{client_id}\x00{client_secret}\x00scope\x00{scope}".encode("utf-8")).hexdigest()


def normalize_region(region: Optional[str]) -> str:
    cleaned = (region or "").strip().upper()
    return cleaned if cleaned in ALLOWED_REGIONS else "GB"


def _clean_ascii_digits(raw: str) -> str:
    return "".join(ch for ch in raw if "0" <= ch <= "9")


def _has_valid_gs1_checksum(digits: str) -> bool:
    if len(digits) not in (8, 12, 13, 14) or all(ch == "0" for ch in digits):
        return False
    payload = digits[:-1]
    expected = int(digits[-1])
    total = 0
    for idx, ch in enumerate(reversed(payload)):
        val = int(ch)
        total += val * 3 if idx % 2 == 0 else val
    computed = (10 - (total % 10)) % 10
    return computed == expected


def _expand_upce_to_upca(digits: str) -> Optional[str]:
    if len(digits) != 8 or digits[0] not in ("0", "1"):
        return None
    ns, d1, d2, d3, d4, d5, d6, check = digits
    if d6 in ("0", "1", "2"):
        body = f"{ns}{d1}{d2}{d6}0000{d3}{d4}{d5}"
    elif d6 == "3":
        body = f"{ns}{d1}{d2}{d3}00000{d4}{d5}"
    elif d6 == "4":
        body = f"{ns}{d1}{d2}{d3}{d4}00000{d5}"
    else:
        body = f"{ns}{d1}{d2}{d3}{d4}{d5}0000{d6}"
    expanded = f"{body}{check}"
    return expanded if _has_valid_gs1_checksum(expanded) else None


async def _get_fatsecret_token(client_id: str, client_secret: str) -> Optional[Tuple[str, str]]:
    """Obtains the highest-privilege FatSecret OAuth 2.0 token allowed for this key."""
    if not client_id or not client_secret:
        return None
    now = time.time()
    cache_key = _token_cache_key(client_id, client_secret)
    cached = _TOKEN_CACHE.get(cache_key)
    if cached and now < cached[2] - 60:
        return cached[0], cached[1]

    async with httpx.AsyncClient(timeout=8.0) as client:
        for scope in ("premier barcode localization", "premier barcode", "barcode", "premier", "basic"):
            try:
                resp = await client.post(
                    "https://oauth.fatsecret.com/connect/token",
                    auth=(client_id, client_secret),
                    data={"grant_type": "client_credentials", "scope": scope},
                )
                if resp.status_code != 200:
                    continue
                payload = resp.json()
                if not isinstance(payload, dict):
                    continue
                token = str(payload.get("access_token") or "").strip()
                if not token:
                    continue
                granted = str(payload.get("scope") or scope)
                try:
                    expires_in = int(payload.get("expires_in", 3600))
                except (ValueError, TypeError):
                    expires_in = 3600
                expires_in = max(60, min(expires_in, 86400))
                _TOKEN_CACHE[cache_key] = (token, granted, now + expires_in)
                return token, granted
            except (httpx.HTTPError, ValueError, TypeError):
                continue
    return None


async def _resolve_scoped_token(client_id: str, client_secret: str, scope: str) -> Tuple[Optional[str], bool]:
    """Returns (token, denied). No token with denied=False means FatSecret could not be asked right now."""
    if not client_id or not client_secret or scope not in ADDON_SCOPES:
        return None, True
    now = time.time()
    cache_key = _scoped_token_cache_key(client_id, client_secret, scope)
    cached = _TOKEN_CACHE.get(cache_key)
    if cached:
        token, marker, expires_at = cached
        if token and now < expires_at - 60:
            return token, False
        if not token and now < expires_at:
            return None, marker == _SCOPE_DENIED

    def _remember_failure(denied: bool) -> Tuple[Optional[str], bool]:
        marker, ttl = (_SCOPE_DENIED, _SCOPE_DENIED_TTL) if denied else (_SCOPE_ERROR, _SCOPE_ERROR_TTL)
        _TOKEN_CACHE[cache_key] = ("", marker, now + ttl)
        return None, denied

    try:
        async with httpx.AsyncClient(timeout=8.0) as client:
            resp = await client.post(
                "https://oauth.fatsecret.com/connect/token",
                auth=(client_id, client_secret),
                data={"grant_type": "client_credentials", "scope": scope},
            )
        if 400 <= resp.status_code < 500 and resp.status_code != 429:
            # invalid_scope / invalid_client: this key cannot have the add-on
            return _remember_failure(True)
        if resp.status_code != 200:
            return _remember_failure(False)
        payload = resp.json()
        if not isinstance(payload, dict):
            return _remember_failure(False)
        token = str(payload.get("access_token") or "").strip()
        if not token:
            return _remember_failure(False)
        granted = str(payload.get("scope") or scope)
        if scope not in granted.lower().split():
            # A token was issued, but not for the scope we asked for
            return _remember_failure(True)
        try:
            expires_in = int(payload.get("expires_in", 3600))
        except (ValueError, TypeError):
            expires_in = 3600
        expires_in = max(60, min(expires_in, 86400))
        _TOKEN_CACHE[cache_key] = (token, granted, now + expires_in)
        return token, False
    except (httpx.HTTPError, ValueError, TypeError):
        return _remember_failure(False)


async def _get_fatsecret_scoped_token(client_id: str, client_secret: str, scope: str) -> Optional[str]:
    """Token for exactly one add-on scope ("nlp" or "image-recognition"), or None when it cannot be had.

    Cached per (key, scope); a refusal is cached for ~10 minutes.
    """
    token, _ = await _resolve_scoped_token(client_id, client_secret, scope)
    return token


async def get_fatsecret_status(client_id: str, client_secret: str) -> Dict[str, Any]:
    no_addons = {"premier_scope": False, "nlp_scope": False, "image_scope": False}
    if not client_id or not client_secret:
        return {"configured": False, "connected": False, "granted_scope": "", "barcode_scope": False, **no_addons}
    tok = await _get_fatsecret_token(client_id, client_secret)
    if not tok:
        return {"configured": True, "connected": False, "granted_scope": "", "barcode_scope": False, **no_addons}
    _, granted = tok
    nlp_token, image_token = await asyncio.gather(
        _get_fatsecret_scoped_token(client_id, client_secret, "nlp"),
        _get_fatsecret_scoped_token(client_id, client_secret, "image-recognition"),
    )
    return {
        "configured": True,
        "connected": True,
        "granted_scope": granted,
        "barcode_scope": "barcode" in granted.lower(),
        "basic_search": True,
        "premier_scope": "premier" in granted.lower(),
        "nlp_scope": bool(nlp_token),
        "image_scope": bool(image_token),
    }


async def _fetch_food_detail_v4(client: httpx.AsyncClient, token: str, food_id: str) -> Optional[Dict[str, Any]]:
    try:
        resp = await client.get(
            "https://platform.fatsecret.com/rest/food/v4",
            params={"food_id": food_id, "format": "json"},
            headers={"Authorization": f"Bearer {token}"},
        )
        if resp.status_code == 200:
            data = resp.json()
            if isinstance(data, dict) and data.get("food"):
                return data
    except (httpx.HTTPError, ValueError, TypeError):
        return None
    return None


async def _lookup_upcitemdb_title(client: httpx.AsyncClient, barcode: str) -> Optional[Tuple[str, str]]:
    """Uses free UPCitemdb trial lookup to identify Brand + Title when FatSecret is on basic scope."""
    try:
        resp = await client.get(
            "https://api.upcitemdb.com/prod/trial/lookup",
            params={"upc": barcode},
            timeout=5.0,
        )
        if resp.status_code != 200:
            return None
        payload = resp.json()
        if not isinstance(payload, dict):
            return None
        items = payload.get("items") or []
        if not isinstance(items, list) or not items:
            return None
        first = items[0]
        if not isinstance(first, dict):
            return None
        title = str(first.get("title") or "").strip()
        brand = str(first.get("brand") or "").strip()
        if not title:
            return None
        return brand, title
    except (httpx.HTTPError, ValueError, TypeError, KeyError):
        return None


def _clean_search_query(brand: str, title: str) -> str:
    # Strip pack weights/counts like "12 fl oz", "500g", "Pack of 6" for cleaner FatSecret matching
    cleaned = re.sub(r"\b\d+(?:\.\d+)?\s*(?:ml|l|g|kg|oz|fl\.?\s*oz|pack|ct|count|cans?|bottles?)\b", "", title, flags=re.I)
    cleaned = re.sub(r"[^a-zA-Z0-9\s]", " ", cleaned)
    words = [w for w in cleaned.split() if len(w) > 1][:6]
    if brand and brand.lower() not in " ".join(words).lower():
        words = [brand] + words[:5]
    return " ".join(words).strip()


def _extract_title_tokens(text: str) -> Set[str]:
    stripped = re.sub(r"\b\d+(?:\.\d+)?\s*(?:ml|l|g|kg|oz|fl\.?\s*oz|pack|ct|count|cans?|bottles?)\b", " ", text, flags=re.I)
    tokens = re.findall(r"[a-zA-Z]{2,}", stripped.lower())
    return {t for t in tokens if t not in _TOKEN_STOPWORDS}


def _select_matching_candidate(brand: str, title: str, candidates: List[Dict[str, Any]]) -> Optional[Dict[str, Any]]:
    """Selects the best FatSecret search candidate that actually shares meaningful tokens with the UPCitemdb title."""
    query_tokens = _extract_title_tokens(f"{brand} {title}")
    if not query_tokens:
        return None

    best_cand: Optional[Dict[str, Any]] = None
    best_score: Tuple[int, float] = (0, 0.0)
    for cand in candidates:
        if not isinstance(cand, dict) or not cand.get("food_id"):
            continue
        cand_text = f"{cand.get('brand_name') or ''} {cand.get('food_name') or ''}"
        cand_tokens = _extract_title_tokens(cand_text)
        if not cand_tokens:
            continue
        overlap = query_tokens & cand_tokens
        overlap_count = len(overlap)
        passes = (
            overlap_count >= 2
            or (overlap_count == 1 and (len(query_tokens) == 1 or len(cand_tokens) == 1))
        )
        if not passes:
            continue
        ratio = overlap_count / max(len(cand_tokens), 1)
        score = (overlap_count, ratio)
        if score > best_score:
            best_score = score
            best_cand = cand
    return best_cand


def _build_upcitemdb_candidates(digits: str, base: str) -> List[str]:
    """Builds deduplicated UPCitemdb lookup codes, avoiding duplicate calls for 0-prefixed GTIN-13 vs 12-digit UPC-A."""
    if len(base) == 13 and base.startswith("0"):
        canonical = base[1:]
    elif len(base) == 14 and base.startswith("00"):
        canonical = base[2:]
    elif len(base) == 14 and base.startswith("0"):
        canonical = base[1:]
    else:
        canonical = base

    seen_stripped: Set[str] = set()
    out: List[str] = []
    for cand in (canonical, base, digits):
        stripped = cand.lstrip("0")
        if cand and stripped and stripped not in seen_stripped:
            seen_stripped.add(stripped)
            out.append(cand)
    return out


async def lookup_fatsecret_barcode(
    barcode: str,
    region: str,
    client_id: str,
    client_secret: str,
) -> Optional[Dict[str, Any]]:
    digits = _clean_ascii_digits(barcode)
    if len(digits) < 6 or len(digits) > 14 or all(ch == "0" for ch in digits):
        return None

    expanded = _expand_upce_to_upca(digits) if len(digits) == 8 else None
    base = expanded or digits
    if len(base) == 13:
        gtin13 = base
    elif len(base) < 13:
        gtin13 = base.zfill(13)
    elif len(base) == 14 and base.startswith("0"):
        gtin13 = base[1:]
    else:
        gtin13 = base

    tok_pair = await _get_fatsecret_token(client_id, client_secret)
    if not tok_pair:
        return None
    token, granted_scope = tok_pair

    safe_region = normalize_region(region)
    regions = [safe_region]
    if "US" not in regions:
        regions.append("US")

    async with httpx.AsyncClient(timeout=8.0) as client:
        # 1. Direct barcode lookup when Premier Free / barcode scope is active
        if "barcode" in granted_scope.lower():
            for reg in regions:
                try:
                    resp = await client.get(
                        "https://platform.fatsecret.com/rest/food/barcode/find-by-id/v2",
                        params={"barcode": gtin13, "region": reg, "format": "json"},
                        headers={"Authorization": f"Bearer {token}"},
                    )
                    if resp.status_code == 200:
                        data = resp.json()
                        if isinstance(data, dict) and data.get("food"):
                            return data
                except (httpx.HTTPError, ValueError, TypeError):
                    continue

        # 2. Smart Basic-Scope Bridge: UPCitemdb product ID -> FatSecret 1.9M food search -> food/v4 details!
        identified: Optional[Tuple[str, str]] = None
        for upc_code in _build_upcitemdb_candidates(digits, base):
            identified = await _lookup_upcitemdb_title(client, upc_code)
            if identified:
                break

        if identified:
            brand, title = identified
            q = _clean_search_query(brand, title)
            if len(q) >= 3:
                try:
                    s_resp = await client.get(
                        "https://platform.fatsecret.com/rest/foods/search/v1",
                        params={"search_expression": q, "max_results": "5", "format": "json"},
                        headers={"Authorization": f"Bearer {token}"},
                    )
                    if s_resp.status_code == 200:
                        s_data = s_resp.json()
                        if isinstance(s_data, dict):
                            foods_block = s_data.get("foods")
                            foods_obj = foods_block.get("food") if isinstance(foods_block, dict) else None
                            candidates = foods_obj if isinstance(foods_obj, list) else ([foods_obj] if isinstance(foods_obj, dict) else [])
                            matched = _select_matching_candidate(brand, title, candidates)
                            if matched:
                                best_id = str(matched.get("food_id") or "")
                                if best_id:
                                    detail = await _fetch_food_detail_v4(client, token, best_id)
                                    if detail:
                                        detail["matched_via"] = "fatsecret_upc_bridge"
                                        return detail
                except (httpx.HTTPError, ValueError, TypeError):
                    return None
    return None


def _as_list(obj: Any) -> List[Any]:
    """FatSecret JSON collapses one-element arrays into the bare element."""
    if isinstance(obj, list):
        return obj
    return [] if obj is None else [obj]


async def _search_foods_v3(
    client: httpx.AsyncClient,
    token: str,
    q: str,
    max_results: int,
    region: Optional[str],
) -> Optional[List[Dict[str, Any]]]:
    """Premier foods.search.v3: servings come inline, so no per-food detail calls. None means the call failed."""
    params = {
        "search_expression": q,
        "max_results": str(max(1, min(max_results, 20))),
        "format": "json",
        "flag_default_serving": "true",
    }
    if region:
        params["region"] = region
        params["language"] = "en"
    try:
        resp = await client.get(
            "https://platform.fatsecret.com/rest/foods/search/v3",
            params=params,
            headers={"Authorization": f"Bearer {token}"},
        )
        if resp.status_code != 200:
            return None
        payload = resp.json()
    except (httpx.HTTPError, ValueError, TypeError):
        return None
    block = payload.get("foods_search") if isinstance(payload, dict) else None
    if not isinstance(block, dict):
        return None
    results = block.get("results")
    foods = results.get("food") if isinstance(results, dict) else None
    # Same envelope as food/v4 ({"food": {...}}) so every app version parses it the same way.
    return [{"food": food} for food in _as_list(foods) if isinstance(food, dict) and food.get("food_id")]


async def search_fatsecret_foods(
    query: str,
    client_id: str,
    client_secret: str,
    max_results: int = 8,
    region: Optional[str] = None,
) -> List[Dict[str, Any]]:
    q = query.strip()
    if len(q) < 2:
        return []
    tok_pair = await _get_fatsecret_token(client_id, client_secret)
    if not tok_pair:
        return []
    token, granted_scope = tok_pair
    safe_region = normalize_region(region) if region else None

    async with httpx.AsyncClient(timeout=8.0) as client:
        # 1. Premier: one foods.search.v3 call returns every food with its servings.
        if "premier" in granted_scope.lower():
            found = await _search_foods_v3(client, token, q, max_results, safe_region)
            if found is None and safe_region:
                # Region/language are refused when the key has no localisation: retry in the default region
                found = await _search_foods_v3(client, token, q, max_results, None)
            if found:
                return found

        # 2. Basic scope (or v3 failed / found nothing): foods.search v1 + food/v4 details.
        try:
            resp = await client.get(
                "https://platform.fatsecret.com/rest/foods/search/v1",
                params={"search_expression": q, "max_results": str(max(1, min(max_results, 12))), "format": "json"},
                headers={"Authorization": f"Bearer {token}"},
            )
            if resp.status_code != 200:
                return []
            payload = resp.json()
            if not isinstance(payload, dict):
                return []
            foods_block = payload.get("foods")
            foods_obj = foods_block.get("food") if isinstance(foods_block, dict) else None
            raw_items = foods_obj if isinstance(foods_obj, list) else ([foods_obj] if isinstance(foods_obj, dict) else [])
            if not raw_items:
                return []
        except (httpx.HTTPError, ValueError, TypeError):
            return []

        # Fetch full food/v4 details in parallel for the top 6 results so exact per-100g & serving macros are returned!
        top_ids = [str(item.get("food_id") or "") for item in raw_items[:6] if isinstance(item, dict) and item.get("food_id")]
        if not top_ids:
            return []
        details = await asyncio.gather(*[_fetch_food_detail_v4(client, token, fid) for fid in top_ids], return_exceptions=True)
        out: List[Dict[str, Any]] = []
        for d in details:
            if isinstance(d, dict) and d.get("food"):
                out.append(d)
        return out


def _fatsecret_error(payload: Any) -> Optional[Tuple[Optional[int], str]]:
    """FatSecret reports API errors as {"error": {"code": 14, "message": "..."}}, often with HTTP 200."""
    if not isinstance(payload, dict):
        return None
    err = payload.get("error")
    if not isinstance(err, dict):
        return None
    try:
        code: Optional[int] = int(err.get("code"))
    except (ValueError, TypeError):
        code = None
    return code, str(err.get("message") or "")


async def _autocomplete_v2(
    client: httpx.AsyncClient,
    token: str,
    q: str,
    max_results: int,
    region: Optional[str],
) -> Optional[List[str]]:
    params = {"expression": q, "max_results": str(max(1, min(max_results, 10))), "format": "json"}
    if region:
        params["region"] = region
    try:
        resp = await client.get(
            "https://platform.fatsecret.com/rest/food/autocomplete/v2",
            params=params,
            headers={"Authorization": f"Bearer {token}"},
        )
        if resp.status_code != 200:
            return None
        payload = resp.json()
    except (httpx.HTTPError, ValueError, TypeError):
        return None
    if not isinstance(payload, dict) or _fatsecret_error(payload):
        return None
    block = payload.get("suggestions")
    raw = block.get("suggestion") if isinstance(block, dict) else None
    out: List[str] = []
    for item in _as_list(raw):
        text = item.strip() if isinstance(item, str) else ""
        if text and text not in out:
            out.append(text)
    return out


async def autocomplete_fatsecret(
    query: str,
    client_id: str,
    client_secret: str,
    max_results: int = 6,
    region: Optional[str] = None,
) -> List[str]:
    """Premier foods.autocomplete.v2 suggestions; [] on any failure or when the key is not Premier."""
    q = query.strip()
    if len(q) < 2:
        return []
    tok_pair = await _get_fatsecret_token(client_id, client_secret)
    if not tok_pair:
        return []
    token, granted_scope = tok_pair
    if "premier" not in granted_scope.lower():
        # Autocomplete is a Premier-only API: do not spend a doomed call on every keystroke
        return []
    safe_region = normalize_region(region) if region else None

    async with httpx.AsyncClient(timeout=5.0) as client:
        found = await _autocomplete_v2(client, token, q, max_results, safe_region)
        if found is None and safe_region:
            found = await _autocomplete_v2(client, token, q, max_results, None)
    return found or []


def _to_float(value: Any) -> float:
    """FatSecret sends numbers as strings as often as not; anything unusable counts as 0."""
    if isinstance(value, bool):
        return 0.0
    try:
        num = float(value)
    except (ValueError, TypeError):
        return 0.0
    if num != num or num in (float("inf"), float("-inf")) or num < 0:
        return 0.0
    return num


def _fmt_amount(value: float) -> str:
    return f"{round(value, 2):g}"


def _nutrition_from_food_serving(food: Any, suggested: Dict[str, Any]) -> Dict[str, Any]:
    """When "eaten" has no totals, rebuild them from the suggested serving of the full food object."""
    serving_id = str(suggested.get("serving_id") or "")
    units = _to_float(suggested.get("number_of_units"))
    servings = food.get("servings") if isinstance(food, dict) else None
    if not serving_id or units <= 0 or not isinstance(servings, dict):
        return {}
    for serving in _as_list(servings.get("serving")):
        if isinstance(serving, dict) and str(serving.get("serving_id") or "") == serving_id:
            keys = ("calories", "carbohydrate", "protein", "fat", "saturated_fat", "fiber", "sugar", "sodium")
            return {key: _to_float(serving.get(key)) * units for key in keys}
    return {}


def _normalise_meal_item(item: Any) -> Optional[Dict[str, Any]]:
    """One NLP / image-recognition food_response entry -> the flat shape the app logs."""
    if not isinstance(item, dict):
        return None
    eaten = item.get("eaten") if isinstance(item.get("eaten"), dict) else {}
    suggested = item.get("suggested_serving") if isinstance(item.get("suggested_serving"), dict) else {}
    food = item.get("food") if isinstance(item.get("food"), dict) else {}

    name = str(item.get("food_entry_name") or eaten.get("food_name_singular") or food.get("food_name") or "").strip()
    if not name:
        return None

    nutrition = eaten.get("total_nutritional_content")
    if not isinstance(nutrition, dict) or not nutrition:
        nutrition = _nutrition_from_food_serving(food, suggested)
    calories = _to_float(nutrition.get("calories"))
    protein = _to_float(nutrition.get("protein"))
    carbs = _to_float(nutrition.get("carbohydrate"))
    fat = _to_float(nutrition.get("fat"))
    if calories == 0 and protein == 0 and carbs == 0 and fat == 0:
        return None

    grams = _to_float(eaten.get("total_metric_amount"))
    serving_desc = str(suggested.get("serving_description") or "").strip()
    serving_units = _to_float(suggested.get("number_of_units"))
    if serving_desc:
        if serving_units > 0 and abs(serving_units - 1.0) > 1e-6:
            serving_label = f"{_fmt_amount(serving_units)} × {serving_desc}"
        else:
            serving_label = serving_desc
    elif grams > 0:
        serving_label = f"{_fmt_amount(grams)} {str(eaten.get('metric_description') or 'g').strip() or 'g'}"
    else:
        serving_label = "1 serving"

    food_id = item.get("food_id")
    if food_id in (None, ""):
        food_id = food.get("food_id")
    return {
        "food_id": "" if food_id in (None, "") else str(food_id),
        "name": name,
        "brand": str(food.get("brand_name") or "").strip(),
        "serving_label": serving_label,
        "grams": round(grams, 2),
        "calories": round(calories, 2),
        "protein": round(protein, 2),
        "carbs": round(carbs, 2),
        "fat": round(fat, 2),
        "fiber": round(_to_float(nutrition.get("fiber")), 2),
        "sugar": round(_to_float(nutrition.get("sugar")), 2),
        "saturated_fat": round(_to_float(nutrition.get("saturated_fat")), 2),
        "sodium_mg": round(_to_float(nutrition.get("sodium")), 2),
    }


async def _call_addon_api(
    scope: str,
    url: str,
    body: Dict[str, Any],
    client_id: str,
    client_secret: str,
    timeout: float,
) -> Optional[List[Dict[str, Any]]]:
    """Runs one add-on API call. None: the plan lacks the scope. Raises FatSecretUpstreamError on upstream failure."""
    token, denied = await _resolve_scoped_token(client_id, client_secret, scope)
    if not token:
        if denied:
            return None
        raise FatSecretUpstreamError("FatSecret could not be reached")

    try:
        async with httpx.AsyncClient(timeout=timeout) as client:
            resp = await client.post(url, json=body, headers={"Authorization": f"Bearer {token}"})
    except httpx.HTTPError as exc:
        raise FatSecretUpstreamError("FatSecret request failed") from exc
    try:
        payload = resp.json()
    except (ValueError, TypeError):
        payload = None

    err = _fatsecret_error(payload)
    if err:
        code, _message = err
        if code == _FS_ERR_NO_FOOD:
            return []
        cache_key = _scoped_token_cache_key(client_id, client_secret, scope)
        if code == _FS_ERR_MISSING_SCOPE:
            _TOKEN_CACHE[cache_key] = ("", _SCOPE_DENIED, time.time() + _SCOPE_DENIED_TTL)
            return None
        if code == _FS_ERR_INVALID_TOKEN:
            _TOKEN_CACHE.pop(cache_key, None)
        raise FatSecretUpstreamError(f"FatSecret returned error code {code}", code=code)
    if resp.status_code != 200:
        if resp.status_code in (401, 403):
            _TOKEN_CACHE.pop(_scoped_token_cache_key(client_id, client_secret, scope), None)
        raise FatSecretUpstreamError(f"FatSecret answered HTTP {resp.status_code}")
    if not isinstance(payload, dict):
        raise FatSecretUpstreamError("FatSecret sent an unreadable response")

    out: List[Dict[str, Any]] = []
    for raw in _as_list(payload.get("food_response")):
        normalised = _normalise_meal_item(raw)
        if normalised:
            out.append(normalised)
    return out


async def describe_meal_fatsecret(
    text: str,
    client_id: str,
    client_secret: str,
    region: str = "GB",
) -> Optional[List[Dict[str, Any]]]:
    """Natural-language meal description -> foods with macros. None when the key has no "nlp" scope."""
    cleaned = (text or "").strip()
    if not cleaned:
        return []
    body = {
        "user_input": cleaned[:FATSECRET_NLP_MAX_CHARS],
        "include_food_data": True,
        "region": normalize_region(region),
        "language": "en",
    }
    return await _call_addon_api(
        "nlp",
        "https://platform.fatsecret.com/rest/natural-language-processing/v1",
        body,
        client_id,
        client_secret,
        timeout=20.0,
    )


def clean_image_b64(raw: str) -> str:
    """Drops a data-URL prefix and whitespace (Android's Base64.DEFAULT wraps lines) and fixes URL-safe alphabets.

    Returns "" when what is left is not base64.
    """
    text = (raw or "").strip()
    if text[:5].lower() == "data:":
        _, _, text = text.partition(",")
    text = "".join(text.split()).replace("-", "+").replace("_", "/")
    if not text or not re.fullmatch(r"[A-Za-z0-9+/]+={0,2}", text):
        return ""
    text = text.rstrip("=")
    if len(text) % 4 == 1:
        return ""
    return text + "=" * (-len(text) % 4)


async def recognise_meal_photo_fatsecret(
    image_b64: str,
    client_id: str,
    client_secret: str,
    region: str = "GB",
) -> Optional[List[Dict[str, Any]]]:
    """Meal photo (base64 JPG/PNG/WebP) -> foods with macros. None when the key has no "image-recognition" scope."""
    cleaned = clean_image_b64(image_b64)
    if not cleaned:
        return []
    body = {
        "image_b64": cleaned,
        "include_food_data": True,
        "region": normalize_region(region),
        "language": "en",
    }
    return await _call_addon_api(
        "image-recognition",
        "https://platform.fatsecret.com/rest/image-recognition/v2",
        body,
        client_id,
        client_secret,
        timeout=30.0,
    )
