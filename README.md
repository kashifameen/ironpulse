# IronPulse v2.0 — Self-Hosted Daily Workout Coach (Android + Wear OS + Docker Backend)

A complete, zero-subscription self-hosted fitness companion built to rival **Hevy**, **JeFIT**, **Strong**, **Alpha Progression**, and **Boostcamp**:
- **Android Mobile App** (`:mobile` — Kotlin + Jetpack Compose, offline-first with 876 exercises + 14 proven community programs)
- **Wear OS Companion App** (`:wear` — Compose for Wear OS, live set logging with progressive overload targets, synced & standalone rest timers, haptics, live heart rate, and wrist controls)
- **Self-Hosted Backend** (`backend/` — FastAPI + PostgreSQL + Docker Compose for VPS or Proxmox)

---

## What's Inside v2.0

### 1. Smart Progressive Overload Engine
- **Remembers every previous workout** and displays exact `PREV` set values (`80×10`) right next to every set.
- **Double-Progression + RPE-Aware Targets**: Automatically pre-fills your next recommended weight & rep target when you start a workout:
  - Hit the top of the rep range on all sets → bumps load (`+2.5 kg` / `+5 lb` on barbell & compounds, `+2 kg` / `+2.5 lb` on isolation) and resets to bottom of rep range.
  - Mid-range → pushes `+1 rep` at the same weight.
  - High RPE (`≥ 9.5`) or below floor → consolidates form.
  - **Stall / Deload Detection**: 3+ flat sessions automatically trigger a `-10%` deload suggestion.
- **1-Tap Warm-Up Ramp Generator** (`50%×8`, `70%×5`, `85%×2`).

### 2. Daily Home Coach Dashboard ("Today" Tab)
- **Weekly Consistency Ring & Streak Tracker** (`MON`–`SUN` progress strip + weekly goal bar).
- **Today's Recommended Session** with live progressive overload target previews.
- **Daily Motivation Quote Card** (30+ curated discipline quotes with tap-to-shuffle).
- **Daily Readiness & Bodyweight Check-In** (Energy, Sleep, Morning Weight).
- **Live Muscle Recovery Heatmap** (Front & Back body showing Fresh, Recovering 24–48h, and Fatigued <24h muscles).

### 3. Daily Gym Motivation Notifications
- Configurable daily notification time (`06:30`, `07:30`, `12:00`, `17:30`, `19:00` or custom hour) with `BOOT_COMPLETED` persistence.
- Context-aware nudges tailored to whether today is a scheduled training day, active recovery day, or comeback day (plus a **Test Now** button in Settings).

### 4. Community & Proven Workout Programs Library (14 Programs)
Bundled offline & syncable from your self-hosted server:
- **Reddit r/Fitness Metallicadpa PPL (6-Day)**
- **Classic 5-Day Bodybuilder Bro Split**
- **PHUL — Power Hypertrophy Upper Lower (4-Day)**
- **Arnold Classic Split (6-Day)**
- **PPLUL 5-Day Hybrid**
- **StrongLifts 5×5 (3-Day)**
- **GZCLP 4-Day Tiered Progression**
- **Wendler 5/3/1 Boring But Big (4-Day)**
- **Upper / Lower Hypertrophy GBR (4-Day)**
- **Dumbbell-Only PPL Home Gym (6-Day)**
- **r/bodyweightfitness Recommended Routine (3-Day Calisthenics)**
- **Lean Cut & Conditioning (4-Day)**
- **r/Fitness Basic Beginner Barbell (3-Day)**
- **Busy Pro 3-Day Full Body Hypertrophy**
- Plus **Custom Plan Builder**, **Routine Editor** (add/remove exercises), and **JSON Plan Import/Export**.

### 5. Pro Workout Logger Tools
- Visual **Barbell Plate Calculator** (draws color-coded Olympic plates per side in `kg` or `lb`).
- **Mid-Workout Smart Exercise Swap** (instant same-muscle alternatives if a machine is taken).
- **Superset Linking** (`A1/A2` color-coded pairs with smart transition timer).
- **RPE Tracking** (`@7`–`@10`), **Persistent Exercise Notes**, **Keep Screen Awake**, and **Post-Workout Celebration Recap + Share**.

### 6. Deep Analytics, Body Tracker & Milestones
- **Per-Exercise Estimated 1RM (Epley) Line Charts**.
- **Weekly Working Sets per Muscle** vs optimal 10–20 set hypertrophy zone.
- **Bodyweight & Measurements Tracker** (Weight trend chart with dashed Goal Weight line, Body Fat %, Chest, Waist, Arms, Thighs).
- **Unlockable Achievement Badges**, **Workout Detail + Repeat Workout**, and **CSV Data Export**.

### 7. Upgraded Wear OS Companion App
- Live **Prev & Overload Target** right on your wrist.
- **Workout Stats, Next Exercise & Finish Workout** controls from the watch.
- Synced Rest Timer (`-15s`, `+15s`, `Skip`) with triple-pulse haptic buzz + **Standalone 60s/90s/120s Quick Rest Timers** when training phone-free.

---

## 8. Fitbit Air via MCP & Native IronPulse MCP Server

Google's **Fitbit Air** (and Aria Air / Pixel Watch) uses the **Google Health API v4** (`https://health.googleapis.com/v4`), which replaced the legacy Fitbit Web API in late 2026. IronPulse supports **bidirectional MCP (Streamable HTTP JSON-RPC 2.0)**:

### A. Connect Your Fitbit Air to IronPulse via MCP
1. On your laptop/PC (once), authorize `google-health-fitbit-mcp` with your Google Cloud OAuth Client ID & Secret (with Google Health API enabled):
   ```bash
   npx -y google-health-fitbit-mcp setup
   npx -y google-health-fitbit-mcp auth
   ```
2. Copy `~/.google-health-mcp/tokens.json` (`chmod 600`) to your Proxmox or VPS Docker volume and enable the lightweight `fitbit-mcp` sidecar (192 MiB RAM cap):
   ```bash
   docker compose --profile fitbit-mcp up -d --build
   ```
   *(Or point IronPulse directly to any Streamable HTTP Fitbit/Google Health MCP server URL!)*
3. In the Android app: **Settings → Fitbit Air (via MCP)** → select **Docker Sidecar** (`http://fitbit-mcp:3000/mcp`) or your MCP URL → tap **Test MCP** → **Sync Fitbit Air**.
4. IronPulse pulls **Readiness (0–100), Sleep, HRV, Resting HR, Steps, Active Zone Minutes, SpO₂, and Bodyweight**, displays them on your **Today Dashboard** & **Wear OS watch**, auto-logs weight to your **Body Tracker**, and adapts your daily Coach Insight!

### B. Connect Antigravity / Claude / Cursor to IronPulse's Own MCP Server
IronPulse exposes a native **Streamable HTTP MCP server** at `POST https://ironpulse.kashjelly.vip/mcp` (Bearer JWT auth) with 7 tools: `ironpulse_get_today_plan`, `ironpulse_get_fitbit_air_status`, `ironpulse_sync_fitbit_air`, `ironpulse_get_recent_workouts`, `ironpulse_search_exercises`, `ironpulse_list_community_programs`, and `ironpulse_log_body_weight`.

---

## Deploying Backend Updates (VPS / Proxmox)
```bash
git pull origin main
docker compose up -d --build
```
Check health: `curl http://localhost:8000/health` → `{"status":"ok","version":"3.12.0","exercises_count":876,"programs_count":14}`.

## Installing the APKs
Download both APKs from [GitHub Releases](https://github.com/kashifameen/ironpulse/releases):
- **Phone**: `IronPulse-Android-Phone.apk`
- **Wear OS Watch**: `IronPulse-WearOS-Watch.apk` (`adb connect <WATCH_IP>:<PORT> && adb install -r IronPulse-WearOS-Watch.apk`)
