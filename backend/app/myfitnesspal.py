"""MyFitnessPal CSV export parser (Nutrition, Measurements, Exercise) and helpers."""

from __future__ import annotations

import csv
import datetime
import hashlib
import io
import re
from typing import Any, Dict, List, Optional, Tuple


def _clean_float(val: Any) -> float:
    if val is None:
        return 0.0
    s = str(val).strip().replace(",", "")
    if not s:
        return 0.0
    m = re.search(r"-?\d+(?:\.\d+)?", s)
    if not m:
        return 0.0
    try:
        num = float(m.group(0))
        return num if num == num else 0.0
    except ValueError:
        return 0.0


def _clean_opt_float(val: Any) -> Optional[float]:
    if val is None or not str(val).strip():
        return None
    return _clean_float(val)


def normalize_date_str(raw: Any) -> Optional[str]:
    """Parses YYYY-MM-DD, MM/DD/YYYY, DD/MM/YYYY, or ISO timestamps into YYYY-MM-DD."""
    if not raw:
        return None
    s = str(raw).strip()
    if not s:
        return None
    # Fast path YYYY-MM-DD (or ISO timestamp starting with YYYY-MM-DD)
    m = re.match(r"^(\d{4})-(\d{1,2})-(\d{1,2})", s)
    if m:
        y, mo, d = int(m.group(1)), int(m.group(2)), int(m.group(3))
        try:
            return datetime.date(y, mo, d).isoformat()
        except ValueError:
            return None
    for fmt in ("%m/%d/%Y", "%d/%m/%Y", "%Y/%m/%d", "%b %d, %Y", "%B %d, %Y"):
        try:
            return datetime.datetime.strptime(s, fmt).date().isoformat()
        except ValueError:
            continue
    return None


def normalize_meal_slot(raw: Any) -> str:
    s = str(raw or "").strip().lower()
    if "break" in s:
        return "breakfast"
    if "lunch" in s:
        return "lunch"
    if "din" in s or "supper" in s:
        return "dinner"
    return "snacks"


def _col(row: Dict[str, str], *candidates: str) -> Optional[str]:
    lowered = {k.strip().lower(): v for k, v in row.items() if k is not None}
    for cand in candidates:
        c = cand.lower()
        if c in lowered:
            return lowered[c]
    # Substring fallback (e.g. "protein (g)" matches "protein")
    for cand in candidates:
        c = cand.lower()
        for k, v in lowered.items():
            if c in k:
                return v
    return None


def make_external_id(prefix: str, *parts: Any) -> str:
    joined = "|".join(str(p or "").strip().lower() for p in parts)
    digest = hashlib.sha256(joined.encode("utf-8")).hexdigest()[:20]
    return f"{prefix}_{digest}"


def parse_mfp_csv(
    csv_text: str,
    filename: str = "",
    weight_unit: str = "kg",
) -> Dict[str, Any]:
    """
    Auto-detects and parses official MyFitnessPal CSV export files:
      - Nutrition-Summary-*.csv -> nutrition entries (Date, Meal, Calories, Protein, Carbs, Fat, Fiber, Sugar, Sodium)
      - Measurement-Summary-*.csv -> body weight measurements (Date, Weight)
      - Exercise-Summary-*.csv -> workout / cardio exercise entries (Date, Exercise, Exercise Calories, Exercise Minutes, Sets, Reps)
    """
    cleaned = (csv_text or "").lstrip("\ufeff").strip()
    if not cleaned:
        return {
            "detected_type": "unknown",
            "nutrition": [],
            "measurements": [],
            "exercises": [],
            "warnings": ["CSV file is empty."],
        }

    reader = csv.DictReader(io.StringIO(cleaned))
    if not reader.fieldnames:
        return {
            "detected_type": "unknown",
            "nutrition": [],
            "measurements": [],
            "exercises": [],
            "warnings": ["Could not read CSV column headers."],
        }

    headers_lower = [h.strip().lower() for h in reader.fieldnames if h]
    fname_lower = (filename or "").lower()

    has_nutrition = (
        any("calories" in h for h in headers_lower)
        and (any("protein" in h for h in headers_lower) or any("meal" in h for h in headers_lower))
        and not any("exercise calories" in h for h in headers_lower)
    )
    has_exercise = any("exercise" in h for h in headers_lower) or "exercise-summary" in fname_lower
    has_measurement = (
        any(h == "weight" or "weight" in h or "body fat" in h for h in headers_lower)
        and not has_nutrition
        and not has_exercise
    )

    nutrition_rows: List[Dict[str, Any]] = []
    measurement_rows: List[Dict[str, Any]] = []
    exercise_rows: List[Dict[str, Any]] = []
    warnings: List[str] = []

    if has_nutrition:
        detected = "nutrition"
        for idx, row in enumerate(reader, start=2):
            date_str = normalize_date_str(_col(row, "date"))
            if not date_str:
                continue
            meal_raw = (_col(row, "meal") or "Meal").strip()
            meal_slot = normalize_meal_slot(meal_raw)
            cals = _clean_float(_col(row, "calories"))
            protein = _clean_float(_col(row, "protein (g)", "protein"))
            carbs = _clean_float(_col(row, "carbohydrates (g)", "carbs", "carbohydrate"))
            fat = _clean_float(_col(row, "fat (g)", "fat"))
            fiber = _clean_opt_float(_col(row, "fiber (g)", "fiber", "fibre"))
            sugar = _clean_opt_float(_col(row, "sugar (g)", "sugar"))
            sodium = _clean_opt_float(_col(row, "sodium (mg)", "sodium"))

            if cals <= 0 and protein <= 0 and carbs <= 0 and fat <= 0:
                continue

            item_name = (_col(row, "food", "name", "note") or f"MyFitnessPal {meal_raw}").strip()
            ext_id = make_external_id(
                "mfp_nut",
                date_str,
                meal_slot,
                item_name,
                round(cals, 1),
                round(protein, 1),
                round(carbs, 1),
                round(fat, 1),
            )
            nutrition_rows.append(
                {
                    "date_str": date_str,
                    "meal_slot": meal_slot,
                    "name": item_name,
                    "brand": "MyFitnessPal",
                    "calories": round(cals, 1),
                    "protein_g": round(protein, 1),
                    "carbs_g": round(carbs, 1),
                    "fat_g": round(fat, 1),
                    "fiber_g": round(fiber, 1) if fiber is not None else None,
                    "sugar_g": round(sugar, 1) if sugar is not None else None,
                    "sodium_mg": round(sodium, 1) if sodium is not None else None,
                    "source": "myfitnesspal_csv",
                    "external_id": ext_id,
                }
            )
    elif has_measurement:
        detected = "measurement"
        # Detect if header explicitly says lb/lbs/pounds
        header_is_lb = any("lb" in h or "pound" in h for h in headers_lower)
        use_lb = header_is_lb or (weight_unit or "kg").lower().startswith("lb")
        for row in reader:
            date_str = normalize_date_str(_col(row, "date"))
            if not date_str:
                continue
            w = _clean_opt_float(_col(row, "weight"))
            bf = _clean_opt_float(_col(row, "body fat", "bodyfat"))
            waist = _clean_opt_float(_col(row, "waist"))
            if w is None and bf is None and waist is None:
                continue
            weight_kg = round(w * 0.45359237, 2) if (w is not None and use_lb) else (round(w, 2) if w is not None else None)
            measurement_rows.append(
                {
                    "date_str": date_str,
                    "body_weight": weight_kg,
                    "body_fat_pct": round(bf, 1) if bf is not None else None,
                    "waist_cm": round(waist, 1) if waist is not None else None,
                    "notes": "Imported from MyFitnessPal CSV",
                }
            )
    elif has_exercise:
        detected = "exercise"
        for row in reader:
            date_str = normalize_date_str(_col(row, "date"))
            if not date_str:
                continue
            ex_name = (_col(row, "exercise", "name") or "MyFitnessPal Exercise").strip()
            cals = int(round(_clean_float(_col(row, "exercise calories", "calories"))))
            mins = int(round(_clean_float(_col(row, "exercise minutes", "minutes", "duration"))))
            sets = int(round(_clean_float(_col(row, "sets"))))
            reps = int(round(_clean_float(_col(row, "reps per set", "reps"))))
            weight = _clean_float(_col(row, "kilograms", "pounds", "weight"))
            exercise_rows.append(
                {
                    "date_str": date_str,
                    "name": ex_name,
                    "calories": cals,
                    "duration_seconds": max(0, mins * 60),
                    "sets": sets,
                    "reps": reps,
                    "weight": weight,
                }
            )
    else:
        detected = "unknown"
        warnings.append(
            "Unrecognized CSV format. Upload MyFitnessPal Nutrition-Summary, Measurement-Summary, or Exercise-Summary CSV."
        )

    return {
        "detected_type": detected,
        "nutrition": nutrition_rows,
        "measurements": measurement_rows,
        "exercises": exercise_rows,
        "warnings": warnings,
    }
