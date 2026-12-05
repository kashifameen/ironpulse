import datetime
from typing import List, Optional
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


class PlanGenerateRequest(BaseModel):
    name: Optional[str] = None
    goal: str = "muscle_building"  # muscle_building, strength, fat_loss, athletic
    split_type: str = "bro_split"  # bro_split, ppl, upper_lower, full_body, auto
    days_per_week: int = Field(default=5, ge=2, le=6)
    training_days: List[str] = ["MON", "TUE", "WED", "THU", "FRI"]
    experience_level: str = "intermediate"  # beginner, intermediate, expert
    equipment_profile: str = "full_gym"  # full_gym, dumbbells_only, bodyweight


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


class SyncPayload(BaseModel):
    sessions: List[WorkoutSessionIn] = []
    plans: List[WorkoutPlanOut] = []


class SyncResponse(BaseModel):
    synced_sessions: int
    sessions: List[WorkoutSessionOut]
    plans: List[WorkoutPlanOut]
