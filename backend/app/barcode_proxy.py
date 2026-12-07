import asyncio
import hashlib
import re
import time
from typing import Any, Dict, List, Optional, Set, Tuple
import httpx

# In-memory OAuth2 token cache keyed by sha256(client_id, client_secret) -> (access_token, granted_scope, expires_at)
_TOKEN_CACHE: Dict[str, Tuple[str, str, float]] = {}

ALLOWED_REGIONS = frozenset({"GB", "US", "CA", "AU", "IE", "DE", "FR", "ES", "IT", "NL", "AE", "SA"})
_TOKEN_STOPWORDS = frozenset({
    "the", "and", "with", "for", "of", "in", "to", "a", "an", "by",
    "pack", "count", "ct", "oz", "fl", "ml", "kg", "lb", "lbs",
})


def _token_cache_key(client_id: str, client_secret: str) -> str:
    return hashlib.sha256(f"{client_id}\x00{client_secret}".encode("utf-8")).hexdigest()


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


async def get_fatsecret_status(client_id: str, client_secret: str) -> Dict[str, Any]:
    if not client_id or not client_secret:
        return {"configured": False, "connected": False, "granted_scope": "", "barcode_scope": False}
    tok = await _get_fatsecret_token(client_id, client_secret)
    if not tok:
        return {"configured": True, "connected": False, "granted_scope": "", "barcode_scope": False}
    _, granted = tok
    return {
        "configured": True,
        "connected": True,
        "granted_scope": granted,
        "barcode_scope": "barcode" in granted.lower(),
        "basic_search": True,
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


async def search_fatsecret_foods(
    query: str,
    client_id: str,
    client_secret: str,
    max_results: int = 8,
) -> List[Dict[str, Any]]:
    q = query.strip()
    if len(q) < 2:
        return []
    tok_pair = await _get_fatsecret_token(client_id, client_secret)
    if not tok_pair:
        return []
    token, _ = tok_pair

    async with httpx.AsyncClient(timeout=8.0) as client:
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
