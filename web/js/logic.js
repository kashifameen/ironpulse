/*
 * IronPulse website logic: the maths behind targets, training insights and food, with no page
 * access so it can be tested with Node (web-tests/logic.test.js). It follows the Android app's
 * rules (NutritionEngine, TrainingInsights, PlateMath, CoachMessages) on the website's data.
 *
 * Website data shapes used here:
 *   workout record: { dateKey, finishedAt, routineId, name, prCount, exercises: [exercise] }
 *   exercise:       { id, name, muscle, supersetGroup, sets: [set] }
 *   set:            { weight, reps, done, warmup, durationSec, distanceM }  (numbers or numeric text)
 *   food entry:     { dateKey, calories, protein, carbs, fat }
 *   measurement:    { dateKey, weightKg }
 */
(function (root, factory) {
  const api = factory();
  if (typeof module === 'object' && module.exports) module.exports = api;
  else root.IronPulseLogic = api;
})(typeof self !== 'undefined' ? self : this, function () {
  'use strict';

  const num = (v) => {
    const n = typeof v === 'string' ? Number(v.replace(',', '.')) : Number(v);
    return Number.isFinite(n) ? n : 0;
  };
  const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));
  const round1 = (v) => Math.round(v * 10) / 10;
  const cap = (s) => String(s || '').replace(/^./, (c) => c.toUpperCase());

  // ---------------- Dates (local calendar days as YYYY-MM-DD) ----------------

  function dateKey(d) {
    const date = d instanceof Date ? d : new Date(d);
    const m = String(date.getMonth() + 1).padStart(2, '0');
    const day = String(date.getDate()).padStart(2, '0');
    return `${date.getFullYear()}-${m}-${day}`;
  }

  function keyToDate(key) {
    const [y, m, d] = String(key).split('-').map(Number);
    return new Date(y, (m || 1) - 1, d || 1);
  }

  function addDays(key, n) {
    const d = keyToDate(key);
    d.setDate(d.getDate() + n);
    return dateKey(d);
  }

  function daysBetween(fromKey, toKey) {
    return Math.round((keyToDate(toKey) - keyToDate(fromKey)) / 86400000);
  }

  function dayLabel(key, today) {
    if (key === today) return 'Today';
    if (key === addDays(today, -1)) return 'Yesterday';
    return keyToDate(key).toLocaleDateString('en-GB', { weekday: 'short', day: 'numeric', month: 'short' });
  }

  // ---------------- Sets ----------------

  /** A set logged as time and/or distance instead of weight x reps. */
  function isCardioSet(s) {
    return num(s && s.durationSec) > 0 || num(s && s.distanceM) > 0;
  }

  /** A finished working set: not a warm-up, not cardio, with reps. */
  function isHardSet(s) {
    return !!(s && s.done) && !s.warmup && !isCardioSet(s) && num(s.reps) > 0;
  }

  function estimate1Rm(weight, reps) {
    const w = num(weight);
    const r = Math.round(num(reps));
    if (w <= 0 || r <= 0) return 0;
    return r === 1 ? w : w * (1 + r / 30);
  }

  function parseRepRange(value) {
    const parts = String(value == null ? '' : value).replace('+', '').trim().split(/[-–]/);
    const min = parseInt(parts[0], 10) || 8;
    const max = parseInt(parts[1], 10) || min;
    return [min, Math.max(min, max)];
  }

  function recordKey(record) {
    return record.dateKey || dateKey(record.finishedAt || record.startedAt || Date.now());
  }

  /** True when the record falls in the [days] days ending [endKey] (inclusive). */
  function inWindow(record, endKey, days) {
    const key = recordKey(record);
    return key <= endKey && key > addDays(endKey, -days);
  }

  function exerciseMuscles(ex) {
    const raw = Array.isArray(ex.muscles) && ex.muscles.length ? ex.muscles : [ex.muscle];
    const seen = [];
    raw.forEach((m) => {
      const clean = String(m || '').trim().toLowerCase();
      if (clean && clean !== 'custom' && !seen.includes(clean)) seen.push(clean);
    });
    return seen;
  }

  // ---------------- Sets per muscle ----------------

  const LOW_SETS = 10;
  const HIGH_SETS = 20;

  function volumeStatus(sets) {
    return sets < LOW_SETS ? 'low' : sets > HIGH_SETS ? 'high' : 'good';
  }

  /** Hard sets per muscle over the [days] days ending [endKey], lowest first. */
  function setsPerMuscle(history, endKey, days = 7) {
    const counts = new Map();
    (history || []).forEach((record) => {
      if (!inWindow(record, endKey, days)) return;
      (record.exercises || []).forEach((ex) => {
        const hard = (ex.sets || []).filter(isHardSet).length;
        if (!hard) return;
        exerciseMuscles(ex).forEach((m) => counts.set(m, (counts.get(m) || 0) + hard));
      });
    });
    return Array.from(counts, ([muscle, sets]) => ({ muscle, sets, status: volumeStatus(sets) }))
      .sort((a, b) => a.sets - b.sets);
  }

  const lowMuscles = (volumes) => volumes.filter((v) => v.status === 'low').map((v) => v.muscle);

  // ---------------- Exercise history ----------------

  /** All-time best estimated one-rep max per exercise id. */
  function bestE1RmByExercise(history) {
    const best = {};
    (history || []).forEach((record) => (record.exercises || []).forEach((ex) => (ex.sets || []).forEach((s) => {
      if (!isHardSet(s)) return;
      const e = estimate1Rm(s.weight, s.reps);
      if (e > (best[ex.id] || 0)) best[ex.id] = e;
    })));
    return best;
  }

  function byNewest(history) {
    return (history || []).slice().sort((a, b) => num(b.finishedAt || b.startedAt) - num(a.finishedAt || a.startedAt));
  }

  /** One point per session of the exercise, oldest first. */
  function exercisePoints(exerciseId, history) {
    const points = [];
    byNewest(history).forEach((record) => {
      const sets = (record.exercises || []).filter((ex) => ex.id === exerciseId)
        .flatMap((ex) => (ex.sets || []).filter(isHardSet));
      if (!sets.length) return;
      const best = sets.reduce((a, s) => (estimate1Rm(s.weight, s.reps) > estimate1Rm(a.weight, a.reps) ? s : a));
      points.push({
        at: num(record.finishedAt || record.startedAt),
        dateKey: recordKey(record),
        workoutName: record.name || '',
        bestE1Rm: round1(estimate1Rm(best.weight, best.reps)),
        maxWeight: Math.max(...sets.map((s) => num(s.weight))),
        bestSetLabel: `${formatWeight(num(best.weight))}×${Math.round(num(best.reps))}`,
        volume: sets.reduce((a, s) => a + num(s.weight) * num(s.reps), 0),
        sets: sets.map((s) => ({ weight: num(s.weight), reps: Math.round(num(s.reps)) })),
      });
    });
    return points.reverse();
  }

  /** Working sets of the most recent session of this exercise. */
  function lastSessionSets(exerciseId, history) {
    const points = exercisePoints(exerciseId, history);
    return points.length ? points[points.length - 1].sets : [];
  }

  function formatWeight(w) {
    return String(Math.round(num(w) * 100) / 100);
  }

  /** Smallest sensible jump for the equipment, as in the Android app. */
  function loadIncrement(exercise, weightUnit) {
    const eq = String((exercise && exercise.equipment) || '').toLowerCase();
    const lb = String(weightUnit).toLowerCase() === 'lb';
    if (eq === 'barbell' || eq === 'e-z curl bar') return lb ? 5 : 2.5;
    if (eq === 'dumbbell' || eq === 'kettlebells') return lb ? 5 : 2;
    if (eq === 'machine' || eq === 'cable') return lb ? 5 : 2.5;
    if (String((exercise && exercise.mechanic) || '').toLowerCase() === 'compound') return lb ? 5 : 2.5;
    return lb ? 2.5 : 1;
  }

  /**
   * What to aim for next, from the last session: once every set at the top weight reaches the top
   * of the rep range, add weight; until then keep the weight and add a rep.
   */
  function nextTarget(lastSets, targetReps, increment) {
    const sets = (lastSets || []).filter((s) => num(s.reps) > 0);
    if (!sets.length) return null;
    const [minReps, maxReps] = parseRepRange(targetReps);
    const top = Math.max(...sets.map((s) => num(s.weight)));
    const atTop = sets.filter((s) => num(s.weight) === top);
    const fewest = Math.min(...atTop.map((s) => num(s.reps)));
    const last = sets.map((s) => `${formatWeight(s.weight)}×${Math.round(num(s.reps))}`).join(', ');
    if (top <= 0) {
      return { weight: 0, reps: fewest + 1, last, text: `Aim for ${fewest + 1} reps a set` };
    }
    if (fewest >= maxReps) {
      const weight = Math.round((top + increment) * 100) / 100;
      return { weight, reps: minReps, last, text: `Every set hit ${maxReps}: go up to ${formatWeight(weight)} × ${minReps}` };
    }
    const reps = Math.max(minReps, Math.min(maxReps, fewest + 1));
    return { weight: top, reps, last, text: `Stay at ${formatWeight(top)} and aim for ${reps} reps` };
  }

  // ---------------- Stalled lifts ----------------

  const STALL_WINDOW = 5;
  const STALL_SNOOZE_DAYS = 21;

  /** A session lifted at least ~8% lighter than the one before: a deliberate deload. */
  const isDeload = (prev, cur) => prev.maxWeight > 0 && cur.maxWeight > 0 && cur.maxWeight <= prev.maxWeight * 0.92;

  /**
   * True when the best of the last five sessions is no better than what came before them, and
   * those sessions already include a deload.
   */
  function isStalled(points, windowSize = STALL_WINDOW) {
    if (!points || points.length < windowSize + 1) return false;
    const recent = points.slice(-windowSize);
    const baseline = Math.max(...points.slice(0, -windowSize).map((p) => p.bestE1Rm));
    if (baseline <= 0 || Math.max(...recent.map((p) => p.bestE1Rm)) > baseline * 1.005) return false;
    const tail = points.slice(-(windowSize + 1));
    return tail.some((p, i) => i > 0 && isDeload(tail[i - 1], p));
  }

  function stallAdvice(points, primaryMuscle, weeklySetsForMuscle, alternatives, targetReps) {
    if (!isStalled(points)) return null;
    const options = [];
    if (primaryMuscle && weeklySetsForMuscle != null && weeklySetsForMuscle < LOW_SETS) {
      options.push({
        fix: 'add_set',
        title: 'Add a set',
        detail: `${cap(primaryMuscle)} is getting ${weeklySetsForMuscle} hard sets a week; ${LOW_SETS}-${HIGH_SETS} is the guide.`,
      });
    }
    const alt = (alternatives || [])[0];
    if (alt) {
      options.push({
        fix: 'swap',
        title: 'Swap the exercise',
        detail: `Try ${alt.name}, or another movement for the same muscle, for a few weeks, then come back.`,
        swapTo: alt,
      });
    }
    const maxReps = parseRepRange(targetReps)[1];
    const newRepRange = maxReps <= 8 ? '8-12' : '5-8';
    options.push({
      fix: 'rep_range',
      title: `Switch to ${newRepRange} reps`,
      detail: maxReps <= 8 ? 'Lighter weight for more reps builds the base to lift heavier later.' : 'Heavier weight for fewer reps for a few weeks.',
      newRepRange,
    });
    return { sessions: STALL_WINDOW, bestE1Rm: Math.max(...points.map((p) => p.bestE1Rm)), options };
  }

  const SWAP_CATEGORIES = ['strength', 'powerlifting'];
  const SWAP_EQUIPMENT = ['barbell', 'dumbbell', 'cable', 'machine', 'body only', 'e-z curl bar', 'kettlebells'];
  const lowerList = (list) => (list || []).map((m) => String(m || '').trim().toLowerCase());

  /** Ordinary gym movements for the same main muscle, mechanic and direction; logged ones first. */
  function stallSwapCandidates(exercise, all, loggedIds) {
    if (!exercise) return [];
    const logged = new Set(loggedIds || []);
    const primaries = lowerList(exercise.primary_muscles);
    const secondaries = lowerList(exercise.secondary_muscles);
    const shared = (c) => lowerList(c.secondary_muscles).filter((m) => secondaries.includes(m)).length;
    const rank = (c) => [
      logged.has(c.id) ? 0 : 1,
      -shared(c),
      Math.abs((c.secondary_muscles || []).length - secondaries.length),
      c.equipment !== exercise.equipment ? 0 : 1,
    ];
    return (all || [])
      .filter((c) => c.id !== exercise.id &&
        SWAP_CATEGORIES.includes(String(c.category || '').toLowerCase()) &&
        SWAP_EQUIPMENT.includes(String(c.equipment || '').toLowerCase()) &&
        c.mechanic === exercise.mechanic &&
        (exercise.force == null || c.force === exercise.force) &&
        lowerList(c.primary_muscles).some((m) => primaries.includes(m)) &&
        !/band|chain/i.test(c.name || ''))
      .sort((a, b) => {
        const ra = rank(a);
        const rb = rank(b);
        for (let i = 0; i < ra.length; i += 1) if (ra[i] !== rb[i]) return ra[i] - rb[i];
        return String(a.name).localeCompare(String(b.name));
      });
  }

  // ---------------- Supersets ----------------

  /** A superset is two or more neighbours sharing a letter; anything else loses its letter. */
  function normalizeSupersets(exercises) {
    return exercises.map((ex, i) => {
      const g = ex.supersetGroup;
      if (!g) return ex.supersetGroup === undefined ? ex : { ...ex, supersetGroup: null };
      const paired = (exercises[i - 1] && exercises[i - 1].supersetGroup === g) || (exercises[i + 1] && exercises[i + 1].supersetGroup === g);
      return paired ? ex : { ...ex, supersetGroup: null };
    });
  }

  /** Links exercise [index] with the next one, or splits them when they are already linked. */
  function toggleSupersetWithNext(exercises, index) {
    const a = exercises[index];
    const b = exercises[index + 1];
    if (!a || !b) return exercises;
    const list = exercises.map((ex) => ({ ...ex, supersetGroup: ex.supersetGroup || null }));
    const used = new Set(list.map((ex) => ex.supersetGroup).filter(Boolean));
    const freshLetter = () => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'.split('').find((l) => !used.has(l)) || 'A';
    const relabelRunFrom = (from, letter) => {
      const old = list[from].supersetGroup;
      for (let i = from; i < list.length && list[i].supersetGroup === old; i += 1) {
        list[i].supersetGroup = letter;
        if (old === null) break;
      }
    };
    if (list[index].supersetGroup && list[index].supersetGroup === list[index + 1].supersetGroup) {
      relabelRunFrom(index + 1, freshLetter());
    } else {
      const letter = list[index].supersetGroup || list[index + 1].supersetGroup || freshLetter();
      list[index].supersetGroup = letter;
      if (list[index + 1].supersetGroup !== letter) relabelRunFrom(index + 1, letter);
    }
    return normalizeSupersets(list);
  }

  /** True when the next exercise carries on the same superset, so no rest yet. */
  function supersetContinues(exercises, index) {
    const g = exercises[index] && exercises[index].supersetGroup;
    return !!g && !!exercises[index + 1] && exercises[index + 1].supersetGroup === g;
  }

  // ---------------- Cardio ----------------

  const isLb = (unit) => String(unit).toLowerCase() === 'lb';
  const distanceUnit = (weightUnit) => (isLb(weightUnit) ? 'mi' : 'km');
  const metersPerDistanceUnit = (weightUnit) => (isLb(weightUnit) ? 1609.344 : 1000);

  function formatDistance(meters, weightUnit) {
    return `${Math.round((num(meters) / metersPerDistanceUnit(weightUnit)) * 100) / 100} ${distanceUnit(weightUnit)}`;
  }

  function formatDuration(seconds) {
    const total = Math.round(num(seconds));
    const s = total % 60;
    return s === 0 ? `${total / 60} min` : `${Math.floor(total / 60)}:${String(s).padStart(2, '0')}`;
  }

  /** "25 min · 5 km · 5:00 /km"; pace only when both time and distance are known. */
  function cardioLabel(set, weightUnit) {
    const sec = num(set.durationSec);
    const m = num(set.distanceM);
    const parts = [];
    if (sec > 0) parts.push(formatDuration(sec));
    if (m > 0) parts.push(formatDistance(m, weightUnit));
    if (sec > 0 && m > 0) {
      const pace = Math.round(sec / (m / metersPerDistanceUnit(weightUnit)));
      if (pace >= 1 && pace <= 5999) parts.push(`${Math.floor(pace / 60)}:${String(pace % 60).padStart(2, '0')} /${distanceUnit(weightUnit)}`);
    }
    return parts.join(' · ') || '—';
  }

  function cardioMinutes(records) {
    const sec = (records || []).reduce((a, r) => a + (r.exercises || []).reduce((b, ex) =>
      b + (ex.sets || []).filter((s) => s.done).reduce((c, s) => c + num(s.durationSec), 0), 0), 0);
    return Math.round(sec / 60);
  }

  // ---------------- Plate calculator ----------------

  const KG_PLATES = [25, 20, 15, 10, 5, 2.5, 1.25];
  const LB_PLATES = [45, 35, 25, 10, 5, 2.5];
  const UNITS = 4; // quarter units cover 1.25 kg and 2.5 lb plates exactly
  const MAX_PLATES_PER_SIDE = 12;

  const standardPlates = (lb) => (lb ? LB_PLATES : KG_PLATES);

  /** The standard plates the user has ticked; all of them when nothing valid is ticked. */
  function usablePlates(lb, owned) {
    const standard = standardPlates(lb);
    const picked = standard.filter((s) => (owned || []).some((o) => Math.abs(num(o) - s) < 1e-6));
    return picked.length ? picked : standard;
  }

  /**
   * Fewest plates per side that reach [target]. When it can't be made exactly, loads the nearest
   * total below and reports the nearest either side.
   */
  function plateLoad(target, barWeight, plates) {
    const sizes = Array.from(new Set((plates || []).filter((p) => p > 0).map((p) => Math.round(p * UNITS)).filter((p) => p > 0)))
      .sort((a, b) => b - a);
    const perSideWanted = Math.max(0, (num(target) - num(barWeight)) / 2);
    const wantedUnits = perSideWanted * UNITS;
    if (!sizes.length || !Number.isFinite(wantedUnits)) {
      return { perSide: [], total: num(barWeight), exact: perSideWanted < 1e-6, nearestBelow: null, nearestAbove: null };
    }
    const limit = clamp(Math.floor(Math.min(wantedUnits, 4000)) + sizes[0] + 1, 1, 4000);
    const count = new Array(limit + 1).fill(Infinity);
    const last = new Array(limit + 1).fill(0);
    count[0] = 0;
    for (let s = 1; s <= limit; s += 1) {
      for (const p of sizes) {
        if (p <= s && count[s - p] + 1 < count[s] && count[s - p] + 1 <= MAX_PLATES_PER_SIDE) {
          count[s] = count[s - p] + 1;
          last[s] = p;
        }
      }
    }
    const reachable = (s) => s >= 0 && s <= limit && count[s] !== Infinity;
    const stackFor = (s) => {
      const out = [];
      for (let cur = s; cur > 0; cur -= last[cur]) out.push(last[cur] / UNITS);
      return out.sort((a, b) => b - a);
    };
    const totalFor = (s) => num(barWeight) + (2 * s) / UNITS;
    const exactUnits = Math.round(wantedUnits);
    if (Math.abs(wantedUnits - exactUnits) < 1e-6 && reachable(exactUnits)) {
      return { perSide: stackFor(exactUnits), total: totalFor(exactUnits), exact: true, nearestBelow: null, nearestAbove: null };
    }
    let below = Math.min(Math.floor(wantedUnits), limit);
    while (below > 0 && !reachable(below)) below -= 1;
    let above = Math.floor(wantedUnits) + 1;
    while (above <= limit && !reachable(above)) above += 1;
    return {
      perSide: stackFor(below),
      total: totalFor(below),
      exact: false,
      nearestBelow: totalFor(below),
      nearestAbove: above <= limit ? totalFor(above) : null,
    };
  }

  // ---------------- Daily targets ----------------

  /**
   * Calorie multiplier for training/rest days that keeps the weekly total unchanged. Training days
   * get up to +15%, and rest days never drop below 85%.
   */
  function carbCycleFactor(isTrainingDay, trainingDaysPerWeek) {
    const t = trainingDaysPerWeek;
    if (!(t > 0) || t >= 7) return 1;
    const boost = Math.min(0.15, (0.15 * (7 - t)) / t);
    return isTrainingDay ? 1 + boost : 1 - (boost * t) / (7 - t);
  }

  const GOALS = {
    cut: { delta: -450, label: 'Fat Loss', proteinPerKg: 2.2 },
    bulk: { delta: 300, label: 'Lean Bulk', proteinPerKg: 1.9 },
    maintain: { delta: 0, label: 'Maintain', proteinPerKg: 1.8 },
    recomp: { delta: 0, label: 'Recomp', proteinPerKg: 2.0 },
  };

  function formulaTdee(profile) {
    const w = clamp(num(profile.weightKg) || 80, 40, 250);
    const h = clamp(num(profile.heightCm) || 175, 120, 230);
    const age = clamp(num(profile.age) || 28, 15, 90);
    const bmr = 10 * w + 6.25 * h - 5 * age + (profile.sex === 'female' ? -161 : 5);
    return { weightKg: w, tdee: bmr * 1.5 };
  }

  /**
   * Today's calories and macros. [opts]: activeBonus (wearable steps), adaptiveCalories (used
   * instead of the formula when given), carbCycling, isTrainingDay, trainingDaysPerWeek.
   * Fat comes from the un-cycled target so training/rest swings land on carbs only.
   */
  function macroTargets(profile, opts = {}) {
    const goal = GOALS[profile.goal] || GOALS.recomp;
    const { weightKg, tdee } = formulaTdee(profile);
    const activeBonus = Math.max(0, num(opts.activeBonus));
    const formulaCalories = Math.max(1400, Math.round(tdee + goal.delta + activeBonus));
    const adaptive = opts.adaptiveCalories ? clamp(Math.round(opts.adaptiveCalories), 1200, 5000) : null;
    const base = adaptive || formulaCalories;
    const factor = opts.carbCycling ? carbCycleFactor(!!opts.isTrainingDay, num(opts.trainingDaysPerWeek)) : 1;
    const calories = Math.round(base * factor);
    const protein = clamp(Math.round(weightKg * goal.proteinPerKg), 80, 300);
    const fat = Math.max(40, Math.round((base * 0.25) / 9));
    const carbs = Math.max(50, Math.round((calories - protein * 4 - fat * 9) / 4));
    return {
      calories,
      protein,
      carbs,
      fat,
      waterGoalMl: Math.max(1500, num(profile.waterGoalMl) || 3000),
      goalLabel: goal.label,
      goalDelta: goal.delta,
      activeBonus: adaptive ? 0 : activeBonus,
      tdee: Math.round(tdee),
      dayType: factor === 1 ? '' : opts.isTrainingDay ? 'training' : 'rest',
      adaptiveApplied: !!adaptive,
    };
  }

  /**
   * Smoothed weight (25% of each new weigh-in), oldest first, one point a day (the day's latest
   * weigh-in wins, so a corrected typo does not count twice). Measurements: { dateKey, weightKg }.
   */
  function weightTrend(measurements) {
    const sorted = (measurements || [])
      .map((m, i) => ({ dateKey: m.dateKey, raw: num(m.weightKg), i }))
      .filter((m) => m.dateKey && m.raw > 0)
      // The website keeps newest first, so within one day the later weigh-in has the lower index.
      .sort((a, b) => (a.dateKey < b.dateKey ? -1 : a.dateKey > b.dateKey ? 1 : b.i - a.i));
    const rows = sorted.filter((m, i) => i === sorted.length - 1 || sorted[i + 1].dateKey !== m.dateKey);
    let ema = 0;
    return rows.map((m, i) => {
      ema = i === 0 ? m.raw : 0.25 * m.raw + 0.75 * ema;
      return { dateKey: m.dateKey, raw: m.raw, trend: Math.round(ema * 100) / 100 };
    });
  }

  const KCAL_PER_KG = 7700;

  const ADAPTIVE_MIN_SPAN_DAYS = 7;
  const ADAPTIVE_MAX_SPAN_DAYS = 28;
  const ADAPTIVE_STALE_DAYS = 14;

  /**
   * Real daily burn worked out from what was eaten and how the weight trend moved, blended with
   * the formula while there is little data. Needs three logged days besides today and two
   * weigh-ins one to four weeks apart, the later one in the last two weeks: a day or two of
   * scale noise is mostly water, and would swing the answer by hundreds of calories.
   */
  function adaptiveExpenditure({ measurements, logs, todayKey, formulaTdee: formula, goalDelta }) {
    const trend = weightTrend(measurements);
    const dayCals = {};
    (logs || []).forEach((e) => {
      if (e.dateKey && e.dateKey !== todayKey) dayCals[e.dateKey] = (dayCals[e.dateKey] || 0) + num(e.calories);
    });
    const days = Object.keys(dayCals).filter((k) => dayCals[k] >= 500);
    const latest = trend[trend.length - 1];
    const fallback = {
      hasEnoughData: false,
      trendWeight: latest ? latest.trend : null,
      weeklyDeltaKg: 0,
      tdee: Math.round(formula),
      suggestedCalories: Math.max(1400, Math.round(formula + goalDelta)),
      daysLogged: days.length,
      weighIns: trend.length,
    };
    if (trend.length < 2 || days.length < 3) return fallback;
    if (todayKey && daysBetween(latest.dateKey, todayKey) > ADAPTIVE_STALE_DAYS) return fallback;

    const newestStart = addDays(latest.dateKey, -ADAPTIVE_MIN_SPAN_DAYS);
    const oldestStart = addDays(latest.dateKey, -ADAPTIVE_MAX_SPAN_DAYS);
    const baseline = trend.find((p) => p.dateKey >= oldestStart && p.dateKey <= newestStart);
    if (!baseline) return fallback;
    const span = daysBetween(baseline.dateKey, latest.dateKey);
    const delta = latest.trend - baseline.trend;
    const aligned = days.filter((k) => k >= baseline.dateKey && k <= latest.dateKey);
    const used = (aligned.length >= 3 ? aligned : days).sort().reverse().slice(0, 14);
    const avgIntake = used.reduce((a, k) => a + dayCals[k], 0) / used.length;
    const rawTdee = Math.round(avgIntake - (delta / span) * KCAL_PER_KG);
    const confidence = clamp(Math.min(days.length, 14) / 14, 0.25, 0.85);
    const tdee = clamp(Math.round(rawTdee * confidence + formula * (1 - confidence)), 1400, 4800);
    return {
      hasEnoughData: true,
      trendWeight: latest.trend,
      weeklyDeltaKg: Math.round((delta / span) * 7 * 100) / 100,
      tdee,
      suggestedCalories: Math.max(1400, tdee + goalDelta),
      daysLogged: days.length,
      weighIns: trend.length,
    };
  }

  // ---------------- Food ----------------

  /** The meal a food is most likely for at [hour] (0-23). */
  function mealSlotForHour(hour) {
    if (hour >= 4 && hour <= 10) return 'breakfast';
    if (hour >= 11 && hour <= 14) return 'lunch';
    if (hour >= 17 && hour <= 21) return 'dinner';
    return 'snacks';
  }

  function summarizeDay(logs, key) {
    const entries = (logs || []).filter((e) => e.dateKey === key);
    const summary = entries.reduce((acc, e) => ({
      calories: acc.calories + num(e.calories),
      protein: acc.protein + num(e.protein),
      carbs: acc.carbs + num(e.carbs),
      fat: acc.fat + num(e.fat),
    }), { calories: 0, protein: 0, carbs: 0, fat: 0 });
    return { entries, summary };
  }

  /** Last-7-days food stats ending [endKey]; averages count only days with something logged. */
  function weeklyFoodStats(logs, endKey, targetCalories, targetProtein) {
    const cals = {};
    const pro = {};
    const from = addDays(endKey, -6);
    (logs || []).forEach((e) => {
      if (!e.dateKey || e.dateKey < from || e.dateKey > endKey) return;
      cals[e.dateKey] = (cals[e.dateKey] || 0) + Math.max(0, num(e.calories));
      pro[e.dateKey] = (pro[e.dateKey] || 0) + Math.max(0, num(e.protein));
    });
    const keys = Object.keys(cals);
    const n = keys.length;
    return {
      daysLogged: n,
      avgCalories: n ? Math.round(keys.reduce((a, k) => a + cals[k], 0) / n) : 0,
      avgProtein: n ? Math.round(keys.reduce((a, k) => a + pro[k], 0) / n) : 0,
      daysOnCalorieTarget: keys.filter((k) => targetCalories > 0 && Math.abs(cals[k] - targetCalories) <= targetCalories * 0.1).length,
      daysProteinHit: keys.filter((k) => targetProtein > 0 && pro[k] >= targetProtein * 0.9).length,
    };
  }

  function scaleProduct(product, grams) {
    const f = Math.max(0, num(grams)) / 100;
    return {
      calories: Math.round(num(product.caloriesPer100g) * f),
      protein: round1(num(product.proteinPer100g) * f),
      carbs: round1(num(product.carbsPer100g) * f),
      fat: round1(num(product.fatPer100g) * f),
    };
  }

  /** One identity for a food across recents and favourites. */
  function foodKey(food) {
    const barcode = String(food.barcode || '').replace(/\D/g, '');
    if (barcode) return `b:${barcode.replace(/^0+/, '')}`;
    return `n:${String(food.name || '').trim().toLowerCase()}|${String(food.brand || '').trim().toLowerCase()}`;
  }

  /** The most recent entry of each distinct food, newest first. */
  function recentFoods(logs, limit = 12) {
    const seen = new Set();
    const out = [];
    for (const e of logs || []) {
      const key = e.product ? foodKey(e.product) : foodKey(e);
      if (seen.has(key) || !e.name) continue;
      seen.add(key);
      out.push(e);
      if (out.length >= limit) break;
    }
    return out;
  }

  function gramsFromLabel(label) {
    const m = /(\d+(?:\.\d+)?)\s*(g|ml)\b/i.exec(String(label || ''));
    const g = m ? Number(m[1]) : 0;
    return g > 0 ? g : null;
  }

  function metricServingGrams(serving) {
    const amount = num(serving.metric_serving_amount);
    if (amount <= 0) return null;
    const unit = String(serving.metric_serving_unit || 'g').toLowerCase();
    const perUnit = { g: 1, ml: 1, oz: 28.3495, 'fl oz': 28.3495, 'fl. oz': 28.3495, cl: 10, l: 1000, kg: 1000, lb: 453.592, lbs: 453.592 }[unit];
    return perUnit ? amount * perUnit : null;
  }

  /**
   * A food from the server's FatSecret answers ({ food: { food_name, servings: { serving } } })
   * as the website's product, per 100 g, with its named servings ("1 slice", "1 cup").
   */
  function parseFatSecretFood(root, barcode) {
    const food = root && root.food;
    if (!food || !food.food_name) return null;
    const node = food.servings && food.servings.serving;
    const servings = (Array.isArray(node) ? node : node ? [node] : []).filter((s) => s && typeof s === 'object');
    if (!servings.length) return null;
    const per100 = servings.find((s) => Math.abs(num(s.metric_serving_amount) - 100) < 0.01 &&
      ['g', 'ml'].includes(String(s.metric_serving_unit || '').toLowerCase()));
    const primary = servings.find((s) => String(s.is_default) === '1') || servings[0];
    const label = String(primary.serving_description || '').trim();
    const statedGrams = metricServingGrams(primary) || gramsFromLabel(label) || 100;
    const primaryGrams = clamp(statedGrams, 1, 2000);
    const src = per100 || primary;
    // Scale by the serving's real weight: a 4 g teaspoon must not be read as 5 g.
    const scale = per100 ? 1 : 100 / Math.max(0.5, statedGrams);
    const per = (key) => round1(Math.max(0, num(src[key])) * scale);
    const named = [];
    servings.forEach((s) => {
      const name = String(s.serving_description || '').trim();
      const grams = metricServingGrams(s) || gramsFromLabel(name);
      if (!name || !grams) return;
      if (named.some((x) => x.label.toLowerCase() === name.toLowerCase())) return;
      named.push({ label: name.slice(0, 40), grams: round1(clamp(grams, 1, 5000)) });
    });
    return {
      barcode: String(barcode || ''),
      name: String(food.food_name),
      brand: String(food.brand_name || ''),
      servingGrams: round1(primaryGrams),
      servingLabel: label || `${Math.round(primaryGrams)}g`,
      caloriesPer100g: per('calories'),
      proteinPer100g: per('protein'),
      carbsPer100g: per('carbohydrate'),
      fatPer100g: per('fat'),
      servings: named.slice(0, 8),
      nutriScore: null,
      ingredients: '',
      halalWarning: null,
      source: 'FatSecret',
    };
  }

  /** Nutrition for [portionsEaten] portions of a saved meal that makes [recipe.portions]. */
  function recipePortionMacros(recipe, portionsEaten = 1) {
    const share = clamp(num(portionsEaten) || 1, 0.05, 100) / clamp(num(recipe.portions) || 1, 0.25, 1000);
    const total = (recipe.ingredients || []).reduce((a, ing) => ({
      calories: a.calories + num(ing.calories),
      protein: a.protein + num(ing.protein),
      carbs: a.carbs + num(ing.carbs),
      fat: a.fat + num(ing.fat),
      grams: a.grams + num(ing.grams),
    }), { calories: 0, protein: 0, carbs: 0, fat: 0, grams: 0 });
    return {
      calories: Math.round(total.calories * share),
      protein: round1(total.protein * share),
      carbs: round1(total.carbs * share),
      fat: round1(total.fat * share),
      grams: Math.round(total.grams * share),
    };
  }

  // ---------------- Coaching lines ----------------

  /** Protein reminder, or null when nothing is logged yet or protein is within 90% of target. */
  function proteinNudge(proteinEaten, targetProtein, entriesToday) {
    if (!entriesToday || targetProtein <= 0) return null;
    const left = Math.round(targetProtein - proteinEaten);
    if (proteinEaten >= targetProtein * 0.9 || left <= 0) return null;
    const idea = left >= 60 ? 'a chicken breast and a shake' : left >= 35 ? 'a protein shake or Greek yoghurt' : 'a glass of milk or a few eggs';
    return `${left}g protein left today. Try ${idea}.`;
  }

  /** About a quarter of the day's protein, 25-50 g in 5 g steps. */
  const postWorkoutProteinGrams = (targetProtein) => clamp(Math.round(targetProtein / 4 / 5) * 5, 25, 50);

  function postWorkoutFuel(targetProtein, proteinEatenToday) {
    const left = Math.round(targetProtein - proteinEatenToday);
    const dayLine = left > 0 ? ` You have ${left}g left for today.` : " You've already hit today's protein.";
    return `Refuel: aim for about ${postWorkoutProteinGrams(targetProtein)}g protein in the next 2 hours.${dayLine}`;
  }

  // ---------------- Weekly review ----------------

  /** Biggest best-e1RM rise between the week before and this week, for lifts done in both. */
  function topLiftGain(history, endKey) {
    const bestIn = (from, to) => {
      const map = {};
      (history || []).forEach((record) => {
        const key = recordKey(record);
        if (key < from || key > to) return;
        (record.exercises || []).forEach((ex) => (ex.sets || []).forEach((s) => {
          if (!isHardSet(s)) return;
          const e = estimate1Rm(s.weight, s.reps);
          if (e > 0 && e > ((map[ex.id] || {}).e1Rm || 0)) map[ex.id] = { name: ex.name, e1Rm: e };
        }));
      });
      return map;
    };
    const thisWeek = bestIn(addDays(endKey, -6), endKey);
    const lastWeek = bestIn(addDays(endKey, -13), addDays(endKey, -7));
    let top = null;
    Object.keys(thisWeek).forEach((id) => {
      if (!lastWeek[id]) return;
      const gain = { exerciseName: thisWeek[id].name, from: lastWeek[id].e1Rm, to: thisWeek[id].e1Rm };
      if (gain.to <= gain.from) return;
      if (!top || (gain.to - gain.from) / gain.from > (top.to - top.from) / top.from) top = gain;
    });
    return top;
  }

  /** One plain next step, most important first. */
  function suggest({ goal, weightChange, daysLogged, avgProtein, targetProtein, workoutsDone, planned, low, stalled }) {
    if (daysLogged < 4) return 'Log food on at least 5 days next week so the calorie advice can be trusted.';
    if (planned > 0 && workoutsDone < planned) return `You trained ${workoutsDone} of ${planned} planned days. Aim to hit every session next week.`;
    if (targetProtein > 0 && avgProtein < targetProtein * 0.9) return `Protein averaged ${avgProtein}g against ${targetProtein}g. Add a protein-rich snack each day.`;
    if (weightChange != null && goal === 'cut' && weightChange >= 0) return "Weight didn't drop this week. Trim about 150 kcal a day, or turn on the adaptive target.";
    if (weightChange != null && goal === 'bulk' && weightChange <= 0) return "Weight didn't rise this week. Add about 150 kcal a day, mostly carbs around training.";
    if (stalled && stalled.length) return `${stalled[0]} hasn't improved in ${STALL_WINDOW} sessions. Open it in your next workout for ways past the stall.`;
    if (low && low.length) return `${cap(low[0])} got under ${LOW_SETS} hard sets. Add 2-3 sets for it next week.`;
    return 'Solid week. Keep the plan as it is.';
  }

  /**
   * The week ending [endKey]. [foodEndKey] lets the food averages stop a day earlier, so a day
   * that is still being logged does not drag them down.
   */
  function weeklyReview({ history, measurements, logs, planned, targetCalories, targetProtein, goal, endKey, foodEndKey }) {
    const week = (history || []).filter((r) => inWindow(r, endKey, 7));
    const food = weeklyFoodStats(logs, foodEndKey || endKey, targetCalories, targetProtein);
    const volumes = setsPerMuscle(history, endKey, 7);
    const low = lowMuscles(volumes);
    const inWeek = weightTrend(measurements).filter((p) => p.dateKey >= addDays(endKey, -6) && p.dateKey <= endKey);
    const weightChange = inWeek.length >= 2 ? Math.round((inWeek[inWeek.length - 1].trend - inWeek[0].trend) * 100) / 100 : null;
    const trained = new Map();
    week.forEach((r) => (r.exercises || []).forEach((ex) => { if (!trained.has(ex.id)) trained.set(ex.id, ex.name); }));
    const stalled = Array.from(trained).filter(([id]) => isStalled(exercisePoints(id, history))).map(([, name]) => name);
    const workoutsPlanned = Math.max(0, Math.round(num(planned)));
    return {
      weekEnding: endKey,
      workoutsDone: week.length,
      workoutsPlanned,
      totalVolume: week.reduce((a, r) => a + num(r.totalVolume), 0),
      prCount: week.reduce((a, r) => a + num(r.prCount), 0),
      weightChange,
      avgCalories: food.avgCalories,
      avgProtein: food.avgProtein,
      daysFoodLogged: food.daysLogged,
      topLift: topLiftGain(history, endKey),
      lowMuscles: low,
      volumes,
      cardioMinutes: cardioMinutes(week),
      stalledLifts: stalled,
      suggestion: suggest({
        goal, weightChange, daysLogged: food.daysLogged, avgProtein: food.avgProtein, targetProtein,
        workoutsDone: week.length, planned: workoutsPlanned, low, stalled,
      }),
    };
  }

  // ---------------- Plan ----------------

  /** The routine after the one trained most recently; the first when none has been. */
  function nextRoutineIndex(plan, history) {
    const routines = (plan && plan.routines) || [];
    if (!routines.length) return -1;
    for (const record of byNewest(history)) {
      const i = routines.findIndex((r) => (record.routineId && r.id === record.routineId) || r.name === record.name);
      if (i >= 0) return (i + 1) % routines.length;
    }
    return 0;
  }

  return {
    LOW_SETS, HIGH_SETS, STALL_WINDOW, STALL_SNOOZE_DAYS,
    num, dateKey, keyToDate, addDays, daysBetween, dayLabel,
    isCardioSet, isHardSet, estimate1Rm, parseRepRange, exerciseMuscles,
    setsPerMuscle, lowMuscles, bestE1RmByExercise, exercisePoints, lastSessionSets, formatWeight,
    loadIncrement, nextTarget, isStalled, stallAdvice, stallSwapCandidates,
    normalizeSupersets, toggleSupersetWithNext, supersetContinues,
    distanceUnit, metersPerDistanceUnit, formatDistance, formatDuration, cardioLabel, cardioMinutes,
    standardPlates, usablePlates, plateLoad,
    carbCycleFactor, formulaTdee, macroTargets, weightTrend, adaptiveExpenditure,
    mealSlotForHour, summarizeDay, weeklyFoodStats, scaleProduct, foodKey, recentFoods,
    parseFatSecretFood, recipePortionMacros,
    proteinNudge, postWorkoutProteinGrams, postWorkoutFuel,
    topLiftGain, suggest, weeklyReview, nextRoutineIndex,
  };
});
