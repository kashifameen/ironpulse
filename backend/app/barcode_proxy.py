import time
from typing import Any, Dict, Optional, Tuple
import httpx

# In-memory OAuth2 token cache keyed by client_id
_TOKEN_CACHE: Dict[str, Tuple[str, float]] = {}


async def _get_fatsecret_token(client_id: str, client_secret: str) -> Optional[str]:
    now = time.time()
    cached = _TOKEN_CACHE.get(client_id)
    if cached and now < cached[1] - 60:
        return cached[0]

    async with httpx.AsyncClient(timeout=8.0) as client:
        for scope in ("premier barcode localization", "barcode", "basic"):
            resp = await client.post(
                "https://oauth.fatsecret.com/connect/token",
                auth=(client_id, client_secret),
                data={"grant_type": "client_credentials", "scope": scope},
            )
            if resp.status_code == 200:
                payload = resp.json()
                token = payload.get("access_token")
                expires_in = int(payload.get("expires_in", 3600))
                if token:
                    _TOKEN_CACHE[client_id] = (token, now + expires_in)
                    return token
    return None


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
    token = await _get_fatsecret_token(client_id, client_secret)
    if not token:
        return None

    regions = [region.upper() or "GB"]
    if "US" not in regions:
        regions.append("US")

    async with httpx.AsyncClient(timeout=8.0) as client:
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
    return None
