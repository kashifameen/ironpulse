from pathlib import Path
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    database_url: str = "sqlite:///./ironpulse.db"
    jwt_secret: str = "dev-secret-change-in-production"
    jwt_algorithm: str = "HS256"
    access_token_expire_minutes: int = 60 * 24 * 30  # 30 days for mobile app
    media_dir: str = str(Path(__file__).resolve().parent.parent / "media")
    exercises_json_path: str = str(
        Path(__file__).resolve().parent.parent.parent / "data" / "exercises.json"
    )
    community_programs_json_path: str = str(
        Path(__file__).resolve().parent.parent.parent / "data" / "community_programs.json"
    )
    exercise_image_base_url: str = (
        "https://raw.githubusercontent.com/yuhonas/free-exercise-db/main/exercises"
    )
    fatsecret_client_id: str = ""
    fatsecret_client_secret: str = ""

    model_config = SettingsConfigDict(env_file=".env")


settings = Settings()

# Secrets that were ever shipped in this repo (config default, docker-compose default). A server
# running with one of these would accept tokens forged by anyone who has read the source.
_PUBLIC_DEFAULT_SECRETS = {
    "",
    "dev-secret-change-in-production",
    "change_this_to_a_long_random_secret_key",
}


def _ensure_private_jwt_secret() -> None:
    """Replace a publicly-known JWT secret with a random one persisted in the media volume.

    Doesn't crash existing deployments that never set JWT_SECRET: they keep running, users just
    sign in once more. Set JWT_SECRET explicitly to control it yourself.
    """
    if settings.jwt_secret not in _PUBLIC_DEFAULT_SECRETS:
        return
    import logging
    import secrets as _secrets

    secret_file = Path(settings.media_dir) / ".jwt_secret"
    try:
        secret_file.parent.mkdir(parents=True, exist_ok=True)
        if secret_file.exists() and len(secret_file.read_text().strip()) >= 32:
            settings.jwt_secret = secret_file.read_text().strip()
        else:
            settings.jwt_secret = _secrets.token_urlsafe(48)
            secret_file.write_text(settings.jwt_secret)
            secret_file.chmod(0o600)
    except OSError:
        settings.jwt_secret = _secrets.token_urlsafe(48)  # not persisted: tokens reset on restart
    logging.getLogger("ironpulse").warning(
        "JWT_SECRET was unset or a public default; using a generated private secret. "
        "Set JWT_SECRET in your environment to manage it explicitly."
    )


_ensure_private_jwt_secret()
