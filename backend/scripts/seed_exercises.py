import json
from pathlib import Path
from app.config import settings
from app.database import Base, SessionLocal, engine
from app.models import CommunityProgram, Exercise


def seed_exercises() -> int:
    Base.metadata.create_all(bind=engine)
    path = Path(settings.exercises_json_path)
    inserted = 0
    db = SessionLocal()
    try:
        if path.exists():
            with path.open("r", encoding="utf-8") as f:
                data = json.load(f)
            existing_ids = {row[0] for row in db.query(Exercise.id).all()}
            for item in data:
                ex_id = item.get("id")
                if not ex_id or ex_id in existing_ids:
                    continue
                db.add(
                    Exercise(
                        id=ex_id,
                        name=item.get("name", ex_id),
                        category=item.get("category") or "strength",
                        force=item.get("force"),
                        level=item.get("level"),
                        mechanic=item.get("mechanic"),
                        equipment=item.get("equipment"),
                        primary_muscles=item.get("primaryMuscles") or [],
                        secondary_muscles=item.get("secondaryMuscles") or [],
                        instructions=item.get("instructions") or [],
                        images=item.get("images") or [],
                        is_custom=False,
                    )
                )
                inserted += 1
            db.commit()
            print(f"Seeded {inserted} new exercises (total in DB: {len(existing_ids) + inserted}).")
        else:
            print(f"Exercise dataset not found at {path}")

        # Also seed official community programs
        prog_path = Path(settings.community_programs_json_path)
        if prog_path.exists():
            with prog_path.open("r", encoding="utf-8") as f:
                programs = json.load(f)
            existing_progs = {row[0] for row in db.query(CommunityProgram.id).all()}
            p_inserted = 0
            for p in programs:
                pid = p.get("id")
                if not pid or pid in existing_progs:
                    continue
                db.add(
                    CommunityProgram(
                        id=pid,
                        name=p["name"],
                        author=p.get("author", "Community"),
                        source=p.get("source", "Community"),
                        goal=p.get("goal", "muscle_building"),
                        split_type=p.get("splitType", "custom"),
                        difficulty=p.get("difficulty", "Intermediate"),
                        equipment=p.get("equipment", "Full Gym"),
                        days_per_week=p.get("daysPerWeek", len(p.get("routines", []))),
                        training_days=p.get("trainingDays", []),
                        description=p.get("description", ""),
                        progression_note=p.get("progressionNote", ""),
                        routines_json=p.get("routines", []),
                        is_official=True,
                    )
                )
                p_inserted += 1
            db.commit()
            print(f"Seeded {p_inserted} community programs (total: {len(existing_progs) + p_inserted}).")
        return inserted
    finally:
        db.close()


if __name__ == "__main__":
    seed_exercises()
