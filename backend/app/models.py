import datetime
import uuid
from sqlalchemy import (
    Boolean,
    Column,
    DateTime,
    Float,
    ForeignKey,
    Integer,
    JSON,
    String,
    Text,
)
from sqlalchemy.orm import relationship
from app.database import Base


def gen_uuid() -> str:
    return str(uuid.uuid4())


class User(Base):
    __tablename__ = "users"

    id = Column(String, primary_key=True, default=gen_uuid)
    email = Column(String, unique=True, index=True, nullable=False)
    username = Column(String, nullable=False)
    hashed_password = Column(String, nullable=False)
    weight_unit = Column(String, default="kg")  # kg or lb
    default_rest_seconds = Column(Integer, default=90)
    created_at = Column(DateTime, default=datetime.datetime.utcnow)


class Exercise(Base):
    __tablename__ = "exercises"

    id = Column(String, primary_key=True)
    name = Column(String, index=True, nullable=False)
    category = Column(String, index=True, nullable=False, default="strength")
    force = Column(String, nullable=True)
    level = Column(String, index=True, nullable=True)
    mechanic = Column(String, nullable=True)
    equipment = Column(String, index=True, nullable=True)
    primary_muscles = Column(JSON, default=list)
    secondary_muscles = Column(JSON, default=list)
    instructions = Column(JSON, default=list)
    images = Column(JSON, default=list)  # Relative paths or full URLs
    custom_media_url = Column(String, nullable=True)  # Uploaded GIF or MP4
    is_custom = Column(Boolean, default=False)
    user_id = Column(String, ForeignKey("users.id"), nullable=True)


class WorkoutPlan(Base):
    __tablename__ = "workout_plans"

    id = Column(String, primary_key=True, default=gen_uuid)
    user_id = Column(String, ForeignKey("users.id"), index=True, nullable=False)
    name = Column(String, nullable=False)
    goal = Column(String, nullable=False)  # muscle_building, strength, fat_loss, athletic
    split_type = Column(String, nullable=False)  # bro_split, ppl, upper_lower, full_body, custom
    days_per_week = Column(Integer, nullable=False)
    training_days = Column(JSON, default=list)  # e.g. ["MON", "TUE", "THU", "FRI"]
    is_active = Column(Boolean, default=True)
    created_at = Column(DateTime, default=datetime.datetime.utcnow)

    routines = relationship("Routine", back_populates="plan", cascade="all, delete-orphan")


class Routine(Base):
    __tablename__ = "routines"

    id = Column(String, primary_key=True, default=gen_uuid)
    plan_id = Column(String, ForeignKey("workout_plans.id"), nullable=True)
    user_id = Column(String, ForeignKey("users.id"), index=True, nullable=False)
    name = Column(String, nullable=False)
    day_of_week = Column(String, nullable=True)  # MON..SUN
    target_muscles = Column(JSON, default=list)
    order_index = Column(Integer, default=0)
    exercises_json = Column(JSON, default=list)
    # Each entry: {exercise_id, exercise_name, target_sets, target_reps, rest_seconds, notes}

    plan = relationship("WorkoutPlan", back_populates="routines")


class WorkoutSession(Base):
    __tablename__ = "workout_sessions"

    id = Column(String, primary_key=True, default=gen_uuid)
    user_id = Column(String, ForeignKey("users.id"), index=True, nullable=False)
    routine_id = Column(String, nullable=True)
    name = Column(String, nullable=False)
    started_at = Column(DateTime, nullable=False)
    finished_at = Column(DateTime, nullable=True)
    duration_seconds = Column(Integer, default=0)
    total_volume = Column(Float, default=0.0)
    avg_heart_rate = Column(Integer, nullable=True)
    notes = Column(Text, nullable=True)

    sets = relationship("WorkoutSet", back_populates="session", cascade="all, delete-orphan")


class WorkoutSet(Base):
    __tablename__ = "workout_sets"

    id = Column(String, primary_key=True, default=gen_uuid)
    session_id = Column(String, ForeignKey("workout_sessions.id"), index=True, nullable=False)
    exercise_id = Column(String, ForeignKey("exercises.id"), index=True, nullable=False)
    exercise_name = Column(String, nullable=False)
    set_number = Column(Integer, nullable=False)
    set_type = Column(String, default="normal")  # normal, warmup, dropset, failure
    weight = Column(Float, default=0.0)
    reps = Column(Integer, default=0)
    rpe = Column(Float, nullable=True)
    rest_seconds = Column(Integer, default=90)
    is_pr = Column(Boolean, default=False)
    completed = Column(Boolean, default=True)

    session = relationship("WorkoutSession", back_populates="sets")
