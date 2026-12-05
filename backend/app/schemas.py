import datetime
from typing import Any, Dict, List, Optional
from pydantic import BaseModel, Field


class UserRegister(BaseModel):
    email: str
    username: str
    password: str = Field(min_length=6)


class UserLogin(BaseModel):
    email: str
    password: str


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user_id: str
    username: str
    weight_unit: str


class ExerciseOut(BaseModel):
    id: str
    name: str
    category: str
    force: Optional[str] = None
    level: Optional[str] = None
    mechanic: Optional[str] = None
    equipment: Optional[str] = None
    primary_muscles: List[str] = []
    secondary_muscles: List[str] = []
    instructions: List[str] = []
    image_urls: List[str] = []
    custom_media_url: Optional[str] = None
    is_custom: bool = False


class ExerciseCreate(BaseModel):
    name: str
    category: str = "strength"
    force: Optional[str] = None
    level: Optional[str] = "intermediate"
    mechanic: Optional[str] = "compound"
    equipment: Optional[str] = "barbell"
    primary_muscles: List[str] = []
    secondary_muscles: List[str] = []
    instructions: List[str] = []


class RoutineExerciseItem(BaseModel):
    exercise_id: str
    exercise_name: str
    target_sets: int = 3
    target_reps: str = "8-12"
    rest_seconds: int = 90
    notes: Optional[str] = None


class RoutineOut(BaseModel):
    id: str
    plan_id: Optional[str] = None
    name: str
    day_of_week: Optional[str] = None
    target_muscles: List[str] = []
    order_index: int = 0
    exercises: List[RoutineExerciseItem] = []


class CommunityProgramIn(BaseModel):
    id: Optional[str] = None
    name: str
    author: str = "Community"
    source: str = "User Submitted"
    goal: str = "muscle_building"
    splitType: str = "custom"
    difficulty: str = "Intermediate"
    equipment: str = "Full Gym"
    daysPerWeek: int = 4
    trainingDays: List[str] = ["MON", "TUE", "THU", "FRI"]
    description: str = ""
    progressionNote: str = ""
    routines: List[Dict[str, Any]] = []


class CommunityProgramOut(CommunityProgramIn):
    id: str
    is_official: bool = True


class PlanGenerateRequest(BaseModel):
    name: Optional[str] = None
    goal: str = "muscle_building"
    split_type: str = "bro_split"
    days_per_week: int = Field(default=5, ge=2, le=6)
    training_days: List[str] = ["MON", "TUE", "WED", "THU", "FRI"]
    experience_level: str = "intermediate"
    equipment_profile: str = "full_gym"


class WorkoutPlanOut(BaseModel):
    id: str
    name: str
    goal: str
    split_type: str
    days_per_week: int
    training_days: List[str]
    is_active: bool
    routines: List[RoutineOut] = []


class WorkoutSetIn(BaseModel):
    id: Optional[str] = None
    exercise_id: str
    exercise_name: str
    set_number: int
    set_type: str = "normal"
    weight: float = 0.0
    reps: int = 0
    rpe: Optional[float] = None
    rest_seconds: int = 90
    is_pr: bool = False
    completed: bool = True


class WorkoutSessionIn(BaseModel):
    id: Optional[str] = None
    routine_id: Optional[str] = None
    name: str
    started_at: datetime.datetime
    finished_at: Optional[datetime.datetime] = None
    duration_seconds: int = 0
    avg_heart_rate: Optional[int] = None
    notes: Optional[str] = None
    sets: List[WorkoutSetIn] = []


class WorkoutSessionOut(BaseModel):
    id: str
    routine_id: Optional[str] = None
    name: str
    started_at: datetime.datetime
    finished_at: Optional[datetime.datetime] = None
    duration_seconds: int
    total_volume: float
    avg_heart_rate: Optional[int] = None
    notes: Optional[str] = None
    sets: List[WorkoutSetIn] = []


class BodyMeasurementIn(BaseModel):
    id: Optional[str] = None
    measured_at: Optional[datetime.datetime] = None
    body_weight: Optional[float] = None
    body_fat_pct: Optional[float] = None
    chest_cm: Optional[float] = None
    waist_cm: Optional[float] = None
    arms_cm: Optional[float] = None
    thighs_cm: Optional[float] = None
    notes: Optional[str] = None


class BodyMeasurementOut(BodyMeasurementIn):
    id: str
    measured_at: datetime.datetime


class ProgressionOut(BaseModel):
    exercise_id: str
    sessions_logged: int
    last_weight: Optional[float] = None
    last_reps: Optional[int] = None
    best_e1rm: float = 0.0
    recommended_weight: Optional[float] = None
    recommended_reps: int = 10
    badge: str = "First Time"
    reason: str = "Start with a comfortable working weight and log your reps."
    is_deload_suggested: bool = False
    e1rm_history: List[Dict[str, Any]] = []


class SyncPayload(BaseModel):
    sessions: List[WorkoutSessionIn] = []
    plans: List[WorkoutPlanOut] = []
    measurements: List[BodyMeasurementIn] = []


class SyncResponse(BaseModel):
    synced_sessions: int
    synced_measurements: int = 0
    sessions: List[WorkoutSessionOut]
    plans: List[WorkoutPlanOut]
    measurements: List[BodyMeasurementOut] = []


class FitbitMcpConfigIn(BaseModel):
    mcp_server_url: str = "http://fitbit-mcp:3000/mcp"
    mcp_auth_token: Optional[str] = None
    enabled: bool = True


class FitbitAirMetricOut(BaseModel):
    id: str
    date_str: str
    device_name: str
    steps: Optional[int] = None
    active_zone_minutes: Optional[int] = None
    calories_burned: Optional[int] = None
    resting_heart_rate: Optional[int] = None
    hrv_ms: Optional[float] = None
    sleep_hours: Optional[float] = None
    sleep_score: Optional[int] = None
    spo2_pct: Optional[float] = None
    weight_kg: Optional[float] = None
    readiness_score: Optional[int] = None
    source_label: str = "Fitbit Air (MCP)"
    synced_at: datetime.datetime


class FitbitMcpConfigOut(BaseModel):
    mcp_server_url: str
    has_auth_token: bool = False
    enabled: bool = False
    paired_device_name: Optional[str] = None
    discovered_tools: List[str] = []
    last_synced_at: Optional[datetime.datetime] = None
    last_error: Optional[str] = None
    latest_metric: Optional[FitbitAirMetricOut] = None


class FitbitMcpTestOut(BaseModel):
    connected: bool
    server_name: str = ""
    server_version: str = ""
    tools_count: int = 0
    tools: List[str] = []
    paired_device: Optional[str] = None
    status_note: Optional[str] = None
    error: Optional[str] = None

