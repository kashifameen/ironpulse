import os
import shutil
import uuid
from pathlib import Path
from typing import List, Optional
from fastapi import Depends, FastAPI, File, HTTPException, Query, UploadFile
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles
from sqlalchemy.orm import Session

from app.auth import create_access_token, get_current_user, hash_password, verify_password
from app.config import settings
from app.database import Base, engine, get_db
from app.models import Exercise, Routine, User, WorkoutPlan, WorkoutSession, WorkoutSet
from app.plan_generator import generate_plan_routines
from app.schemas import (
    ExerciseCreate,
    ExerciseOut,
    PlanGenerateRequest,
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

app = FastAPI(title="IronPulse Workout API", version="1.0.0")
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


@app.get("/health")
def health(db: Session = Depends(get_db)):
    count = db.query(Exercise).count()
    return {"status": "ok", "exercises_count": count}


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
    limit: int = Query(default=50, le=200),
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


@app.post("/api/v1/plans/generate", response_model=WorkoutPlanOut)
def generate_plan(
    req: PlanGenerateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    # Deactivate previous active plans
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


@app.post("/api/v1/sync", response_model=SyncResponse)
def sync_data(
    payload: SyncPayload,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    synced = 0
    for s_in in payload.sessions:
        save_workout(s_in, user=user, db=db)
        synced += 1
    sessions = list_workouts(limit=50, user=user, db=db)
    plans = list_plans(user=user, db=db)
    return SyncResponse(synced_sessions=synced, sessions=sessions, plans=plans)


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
