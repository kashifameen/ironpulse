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


def utc_now() -> datetime.datetime:
    return datetime.datetime.now(datetime.UTC).replace(tzinfo=None)


class User(Base):
    __tablename__ = "users"

    id = Column(String, primary_key=True, default=gen_uuid)
    email = Column(String, unique=True, index=True, nullable=False)
    username = Column(String, nullable=False)
    hashed_password = Column(String, nullable=False)
    weight_unit = Column(String, default="kg")  # kg or lb
    default_rest_seconds = Column(Integer, default=90)
    created_at = Column(DateTime, default=utc_now)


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
    images = Column(JSON, default=list)
    custom_media_url = Column(String, nullable=True)
    is_custom = Column(Boolean, default=False)
    user_id = Column(String, ForeignKey("users.id"), nullable=True)


class CommunityProgram(Base):
    __tablename__ = "community_programs"

    id = Column(String, primary_key=True)
    name = Column(String, index=True, nullable=False)
    author = Column(String, nullable=False, default="Community")
    source = Column(String, nullable=False, default="IronPulse")
    goal = Column(String, index=True, nullable=False)
    split_type = Column(String, nullable=False)
    difficulty = Column(String, nullable=False, default="Intermediate")
    equipment = Column(String, nullable=False, default="Full Gym")
    days_per_week = Column(Integer, nullable=False)
    training_days = Column(JSON, default=list)
    description = Column(Text, default="")
    progression_note = Column(Text, default="")
    routines_json = Column(JSON, default=list)
    is_official = Column(Boolean, default=True)
    created_at = Column(DateTime, default=utc_now)


class WorkoutPlan(Base):
    __tablename__ = "workout_plans"

    id = Column(String, primary_key=True, default=gen_uuid)
    user_id = Column(String, ForeignKey("users.id"), index=True, nullable=False)
    name = Column(String, nullable=False)
    goal = Column(String, nullable=False)
    split_type = Column(String, nullable=False)
    days_per_week = Column(Integer, nullable=False)
    training_days = Column(JSON, default=list)
    is_active = Column(Boolean, default=True)
    created_at = Column(DateTime, default=utc_now)

    routines = relationship("Routine", back_populates="plan", cascade="all, delete-orphan")


class Routine(Base):
    __tablename__ = "routines"

    id = Column(String, primary_key=True, default=gen_uuid)
    plan_id = Column(String, ForeignKey("workout_plans.id"), nullable=True)
    user_id = Column(String, ForeignKey("users.id"), index=True, nullable=False)
    name = Column(String, nullable=False)
    day_of_week = Column(String, nullable=True)
    target_muscles = Column(JSON, default=list)
    order_index = Column(Integer, default=0)
    exercises_json = Column(JSON, default=list)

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
    set_type = Column(String, default="normal")
    weight = Column(Float, default=0.0)
    reps = Column(Integer, default=0)
    rpe = Column(Float, nullable=True)
    rest_seconds = Column(Integer, default=90)
    is_pr = Column(Boolean, default=False)
    completed = Column(Boolean, default=True)

    session = relationship("WorkoutSession", back_populates="sets")


class BodyMeasurement(Base):
    __tablename__ = "body_measurements"

    id = Column(String, primary_key=True, default=gen_uuid)
    user_id = Column(String, ForeignKey("users.id"), index=True, nullable=False)
    measured_at = Column(DateTime, default=utc_now, index=True)
    body_weight = Column(Float, nullable=True)
    body_fat_pct = Column(Float, nullable=True)
    chest_cm = Column(Float, nullable=True)
    waist_cm = Column(Float, nullable=True)
    arms_cm = Column(Float, nullable=True)
    thighs_cm = Column(Float, nullable=True)
    notes = Column(Text, nullable=True)


class FitbitMcpConfig(Base):
    __tablename__ = "fitbit_mcp_configs"

    user_id = Column(String, ForeignKey("users.id"), primary_key=True)
    mcp_server_url = Column(String, default="http://fitbit-mcp:3000/mcp")
    mcp_auth_token = Column(String, nullable=True)
    enabled = Column(Boolean, default=False)
    paired_device_name = Column(String, nullable=True)
    discovered_tools = Column(JSON, default=list)
    last_synced_at = Column(DateTime, nullable=True)
    last_error = Column(Text, nullable=True)


class FitbitAirMetric(Base):
    __tablename__ = "fitbit_air_metrics"

    id = Column(String, primary_key=True, default=gen_uuid)
    user_id = Column(String, ForeignKey("users.id"), index=True, nullable=False)
    date_str = Column(String, index=True, nullable=False)  # YYYY-MM-DD
    device_name = Column(String, default="Fitbit Air")
    steps = Column(Integer, nullable=True)
    active_zone_minutes = Column(Integer, nullable=True)
    calories_burned = Column(Integer, nullable=True)
    resting_heart_rate = Column(Integer, nullable=True)
    hrv_ms = Column(Float, nullable=True)
    sleep_hours = Column(Float, nullable=True)
    sleep_score = Column(Integer, nullable=True)
    spo2_pct = Column(Float, nullable=True)
    weight_kg = Column(Float, nullable=True)
    readiness_score = Column(Integer, nullable=True)  # 0..100 computed recovery score
    source_label = Column(String, default="Fitbit Air (MCP)")
    synced_at = Column(DateTime, default=utc_now)
    raw_summary = Column(JSON, default=dict)


class NutritionEntry(Base):
    __tablename__ = "nutrition_entries"

    id = Column(String, primary_key=True, default=gen_uuid)
    user_id = Column(String, ForeignKey("users.id"), index=True, nullable=False)
    date_str = Column(String, index=True, nullable=False)  # YYYY-MM-DD
    meal_slot = Column(String, default="snacks")  # breakfast, lunch, dinner, snacks
    name = Column(String, nullable=False)
    brand = Column(String, nullable=True)
    calories = Column(Float, default=0.0)
    protein_g = Column(Float, default=0.0)
    carbs_g = Column(Float, default=0.0)
    fat_g = Column(Float, default=0.0)
    fiber_g = Column(Float, nullable=True)
    sugar_g = Column(Float, nullable=True)
    sodium_mg = Column(Float, nullable=True)
    source = Column(String, default="manual")  # myfitnesspal_csv, health_connect, apple_health, manual
    external_id = Column(String, index=True, nullable=True)
    logged_at = Column(DateTime, default=utc_now)


class UserIntegrationToken(Base):
    __tablename__ = "user_integration_tokens"

    user_id = Column(String, ForeignKey("users.id"), primary_key=True)
    apple_health_token = Column(String, unique=True, index=True, nullable=False)
    created_at = Column(DateTime, default=utc_now)
    last_used_at = Column(DateTime, nullable=True)

