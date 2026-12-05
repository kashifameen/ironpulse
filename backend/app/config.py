from pathlib import Path
from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    database_url: str = "sqlite:///./ironpulse.db"
    jwt_secret: str = "dev-secret-change-in-production"
    jwt_algorithm: str = "HS256"
    access_token_expire_minutes: int = 60 * 24 * 30  # 30 days for mobile app
    media_dir: str = str(Path(__file__).resolve().parent.parent / "media")
    exercises_json_path: str = str(
        Path(__file__).resolve().parent.parent.parent / "data" / "exercises.json"
    )
    exercise_image_base_url: str = (
        "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises"
    )

    class Config:
        env_file = ".env"


settings = Settings()
