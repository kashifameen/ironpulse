import datetime
import os
import shutil
import uuid
from pathlib import Path
from typing import Any, Dict, List, Optional
from fastapi import Depends, FastAPI, File, HTTPException, Query, Request, Response, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from sqlalchemy.orm import Session

from app.auth import create_access_token, get_current_user, hash_password, verify_password
from app.config import settings
from app.database import Base, engine, get_db
from app.fitbit_mcp import FitbitAirMcpClient
from app.mcp_server import handle_mcp_jsonrpc
from app.models import (
    BodyMeasurement,
    CommunityProgram,
    Exercise,
    FitbitAirMetric,
    FitbitMcpConfig,
    Routine,
    User,
    WorkoutPlan,
    WorkoutSession,
    WorkoutSet,
    utc_now,
)
from app.plan_generator import generate_plan_routines
from app.schemas import (
    BodyMeasurementIn,
    BodyMeasurementOut,
    CommunityProgramIn,
    CommunityProgramOut,
    ExerciseCreate,
    ExerciseOut,
    FitbitAirMetricOut,
    FitbitMcpConfigIn,
    FitbitMcpConfigOut,
    FitbitMcpTestOut,
    PlanGenerateRequest,
    ProgressionOut,
    RoutineOut,
    SyncPayload,
    SyncResponse,
    TokenResponse,
    UserLogin,
    UserRegister,
    WorkoutPlanOut,
    WorkoutSessionIn,
    WorkoutSessionOut,
    WorkoutSetIn,
)

Base.metadata.create_all(bind=engine)
Path(settings.media_dir).mkdir(parents=True, exist_ok=True)

app = FastAPI(title="IronPulse Workout API", version="2.1.0")
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)
app.mount("/media", StaticFiles(directory=settings.media_dir), name="media")


def _exercise_to_out(ex: Exercise) -> ExerciseOut:
    base = settings.exercise_image_base_url.rstrip("/")
    image_urls = [
        img if img.startswith("http") or img.startswith("/") else f"{base}/{img}"
        for img in (ex.images or [])
    ]
    return ExerciseOut(
        id=ex.id,
        name=ex.name,
        category=ex.category,
        force=ex.force,
        level=ex.level,
        mechanic=ex.mechanic,
        equipment=ex.equipment,
        primary_muscles=ex.primary_muscles or [],
        secondary_muscles=ex.secondary_muscles or [],
        instructions=ex.instructions or [],
        image_urls=image_urls,
        custom_media_url=ex.custom_media_url,
        is_custom=ex.is_custom,
    )


def _program_to_out(p: CommunityProgram) -> CommunityProgramOut:
    return CommunityProgramOut(
        id=p.id,
        name=p.name,
        author=p.author,
        source=p.source,
        goal=p.goal,
        splitType=p.split_type,
        difficulty=p.difficulty,
        equipment=p.equipment,
        daysPerWeek=p.days_per_week,
        trainingDays=p.training_days or [],
        description=p.description or "",
        progressionNote=p.progression_note or "",
        routines=p.routines_json or [],
        is_official=p.is_official,
    )


def _plan_to_out(plan: WorkoutPlan) -> WorkoutPlanOut:
    routines = sorted(plan.routines, key=lambda r: r.order_index)
    return WorkoutPlanOut(
        id=plan.id,
        name=plan.name,
        goal=plan.goal,
        split_type=plan.split_type,
        days_per_week=plan.days_per_week,
        training_days=plan.training_days or [],
        is_active=plan.is_active,
        routines=[
            RoutineOut(
                id=r.id,
                plan_id=r.plan_id,
                name=r.name,
                day_of_week=r.day_of_week,
                target_muscles=r.target_muscles or [],
                order_index=r.order_index,
                exercises=r.exercises_json or [],
            )
            for r in routines
        ],
    )


def _session_to_out(s: WorkoutSession) -> WorkoutSessionOut:
    return WorkoutSessionOut(
        id=s.id,
        routine_id=s.routine_id,
        name=s.name,
        started_at=s.started_at,
        finished_at=s.finished_at,
        duration_seconds=s.duration_seconds,
        total_volume=s.total_volume,
        avg_heart_rate=s.avg_heart_rate,
        notes=s.notes,
        sets=[
            WorkoutSetIn(
                id=st.id,
                exercise_id=st.exercise_id,
                exercise_name=st.exercise_name,
                set_number=st.set_number,
                set_type=st.set_type,
                weight=st.weight,
                reps=st.reps,
                rpe=st.rpe,
                rest_seconds=st.rest_seconds,
                is_pr=st.is_pr,
                completed=st.completed,
            )
            for st in s.sets
        ],
    )


def _measurement_to_out(m: BodyMeasurement) -> BodyMeasurementOut:
    return BodyMeasurementOut(
        id=m.id,
        measured_at=m.measured_at,
        body_weight=m.body_weight,
        body_fat_pct=m.body_fat_pct,
        chest_cm=m.chest_cm,
        waist_cm=m.waist_cm,
        arms_cm=m.arms_cm,
        thighs_cm=m.thighs_cm,
        notes=m.notes,
    )


@app.get("/health")
def health(db: Session = Depends(get_db)):
    ex_count = db.query(Exercise).count()
    prog_count = db.query(CommunityProgram).count()
    return {
        "status": "ok",
        "version": "2.0.0",
        "exercises_count": ex_count,
        "programs_count": prog_count,
    }


@app.post("/api/v1/auth/register", response_model=TokenResponse)
def register(payload: UserRegister, db: Session = Depends(get_db)):
    if db.query(User).filter(User.email == payload.email.lower()).first():
        raise HTTPException(status_code=400, detail="Email already registered")
    user = User(
        email=payload.email.lower(),
        username=payload.username,
        hashed_password=hash_password(payload.password),
    )
    db.add(user)
    db.commit()
    db.refresh(user)
    token = create_access_token(user.id)
    return TokenResponse(
        access_token=token,
        user_id=user.id,
        username=user.username,
        weight_unit=user.weight_unit,
    )


@app.post("/api/v1/auth/login", response_model=TokenResponse)
def login(payload: UserLogin, db: Session = Depends(get_db)):
    user = db.query(User).filter(User.email == payload.email.lower()).first()
    if not user or not verify_password(payload.password, user.hashed_password):
        raise HTTPException(status_code=401, detail="Invalid email or password")
    token = create_access_token(user.id)
    return TokenResponse(
        access_token=token,
        user_id=user.id,
        username=user.username,
        weight_unit=user.weight_unit,
    )


@app.get("/api/v1/exercises", response_model=List[ExerciseOut])
def search_exercises(
    q: Optional[str] = Query(default=None),
    muscle: Optional[str] = Query(default=None),
    equipment: Optional[str] = Query(default=None),
    category: Optional[str] = Query(default=None),
    level: Optional[str] = Query(default=None),
    limit: int = Query(default=50, ge=1, le=2000),
    offset: int = Query(default=0, ge=0),
    db: Session = Depends(get_db),
):
    query = db.query(Exercise)
    if q:
        query = query.filter(Exercise.name.ilike(f"%{q}%"))
    if equipment:
        query = query.filter(Exercise.equipment == equipment)
    if category:
        query = query.filter(Exercise.category == category)
    if level:
        query = query.filter(Exercise.level == level)

    rows = query.order_by(Exercise.name.asc()).all()
    if muscle:
        m_low = muscle.lower()
        rows = [
            r for r in rows
            if m_low in [m.lower() for m in (r.primary_muscles or [])]
            or m_low in [m.lower() for m in (r.secondary_muscles or [])]
        ]
    return [_exercise_to_out(r) for r in rows[offset : offset + limit]]


@app.get("/api/v1/exercises/{exercise_id}", response_model=ExerciseOut)
def get_exercise(exercise_id: str, db: Session = Depends(get_db)):
    ex = db.query(Exercise).filter(Exercise.id == exercise_id).first()
    if not ex:
        raise HTTPException(status_code=404, detail="Exercise not found")
    return _exercise_to_out(ex)


@app.get("/api/v1/exercises/{exercise_id}/progression", response_model=ProgressionOut)
def get_exercise_progression(
    exercise_id: str,
    target_reps: str = Query(default="8-12"),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    sessions = (
        db.query(WorkoutSession)
        .filter(WorkoutSession.user_id == user.id)
        .order_by(WorkoutSession.started_at.desc())
        .all()
    )
    history_points = []
    last_working_sets = []
    best_e1rm = 0.0

    for s in sessions:
        working = [
            st for st in s.sets
            if st.exercise_id == exercise_id and st.completed and st.set_type != "warmup" and st.reps > 0
        ]
        if not working:
            continue
        if not last_working_sets:
            last_working_sets = working
        session_best_1rm = max(st.weight * (1.0 + st.reps / 30.0) for st in working)
        best_e1rm = max(best_e1rm, session_best_1rm)
        history_points.append({
            "date": s.started_at.isoformat(),
            "e1rm": round(session_best_1rm, 1),
            "max_weight": max(st.weight for st in working),
            "volume": round(sum(st.weight * st.reps for st in working), 1),
        })

    if not last_working_sets:
        return ProgressionOut(exercise_id=exercise_id, sessions_logged=0)

    parts = target_reps.replace("+", "").split("-")
    min_rep = int(parts[0]) if parts[0].isdigit() else 8
    max_rep = int(parts[1]) if len(parts) > 1 and parts[1].isdigit() else min_rep

    top_weight = max(st.weight for st in last_working_sets)
    avg_reps = round(sum(st.reps for st in last_working_sets) / len(last_working_sets))
    all_hit_top = all(st.reps >= max_rep for st in last_working_sets)
    avg_rpe = [st.rpe for st in last_working_sets if st.rpe is not None]
    too_hard = bool(avg_rpe) and (sum(avg_rpe) / len(avg_rpe)) >= 9.5

    # Stall detection over last 3 sessions
    is_deload = False
    if len(history_points) >= 3:
        recent_1rms = [p["e1rm"] for p in history_points[:3]]
        if recent_1rms[0] <= recent_1rms[1] <= recent_1rms[2]:
            is_deload = True

    increment = 2.5 if user.weight_unit == "kg" else 5.0
    if is_deload:
        rec_weight = round((top_weight * 0.9) * 2) / 2
        rec_reps = min_rep
        badge = "Deload Suggested"
        reason = "e1RM plateaued for 3 sessions — lighten by 10% to recover and rebound stronger."
    elif all_hit_top and not too_hard:
        rec_weight = top_weight + increment
        rec_reps = min_rep
        badge = f"Level Up +{increment:g} {user.weight_unit}"
        reason = f"You hit {max_rep}+ reps across all working sets last time. Time to add load!"
    elif avg_reps >= min_rep and not too_hard:
        rec_weight = top_weight
        rec_reps = min(max_rep, avg_reps + 1)
        badge = "Push +1 Rep"
        reason = f"Keep {top_weight:g} {user.weight_unit} and aim for {rec_reps} clean reps per set."
    else:
        rec_weight = top_weight
        rec_reps = max(min_rep, avg_reps)
        badge = "Consolidate"
        reason = "High effort or below target rep floor — nail clean form at this load."

    return ProgressionOut(
        exercise_id=exercise_id,
        sessions_logged=len(history_points),
        last_weight=top_weight,
        last_reps=avg_reps,
        best_e1rm=round(best_e1rm, 1),
        recommended_weight=rec_weight,
        recommended_reps=rec_reps,
        badge=badge,
        reason=reason,
        is_deload_suggested=is_deload,
        e1rm_history=list(reversed(history_points[:12])),
    )


@app.post("/api/v1/exercises", response_model=ExerciseOut)
def create_custom_exercise(
    payload: ExerciseCreate,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    ex = Exercise(
        id=f"custom_{uuid.uuid4().hex[:10]}",
        name=payload.name,
        category=payload.category,
        force=payload.force,
        level=payload.level,
        mechanic=payload.mechanic,
        equipment=payload.equipment,
        primary_muscles=payload.primary_muscles,
        secondary_muscles=payload.secondary_muscles,
        instructions=payload.instructions,
        images=[],
        is_custom=True,
        user_id=user.id,
    )
    db.add(ex)
    db.commit()
    db.refresh(ex)
    return _exercise_to_out(ex)


@app.post("/api/v1/exercises/{exercise_id}/media", response_model=ExerciseOut)
def upload_exercise_media(
    exercise_id: str,
    file: UploadFile = File(...),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    ex = db.query(Exercise).filter(Exercise.id == exercise_id).first()
    if not ex:
        raise HTTPException(status_code=404, detail="Exercise not found")

    ext = os.path.splitext(file.filename or "")[1].lower()
    if ext not in {".gif", ".mp4", ".webm", ".webp", ".png", ".jpg", ".jpeg"}:
        raise HTTPException(status_code=400, detail="Unsupported media format")

    filename = f"{exercise_id}_{uuid.uuid4().hex[:8]}{ext}"
    dest = Path(settings.media_dir) / filename
    with dest.open("wb") as buffer:
        shutil.copyfileobj(file.file, buffer)

    ex.custom_media_url = f"/media/{filename}"
    db.commit()
    db.refresh(ex)
    return _exercise_to_out(ex)


@app.get("/api/v1/programs", response_model=List[CommunityProgramOut])
def list_community_programs(
    goal: Optional[str] = Query(default=None),
    days: Optional[int] = Query(default=None),
    q: Optional[str] = Query(default=None),
    db: Session = Depends(get_db),
):
    query = db.query(CommunityProgram)
    if goal:
        query = query.filter(CommunityProgram.goal == goal)
    if days:
        query = query.filter(CommunityProgram.days_per_week == days)
    if q:
        query = query.filter(CommunityProgram.name.ilike(f"%{q}%"))
    rows = query.order_by(CommunityProgram.is_official.desc(), CommunityProgram.name.asc()).all()
    return [_program_to_out(p) for p in rows]


@app.post("/api/v1/programs", response_model=CommunityProgramOut)
def publish_community_program(
    payload: CommunityProgramIn,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    prog = CommunityProgram(
        id=payload.id or f"prog_{uuid.uuid4().hex[:10]}",
        name=payload.name,
        author=payload.author or user.username,
        source=payload.source or "Self-Hosted Library",
        goal=payload.goal,
        split_type=payload.splitType,
        difficulty=payload.difficulty,
        equipment=payload.equipment,
        days_per_week=payload.daysPerWeek,
        training_days=payload.trainingDays,
        description=payload.description,
        progression_note=payload.progressionNote,
        routines_json=payload.routines,
        is_official=False,
    )
    db.merge(prog)
    db.commit()
    saved = db.query(CommunityProgram).filter(CommunityProgram.id == prog.id).first()
    return _program_to_out(saved)


@app.post("/api/v1/plans/generate", response_model=WorkoutPlanOut)
def generate_plan(
    req: PlanGenerateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    db.query(WorkoutPlan).filter(
        WorkoutPlan.user_id == user.id, WorkoutPlan.is_active == True
    ).update({"is_active": False})

    generated_routines = generate_plan_routines(db, req)
    plan_name = req.name or f"{req.split_type.replace('_', ' ').title()} - {req.goal.replace('_', ' ').title()}"
    plan = WorkoutPlan(
        user_id=user.id,
        name=plan_name,
        goal=req.goal,
        split_type=req.split_type,
        days_per_week=len(generated_routines),
        training_days=[r["day_of_week"] for r in generated_routines],
        is_active=True,
    )
    db.add(plan)
    db.flush()

    for r_data in generated_routines:
        db.add(
            Routine(
                plan_id=plan.id,
                user_id=user.id,
                name=r_data["name"],
                day_of_week=r_data["day_of_week"],
                target_muscles=r_data["target_muscles"],
                order_index=r_data["order_index"],
                exercises_json=r_data["exercises"],
            )
        )

    db.commit()
    db.refresh(plan)
    return _plan_to_out(plan)


@app.get("/api/v1/plans", response_model=List[WorkoutPlanOut])
def list_plans(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    plans = (
        db.query(WorkoutPlan)
        .filter(WorkoutPlan.user_id == user.id)
        .order_by(WorkoutPlan.created_at.desc())
        .all()
    )
    return [_plan_to_out(p) for p in plans]


@app.post("/api/v1/workouts", response_model=WorkoutSessionOut)
def save_workout(
    payload: WorkoutSessionIn,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    total_vol = sum(
        (st.weight * st.reps)
        for st in payload.sets
        if st.completed and st.set_type != "warmup"
    )
    session = WorkoutSession(
        id=payload.id or str(uuid.uuid4()),
        user_id=user.id,
        routine_id=payload.routine_id,
        name=payload.name,
        started_at=payload.started_at,
        finished_at=payload.finished_at,
        duration_seconds=payload.duration_seconds,
        total_volume=total_vol,
        avg_heart_rate=payload.avg_heart_rate,
        notes=payload.notes,
    )
    db.merge(session)
    db.query(WorkoutSet).filter(WorkoutSet.session_id == session.id).delete()
    for st in payload.sets:
        db.add(
            WorkoutSet(
                id=st.id or str(uuid.uuid4()),
                session_id=session.id,
                exercise_id=st.exercise_id,
                exercise_name=st.exercise_name,
                set_number=st.set_number,
                set_type=st.set_type,
                weight=st.weight,
                reps=st.reps,
                rpe=st.rpe,
                rest_seconds=st.rest_seconds,
                is_pr=st.is_pr,
                completed=st.completed,
            )
        )
    db.commit()
    saved = db.query(WorkoutSession).filter(WorkoutSession.id == session.id).first()
    return _session_to_out(saved)


@app.get("/api/v1/workouts", response_model=List[WorkoutSessionOut])
def list_workouts(
    limit: int = Query(default=30, le=100),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    rows = (
        db.query(WorkoutSession)
        .filter(WorkoutSession.user_id == user.id)
        .order_by(WorkoutSession.started_at.desc())
        .limit(limit)
        .all()
    )
    return [_session_to_out(s) for s in rows]


@app.post("/api/v1/measurements", response_model=BodyMeasurementOut)
def save_measurement(
    payload: BodyMeasurementIn,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    m = BodyMeasurement(
        id=payload.id or str(uuid.uuid4()),
        user_id=user.id,
        measured_at=payload.measured_at or utc_now(),
        body_weight=payload.body_weight,
        body_fat_pct=payload.body_fat_pct,
        chest_cm=payload.chest_cm,
        waist_cm=payload.waist_cm,
        arms_cm=payload.arms_cm,
        thighs_cm=payload.thighs_cm,
        notes=payload.notes,
    )
    db.merge(m)
    db.commit()
    saved = db.query(BodyMeasurement).filter(BodyMeasurement.id == m.id).first()
    return _measurement_to_out(saved)


@app.get("/api/v1/measurements", response_model=List[BodyMeasurementOut])
def list_measurements(
    limit: int = Query(default=60, le=200),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    rows = (
        db.query(BodyMeasurement)
        .filter(BodyMeasurement.user_id == user.id)
        .order_by(BodyMeasurement.measured_at.desc())
        .limit(limit)
        .all()
    )
    return [_measurement_to_out(m) for m in rows]


@app.post("/api/v1/sync", response_model=SyncResponse)
def sync_data(
    payload: SyncPayload,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    synced_sessions = 0
    for s_in in payload.sessions:
        save_workout(s_in, user=user, db=db)
        synced_sessions += 1
    synced_measurements = 0
    for m_in in payload.measurements:
        save_measurement(m_in, user=user, db=db)
        synced_measurements += 1

    sessions = list_workouts(limit=50, user=user, db=db)
    plans = list_plans(user=user, db=db)
    measurements = list_measurements(limit=60, user=user, db=db)
    return SyncResponse(
        synced_sessions=synced_sessions,
        synced_measurements=synced_measurements,
        sessions=sessions,
        plans=plans,
        measurements=measurements,
    )


@app.get("/api/v1/analytics/summary")
def analytics_summary(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    sessions = db.query(WorkoutSession).filter(WorkoutSession.user_id == user.id).all()
    total_workouts = len(sessions)
    total_volume = sum(s.total_volume for s in sessions)
    total_duration = sum(s.duration_seconds for s in sessions)
    total_prs = sum(1 for s in sessions for st in s.sets if st.is_pr)
    return {
        "total_workouts": total_workouts,
        "total_volume": round(total_volume, 1),
        "total_duration_seconds": total_duration,
        "total_prs": total_prs,
    }


def _fitbit_metric_to_out(m: FitbitAirMetric) -> FitbitAirMetricOut:
    return FitbitAirMetricOut(
        id=m.id,
        date_str=m.date_str,
        device_name=m.device_name or "Fitbit Air",
        steps=m.steps,
        active_zone_minutes=m.active_zone_minutes,
        calories_burned=m.calories_burned,
        resting_heart_rate=m.resting_heart_rate,
        hrv_ms=m.hrv_ms,
        sleep_hours=m.sleep_hours,
        sleep_score=m.sleep_score,
        spo2_pct=m.spo2_pct,
        weight_kg=m.weight_kg,
        readiness_score=m.readiness_score,
        source_label=m.source_label or "Fitbit Air (MCP)",
        synced_at=m.synced_at,
    )


@app.get("/api/v1/integrations/fitbit-mcp", response_model=FitbitMcpConfigOut)
def get_fitbit_mcp_config(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    cfg = db.query(FitbitMcpConfig).filter(FitbitMcpConfig.user_id == user.id).first()
    latest = (
        db.query(FitbitAirMetric)
        .filter(FitbitAirMetric.user_id == user.id)
        .order_by(FitbitAirMetric.date_str.desc(), FitbitAirMetric.synced_at.desc())
        .first()
    )
    if not cfg:
        return FitbitMcpConfigOut(
            mcp_server_url="http://fitbit-mcp:3000/mcp",
            latest_metric=_fitbit_metric_to_out(latest) if latest else None,
        )
    return FitbitMcpConfigOut(
        mcp_server_url=cfg.mcp_server_url,
        has_auth_token=bool(cfg.mcp_auth_token),
        enabled=cfg.enabled,
        paired_device_name=cfg.paired_device_name,
        discovered_tools=cfg.discovered_tools or [],
        last_synced_at=cfg.last_synced_at,
        last_error=cfg.last_error,
        latest_metric=_fitbit_metric_to_out(latest) if latest else None,
    )


@app.put("/api/v1/integrations/fitbit-mcp", response_model=FitbitMcpConfigOut)
def update_fitbit_mcp_config(
    payload: FitbitMcpConfigIn,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    cfg = db.query(FitbitMcpConfig).filter(FitbitMcpConfig.user_id == user.id).first()
    if not cfg:
        cfg = FitbitMcpConfig(user_id=user.id)
        db.add(cfg)
    cfg.mcp_server_url = payload.mcp_server_url.strip()
    if payload.mcp_auth_token is not None:
        cfg.mcp_auth_token = payload.mcp_auth_token.strip() or None
    cfg.enabled = payload.enabled
    db.commit()
    return get_fitbit_mcp_config(user=user, db=db)


@app.post("/api/v1/integrations/fitbit-mcp/test", response_model=FitbitMcpTestOut)
def test_fitbit_mcp(
    payload: Optional[FitbitMcpConfigIn] = None,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    cfg = db.query(FitbitMcpConfig).filter(FitbitMcpConfig.user_id == user.id).first()
    url = (payload.mcp_server_url if payload else None) or (cfg.mcp_server_url if cfg else "http://fitbit-mcp:3000/mcp")
    token = (payload.mcp_auth_token if payload and payload.mcp_auth_token is not None else None)
    if token is None and cfg:
        token = cfg.mcp_auth_token
    try:
        info = FitbitAirMcpClient(url, token).test_connection()
        if not cfg:
            cfg = FitbitMcpConfig(user_id=user.id, mcp_server_url=url, mcp_auth_token=token, enabled=True)
            db.add(cfg)
        cfg.mcp_server_url = url
        cfg.paired_device_name = info.get("paired_device")
        cfg.discovered_tools = info.get("tools", [])
        cfg.last_error = None
        db.commit()
        return FitbitMcpTestOut(**info)
    except Exception as exc:
        if cfg:
            cfg.last_error = str(exc)
            db.commit()
        return FitbitMcpTestOut(connected=False, error=str(exc))


@app.post("/api/v1/integrations/fitbit-mcp/sync", response_model=FitbitAirMetricOut)
def sync_fitbit_air_via_mcp(
    date: Optional[str] = Query(default=None),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    cfg = db.query(FitbitMcpConfig).filter(FitbitMcpConfig.user_id == user.id).first()
    if not cfg or not cfg.mcp_server_url:
        raise HTTPException(status_code=400, detail="Configure your Fitbit Air MCP server URL first.")
    try:
        data = FitbitAirMcpClient(cfg.mcp_server_url, cfg.mcp_auth_token).sync_daily_metrics(date)
    except Exception as exc:
        cfg.last_error = str(exc)
        db.commit()
        raise HTTPException(status_code=502, detail=f"Fitbit Air MCP sync failed: {exc}")

    existing = (
        db.query(FitbitAirMetric)
        .filter(FitbitAirMetric.user_id == user.id, FitbitAirMetric.date_str == data["date_str"])
        .first()
    )
    if existing:
        metric = existing
    else:
        metric = FitbitAirMetric(user_id=user.id, date_str=data["date_str"])
        db.add(metric)

    metric.device_name = data["device_name"]
    metric.steps = data["steps"]
    metric.active_zone_minutes = data["active_zone_minutes"]
    metric.calories_burned = data["calories_burned"]
    metric.resting_heart_rate = data["resting_heart_rate"]
    metric.hrv_ms = data["hrv_ms"]
    metric.sleep_hours = data["sleep_hours"]
    metric.sleep_score = data["sleep_score"]
    metric.spo2_pct = data["spo2_pct"]
    metric.weight_kg = data["weight_kg"]
    metric.readiness_score = data["readiness_score"]
    metric.synced_at = utc_now()
    metric.raw_summary = data["raw_summary"]

    # Auto-import Fitbit / Aria Air weight into Body Tracker if present
    if data["weight_kg"] is not None:
        auto_id = f"fitbit_weight_{user.id[:8]}_{data['date_str']}"
        db.merge(
            BodyMeasurement(
                id=auto_id,
                user_id=user.id,
                measured_at=utc_now(),
                body_weight=data["weight_kg"],
                notes=f"Synced from {data['device_name']} via MCP",
            )
        )

    cfg.paired_device_name = data["device_name"]
    cfg.last_synced_at = utc_now()
    cfg.last_error = None
    db.commit()
    db.refresh(metric)
    return _fitbit_metric_to_out(metric)


@app.get("/api/v1/integrations/fitbit-mcp/metrics", response_model=List[FitbitAirMetricOut])
def list_fitbit_air_metrics(
    limit: int = Query(default=30, le=90),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    rows = (
        db.query(FitbitAirMetric)
        .filter(FitbitAirMetric.user_id == user.id)
        .order_by(FitbitAirMetric.date_str.desc())
        .limit(limit)
        .all()
    )
    return [_fitbit_metric_to_out(m) for m in rows]


@app.get("/api/v1/nutrition/fatsecret/status")
async def fatsecret_proxy_status(request: Request):
    """Returns FatSecret OAuth2 proxy connectivity & active scopes without exposing secrets."""
    from app.barcode_proxy import get_fatsecret_status

    client_id = (request.headers.get("X-FatSecret-Client-Id") or settings.fatsecret_client_id or "").strip()
    client_secret = (request.headers.get("X-FatSecret-Client-Secret") or settings.fatsecret_client_secret or "").strip()
    return await get_fatsecret_status(client_id, client_secret)


@app.get("/api/v1/nutrition/fatsecret/search")
async def proxy_fatsecret_search(
    request: Request,
    q: str = Query(..., min_length=2),
    limit: int = Query(default=6, ge=1, le=12),
):
    """Static-IP VPS proxy for FatSecret 1.9M-food database search with full food/v4 servings."""
    from app.barcode_proxy import search_fatsecret_foods

    client_id = (request.headers.get("X-FatSecret-Client-Id") or settings.fatsecret_client_id or "").strip()
    client_secret = (request.headers.get("X-FatSecret-Client-Secret") or settings.fatsecret_client_secret or "").strip()
    if not client_id or not client_secret:
        raise HTTPException(status_code=503, detail="FatSecret API credentials not configured")

    items = await search_fatsecret_foods(q, client_id=client_id, client_secret=client_secret, max_results=limit)
    return {"items": items}


@app.get("/api/v1/nutrition/fatsecret/barcode/{barcode}")
async def proxy_fatsecret_barcode(
    barcode: str,
    request: Request,
    region: str = Query(default="GB"),
):
    """Static-IP VPS proxy for FatSecret Platform OAuth2 barcode lookup (direct + basic-scope UPC bridge)."""
    from app.barcode_proxy import lookup_fatsecret_barcode, normalize_region

    client_id = (request.headers.get("X-FatSecret-Client-Id") or settings.fatsecret_client_id or "").strip()
    client_secret = (request.headers.get("X-FatSecret-Client-Secret") or settings.fatsecret_client_secret or "").strip()
    if not client_id or not client_secret:
        raise HTTPException(status_code=503, detail="FatSecret API credentials not configured")

    safe_region = normalize_region(region)
    result = await lookup_fatsecret_barcode(barcode, region=safe_region, client_id=client_id, client_secret=client_secret)
    if not result:
        raise HTTPException(status_code=404, detail="Barcode not found in FatSecret")
    return result


@app.post("/mcp")
async def ironpulse_mcp_endpoint(
    request: Request,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    """Streamable HTTP Model Context Protocol (MCP) server endpoint for IronPulse."""
    payload: Dict[str, Any] = await request.json()
    if payload.get("id") is None and str(payload.get("method", "")).startswith("notifications/"):
        return Response(status_code=202)
    return handle_mcp_jsonrpc(payload, user=user, db=db)


def _resolve_static_dir(*candidates: Path) -> Optional[Path]:
    for cand in candidates:
        if cand.is_dir():
            return cand
    return None


_REPO_ROOT = Path(__file__).resolve().parents[2]
_COOKING_DIR = _resolve_static_dir(
    Path("/app/cooking"),
    _REPO_ROOT / "android" / "mobile" / "src" / "main" / "assets" / "www",
)
_WEB_DIR = _resolve_static_dir(
    Path("/app/web"),
    _REPO_ROOT / "web",
)

if _COOKING_DIR is not None:
    app.mount("/cooking", StaticFiles(directory=str(_COOKING_DIR), html=True), name="cooking")

if _WEB_DIR is not None:
    app.mount("/", StaticFiles(directory=str(_WEB_DIR), html=True), name="web")


