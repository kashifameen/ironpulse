import datetime
import json
from typing import Any, Dict, List
from sqlalchemy.orm import Session
from app.fitbit_mcp import FitbitAirMcpClient
from app.models import (
    BodyMeasurement,
    CommunityProgram,
    Exercise,
    FitbitAirMetric,
    FitbitMcpConfig,
    User,
    WorkoutPlan,
    WorkoutSession,
    utc_now,
)

MCP_TOOLS: List[Dict[str, Any]] = [
    {
        "name": "ironpulse_get_today_plan",
        "description": "Get the user's active IronPulse workout plan and today's scheduled routine with exercises.",
        "inputSchema": {"type": "object", "properties": {}, "required": []},
    },
    {
        "name": "ironpulse_get_fitbit_air_status",
        "description": "Get the latest synced Fitbit Air readiness score, sleep hours, HRV, resting heart rate, steps, and active zone minutes.",
        "inputSchema": {"type": "object", "properties": {}, "required": []},
    },
    {
        "name": "ironpulse_sync_fitbit_air",
        "description": "Trigger a live sync from the configured Fitbit Air / Google Health MCP server into IronPulse.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "date": {"type": "string", "description": "Optional YYYY-MM-DD date (defaults to today)"},
            },
        },
    },
    {
        "name": "ironpulse_get_recent_workouts",
        "description": "List recent logged workouts with volume, duration, PRs, and heart rate.",
        "inputSchema": {
            "type": "object",
            "properties": {"limit": {"type": "integer", "default": 5}},
        },
    },
    {
        "name": "ironpulse_search_exercises",
        "description": "Search the 876+ IronPulse exercise library by keyword or muscle group.",
        "inputSchema": {
            "type": "object",
            "properties": {
                "query": {"type": "string"},
                "muscle": {"type": "string"},
            },
        },
    },
    {
        "name": "ironpulse_list_community_programs",
        "description": "List the 14 proven community workout programs available in IronPulse (Reddit PPL, Bro Split, PHUL, StrongLifts 5x5, GZCLP, etc.).",
        "inputSchema": {"type": "object", "properties": {}},
    },
    {
        "name": "ironpulse_log_body_weight",
        "description": "Log a new bodyweight measurement into IronPulse's Body Tracker (for example from Fitbit Air / Aria Air).",
        "inputSchema": {
            "type": "object",
            "properties": {
                "body_weight": {"type": "number", "description": "Weight in user's unit (kg by default)"},
                "body_fat_pct": {"type": "number"},
                "notes": {"type": "string"},
            },
            "required": ["body_weight"],
        },
    },
]


def _text_result(data: Any) -> Dict[str, Any]:
    return {
        "content": [{"type": "text", "text": json.dumps(data, indent=2, default=str)}],
        "structuredContent": data if isinstance(data, dict) else {"items": data},
    }


def handle_mcp_jsonrpc(payload: Dict[str, Any], user: User, db: Session) -> Dict[str, Any]:
    rpc_id = payload.get("id")
    method = payload.get("method", "")
    params = payload.get("params") or {}

    if method == "initialize":
        return {
            "jsonrpc": "2.0",
            "id": rpc_id,
            "result": {
                "protocolVersion": "2025-03-26",
                "capabilities": {"tools": {}},
                "serverInfo": {"name": "IronPulse MCP Server", "version": "2.1.0"},
            },
        }

    if method == "ping":
        return {"jsonrpc": "2.0", "id": rpc_id, "result": {}}

    if method == "tools/list":
        return {"jsonrpc": "2.0", "id": rpc_id, "result": {"tools": MCP_TOOLS}}

    if method == "tools/call":
        name = params.get("name")
        args = params.get("arguments") or {}
        try:
            res = _dispatch_tool(name, args, user, db)
            return {"jsonrpc": "2.0", "id": rpc_id, "result": _text_result(res)}
        except Exception as exc:
            return {
                "jsonrpc": "2.0",
                "id": rpc_id,
                "result": {
                    "isError": True,
                    "content": [{"type": "text", "text": f"Error: {exc}"}],
                },
            }

    return {
        "jsonrpc": "2.0",
        "id": rpc_id,
        "error": {"code": -32601, "message": f"Method not found: {method}"},
    }


def _dispatch_tool(name: str, args: Dict[str, Any], user: User, db: Session) -> Any:
    if name == "ironpulse_get_today_plan":
        plan = (
            db.query(WorkoutPlan)
            .filter(WorkoutPlan.user_id == user.id, WorkoutPlan.is_active == True)
            .first()
        )
        if not plan:
            return {"active_plan": None, "message": "No active workout plan set yet."}
        day_keys = ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"]
        today_key = day_keys[datetime.date.today().weekday()]
        today_r = next((r for r in plan.routines if r.day_of_week == today_key), None)
        return {
            "plan_name": plan.name,
            "goal": plan.goal,
            "today": today_key,
            "today_routine": {
                "name": today_r.name,
                "exercises": today_r.exercises_json,
            } if today_r else None,
        }

    if name == "ironpulse_get_fitbit_air_status":
        cfg = db.query(FitbitMcpConfig).filter(FitbitMcpConfig.user_id == user.id).first()
        latest = (
            db.query(FitbitAirMetric)
            .filter(FitbitAirMetric.user_id == user.id)
            .order_by(FitbitAirMetric.date_str.desc(), FitbitAirMetric.synced_at.desc())
            .first()
        )
        return {
            "configured": bool(cfg and cfg.enabled),
            "mcp_server_url": cfg.mcp_server_url if cfg else None,
            "paired_device": cfg.paired_device_name if cfg else None,
            "latest_metrics": {
                "date": latest.date_str,
                "device_name": latest.device_name,
                "readiness_score": latest.readiness_score,
                "steps": latest.steps,
                "active_zone_minutes": latest.active_zone_minutes,
                "calories_burned": latest.calories_burned,
                "resting_heart_rate": latest.resting_heart_rate,
                "hrv_ms": latest.hrv_ms,
                "sleep_hours": latest.sleep_hours,
                "sleep_score": latest.sleep_score,
                "spo2_pct": latest.spo2_pct,
                "weight_kg": latest.weight_kg,
            } if latest else None,
        }

    if name == "ironpulse_sync_fitbit_air":
        cfg = db.query(FitbitMcpConfig).filter(FitbitMcpConfig.user_id == user.id).first()
        if not cfg or not cfg.mcp_server_url:
            raise ValueError("Fitbit Air MCP Server URL is not configured yet.")
        client = FitbitAirMcpClient(cfg.mcp_server_url, cfg.mcp_auth_token)
        data = client.sync_daily_metrics(args.get("date"))
        metric = FitbitAirMetric(
            user_id=user.id,
            date_str=data["date_str"],
            device_name=data["device_name"],
            steps=data["steps"],
            active_zone_minutes=data["active_zone_minutes"],
            calories_burned=data["calories_burned"],
            resting_heart_rate=data["resting_heart_rate"],
            hrv_ms=data["hrv_ms"],
            sleep_hours=data["sleep_hours"],
            sleep_score=data["sleep_score"],
            spo2_pct=data["spo2_pct"],
            weight_kg=data["weight_kg"],
            readiness_score=data["readiness_score"],
            raw_summary=data["raw_summary"],
        )
        db.add(metric)
        cfg.last_synced_at = utc_now()
        cfg.paired_device_name = data["device_name"]
        cfg.last_error = None
        db.commit()
        return data

    if name == "ironpulse_get_recent_workouts":
        limit = int(args.get("limit", 5))
        rows = (
            db.query(WorkoutSession)
            .filter(WorkoutSession.user_id == user.id)
            .order_by(WorkoutSession.started_at.desc())
            .limit(limit)
            .all()
        )
        return [
            {
                "name": s.name,
                "date": s.started_at.isoformat(),
                "duration_seconds": s.duration_seconds,
                "total_volume": s.total_volume,
                "avg_heart_rate": s.avg_heart_rate,
                "sets_count": len(s.sets),
            }
            for s in rows
        ]

    if name == "ironpulse_search_exercises":
        q = (args.get("query") or "").strip()
        muscle = (args.get("muscle") or "").strip().lower()
        rows = db.query(Exercise)
        if q:
            rows = rows.filter(Exercise.name.ilike(f"%{q}%"))
        results = rows.limit(100).all()
        if muscle:
            results = [r for r in results if muscle in [m.lower() for m in (r.primary_muscles or [])]]
        return [{"id": r.id, "name": r.name, "muscles": r.primary_muscles, "equipment": r.equipment} for r in results[:20]]

    if name == "ironpulse_list_community_programs":
        progs = db.query(CommunityProgram).all()
        return [{"id": p.id, "name": p.name, "days_per_week": p.days_per_week, "goal": p.goal, "author": p.author} for p in progs]

    if name == "ironpulse_log_body_weight":
        m = BodyMeasurement(
            user_id=user.id,
            body_weight=float(args["body_weight"]),
            body_fat_pct=float(args["body_fat_pct"]) if args.get("body_fat_pct") is not None else None,
            notes=args.get("notes") or "Logged via MCP",
        )
        db.add(m)
        db.commit()
        return {"status": "saved", "id": m.id, "body_weight": m.body_weight}

    raise ValueError(f"Unknown tool: {name}")
