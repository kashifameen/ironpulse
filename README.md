# IronPulse — Self-Hosted Workout App (Android + Wear OS + Docker Backend)

A self-hosted workout tracker inspired by **Hevy** and **JeFIT**, built with:
- **Android Mobile App** (`:mobile` — Kotlin + Jetpack Compose, offline-first with 876 exercises)
- **Wear OS Companion App** (`:wear` — Compose for Wear OS, live set logging, synced rest timer with haptics, live heart rate)
- **Self-Hosted Backend** (`backend/` — FastAPI + PostgreSQL + Docker Compose for VPS or Proxmox)

---

## Features

1. **876+ Searchable Exercises (`free-exercise-db` + custom GIF/video upload)**
   - Search by name, primary/secondary muscle group, equipment, and category
   - Animated form demonstration viewer (supports uploaded `.gif`/`.mp4` or smoothly loops start/peak form frames)
   - Front & back **Muscle Anatomy Diagram** highlighting primary (red) and secondary (amber) muscles
   - Step-by-step form instructions
2. **Smart Goal & Split Plan Generator**
   - Goals: **Muscle Building (Hypertrophy)**, **Strength**, **Fat Loss**, **Athletic**
   - Splits: **Bro Split**, **Push/Pull/Legs (PPL)**, **Upper/Lower**, **Full Body**, or **Auto Optimal**
   - Pick exact training days (`MON`–`SUN`, 2–6 days/week) and equipment (`Full Gym`, `Dumbbells Only`, `Bodyweight`)
3. **Active Workout Logger & Rest Timer**
   - Set types (`Normal`, `Warmup`, `Dropset`, `Failure`), weight, reps, automatic **PR detection** (Epley 1RM)
   - Automatic countdown **Rest Timer** after every completed set (`-15s`, `+15s`, `Skip`, custom presets)
   - Persistent foreground notification + **sound & vibration alerts** when rest finishes
4. **Wear OS Companion App**
   - Live workout sync over Google Play Services Wear Data Layer
   - Adjust weight/reps & complete sets directly from your wrist
   - Synced circular Rest Timer with **watch haptic alert** when rest is up
   - Live Heart Rate streaming from watch sensor to phone & saved in workout summary

---

## 1. Self-Hosting on VPS or Proxmox

### Option A: VPS (Ubuntu/Debian) or Proxmox VM/LXC with Docker
```bash
cd ironpulse
# Optional: customize secrets in .env
cp .env.example .env  # or export POSTGRES_PASSWORD and JWT_SECRET
docker compose up -d --build
```
The API will be available at `http://<YOUR_SERVER_IP>:8000` (interactive Swagger docs at `/docs`, health check at `/health`).
All 876 exercises are automatically seeded on first startup.

### Uploading Custom Exercise GIFs / Videos
```bash
curl -X POST "http://<YOUR_SERVER_IP>:8000/api/v1/exercises/<EXERCISE_ID>/media" \
  -H "Authorization: Bearer <YOUR_JWT_TOKEN>" \
  -F "file=@bench_press.gif"
```

---

## 2. Installing the Android & Wear OS APKs

After building with `cd android && gradle :mobile:assembleDebug :wear:assembleDebug`:
- **Phone APK**: `android/mobile/build/outputs/apk/debug/mobile-debug.apk`
- **Wear OS APK**: `android/wear/build/outputs/apk/debug/wear-debug.apk`

### Install on Android Phone
Transfer `mobile-debug.apk` to your phone and tap to install (enable *Install unknown apps*), or via ADB:
```bash
adb install android/mobile/build/outputs/apk/debug/mobile-debug.apk
```

### Install on Wear OS Watch (Wi-Fi ADB Debugging)
1. On your watch: **Settings → System → About → Build number** (tap 7 times)
2. **Settings → Developer options → Enable ADB debugging & Wireless debugging**
3. From your PC:
```bash
adb connect <WATCH_IP>:<PORT>
adb install android/wear/build/outputs/apk/debug/wear-debug.apk
```
> Both APKs share the same `applicationId` (`com.ironpulse.app`) and debug signing key so Wear OS Data Layer sync works immediately!
