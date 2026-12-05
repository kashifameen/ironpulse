import datetime
import json
import re
from typing import Any, Dict, List, Optional, Tuple
import httpx


def _parse_mcp_response(resp: httpx.Response) -> Dict[str, Any]:
    """Parse both JSON and SSE (text/event-stream) MCP Streamable HTTP responses."""
    ctype = resp.headers.get("content-type", "").lower()
    text = resp.text.strip()
    if not text:
        return {}
    if "text/event-stream" in ctype or text.startswith("event:") or text.startswith("data:"):
        last_payload: Dict[str, Any] = {}
        for line in text.splitlines():
            line = line.strip()
            if line.startswith("data:"):
                raw = line[len("data:"):].strip()
                if raw and raw != "[DONE]":
                    try:
                        parsed = json.loads(raw)
                        if isinstance(parsed, dict):
                            last_payload = parsed
                    except json.JSONDecodeError:
                        pass
        return last_payload
    return resp.json()


def _extract_tool_content(rpc_result: Dict[str, Any]) -> Any:
    """Unwrap MCP tools/call result -> structuredContent or JSON inside content[].text."""
    result = rpc_result.get("result", rpc_result)
    if not isinstance(result, dict):
        return result
    if "structuredContent" in result and result["structuredContent"] is not None:
        return result["structuredContent"]
    content = result.get("content")
    if isinstance(content, list) and content:
        texts = []
        for item in content:
            if isinstance(item, dict) and item.get("type") == "text":
                t = item.get("text", "")
                try:
                    return json.loads(t)
                except (ValueError, TypeError):
                    texts.append(t)
        return "\n".join(texts)
    return result


def _find_number(obj: Any, keys: List[str]) -> Optional[float]:
    """Recursively search nested dicts/lists for the first numeric value matching any candidate key."""
    if isinstance(obj, dict):
        lowered = {k.lower(): v for k, v in obj.items()}
        for k in keys:
            val = lowered.get(k.lower())
            if isinstance(val, (int, float)) and not isinstance(val, bool):
                return float(val)
            if isinstance(val, dict):
                # Google Health API shapes like {"value": 72} or {"beatsPerMinute": 58}
                for sub_k in ("value", "count", "beatsperminute", "milliseconds", "kilograms", "grams", "hours", "minutes", "percentage", "total", "average", "avg", "latest"):
                    sub = {sk.lower(): sv for sk, sv in val.items()}.get(sub_k)
                    if isinstance(sub, (int, float)) and not isinstance(sub, bool):
                        return float(sub)
        for v in obj.values():
            found = _find_number(v, keys)
            if found is not None:
                return found
    elif isinstance(obj, list):
        for item in obj:
            found = _find_number(item, keys)
            if found is not None:
                return found
    return None


def compute_readiness_score(
    sleep_hours: Optional[float],
    hrv_ms: Optional[float],
    resting_hr: Optional[int],
    sleep_score: Optional[int] = None,
) -> Optional[int]:
    """Compute a 0–100 training readiness score from Fitbit Air recovery metrics."""
    components: List[float] = []
    if sleep_score is not None and 0 < sleep_score <= 100:
        components.append(float(sleep_score))
    elif sleep_hours is not None and sleep_hours > 0:
        # 8h = 95, 7h = 85, 6h = 70, 5h = 52
        components.append(max(25.0, min(98.0, (sleep_hours / 8.0) * 95.0)))

    if hrv_ms is not None and hrv_ms > 0:
        # Map 20..90ms -> 45..98
        hrv_norm = 45.0 + ((min(max(hrv_ms, 20.0), 90.0) - 20.0) / 70.0) * 53.0
        components.append(hrv_norm)

    if resting_hr is not None and 35 <= resting_hr <= 110:
        # Lower resting HR generally correlates with stronger cardiovascular recovery
        rhr_norm = 95.0 - max(0.0, (resting_hr - 50.0) * 1.1)
        components.append(max(40.0, min(96.0, rhr_norm)))

    if not components:
        return None
    return int(round(sum(components) / len(components)))


class FitbitAirMcpClient:
    """
    Streamable HTTP MCP Client (JSON-RPC 2.0) compatible with:
    - BerkKilicoglu/google-health-fitbit-mcp (--http -> /mcp)
    - akshaygoyal/google-health-mcp & partymola/google-health-mcp
    - mcp-fitbit or any custom Google Health / Fitbit Air MCP server
    """

    def __init__(self, server_url: str, auth_token: Optional[str] = None, timeout: float = 15.0):
        self.server_url = server_url.strip()
        self.auth_token = (auth_token or "").strip()
        self.timeout = timeout
        self._session_id: Optional[str] = None
        self._rpc_id = 0

    def _headers(self) -> Dict[str, str]:
        h = {
            "Content-Type": "application/json",
            "Accept": "application/json, text/event-stream",
        }
        if self.auth_token:
            h["Authorization"] = f"Bearer {self.auth_token}"
        if self._session_id:
            h["Mcp-Session-Id"] = self._session_id
        return h

    def _rpc(self, client: httpx.Client, method: str, params: Optional[Dict[str, Any]] = None) -> Dict[str, Any]:
        self._rpc_id += 1
        payload: Dict[str, Any] = {
            "jsonrpc": "2.0",
            "id": self._rpc_id,
            "method": method,
        }
        if params is not None:
            payload["params"] = params
        resp = client.post(self.server_url, headers=self._headers(), json=payload)
        resp.raise_for_status()
        sid = resp.headers.get("mcp-session-id") or resp.headers.get("Mcp-Session-Id")
        if sid:
            self._session_id = sid
        parsed = _parse_mcp_response(resp)
        if "error" in parsed and parsed["error"]:
            raise RuntimeError(f"MCP error on {method}: {parsed['error']}")
        return parsed

    def _initialize(self, client: httpx.Client) -> Dict[str, Any]:
        res = self._rpc(
            client,
            "initialize",
            {
                "protocolVersion": "2025-03-26",
                "capabilities": {},
                "clientInfo": {"name": "IronPulse", "version": "2.1.0"},
            },
        )
        # Fire initialized notification (best-effort)
        try:
            client.post(
                self.server_url,
                headers=self._headers(),
                json={"jsonrpc": "2.0", "method": "notifications/initialized"},
            )
        except Exception:
            pass
        return res.get("result", {})

    def test_connection(self) -> Dict[str, Any]:
        with httpx.Client(timeout=self.timeout) as client:
            init_info = self._initialize(client)
            tools_res = self._rpc(client, "tools/list", {})
            tools_raw = tools_res.get("result", {}).get("tools", [])
            tool_names = [t.get("name") for t in tools_raw if isinstance(t, dict) and t.get("name")]

            paired_device = None
            status_note = None

            if "google_health_list_paired_devices" in tool_names:
                try:
                    dev_res = self._rpc(client, "tools/call", {"name": "google_health_list_paired_devices", "arguments": {}})
                    dev_data = _extract_tool_content(dev_res)
                    paired_device = self._extract_device_name(dev_data)
                except Exception:
                    pass

            if "google_health_connection_status" in tool_names:
                try:
                    st_res = self._rpc(client, "tools/call", {"name": "google_health_connection_status", "arguments": {}})
                    st_data = _extract_tool_content(st_res)
                    status_note = str(st_data)[:240]
                except Exception:
                    pass

            server_info = init_info.get("serverInfo", {})
            return {
                "connected": True,
                "server_name": server_info.get("name", "Fitbit Air MCP Server"),
                "server_version": server_info.get("version", ""),
                "tools": tool_names,
                "tools_count": len(tool_names),
                "paired_device": paired_device or "Fitbit Air",
                "status_note": status_note,
            }

    def sync_daily_metrics(self, target_date: Optional[str] = None) -> Dict[str, Any]:
        date_str = target_date or datetime.date.today().isoformat()
        with httpx.Client(timeout=self.timeout) as client:
            self._initialize(client)
            tools_res = self._rpc(client, "tools/list", {})
            tools_raw = tools_res.get("result", {}).get("tools", [])
            tool_names = {t.get("name") for t in tools_raw if isinstance(t, dict) and t.get("name")}

            combined_raw: Dict[str, Any] = {}
            device_name = "Fitbit Air"

            # 1. Discover paired device (Fitbit Air / Pixel Watch / Aria Air)
            if "google_health_list_paired_devices" in tool_names:
                try:
                    dev = _extract_tool_content(
                        self._rpc(client, "tools/call", {"name": "google_health_list_paired_devices", "arguments": {}})
                    )
                    combined_raw["paired_devices"] = dev
                    found_dev = self._extract_device_name(dev)
                    if found_dev:
                        device_name = found_dev
                except Exception:
                    pass

            # 2. Primary: BerkKilicoglu/google-health-fitbit-mcp unified daily summary
            if "google_health_daily_summary" in tool_names:
                res = self._rpc(
                    client,
                    "tools/call",
                    {"name": "google_health_daily_summary", "arguments": {"date": date_str}},
                )
                combined_raw["daily_summary"] = _extract_tool_content(res)
            else:
                # 3. Fallback: Call granular tools across other Fitbit / Google Health MCP servers
                candidate_calls: List[Tuple[str, Dict[str, Any]]] = [
                    ("get_daily_activity_summary", {"date": date_str}),
                    ("health_get_activity", {"date": date_str}),
                    ("get_heart_rate", {"date": date_str}),
                    ("health_get_heart_rate", {"date": date_str}),
                    ("get_heart_rate_variability", {"date": date_str}),
                    ("get_sleep", {"date": date_str}),
                    ("get_sleep_by_date_range", {"start_date": date_str, "end_date": date_str}),
                    ("get_weight", {"date": date_str}),
                ]
                for t_name, args in candidate_calls:
                    if t_name in tool_names:
                        try:
                            r = self._rpc(client, "tools/call", {"name": t_name, "arguments": args})
                            combined_raw[t_name] = _extract_tool_content(r)
                        except Exception:
                            pass

            if not combined_raw:
                raise RuntimeError(
                    f"Connected to MCP server ({len(tool_names)} tools), but no compatible Fitbit/Google Health tools were found."
                )

            return self._normalize_metrics(date_str, device_name, combined_raw)

    def _extract_device_name(self, dev_data: Any) -> Optional[str]:
        raw_str = json.dumps(dev_data) if not isinstance(dev_data, str) else dev_data
        m = re.search(r"(Fitbit\s+[A-Za-z0-9 ]+|Pixel Watch\s*[0-9]*|Aria\s+Air)", raw_str, re.IGNORECASE)
        if m:
            return m.group(1).strip()
        return None

    def _normalize_metrics(self, date_str: str, device_name: str, raw: Dict[str, Any]) -> Dict[str, Any]:
        steps_val = _find_number(raw, ["steps", "step_count", "stepCount", "totalSteps"])
        azm_val = _find_number(raw, ["active_zone_minutes", "activeZoneMinutes", "active_minutes", "activeMinutes"])
        cals_val = _find_number(raw, ["calories", "total_calories", "totalCalories", "caloriesOut", "calories_burned"])
        rhr_val = _find_number(raw, ["resting_heart_rate", "restingHeartRate", "daily_resting_heart_rate", "rhr"])
        hrv_val = _find_number(raw, ["hrv_ms", "hrv", "daily_heart_rate_variability", "rmssd", "averageHeartRateVariabilityMilliseconds"])
        spo2_val = _find_number(raw, ["spo2", "spo2_pct", "oxygen_saturation", "daily_oxygen_saturation", "averagePercentage"])
        sleep_score_val = _find_number(raw, ["sleep_score", "sleepScore"])

        sleep_hours = _find_number(raw, ["sleep_hours", "sleepHours", "duration_hours"])
        if sleep_hours is None:
            sleep_mins = _find_number(raw, ["sleep_minutes", "minutesAsleep", "totalMinutesAsleep", "sleepMinutes"])
            if sleep_mins is not None:
                sleep_hours = round(sleep_mins / 60.0, 2)

        weight_kg = _find_number(raw, ["weight_kg", "weightKg", "weight"])
        if weight_kg is None:
            weight_grams = _find_number(raw, ["weightGrams", "weight_grams"])
            if weight_grams is not None and weight_grams > 1000:
                weight_kg = round(weight_grams / 1000.0, 2)
        elif weight_kg > 500:
            # Handle Google Health grams passed under a generic "weight" key
            weight_kg = round(weight_kg / 1000.0, 2)

        resting_hr_int = int(round(rhr_val)) if rhr_val is not None else None
        sleep_score_int = int(round(sleep_score_val)) if sleep_score_val is not None else None
        readiness = compute_readiness_score(sleep_hours, hrv_val, resting_hr_int, sleep_score_int)

        return {
            "date_str": date_str,
            "device_name": device_name,
            "steps": int(round(steps_val)) if steps_val is not None else None,
            "active_zone_minutes": int(round(azm_val)) if azm_val is not None else None,
            "calories_burned": int(round(cals_val)) if cals_val is not None else None,
            "resting_heart_rate": resting_hr_int,
            "hrv_ms": round(hrv_val, 1) if hrv_val is not None else None,
            "sleep_hours": round(sleep_hours, 2) if sleep_hours is not None else None,
            "sleep_score": sleep_score_int,
            "spo2_pct": round(spo2_val, 1) if spo2_val is not None else None,
            "weight_kg": round(weight_kg, 2) if weight_kg is not None else None,
            "readiness_score": readiness,
            "raw_summary": raw,
        }
