from typing import Dict, List, Tuple
from sqlalchemy.orm import Session
from app.models import Exercise
from app.schemas import PlanGenerateRequest


GOAL_PRESETS: Dict[str, Dict] = {
    "muscle_building": {
        "compound_sets": 4,
        "compound_reps": "8-10",
        "compound_rest": 120,
        "iso_sets": 3,
        "iso_reps": "10-15",
        "iso_rest": 75,
        "label": "Hypertrophy",
    },
    "strength": {
        "compound_sets": 5,
        "compound_reps": "3-5",
        "compound_rest": 180,
        "iso_sets": 3,
        "iso_reps": "6-10",
        "iso_rest": 120,
        "label": "Strength",
    },
    "fat_loss": {
        "compound_sets": 3,
        "compound_reps": "12-15",
        "compound_rest": 60,
        "iso_sets": 3,
        "iso_reps": "15-20",
        "iso_rest": 45,
        "label": "Fat Loss",
    },
    "athletic": {
        "compound_sets": 4,
        "compound_reps": "6-8",
        "compound_rest": 120,
        "iso_sets": 3,
        "iso_reps": "10-12",
        "iso_rest": 75,
        "label": "Athletic",
    },
}

EQUIPMENT_MAP: Dict[str, set] = {
    "full_gym": {
        "barbell", "dumbbell", "cable", "machine", "body only",
        "e-z curl bar", "kettlebells", "bands", "other", None,
    },
    "dumbbells_only": {"dumbbell", "body only", None},
    "bodyweight": {"body only", None},
}


def _split_templates(split_type: str, days: int) -> List[Tuple[str, List[str]]]:
    if split_type == "auto":
        if days <= 3:
            split_type = "full_body"
        elif days == 4:
            split_type = "upper_lower"
        elif days == 5:
            split_type = "bro_split"
        else:
            split_type = "ppl"

    if split_type == "bro_split":
        base = [
            ("Chest Day", ["chest", "triceps"]),
            ("Back Day", ["lats", "middle back", "lower back"]),
            ("Legs Day", ["quadriceps", "hamstrings", "glutes", "calves"]),
            ("Shoulders & Abs", ["shoulders", "traps", "abdominals"]),
            ("Arms Day (Biceps & Triceps)", ["biceps", "triceps", "forearms"]),
            ("Weak Points & Conditioning", ["chest", "lats", "abdominals"]),
        ]
        if days == 4:
            return [
                ("Chest & Triceps", ["chest", "triceps"]),
                ("Back & Biceps", ["lats", "middle back", "biceps"]),
                ("Legs & Calves", ["quadriceps", "hamstrings", "glutes", "calves"]),
                ("Shoulders & Abs", ["shoulders", "traps", "abdominals"]),
            ]
        return base[:days]

    if split_type == "ppl":
        cycle = [
            ("Push A (Chest Focus)", ["chest", "shoulders", "triceps"]),
            ("Pull A (Back Width)", ["lats", "middle back", "biceps"]),
            ("Legs A (Quad Focus)", ["quadriceps", "hamstrings", "glutes", "calves"]),
            ("Push B (Shoulder Focus)", ["shoulders", "chest", "triceps"]),
            ("Pull B (Back Thickness)", ["middle back", "lats", "biceps", "traps"]),
            ("Legs B (Posterior Chain)", ["hamstrings", "glutes", "quadriceps", "abdominals"]),
        ]
        return cycle[:days]

    if split_type == "upper_lower":
        cycle = [
            ("Upper Body A", ["chest", "lats", "shoulders", "biceps", "triceps"]),
            ("Lower Body A", ["quadriceps", "hamstrings", "glutes", "calves", "abdominals"]),
            ("Upper Body B", ["middle back", "chest", "shoulders", "triceps", "biceps"]),
            ("Lower Body B", ["hamstrings", "quadriceps", "glutes", "calves", "abdominals"]),
            ("Upper Hypertrophy", ["chest", "lats", "shoulders", "biceps", "triceps"]),
            ("Lower & Core", ["quadriceps", "hamstrings", "glutes", "abdominals"]),
        ]
        return cycle[:days]

    # full_body or fallback
    templates = [
        ("Full Body A", ["quadriceps", "chest", "lats", "shoulders", "abdominals"]),
        ("Full Body B", ["hamstrings", "chest", "middle back", "biceps", "triceps"]),
        ("Full Body C", ["glutes", "shoulders", "lats", "quadriceps", "calves"]),
        ("Full Body D", ["chest", "middle back", "hamstrings", "shoulders", "abdominals"]),
        ("Full Body E", ["quadriceps", "lats", "chest", "biceps", "triceps"]),
        ("Full Body F", ["glutes", "hamstrings", "shoulders", "middle back", "abdominals"]),
    ]
    return templates[:days]


def generate_plan_routines(db: Session, req: PlanGenerateRequest) -> List[Dict]:
    preset = GOAL_PRESETS.get(req.goal, GOAL_PRESETS["muscle_building"])
    allowed_equipment = EQUIPMENT_MAP.get(req.equipment_profile, EQUIPMENT_MAP["full_gym"])
    all_exercises = db.query(Exercise).filter(Exercise.category == "strength").all()

    filtered = [
        ex for ex in all_exercises
        if (ex.equipment in allowed_equipment)
    ]
    if not filtered:
        filtered = all_exercises

    days_count = max(2, min(6, len(req.training_days) if req.training_days else req.days_per_week))
    default_days = ["MON", "TUE", "WED", "THU", "FRI", "SAT"]
    chosen_days = (req.training_days or default_days)[:days_count]

    templates = _split_templates(req.split_type, days_count)
    routines = []
    global_used_recently = set()

    for idx, (day_name, target_muscles) in enumerate(templates):
        selected_items = []
        used_in_day = set()
        exercises_per_day = 6 if len(target_muscles) >= 3 else 5

        # Fill up to exercises_per_day by cycling through target muscles (primary focus gets more)
        pass_num = 0
        while len(selected_items) < exercises_per_day and pass_num < 4:
            added_this_pass = False
            for m_idx, muscle in enumerate(target_muscles):
                if len(selected_items) >= exercises_per_day:
                    break
                candidates = [
                    ex for ex in filtered
                    if muscle in (ex.primary_muscles or []) and ex.id not in used_in_day
                ]
                candidates.sort(
                    key=lambda ex: (
                        0 if ex.id not in global_used_recently else 1,
                        0 if (pass_num == 0 and ex.mechanic == "compound") else 1,
                        0 if ex.level == req.experience_level else 1,
                        ex.name,
                    )
                )
                quota = 2 if (pass_num == 0 and m_idx == 0 and len(target_muscles) <= 2) else 1
                for ex in candidates[:quota]:
                    if len(selected_items) >= exercises_per_day:
                        break
                    is_compound = ex.mechanic == "compound"
                    selected_items.append(
                        {
                            "exercise_id": ex.id,
                            "exercise_name": ex.name,
                            "target_sets": preset["compound_sets"] if is_compound else preset["iso_sets"],
                            "target_reps": preset["compound_reps"] if is_compound else preset["iso_reps"],
                            "rest_seconds": preset["compound_rest"] if is_compound else preset["iso_rest"],
                            "notes": f"Focus on controlled tempo ({muscle.title()})",
                        }
                    )
                    used_in_day.add(ex.id)
                    global_used_recently.add(ex.id)
                    added_this_pass = True
            if not added_this_pass:
                break
            pass_num += 1

        routines.append(
            {
                "name": day_name,
                "day_of_week": chosen_days[idx] if idx < len(chosen_days) else default_days[idx],
                "target_muscles": target_muscles,
                "order_index": idx,
                "exercises": selected_items,
            }
        )

    return routines
