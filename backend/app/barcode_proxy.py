import asyncio
import re
import time
from typing import Any, Dict, List, Optional, Tuple
import httpx

# In-memory OAuth2 token cache keyed by (client_id, scope_group) -> (access_token, granted_scope, expires_at)
_TOKEN_CACHE: Dict[str, Tuple[str, str, float]] = {}


async def _get_fatsecret_token(client_id: str, client_secret: str) -> Optional[Tuple[str, str]]:
    """Obtains the highest-privilege FatSecret OAuth 2.0 token allowed for this key."""
    now = time.time()
    cached = _TOKEN_CACHE.get(client_id)
    if cached and now < cached[2] - 60:
        return cached[0], cached[1]

    async with httpx.AsyncClient(timeout=8.0) as client:
        for scope in ("premier barcode localization", "premier barcode", "barcode", "premier", "basic"):
            resp = await client.post(
                "https://oauth.fatsecret.com/connect/token",
                auth=(client_id, client_secret),
                data={"grant_type": "client_credentials", "scope": scope},
            )
            if resp.status_code == 200:
                payload = resp.json()
                token = payload.get("access_token")
                granted = str(payload.get("scope") or scope)
                expires_in = int(payload.get("expires_in", 3600))
                if token:
                    _TOKEN_CACHE[client_id] = (token, granted, now + expires_in)
                    return token, granted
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
    resp = await client.get(
        "https://platform.fatsecret.com/rest/food/v4",
        params={"food_id": food_id, "format": "json"},
        headers={"Authorization": f"Bearer {token}"},
    )
    if resp.status_code == 200:
        data = resp.json()
        if isinstance(data, dict) and data.get("food"):
            return data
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
        items = resp.json().get("items") or []
        if not items:
            return None
        first = items[0]
        title = str(first.get("title") or "").strip()
        brand = str(first.get("brand") or "").strip()
        if not title:
            return None
        return brand, title
    except Exception:
        return None


def _clean_search_query(brand: str, title: str) -> str:
    # Strip pack weights/counts like "12 fl oz", "500g", "Pack of 6" for cleaner FatSecret matching
    cleaned = re.sub(r"\b\d+(?:\.\d+)?\s*(?:ml|l|g|kg|oz|fl\.?\s*oz|pack|ct|count|cans?|bottles?)\b", "", title, flags=re.I)
    cleaned = re.sub(r"[^a-zA-Z0-9\s]", " ", cleaned)
    words = [w for w in cleaned.split() if len(w) > 1][:6]
    if brand and brand.lower() not in " ".join(words).lower():
        words = [brand] + words[:5]
    return " ".join(words).strip()


async def lookup_fatsecret_barcode(
    barcode: str,
    region: str,
    client_id: str,
    client_secret: str,
) -> Optional[Dict[str, Any]]:
    digits = "".join(ch for ch in barcode if ch.isdigit())
    if len(digits) < 6:
        return None
    gtin13 = digits.zfill(13)[-13:]
    tok_pair = await _get_fatsecret_token(client_id, client_secret)
    if not tok_pair:
        return None
    token, granted_scope = tok_pair

    regions = [region.upper() or "GB"]
    if "US" not in regions:
        regions.append("US")

    async with httpx.AsyncClient(timeout=8.0) as client:
        # 1. Direct barcode lookup when Premier Free / barcode scope is active
        if "barcode" in granted_scope.lower():
            for reg in regions:
                resp = await client.get(
                    "https://platform.fatsecret.com/rest/food/barcode/find-by-id/v2",
                    params={"barcode": gtin13, "region": reg, "format": "json"},
                    headers={"Authorization": f"Bearer {token}"},
                )
                if resp.status_code == 200:
                    data = resp.json()
                    if isinstance(data, dict) and data.get("food"):
                        return data

        # 2. Smart Basic-Scope Bridge: UPCitemdb product ID -> FatSecret 1.9M food search -> food/v4 details!
        identified = await _lookup_upcitemdb_title(client, digits)
        if not identified and gtin13.startswith("0"):
            identified = await _lookup_upcitemdb_title(client, gtin13[1:])
        if identified:
            brand, title = identified
            q = _clean_search_query(brand, title)
            if len(q) >= 3:
                s_resp = await client.get(
                    "https://platform.fatsecret.com/rest/foods/search/v1",
                    params={"search_expression": q, "max_results": "3", "format": "json"},
                    headers={"Authorization": f"Bearer {token}"},
                )
                if s_resp.status_code == 200:
                    foods_obj = (s_resp.json().get("foods") or {}).get("food")
                    candidates = foods_obj if isinstance(foods_obj, list) else ([foods_obj] if isinstance(foods_obj, dict) else [])
                    if candidates:
                        best_id = str(candidates[0].get("food_id") or "")
                        if best_id:
                            detail = await _fetch_food_detail_v4(client, token, best_id)
                            if detail:
                                detail["matched_via"] = "fatsecret_upc_bridge"
                                return detail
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
        resp = await client.get(
            "https://platform.fatsecret.com/rest/foods/search/v1",
            params={"search_expression": q, "max_results": str(min(max_results, 12)), "format": "json"},
            headers={"Authorization": f"Bearer {token}"},
        )
        if resp.status_code != 200:
            return []
        foods_obj = (resp.json().get("foods") or {}).get("food")
        raw_items = foods_obj if isinstance(foods_obj, list) else ([foods_obj] if isinstance(foods_obj, dict) else [])
        if not raw_items:
            return []

        # Fetch full food/v4 details in parallel for the top 6 results so exact per-100g & serving macros are returned!
        top_ids = [str(item.get("food_id") or "") for item in raw_items[:6] if item.get("food_id")]
        details = await asyncio.gather(*[_fetch_food_detail_v4(client, token, fid) for fid in top_ids], return_exceptions=True)
        out: List[Dict[str, Any]] = []
        for d in details:
            if isinstance(d, dict) and d.get("food"):
                out.append(d)
        return out
