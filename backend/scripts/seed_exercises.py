import json
from pathlib import Path
from app.config import settings
from app.database import Base, SessionLocal, engine
from app.models import Exercise


def seed_exercises() -> int:
    Base.metadata.create_all(bind=engine)
    path = Path(settings.exercises_json_path)
    if not path.exists():
        print(f"Exercise dataset not found at {path}")
        return 0

    with path.open("r", encoding="utf-8") as f:
        data = json.load(f)

    db = SessionLocal()
    try:
        existing_ids = {row[0] for row in db.query(Exercise.id).all()}
        inserted = 0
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
        return inserted
    finally:
        db.close()


if __name__ == "__main__":
    seed_exercises()
