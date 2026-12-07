FROM python:3.12-slim

WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
    libpq-dev gcc curl \
    && rm -rf /var/lib/apt/lists/*

COPY backend/requirements.txt /app/requirements.txt
RUN pip install --no-cache-dir -r /app/requirements.txt

COPY backend/app /app/app
COPY backend/scripts /app/scripts
COPY data/exercises.json /app/data/exercises.json
COPY data/community_programs.json /app/data/community_programs.json
COPY web /app/web
COPY android/mobile/src/main/assets/www /app/cooking

RUN mkdir -p /app/media

EXPOSE 8000

CMD ["sh", "-c", "python -m scripts.seed_exercises && uvicorn app.main:app --host 0.0.0.0 --port 8000"]
