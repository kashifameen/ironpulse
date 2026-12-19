(() => {
  'use strict';

  // A page cached before logic.js existed does not load it: fetch it, then run this file again.
  if (!window.IronPulseLogic) {
    if (window.ironPulseLogicAsked) return;
    window.ironPulseLogicAsked = true;
    const logic = document.createElement('script');
    logic.src = '/js/logic.js';
    logic.onload = () => {
      const again = document.createElement('script');
      again.src = '/js/app.js';
      document.head.appendChild(again);
    };
    document.head.appendChild(logic);
    return;
  }

  const L = window.IronPulseLogic;

  const STORAGE_KEY = 'ironpulse_pwa_state_v1';
  const API_BASE = ''; // Same origin (https://ironpulse.kashjelly.vip)

  const DEFAULT_REMINDERS = [
    { id: 'rem_water', title: 'Hit Daily Water Goal', emoji: '💧', completedDates: [] },
    { id: 'rem_creatine', title: 'Take Creatine (5g)', emoji: '⚡', completedDates: [] },
    { id: 'rem_protein', title: 'Protein Shake', emoji: '🥤', completedDates: [] },
    { id: 'rem_postmeal', title: 'Post-Workout High-Protein Meal', emoji: '🍗', completedDates: [] },
    { id: 'rem_steps', title: 'Walk 10,000 Steps', emoji: '👟', completedDates: [] },
  ];

  const DEFAULT_PLAN = {
    name: 'IronPulse Push / Pull / Legs',
    routines: [
      {
        id: 'push',
        name: 'Push Day (Chest, Shoulders & Triceps)',
        exercises: [
          { id: 'Barbell_Bench_Press_-_Medium_Grip', name: 'Barbell Bench Press', muscle: 'chest', sets: 4, reps: 8 },
          { id: 'Incline_Dumbbell_Press', name: 'Incline Dumbbell Press', muscle: 'chest', sets: 3, reps: 10 },
          { id: 'Seated_Dumbbell_Press', name: 'Seated Dumbbell Shoulder Press', muscle: 'shoulders', sets: 3, reps: 10 },
          { id: 'Side_Lateral_Raise', name: 'Dumbbell Lateral Raise', muscle: 'shoulders', sets: 3, reps: 15 },
          { id: 'Triceps_Pushdown', name: 'Cable Triceps Pushdown', muscle: 'triceps', sets: 3, reps: 12 },
        ],
      },
      {
        id: 'pull',
        name: 'Pull Day (Back & Biceps)',
        exercises: [
          { id: 'Pullups', name: 'Pull-Ups / Lat Pulldown', muscle: 'lats', sets: 4, reps: 8 },
          { id: 'Bent_Over_Barbell_Row', name: 'Bent-Over Barbell Row', muscle: 'middle back', sets: 4, reps: 8 },
          { id: 'Seated_Cable_Rows', name: 'Seated Cable Row', muscle: 'middle back', sets: 3, reps: 12 },
          { id: 'Face_Pull', name: 'Cable Face Pull', muscle: 'shoulders', sets: 3, reps: 15 },
          { id: 'Barbell_Curl', name: 'Barbell Biceps Curl', muscle: 'biceps', sets: 3, reps: 12 },
        ],
      },
      {
        id: 'legs',
        name: 'Leg Day (Quads, Hamstrings & Core)',
        exercises: [
          { id: 'Barbell_Squat', name: 'Barbell Back Squat', muscle: 'quadriceps', sets: 4, reps: 6 },
          { id: 'Romanian_Deadlift', name: 'Romanian Deadlift', muscle: 'hamstrings', sets: 3, reps: 10 },
          { id: 'Leg_Press', name: 'Leg Press', muscle: 'quadriceps', sets: 3, reps: 12 },
          { id: 'Seated_Leg_Curl', name: 'Seated Leg Curl', muscle: 'hamstrings', sets: 3, reps: 12 },
          { id: 'Standing_Calf_Raises', name: 'Standing Calf Raises', muscle: 'calves', sets: 4, reps: 15 },
        ],
      },
    ],
  };

  function todayKey() {
    const d = new Date();
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }

  function defaultState() {
    return {
      profile: {
        name: '',
        age: 28,
        sex: 'male',
        heightCm: 175,
        heightUnit: 'ftin',
        weightKg: 80,
        weightUnit: 'kg',
        goal: 'recomp',
        waterGoalMl: 3000,
        stepGoal: 10000,
        hasCompletedOnboarding: false,
        hasSeenGuide: false,
      },
      auth: { token: '', username: '' },
      waterByDate: {},
      nutritionLogs: [],
      vaultFoods: [],
      reminders: JSON.parse(JSON.stringify(DEFAULT_REMINDERS)),
      plan: JSON.parse(JSON.stringify(DEFAULT_PLAN)),
      activeWorkout: null,
      history: [],
      measurements: [],
      hiddenSynced: [], // foods from the account that were deleted here
      fitbit: null,
      fitbitHistory: [],
      recipes: [],
      settings: {
        carbCycling: false,
        adaptiveTarget: false,
        trainingWeekdays: [], // 0 = Sunday ... 6 = Saturday
        barWeight: null,
        platesOwned: [],
        stallSnoozedUntil: {},
      },
    };
  }

  function loadState() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return defaultState();
      const parsed = JSON.parse(raw);
      const base = defaultState();
      return {
        ...base,
        ...parsed,
        profile: { ...base.profile, ...(parsed.profile || {}) },
        auth: { ...base.auth, ...(parsed.auth || {}) },
        reminders: Array.isArray(parsed.reminders) ? parsed.reminders : base.reminders,
        plan: parsed.plan && Array.isArray(parsed.plan.routines) ? parsed.plan : base.plan,
        recipes: Array.isArray(parsed.recipes) ? parsed.recipes : [],
        hiddenSynced: Array.isArray(parsed.hiddenSynced) ? parsed.hiddenSynced : [],
        settings: { ...base.settings, ...(parsed.settings || {}) },
      };
    } catch (_) {
      return defaultState();
    }
  }

  let state = loadState();
  let currentTab = 'today';
  let mealsSubTab = 'tracker'; // tracker | cooking
  let plansSubTab = 'plan'; // plan | discover | exercises
  let exercisesCache = [];
  let programsCache = [];
  let deferredInstallPrompt = null;
  let activeScannerInstance = null;
  let restInterval = null;
  let restRemaining = 0;
  let elapsedInterval = null;
  let mealsPastDay = null; // an earlier day chosen on the Meals tab; null follows today
  const mealsDay = () => (mealsPastDay && mealsPastDay < todayKey() ? mealsPastDay : todayKey());
  let renderedDay = '';
  let editingRoutineId = null; // routine open in the plan editor

  function saveState() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch (_) {}
    scheduleFoodUpload();
  }

  // ---- Food diary on the server: the phone app and this website see each other's food ----
  // On the server each food names the device it came from: "web:<id>" for this website,
  // "phone:<id>" for the phone app. This website sends its own foods for the last 30 days
  // (deletions included, through the replace window) and reads everything else back.
  const FOOD_SYNC_DAYS = 30;
  const WEB_PREFIX = 'web:';
  let foodUploadTimer = null;
  let lastUploadedFoodSig = null;

  function foodSyncWindow() {
    const to = todayKey();
    return { from: L.addDays(to, -(FOOD_SYNC_DAYS - 1)), to };
  }

  // Foods logged on this website (not ones read from the account or imported from a file)
  function ownFoodsForUpload() {
    const { from, to } = foodSyncWindow();
    return (state.nutritionLogs || []).filter((e) => !e.externalId && e.dateKey >= from && e.dateKey <= to);
  }

  function foodSignature(list) {
    return JSON.stringify(list.map((e) => [e.id, e.dateKey, e.mealSlot, e.name, e.calories, e.protein, e.carbs, e.fat]));
  }

  function scheduleFoodUpload(delayMs = 8000) {
    try {
      if (!state || !state.auth || !state.auth.token) return;
    } catch (_) {
      return; // called before the saved state was loaded
    }
    const sig = foodSignature(ownFoodsForUpload());
    if (sig === lastUploadedFoodSig) return;
    clearTimeout(foodUploadTimer);
    foodUploadTimer = setTimeout(uploadFoods, delayMs);
  }

  async function uploadFoods() {
    if (!state.auth.token) return false;
    const own = ownFoodsForUpload();
    const sig = foodSignature(own);
    const { from, to } = foodSyncWindow();
    try {
      await apiFetch('/api/v1/nutrition/logs/sync', {
        method: 'POST',
        body: JSON.stringify({
          entries: own.map((e) => ({
            external_id: WEB_PREFIX + e.id,
            date_str: e.dateKey,
            meal_slot: e.mealSlot || 'snacks',
            name: String(e.name || 'Food').slice(0, 200),
            brand: e.brand || null,
            calories: Number(e.calories) || 0,
            protein_g: Number(e.protein) || 0,
            carbs_g: Number(e.carbs) || 0,
            fat_g: Number(e.fat) || 0,
            source: 'website',
          })),
          replace: { external_id_prefix: WEB_PREFIX, from_date: from, to_date: to },
        }),
      });
      lastUploadedFoodSig = sig;
      return true;
    } catch (_) {
      return false; // tried again on the next change or start
    }
  }

  /** Logged in the phone app and read from the account: changed there, not here. */
  function isPhoneFood(entry) {
    return !!(entry && entry.externalId && String(entry.externalId).startsWith('phone:'));
  }

  function showToast(msg) {
    const el = document.getElementById('toast-root');
    if (!el) return;
    el.textContent = msg;
    el.classList.remove('hidden');
    clearTimeout(showToast._t);
    showToast._t = setTimeout(() => el.classList.add('hidden'), 2600);
  }

  function esc(str) {
    return String(str ?? '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function evalMath(expr) {
    const clean = String(expr || '').trim().replace(/,/g, '.');
    if (!clean || !/^[0-9.+\-*/()\s]+$/.test(clean)) return null;
    try {
      const val = Function(`"use strict"; return (${clean});`)();
      return Number.isFinite(val) && Math.abs(val) <= 1_000_000 ? val : null;
    } catch (_) {
      return null;
    }
  }

  function cmToFtIn(cm) {
    const totalIn = Math.round((Number(cm) || 175) / 2.54);
    return { ft: Math.floor(totalIn / 12), inch: totalIn % 12 };
  }

  function ftInToCm(ft, inch) {
    return Math.round(((Number(ft) || 0) * 12 + (Number(inch) || 0)) * 2.54);
  }

  function isIosSafari() {
    const ua = navigator.userAgent || '';
    return /iPhone|iPad|iPod/i.test(ua);
  }

  function isStandaloneMode() {
    return window.matchMedia('(display-mode: standalone)').matches || window.navigator.standalone === true;
  }

  function isTrainingDay(dateKey) {
    return (state.settings.trainingWeekdays || []).includes(L.keyToDate(dateKey).getDay());
  }

  // Real daily burn from logged food and the weight trend (see logic.js)
  function getAdaptive() {
    const base = L.macroTargets(state.profile);
    return L.adaptiveExpenditure({
      measurements: state.measurements,
      logs: state.nutritionLogs,
      todayKey: todayKey(),
      formulaTdee: base.tdee,
      goalDelta: base.goalDelta,
    });
  }

  // Daily targets: formula (Mifflin-St Jeor) or adaptive, training/rest days, wearable bonus today
  function getMacroTargets(dateKey = todayKey()) {
    let activeBonus = 0;
    if (dateKey === todayKey() && state.fitbit && state.fitbit.date === dateKey) {
      const steps = Number(state.fitbit.steps) || 0;
      if (steps > 6000) activeBonus = Math.min(450, Math.round((steps - 6000) * 0.04));
    }
    const s = state.settings;
    const adaptive = s.adaptiveTarget ? getAdaptive() : null;
    return L.macroTargets(state.profile, {
      activeBonus,
      adaptiveCalories: adaptive && adaptive.hasEnoughData ? adaptive.suggestedCalories : null,
      carbCycling: s.carbCycling,
      isTrainingDay: isTrainingDay(dateKey),
      trainingDaysPerWeek: (s.trainingWeekdays || []).length,
    });
  }

  function getDayNutrition(dateKey) {
    return L.summarizeDay(state.nutritionLogs, dateKey);
  }

  function getTodayNutrition() {
    return getDayNutrition(todayKey());
  }

  const MAX_FOOD_ENTRIES = 1500;

  function addFoodEntry(entry) {
    state.nutritionLogs.unshift({
      id: `food_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`,
      brand: '',
      ...entry,
    });
    if (state.nutritionLogs.length > MAX_FOOD_ENTRIES) {
      // Drop the oldest days, not whatever happens to sit at the end of the list
      state.nutritionLogs = state.nutritionLogs
        .map((e, i) => ({ e, i }))
        .sort((a, b) => (a.e.dateKey === b.e.dateKey ? a.i - b.i : a.e.dateKey < b.e.dateKey ? 1 : -1))
        .slice(0, MAX_FOOD_ENTRIES)
        .map((x) => x.e);
    }
    saveState();
  }

  // What an entry keeps of its food so it can be re-logged or re-portioned later
  function compactProduct(prod) {
    return {
      barcode: prod.barcode || '',
      name: prod.name,
      brand: prod.brand || '',
      servingGrams: prod.servingGrams || 100,
      servingLabel: prod.servingLabel || '',
      caloriesPer100g: prod.caloriesPer100g || 0,
      proteinPer100g: prod.proteinPer100g || 0,
      carbsPer100g: prod.carbsPer100g || 0,
      fatPer100g: prod.fatPer100g || 0,
      servings: (prod.servings || []).slice(0, 8),
      source: prod.source || '',
    };
  }

  // Favourites are the saved foods (the "vault"), one per food
  function isFavourite(prod) {
    const key = L.foodKey(prod);
    return state.vaultFoods.some((f) => L.foodKey(f) === key);
  }

  function toggleFavourite(prod) {
    const key = L.foodKey(prod);
    const had = isFavourite(prod);
    state.vaultFoods = state.vaultFoods.filter((f) => L.foodKey(f) !== key);
    if (!had) state.vaultFoods = [{ ...prod, source: prod.source || 'Favourite' }, ...state.vaultFoods].slice(0, 200);
    saveState();
    return !had;
  }

  function getTodayWater() {
    return Number(state.waterByDate[todayKey()]) || 0;
  }

  function addWater(deltaMl) {
    const t = todayKey();
    const cur = getTodayWater();
    const next = Math.max(0, Math.min(10000, cur + deltaMl));
    state.waterByDate[t] = next;
    // Prune older than 30 days
    const keys = Object.keys(state.waterByDate).sort().slice(-30);
    const pruned = {};
    keys.forEach((k) => { pruned[k] = state.waterByDate[k]; });
    state.waterByDate = pruned;
    saveState();
    render();
    showToast(deltaMl > 0 ? `+${deltaMl}ml logged (${next.toLocaleString()}ml today)` : `Water updated (${next.toLocaleString()}ml)`);
  }

  function toggleReminder(id) {
    const t = todayKey();
    state.reminders = state.reminders.map((r) => {
      if (r.id !== id) return r;
      const list = Array.isArray(r.completedDates) ? r.completedDates : [];
      const exists = list.includes(t);
      const next = exists ? list.filter((d) => d !== t) : [...list, t].slice(-30);
      return { ...r, completedDates: next };
    });
    saveState();
    render();
  }

  function checkHalalIngredients(text) {
    const lower = String(text || '').toLowerCase();
    const flagged = ['pork', 'bacon', 'ham', 'lard', 'gelatin', 'gelatine', 'alcohol', 'wine', 'beer', 'rum', 'carmine', 'e120', 'pancetta', 'prosciutto'];
    const hits = flagged.filter((w) => new RegExp(`\\b${w}\\b`, 'i').test(lower));
    return hits.length ? `Check ingredients: mentions ${hits.slice(0, 3).join(', ')}` : null;
  }

  function playBeep() {
    try {
      const ctx = new (window.AudioContext || window.webkitAudioContext)();
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.value = 880;
      gain.gain.value = 0.14;
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      setTimeout(() => { osc.stop(); ctx.close(); }, 180);
    } catch (_) {}
    try { if (navigator.vibrate) navigator.vibrate(90); } catch (_) {}
  }

  // ==================== API HELPERS ====================
  async function apiFetch(path, options = {}) {
    const headers = { 'Content-Type': 'application/json', ...(options.headers || {}) };
    if (state.auth.token) headers.Authorization = `Bearer ${state.auth.token}`;
    const res = await fetch(`${API_BASE}${path}`, { ...options, headers });
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch (_) { data = { raw: text }; }
    if (!res.ok) {
      throw new Error((data && (data.detail || data.message)) || `HTTP ${res.status}`);
    }
    return data;
  }

  async function ensureExercisesLoaded() {
    if (exercisesCache.length) return exercisesCache;
    try {
      const data = await apiFetch('/api/v1/exercises?limit=1000');
      if (Array.isArray(data) && data.length) {
        exercisesCache = data;
        return exercisesCache;
      }
    } catch (_) {
      // Fallback to paginated 200-item batches
      try {
        const all = [];
        for (let offset = 0; offset < 1200; offset += 200) {
          const batch = await apiFetch(`/api/v1/exercises?limit=200&offset=${offset}`);
          if (!Array.isArray(batch) || !batch.length) break;
          all.push(...batch);
          if (batch.length < 200) break;
        }
        exercisesCache = all;
      } catch (__) {
        exercisesCache = [];
      }
    }
    return exercisesCache;
  }

  const BODY_PART_GROUPS = ['All', 'Chest', 'Back', 'Shoulders', 'Arms', 'Legs', 'Core'];
  const EQUIP_TYPE_GROUPS = ['All', 'Free Weights', 'Machines', 'Cables', 'Bodyweight', 'Bands & Other'];

  const MUSCLE_TO_BODY_PART = {
    chest: 'Chest',
    lats: 'Back',
    'middle back': 'Back',
    'lower back': 'Back',
    traps: 'Back',
    shoulders: 'Shoulders',
    neck: 'Shoulders',
    biceps: 'Arms',
    triceps: 'Arms',
    forearms: 'Arms',
    quadriceps: 'Legs',
    hamstrings: 'Legs',
    glutes: 'Legs',
    calves: 'Legs',
    adductors: 'Legs',
    abductors: 'Legs',
    abdominals: 'Core',
  };

  function getExerciseBodyPart(ex) {
    const muscles = ex && Array.isArray(ex.primary_muscles) ? ex.primary_muscles : [];
    for (const m of muscles) {
      const mapped = MUSCLE_TO_BODY_PART[String(m || '').toLowerCase().trim()];
      if (mapped) return mapped;
    }
    const fallback = String((ex && ex.muscle) || '').toLowerCase().trim();
    if (MUSCLE_TO_BODY_PART[fallback]) return MUSCLE_TO_BODY_PART[fallback];
    return 'Other';
  }

  function getExerciseEquipGroup(ex) {
    const eq = String((ex && ex.equipment) || '').toLowerCase().trim();
    if (eq === 'barbell' || eq === 'dumbbell' || eq === 'kettlebells' || eq === 'e-z curl bar') return 'Free Weights';
    if (eq === 'machine') return 'Machines';
    if (eq === 'cable') return 'Cables';
    if (!eq || eq === 'body only' || eq === 'none' || eq === 'bodyweight') return 'Bodyweight';
    return 'Bands & Other';
  }

  function formatEquipmentName(ex) {
    const raw = String((ex && ex.equipment) || '').trim();
    if (!raw || raw.toLowerCase() === 'none' || raw.toLowerCase() === 'body only') return 'Bodyweight';
    return raw.replace(/\b\w/g, (c) => c.toUpperCase());
  }

  function filterAndGroupExercises(list, opts = {}) {
    const q = String(opts.query || '').trim().toLowerCase();
    const bodyPart = opts.bodyPart || 'All';
    const equipType = opts.equipType || 'All';
    const maxItems = opts.maxItems || 80;

    const matched = list.filter((ex) => {
      const bp = getExerciseBodyPart(ex);
      const eqGrp = getExerciseEquipGroup(ex);
      if (bodyPart !== 'All' && bp !== bodyPart) return false;
      if (equipType !== 'All' && eqGrp !== equipType) return false;
      if (!q) return true;
      return (
        (ex.name || '').toLowerCase().includes(q) ||
        bp.toLowerCase().includes(q) ||
        eqGrp.toLowerCase().includes(q) ||
        (ex.equipment || '').toLowerCase().includes(q) ||
        (ex.primary_muscles || []).some((m) => m.toLowerCase().includes(q)) ||
        (ex.secondary_muscles || []).some((m) => m.toLowerCase().includes(q))
      );
    });

    const totalMatched = matched.length;
    const sliced = matched.slice(0, maxItems);

    const groupMap = new Map();
    const flatItems = [];
    sliced.forEach((ex) => {
      const bp = getExerciseBodyPart(ex);
      const eqGrp = getExerciseEquipGroup(ex);
      let groupTitle;
      if (bodyPart === 'All' && equipType === 'All') {
        groupTitle = `${bp} • ${eqGrp}`;
      } else if (bodyPart !== 'All' && equipType === 'All') {
        groupTitle = eqGrp;
      } else if (bodyPart === 'All' && equipType !== 'All') {
        groupTitle = bp;
      } else {
        groupTitle = `${bp} • ${eqGrp}`;
      }
      if (!groupMap.has(groupTitle)) groupMap.set(groupTitle, []);
      const idx = flatItems.length;
      flatItems.push(ex);
      groupMap.get(groupTitle).push({ ex, idx });
    });

    const bpOrder = BODY_PART_GROUPS.slice(1);
    const eqOrder = EQUIP_TYPE_GROUPS.slice(1);
    const groups = Array.from(groupMap.entries()).sort((a, b) => {
      const [aBp, aEq] = a[0].split(' • ');
      const [bBp, bEq] = b[0].split(' • ');
      const aBpIdx = bpOrder.indexOf(aBp);
      const bBpIdx = bpOrder.indexOf(bBp);
      if (aBpIdx !== -1 && bBpIdx !== -1 && aBpIdx !== bBpIdx) return aBpIdx - bBpIdx;
      const aEqIdx = eqOrder.indexOf(aEq || aBp);
      const bEqIdx = eqOrder.indexOf(bEq || bBp);
      if (aEqIdx !== -1 && bEqIdx !== -1 && aEqIdx !== bEqIdx) return aEqIdx - bEqIdx;
      return a[0].localeCompare(b[0]);
    });

    return { groups, flatItems, totalMatched };
  }

  function renderGroupedExerciseHtml(result, opts = {}) {
    const { groups, totalMatched, flatItems } = result;
    const actionLabel = opts.actionLabel || '';
    const actionClass = opts.actionClass || 'badge-emerald';
    const dataAttr = opts.dataAttr || '';

    if (!groups.length) return '';

    let html = groups.map(([title, items]) => `
      <div class="ex-group-header">
        <span>${esc(title)}</span>
        <span class="ex-group-count">${items.length}</span>
      </div>
      ${items.map(({ ex, idx }) => `
        <div class="list-item" ${dataAttr ? `${dataAttr}="${idx}" style="cursor:pointer"` : ''}>
          <div>
            <strong>${esc(ex.name)}</strong>
            <div class="card-sub">${esc((ex.primary_muscles || []).join(', '))} • ${esc(formatEquipmentName(ex))}</div>
          </div>
          ${actionLabel ? `<span class="badge ${actionClass}">${actionLabel}</span>` : `<span class="badge badge-cyan">${esc(getExerciseEquipGroup(ex))}</span>`}
        </div>
      `).join('')}
    `).join('');

    if (totalMatched > flatItems.length) {
      html += `<p class="card-sub" style="text-align:center;padding:6px 0">Showing ${flatItems.length} of ${totalMatched} matching exercises — pick a body part, equipment type, or search to narrow down.</p>`;
    }
    return html;
  }

  let libBodyPartFilter = 'All';
  let libEquipFilter = 'All';
  let libSearchQuery = '';

  async function ensureProgramsLoaded() {
    if (programsCache.length) return programsCache;
    try {
      programsCache = await apiFetch('/api/v1/programs');
    } catch (_) {
      programsCache = [];
    }
    return programsCache;
  }

  async function syncFitbitNow() {
    if (!state.auth.token) {
      openSyncModal();
      showToast('Sign in to sync Fitbit Air & Cloud workouts');
      return;
    }
    try {
      showToast('Syncing Fitbit Air...');
      const snap = await apiFetch('/api/v1/integrations/fitbit-mcp/sync', { method: 'POST' });
      state.fitbit = snap;
      try {
        const hist = await apiFetch('/api/v1/integrations/fitbit-mcp/metrics?limit=14');
        if (Array.isArray(hist)) state.fitbitHistory = hist;
      } catch (_) {}
      saveState();
      render();
      showToast(`Fitbit Air synced (${snap.steps || 0} steps)`);
    } catch (e) {
      showToast(`Fitbit sync: ${e.message}`);
    }
  }

  // ==================== BARCODE MULTI-DB LOOKUP ====================
  async function lookupBarcodeWaterfall(rawCode) {
    const code = String(rawCode || '').replace(/\D/g, '');
    if (code.length < 6) throw new Error('Enter at least 6 barcode digits');

    // 1. Personal Vault (0ms offline)
    const vaultHit = state.vaultFoods.find((f) => f.barcode === code || f.barcode === `0${code}` || `0${f.barcode}` === code);
    if (vaultHit) return { ...vaultHit, source: 'My Vault' };

    // 2. Open Food Facts (CORS-enabled global/UK DB)
    try {
      const offRes = await fetch(`https://world.openfoodfacts.org/api/v2/product/${encodeURIComponent(code)}.json`);
      if (offRes.ok) {
        const j = await offRes.json();
        if (j && j.status === 1 && j.product) {
          const p = j.product;
          const n = p.nutriments || {};
          const kcal = Number(n['energy-kcal_100g'] ?? n['energy-kcal']) || 0;
          const pro = Number(n.proteins_100g ?? n.proteins) || 0;
          const carbs = Number(n.carbohydrates_100g ?? n.carbohydrates) || 0;
          const fat = Number(n.fat_100g ?? n.fat) || 0;
          const srv = parseFloat(p.serving_quantity) || 100;
          const ing = p.ingredients_text_en || p.ingredients_text || '';
          return {
            barcode: code,
            name: p.product_name_en || p.product_name || `Product ${code}`,
            brand: p.brands || '',
            servingGrams: Math.max(5, Math.min(2000, srv)),
            servingLabel: p.serving_size || '',
            servings: parseFloat(p.serving_quantity) && p.serving_size
              ? [{ label: String(p.serving_size).slice(0, 40), grams: Math.max(1, Math.min(5000, srv)) }]
              : [],
            caloriesPer100g: Math.max(0, kcal),
            proteinPer100g: Math.max(0, pro),
            carbsPer100g: Math.max(0, carbs),
            fatPer100g: Math.max(0, fat),
            nutriScore: p.nutriscore_grade ? String(p.nutriscore_grade).toUpperCase() : null,
            ingredients: ing,
            halalWarning: checkHalalIngredients(ing),
            source: 'Open Food Facts',
          };
        }
      }
    } catch (_) {}

    // 3. IronPulse server's FatSecret access (signed-in accounts)
    if (state.auth.token) {
      try {
        const fs = await apiFetch(`/api/v1/nutrition/fatsecret/barcode/${encodeURIComponent(code)}?region=GB`);
        const prod = L.parseFatSecretFood(fs, code);
        if (prod) return prod;
      } catch (_) {}
    }

    throw new Error(`Barcode ${code} not found — add it to your Personal Vault!`);
  }

  async function searchFoodsMultiDb(query) {
    const q = String(query || '').trim();
    if (q.length < 2) return [];
    const lower = q.toLowerCase();
    const saved = state.vaultFoods
      .filter((f) => (f.name || '').toLowerCase().includes(lower) || (f.brand || '').toLowerCase().includes(lower))
      .map((f) => ({ ...f, source: 'Favourite' }));
    const fatSecret = [];
    const openFood = [];

    const tasks = [
      fetch(`https://world.openfoodfacts.org/cgi/search.pl?search_terms=${encodeURIComponent(q)}&search_simple=1&action=process&json=1&page_size=10`)
        .then((r) => (r.ok ? r.json() : null))
        .then((j) => {
          (j?.products || []).forEach((p) => {
            const name = p.product_name_en || p.product_name;
            if (!name) return;
            const n = p.nutriments || {};
            const ing = p.ingredients_text_en || p.ingredients_text || '';
            const servingGrams = parseFloat(p.serving_quantity) || 0;
            openFood.push({
              barcode: p.code || '',
              name,
              brand: p.brands || '',
              servingGrams: servingGrams || 100,
              servingLabel: p.serving_size || '',
              servings: servingGrams && p.serving_size ? [{ label: String(p.serving_size).slice(0, 40), grams: servingGrams }] : [],
              caloriesPer100g: Number(n['energy-kcal_100g'] ?? n['energy-kcal']) || 0,
              proteinPer100g: Number(n.proteins_100g ?? n.proteins) || 0,
              carbsPer100g: Number(n.carbohydrates_100g ?? n.carbohydrates) || 0,
              fatPer100g: Number(n.fat_100g ?? n.fat) || 0,
              nutriScore: p.nutriscore_grade ? String(p.nutriscore_grade).toUpperCase() : null,
              ingredients: ing,
              halalWarning: checkHalalIngredients(ing),
              source: 'Open Food Facts',
            });
          });
        })
        .catch(() => {}),
    ];
    // FatSecret runs through the IronPulse server and needs a signed-in account
    if (state.auth.token) {
      tasks.push(
        apiFetch(`/api/v1/nutrition/fatsecret/search?q=${encodeURIComponent(q)}&region=GB&limit=10`)
          .then((j) => {
            (j?.items || []).forEach((item) => {
              const prod = L.parseFatSecretFood(item, '');
              if (prod) fatSecret.push(prod);
            });
          })
          .catch(() => {})
      );
    }
    await Promise.all(tasks);
    return [...saved, ...fatSecret, ...openFood].slice(0, 25);
  }

  async function fetchFoodSuggestions(query) {
    const q = String(query || '').trim();
    if (q.length < 2 || !state.auth.token) return [];
    try {
      const j = await apiFetch(`/api/v1/nutrition/fatsecret/autocomplete?q=${encodeURIComponent(q)}&region=GB&limit=6`);
      return Array.isArray(j?.suggestions) ? j.suggestions.map(String).slice(0, 6) : [];
    } catch (_) {
      return [];
    }
  }

  // ==================== WORKOUT ENGINE ====================
  function startRoutineWorkout(routine) {
    state.activeWorkout = {
      routineId: routine.id,
      name: routine.name,
      startedAt: Date.now(),
      exercises: L.normalizeSupersets(routine.exercises.map((ex) => {
        const [minReps] = L.parseRepRange(ex.reps || 10);
        return {
          id: ex.id,
          name: ex.name,
          muscle: ex.muscle || '',
          muscles: ex.muscles || [],
          cardio: !!ex.cardio,
          supersetGroup: ex.supersetGroup || null,
          targetReps: String(ex.reps || 10),
          sets: Array.from({ length: Number(ex.sets) || 3 }, () => blankSet(minReps, !!ex.cardio)),
        };
      })),
    };
    saveState();
    currentTab = 'workout';
    render();
    showToast(`Started ${routine.name}`);
  }

  function startEmptyWorkout() {
    state.activeWorkout = {
      routineId: null,
      name: 'Quick Freestyle Workout',
      startedAt: Date.now(),
      exercises: [],
    };
    saveState();
    currentTab = 'workout';
    render();
  }

  function startRestTimer(seconds) {
    clearInterval(restInterval);
    restRemaining = seconds;
    const updateBadge = () => {
      const el = document.getElementById('rest-timer-pill');
      if (el) {
        el.textContent = restRemaining > 0 ? `Rest ${restRemaining}s` : 'Rest Done!';
        el.classList.toggle('hidden', restRemaining <= 0);
      }
    };
    updateBadge();
    restInterval = setInterval(() => {
      restRemaining -= 1;
      updateBadge();
      if (restRemaining <= 0) {
        clearInterval(restInterval);
        playBeep();
        showToast('Rest complete — next set!');
      }
    }, 1000);
  }

  async function finishActiveWorkout() {
    const wk = state.activeWorkout;
    if (!wk) return;
    const unit = state.profile.weightUnit;
    const bestBefore = L.bestE1RmByExercise(state.history);
    let prCount = 0;
    const exercises = wk.exercises.map((ex) => {
      const info = exInfo(ex.id);
      const sets = ex.sets.map((st) => (ex.cardio
        ? {
          done: !!st.done,
          durationSec: Math.round(Math.max(0, L.num(st.minutes)) * 60),
          distanceM: Math.round(Math.max(0, L.num(st.distance)) * L.metersPerDistanceUnit(unit)),
        }
        : { weight: st.weight, reps: st.reps, done: !!st.done }));
      // A personal record needs something to beat: the best set must top every earlier session
      const best = sets.filter((st) => L.isHardSet(st) && L.num(st.weight) > 0)
        .reduce((a, st) => (!a || L.estimate1Rm(st.weight, st.reps) > L.estimate1Rm(a.weight, a.reps) ? st : a), null);
      if (best && bestBefore[ex.id] > 0 && L.estimate1Rm(best.weight, best.reps) > bestBefore[ex.id] + 1e-6) {
        best.pr = true;
        prCount += 1;
      }
      return {
        id: ex.id,
        name: ex.name,
        muscle: ex.muscle || '',
        muscles: info ? info.primary_muscles || [] : ex.muscles || [],
        cardio: !!ex.cardio,
        supersetGroup: ex.supersetGroup || null,
        sets,
      };
    });
    const completedSets = exercises.reduce((n, ex) => n + ex.sets.filter((st) => st.done).length, 0);
    const totalVolume = exercises.reduce(
      (sum, ex) => sum + ex.sets.filter(L.isHardSet).reduce((a, st) => a + L.num(st.weight) * L.num(st.reps), 0),
      0
    );
    const record = {
      id: `wk_${Date.now()}`,
      routineId: wk.routineId || null,
      name: wk.name,
      dateKey: todayKey(),
      startedAt: wk.startedAt,
      finishedAt: Date.now(),
      durationMin: Math.max(1, Math.round((Date.now() - wk.startedAt) / 60000)),
      completedSets,
      totalVolume: Math.round(totalVolume),
      prCount,
      exercises,
    };
    state.history = [record, ...state.history].slice(0, 200);
    state.activeWorkout = null;
    clearInterval(restInterval);
    restRemaining = 0;
    saveState();

    currentTab = 'today';
    render();
    openWorkoutSummary(record, true);

    // Push to VPS if signed in (the server keeps weight and reps; cardio time and distance stay here)
    if (state.auth.token) {
      try {
        const flatSets = [];
        exercises.forEach((ex) => {
          ex.sets.forEach((st, idx) => {
            if (st.done) {
              flatSets.push({
                exercise_id: ex.id,
                exercise_name: ex.name,
                set_number: idx + 1,
                weight: L.num(st.weight),
                reps: Math.round(L.num(st.reps)),
                is_pr: !!st.pr,
                completed: true,
              });
            }
          });
        });
        await apiFetch('/api/v1/workouts', {
          method: 'POST',
          body: JSON.stringify({
            name: record.name,
            started_at: new Date(record.startedAt).toISOString(),
            finished_at: new Date(record.finishedAt).toISOString(),
            notes: 'Logged from IronPulse Web PWA',
            sets: flatSets,
          }),
        });
      } catch (_) {}
    }
  }

  // ==================== MODALS ====================
  // The window that drew the current modal, so a slow answer cannot redraw over a different one.
  let modalOwner = null;

  /** opts.owner: token for [modalOwner]. opts.onBackdrop: runs instead of closing on an outside tap. */
  function openModal(html, onBind, opts = {}) {
    stopActiveScanner();
    modalOwner = opts.owner || null;
    const root = document.getElementById('modal-root');
    root.innerHTML = `<div class="modal-sheet">${html}</div>`;
    root.classList.remove('hidden');
    root.onclick = (e) => {
      if (e.target !== root) return;
      if (opts.onBackdrop) opts.onBackdrop(); else closeModal();
    };
    if (onBind) onBind(root);
  }

  function closeModal() {
    stopActiveScanner();
    modalOwner = null;
    const root = document.getElementById('modal-root');
    root.classList.add('hidden');
    root.innerHTML = '';
  }

  function stopActiveScanner() {
    if (activeScannerInstance) {
      const inst = activeScannerInstance;
      activeScannerInstance = null;
      try { inst.stop().then(() => inst.clear()).catch(() => {}); } catch (_) {}
    }
  }

  function openIosInstallModal() {
    openModal(`
      <div class="row-between">
        <h2 class="card-title">Add IronPulse to Home Screen</h2>
        <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
      </div>
      <p class="card-sub">Install IronPulse on your iPhone or Android home screen for full-screen mode, instant launch, and offline access — 100% free.</p>
      <div class="stack-sm">
        <div class="list-item"><span><strong>1.</strong> Open <strong>ironpulse.kashjelly.vip</strong> in <strong>Safari</strong> (iPhone) or <strong>Chrome</strong> (Android).</span></div>
        <div class="list-item"><span><strong>2.</strong> Tap the <strong>Share</strong> icon (square with upward arrow) at the bottom of Safari.</span></div>
        <div class="list-item"><span><strong>3.</strong> Scroll down and tap <strong>Add to Home Screen</strong> → <strong>Add</strong>.</span></div>
      </div>
      ${deferredInstallPrompt ? `<button class="btn btn-primary btn-full" id="btn-trigger-pwa-install">Install Now</button>` : ''}
    `, (root) => {
      root.querySelector('#modal-close').onclick = closeModal;
      const btn = root.querySelector('#btn-trigger-pwa-install');
      if (btn && deferredInstallPrompt) {
        btn.onclick = async () => {
          deferredInstallPrompt.prompt();
          await deferredInstallPrompt.userChoice;
          deferredInstallPrompt = null;
          closeModal();
        };
      }
    });
  }

  function openFeatureGuideModal() {
    state.profile.hasSeenGuide = true;
    saveState();
    openModal(`
      <div class="row-between">
        <h2 class="card-title">Welcome to IronPulse</h2>
        <button class="btn btn-ghost btn-sm" id="modal-close">Done</button>
      </div>
      <div class="stack-sm">
        <div class="list-item"><div><strong>Food Logging</strong><p class="card-sub">Scan a barcode or search, pick a real serving (1 slice, 1 cup) or type grams, and star foods you eat often. Recent foods log again in one tap, and <strong>My Meals</strong> saves a whole meal by portions. Use ‹ › on Meals to log a past day.</p></div></div>
        <div class="list-item"><div><strong>Smarter Targets</strong><p class="card-sub">Meals → Targets: more carbs on training days with the week's total unchanged, and an adaptive target that learns your real burn from your weight and food.</p></div></div>
        <div class="list-item"><div><strong>Training Help</strong><p class="card-sub">Each exercise shows what you did last time and what to aim for. Tick a set with the weight box empty to accept the suggested weight. There's a plate calculator, supersets, time/distance for cardio, and ways past a stalled lift.</p></div></div>
        <div class="list-item"><div><strong>Edit Your Plan</strong><p class="card-sub">Plans → Edit on any routine to rename it, add, remove and reorder exercises, set sets and rep ranges, and link supersets.</p></div></div>
        <div class="list-item"><div><strong>Weekly Review</strong><p class="card-sub">Progress shows your week: workouts, records, sets per muscle, food averages and one next step. Tap a past workout to see it or share it as a picture.</p></div></div>
        <div class="list-item"><div><strong>Water &amp; Daily Reminders</strong><p class="card-sub">Use 1-tap +250ml, +500ml, and +1L water buttons on Today or Meals, and check off custom daily reminders (resets automatically at midnight).</p></div></div>
        <div class="list-item"><div><strong>Mid-Workout Exercise Swap</strong><p class="card-sub">Machine taken? Tap the orange Swap button mid-workout or in Plans to replace any exercise for today only or permanently.</p></div></div>
        <div class="list-item"><div><strong>500 High-Protein Halal Recipes</strong><p class="card-sub">Open Meals → Clean Cooking for 500 high-protein Halal recipes with Instant Pot, Air Fryer &amp; batch prep guides.</p></div></div>
        <div class="list-item"><div><strong>Cloud &amp; Fitbit Air Sync</strong><p class="card-sub">Sign in via ⋮ Menu → Cloud Account &amp; Fitbit Sync to sync workouts and Fitbit Air metrics with your Android app.</p></div></div>
      </div>
      <p class="card-sub">You can view this guide anytime from the top-right <strong>⋮</strong> menu.</p>
      <button class="btn btn-primary btn-full" id="btn-guide-ok">Got It — Let's Train</button>
    `, (root) => {
      root.querySelector('#modal-close').onclick = closeModal;
      root.querySelector('#btn-guide-ok').onclick = closeModal;
    });
  }

  function openOnboardingModal() {
    const p = state.profile;
    let unit = p.heightUnit || 'ftin';
    const fi = cmToFtIn(p.heightCm);

    openModal(`
      <div class="row-between">
        <div>
          <div class="card-eyebrow">PROFILE SETUP</div>
          <h2 class="card-title">Personalize Your Targets</h2>
        </div>
        ${p.hasCompletedOnboarding ? '<button class="btn btn-ghost btn-sm" id="modal-close">Close</button>' : ''}
      </div>
      <div class="stack-sm">
        <div>
          <label class="field-label" for="ob-name">Your Name</label>
          <input class="input" id="ob-name" value="${esc(p.name)}" placeholder="e.g. Kashif" />
        </div>
        <div class="btn-grid-2">
          <div>
            <label class="field-label" for="ob-age">Age</label>
            <input class="input" id="ob-age" type="number" value="${p.age}" />
          </div>
          <div>
            <label class="field-label" for="ob-sex">Sex</label>
            <select class="select" id="ob-sex">
              <option value="male" ${p.sex === 'male' ? 'selected' : ''}>Male</option>
              <option value="female" ${p.sex === 'female' ? 'selected' : ''}>Female</option>
            </select>
          </div>
        </div>
        <div>
          <div class="row-between" style="margin-bottom:6px">
            <label class="field-label" style="margin:0">Height</label>
            <div class="chip-row">
              <button type="button" class="chip ${unit === 'ftin' ? 'active' : ''}" id="ob-h-ftin">ft &amp; in</button>
              <button type="button" class="chip ${unit === 'cm' ? 'active' : ''}" id="ob-h-cm">cm</button>
            </div>
          </div>
          <div id="ob-ftin-wrap" class="btn-grid-2 ${unit === 'ftin' ? '' : 'hidden'}">
            <div><input class="input" id="ob-ft" type="number" value="${fi.ft}" placeholder="Feet" /></div>
            <div><input class="input" id="ob-in" type="number" value="${fi.inch}" placeholder="Inches" /></div>
          </div>
          <div id="ob-cm-wrap" class="${unit === 'cm' ? '' : 'hidden'}">
            <input class="input" id="ob-cm" type="number" value="${p.heightCm}" placeholder="Height in cm" />
          </div>
        </div>
        <div class="btn-grid-2">
          <div>
            <label class="field-label" for="ob-weight">Weight (kg)</label>
            <input class="input" id="ob-weight" type="number" step="0.1" value="${p.weightKg}" />
          </div>
          <div>
            <label class="field-label" for="ob-goal">Fitness Goal</label>
            <select class="select" id="ob-goal">
              <option value="cut" ${p.goal === 'cut' ? 'selected' : ''}>Fat Loss (Cut)</option>
              <option value="recomp" ${p.goal === 'recomp' ? 'selected' : ''}>Recomp / Tone</option>
              <option value="bulk" ${p.goal === 'bulk' ? 'selected' : ''}>Lean Bulk</option>
              <option value="maintain" ${p.goal === 'maintain' ? 'selected' : ''}>Maintain</option>
            </select>
          </div>
        </div>
        <button class="btn btn-primary btn-full" id="ob-save">Save &amp; Continue</button>
      </div>
    `, (root) => {
      const closeBtn = root.querySelector('#modal-close');
      if (closeBtn) closeBtn.onclick = closeModal;
      const btnFtin = root.querySelector('#ob-h-ftin');
      const btnCm = root.querySelector('#ob-h-cm');
      const ftWrap = root.querySelector('#ob-ftin-wrap');
      const cmWrap = root.querySelector('#ob-cm-wrap');

      btnFtin.onclick = () => {
        unit = 'ftin';
        btnFtin.classList.add('active');
        btnCm.classList.remove('active');
        ftWrap.classList.remove('hidden');
        cmWrap.classList.add('hidden');
      };
      btnCm.onclick = () => {
        unit = 'cm';
        btnCm.classList.add('active');
        btnFtin.classList.remove('active');
        cmWrap.classList.remove('hidden');
        ftWrap.classList.add('hidden');
      };

      root.querySelector('#ob-save').onclick = () => {
        const firstTime = !state.profile.hasCompletedOnboarding;
        const heightCm = unit === 'ftin'
          ? ftInToCm(root.querySelector('#ob-ft').value, root.querySelector('#ob-in').value)
          : Math.round(Number(root.querySelector('#ob-cm').value) || 175);
        state.profile = {
          ...state.profile,
          name: root.querySelector('#ob-name').value.trim(),
          age: Math.max(14, Math.min(90, Number(root.querySelector('#ob-age').value) || 28)),
          sex: root.querySelector('#ob-sex').value,
          heightCm: Math.max(120, Math.min(230, heightCm)),
          heightUnit: unit,
          weightKg: Math.max(35, Math.min(250, Number(root.querySelector('#ob-weight').value) || 80)),
          goal: root.querySelector('#ob-goal').value,
          hasCompletedOnboarding: true,
        };
        saveState();
        closeModal();
        render();
        if (firstTime && !state.profile.hasSeenGuide) {
          openFeatureGuideModal();
        } else {
          showToast('Profile & daily targets updated');
        }
      };
    });
  }

  function openRemindersModal() {
    const emojis = ['✅', '💧', '⚡', '🥤', '🍗', '👟', '💊', '🏋️', '🌙', '🧘'];
    let pickedEmoji = '✅';

    function renderModal() {
      const t = todayKey();
      openModal(`
        <div class="row-between">
          <h2 class="card-title">Daily Reminders &amp; Habits</h2>
          <button class="btn btn-ghost btn-sm" id="modal-close">Done</button>
        </div>
        <div class="stack-sm">
          <div class="chip-row" id="rem-emojis">
            ${emojis.map((em) => `<button type="button" class="chip ${em === pickedEmoji ? 'active' : ''}" data-em="${em}">${em}</button>`).join('')}
          </div>
          <div class="row-gap">
            <input class="input" id="rem-title" placeholder="New reminder (e.g. Take Vitamin D)" />
            <button class="btn btn-primary btn-sm" id="rem-add">Add</button>
          </div>
        </div>
        <div class="stack-sm">
          ${state.reminders.map((r) => {
            const done = (r.completedDates || []).includes(t);
            return `
              <div class="list-item">
                <span>${esc(r.emoji)} ${esc(r.title)} ${done ? '<span class="badge badge-emerald">Done</span>' : ''}</span>
                <button class="btn btn-danger btn-sm" data-del-rem="${esc(r.id)}">Remove</button>
              </div>
            `;
          }).join('') || '<p class="card-sub">No reminders yet — add one above!</p>'}
        </div>
      `, (root) => {
        root.querySelector('#modal-close').onclick = () => { closeModal(); render(); };
        root.querySelectorAll('[data-em]').forEach((b) => {
          b.onclick = () => { pickedEmoji = b.dataset.em; renderModal(); };
        });
        root.querySelector('#rem-add').onclick = () => {
          const title = root.querySelector('#rem-title').value.trim();
          if (!title) return;
          state.reminders.push({ id: `rem_${Date.now()}`, title, emoji: pickedEmoji, completedDates: [] });
          saveState();
          renderModal();
        };
        root.querySelectorAll('[data-del-rem]').forEach((b) => {
          b.onclick = () => {
            state.reminders = state.reminders.filter((r) => r.id !== b.dataset.delRem);
            saveState();
            renderModal();
          };
        });
      });
    }
    renderModal();
  }

  function openSyncModal() {
    openModal(`
      <div class="row-between">
        <h2 class="card-title">Cloud Sync &amp; Fitbit Air</h2>
        <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
      </div>
      ${state.auth.token ? `
        <div class="list-item">
          <div>
            <strong>Signed in as ${esc(state.auth.username || 'Member')}</strong>
            <p class="card-sub">Connected to ironpulse.kashjelly.vip</p>
          </div>
          <button class="btn btn-danger btn-sm" id="btn-logout">Sign Out</button>
        </div>
        <div class="btn-grid-2">
          <button class="btn btn-cyan" id="btn-sync-fitbit">↻ Sync Fitbit Air</button>
          <button class="btn btn-primary" id="btn-sync-cloud">↻ Pull Cloud History</button>
        </div>
      ` : `
        <p class="card-sub">Sign in with your IronPulse account to sync workouts, body weight, and Fitbit Air metrics across your iPhone and Android devices.</p>
        <div class="stack-sm">
          <input class="input" id="auth-email" type="email" placeholder="Email" autocomplete="email" />
          <input class="input" id="auth-user" placeholder="Username (new accounts only)" autocomplete="username" />
          <input class="input" id="auth-pass" type="password" placeholder="Password" autocomplete="current-password" />
          <div class="btn-grid-2">
            <button class="btn btn-primary" id="btn-login">Sign In</button>
            <button class="btn btn-ghost" id="btn-register">Create Account</button>
          </div>
        </div>
      `}
      <div id="auth-status" class="card-sub"></div>
    `, (root) => {
      root.querySelector('#modal-close').onclick = closeModal;
      const statusEl = root.querySelector('#auth-status');

      const doAuth = async (endpoint) => {
        const email = root.querySelector('#auth-email').value.trim();
        const password = root.querySelector('#auth-pass').value;
        const username = root.querySelector('#auth-user').value.trim() || email.split('@')[0];
        if (!email || !password) { statusEl.textContent = 'Enter email and password.'; return; }
        statusEl.textContent = 'Connecting...';
        try {
          const data = await apiFetch(endpoint, { method: 'POST', body: JSON.stringify({ email, username, password }) });
          state.auth = { token: data.access_token, username };
          saveState();
          closeModal();
          render();
          showToast(`Signed in as ${username}`);
        } catch (e) {
          statusEl.textContent = e.message;
        }
      };

      const btnLogin = root.querySelector('#btn-login');
      const btnReg = root.querySelector('#btn-register');
      if (btnLogin) btnLogin.onclick = () => doAuth('/api/v1/auth/login');
      if (btnReg) btnReg.onclick = () => doAuth('/api/v1/auth/register');

      const btnLogout = root.querySelector('#btn-logout');
      if (btnLogout) {
        btnLogout.onclick = () => {
          state.auth = { token: '', username: '' };
          saveState();
          closeModal();
          render();
          showToast('Signed out');
        };
      }
      const btnFitbit = root.querySelector('#btn-sync-fitbit');
      if (btnFitbit) btnFitbit.onclick = async () => { closeModal(); await syncFitbitNow(); };
      const btnCloud = root.querySelector('#btn-sync-cloud');
      if (btnCloud) {
        btnCloud.onclick = async () => {
          statusEl.textContent = 'Syncing workouts...';
          try {
            const wks = await apiFetch('/api/v1/workouts');
            if (Array.isArray(wks) && wks.length) {
              const existingIds = new Set(state.history.map((h) => h.id));
              wks.forEach((w) => {
                const wid = `srv_${w.id}`;
                if (!existingIds.has(wid)) {
                  state.history.push({
                    id: wid,
                    name: w.name,
                    dateKey: (w.finished_at || w.started_at || '').slice(0, 10) || todayKey(),
                    finishedAt: new Date(w.finished_at || w.started_at || Date.now()).getTime(),
                    durationMin: 45,
                    completedSets: (w.sets || []).length,
                    totalVolume: Math.round((w.sets || []).reduce((a, s) => a + (Number(s.weight) || 0) * (Number(s.reps) || 0), 0)),
                  });
                }
              });
              state.history.sort((a, b) => (b.finishedAt || 0) - (a.finishedAt || 0));
              saveState();
            }
            if (typeof syncCloudNutrition === 'function') await syncCloudNutrition();
            closeModal();
            render();
            showToast('Cloud workouts & meals synced!');
          } catch (e) {
            statusEl.textContent = e.message;
          }
        };
      }
    });
  }

  async function syncCloudNutrition() {
    if (!state.auth.token) return 0;
    try {
      const rows = await apiFetch(`/api/v1/nutrition/logs?days=${FOOD_SYNC_DAYS}`);
      if (!Array.isArray(rows)) return 0;
      const hidden = new Set(state.hiddenSynced || []);
      const serverKeys = new Set();
      let changed = 0;
      rows.forEach((r) => {
        const key = r.external_id || `srv_${r.id}`;
        // This website's own foods come back too: they are already here (or were deleted here).
        if (String(key).startsWith(WEB_PREFIX)) return;
        serverKeys.add(key);
        if (hidden.has(key)) return; // deleted here
        const fields = {
          dateKey: r.date_str || todayKey(),
          mealSlot: r.meal_slot || 'snacks',
          name: r.name || 'Synced Meal',
          calories: Math.round(Number(r.calories) || 0),
          protein: Math.round((Number(r.protein_g) || 0) * 10) / 10,
          carbs: Math.round((Number(r.carbs_g) || 0) * 10) / 10,
          fat: Math.round((Number(r.fat_g) || 0) * 10) / 10,
        };
        const idx = state.nutritionLogs.findIndex((e) => (e.externalId || e.id) === key);
        if (idx >= 0) {
          // Follow changes made in the phone app (amount, meal, day), unless edited here
          const local = state.nutritionLogs[idx];
          if (local.editedHere) return;
          if (Object.keys(fields).some((k) => local[k] !== fields[k])) {
            Object.assign(local, fields);
            changed += 1;
          }
          return;
        }
        state.nutritionLogs.push({ id: `srv_${r.id}`, externalId: key, ...fields, source: r.source || 'cloud' });
        changed += 1;
      });
      // Foods from the account that are gone there (deleted in the phone app) go here too.
      const windowStart = L.addDays(todayKey(), -(FOOD_SYNC_DAYS - 1));
      const before = state.nutritionLogs.length;
      state.nutritionLogs = state.nutritionLogs.filter((e) =>
        !(String(e.id).startsWith('srv_') && e.externalId && !e.editedHere && e.dateKey >= windowStart && !serverKeys.has(e.externalId)));
      changed += before - state.nutritionLogs.length;
      if (changed) saveState();
      return changed;
    } catch (_) {
      return 0;
    }
  }

  function parseMfpCsvLocal(csvText, filename = '', weightUnit = 'kg') {
    const lines = String(csvText || '').replace(/^\uFEFF/, '').split(/\r?\n/).filter((l) => l.trim());
    if (lines.length < 2) return { detectedType: 'unknown', nutritionAdded: 0, weightsAdded: 0 };
    const splitCsvLine = (line) => {
      const out = [];
      let cur = '';
      let inQ = false;
      for (let i = 0; i < line.length; i++) {
        const ch = line[i];
        if (ch === '"') {
          if (inQ && line[i + 1] === '"') { cur += '"'; i++; }
          else inQ = !inQ;
        } else if (ch === ',' && !inQ) {
          out.push(cur.trim());
          cur = '';
        } else {
          cur += ch;
        }
      }
      out.push(cur.trim());
      return out;
    };
    const headers = splitCsvLine(lines[0]).map((h) => h.toLowerCase());
    const idxOf = (...names) => {
      for (const n of names) {
        const exact = headers.indexOf(n);
        if (exact !== -1) return exact;
      }
      for (const n of names) {
        const partial = headers.findIndex((h) => h.includes(n));
        if (partial !== -1) return partial;
      }
      return -1;
    };
    const num = (v) => {
      const m = String(v || '').replace(/,/g, '').match(/-?\d+(?:\.\d+)?/);
      return m ? Number(m[0]) : 0;
    };
    const normSlot = (s) => {
      const low = String(s || '').toLowerCase();
      if (low.includes('break')) return 'breakfast';
      if (low.includes('lunch')) return 'lunch';
      if (low.includes('din') || low.includes('supper')) return 'dinner';
      return 'snacks';
    };

    const hasNut = idxOf('calories') !== -1 && (idxOf('protein') !== -1 || idxOf('meal') !== -1) && idxOf('exercise calories') === -1;
    const hasMeas = !hasNut && idxOf('weight') !== -1;

    if (hasNut) {
      const iDate = idxOf('date');
      const iMeal = idxOf('meal');
      const iCal = idxOf('calories');
      const iPro = idxOf('protein (g)', 'protein');
      const iCarb = idxOf('carbohydrates (g)', 'carbs', 'carbohydrate');
      const iFat = idxOf('fat (g)', 'fat');
      const existing = new Set(state.nutritionLogs.map((e) => e.externalId || e.id));
      let added = 0;
      for (let r = 1; r < lines.length; r++) {
        const cols = splitCsvLine(lines[r]);
        const dateKey = (cols[iDate] || '').slice(0, 10);
        if (!/^\d{4}-\d{2}-\d{2}$/.test(dateKey)) continue;
        const cals = Math.round(num(cols[iCal]));
        const pro = Math.round(num(cols[iPro]));
        const carbs = Math.round(num(cols[iCarb]));
        const fat = Math.round(num(cols[iFat]));
        if (cals <= 0 && pro <= 0 && carbs <= 0 && fat <= 0) continue;
        const mealRaw = (cols[iMeal] || 'Meal').trim();
        const slot = normSlot(mealRaw);
        const extId = `mfp_local_${dateKey}_${slot}_${cals}_${pro}_${carbs}_${fat}`;
        if (existing.has(extId)) continue;
        existing.add(extId);
        state.nutritionLogs.push({
          id: extId,
          externalId: extId,
          dateKey,
          mealSlot: slot,
          name: `MyFitnessPal ${mealRaw}`,
          calories: cals,
          protein: pro,
          carbs,
          fat,
          source: 'myfitnesspal_csv',
        });
        added += 1;
      }
      saveState();
      return { detectedType: 'nutrition', nutritionAdded: added, weightsAdded: 0 };
    }

    if (hasMeas) {
      const iDate = idxOf('date');
      const iW = idxOf('weight');
      const useLb = headers.some((h) => h.includes('lb') || h.includes('pound')) || weightUnit === 'lb';
      let latestKg = null;
      let count = 0;
      for (let r = 1; r < lines.length; r++) {
        const cols = splitCsvLine(lines[r]);
        const w = num(cols[iW]);
        if (w > 20) {
          latestKg = useLb ? Math.round(w * 0.45359237 * 10) / 10 : Math.round(w * 10) / 10;
          count += 1;
        }
      }
      if (latestKg && count > 0) {
        state.profile.weightKg = latestKg;
        saveState();
      }
      return { detectedType: 'measurement', nutritionAdded: 0, weightsAdded: count };
    }

    return { detectedType: 'unknown', nutritionAdded: 0, weightsAdded: 0 };
  }

  function openMyFitnessPalModal(initialTab = 'csv') {
    let activeTab = initialTab; // csv | apple | android
    let ahTokenData = null;

    const renderMfp = () => {
      const signedIn = Boolean(state.auth.token);
      openModal(`
        <div class="row-between">
          <div>
            <div class="card-eyebrow">INTEGRATION</div>
            <h2 class="card-title">MyFitnessPal Sync</h2>
          </div>
          <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
        </div>

        <div class="btn-grid-3">
          <button class="btn btn-sm ${activeTab === 'csv' ? 'btn-cyan' : 'btn-ghost'}" data-mfp-tab="csv">CSV Import</button>
          <button class="btn btn-sm ${activeTab === 'apple' ? 'btn-cyan' : 'btn-ghost'}" data-mfp-tab="apple">iPhone Health</button>
          <button class="btn btn-sm ${activeTab === 'android' ? 'btn-cyan' : 'btn-ghost'}" data-mfp-tab="android">Android</button>
        </div>

        ${activeTab === 'csv' ? `
          <div class="card stack-sm" style="background:var(--bg-elevated)">
            <div class="card-eyebrow">UPLOAD MYFITNESSPAL EXPORT CSV</div>
            <p class="card-sub">Supports official <strong>Nutrition-Summary</strong>, <strong>Measurement-Summary</strong>, and <strong>Exercise-Summary</strong> CSV files from MyFitnessPal.</p>
            <div class="row-between" style="gap:8px">
              <label class="card-sub" for="mfp-unit">Weight unit in CSV:</label>
              <select class="select" id="mfp-unit" style="width:auto">
                <option value="kg">Kilograms (kg)</option>
                <option value="lb">Pounds (lb)</option>
              </select>
            </div>
            <input class="input" type="file" id="mfp-file" accept=".csv,text/csv" />
            <button class="btn btn-primary btn-full" id="btn-mfp-import">Import Selected CSV</button>
            <div id="mfp-status" class="card-sub"></div>
          </div>
          ${signedIn ? `
            <button class="btn btn-ghost btn-full" id="btn-mfp-pull-cloud">Pull Synced Cloud Meals (MFP / Health Connect / Apple Health)</button>
          ` : `
            <p class="card-sub">Tip: Local CSV import works right now without signing in. Sign in via <strong>⋮ → Cloud Account</strong> to sync imported meals across all your devices.</p>
          `}
        ` : ''}

        ${activeTab === 'apple' ? `
          <div class="card stack-sm" style="background:var(--bg-elevated)">
            <div class="card-eyebrow">IPHONE APPLE HEALTH → IRONPULSE</div>
            <p class="card-sub">MyFitnessPal on iPhone automatically writes your daily calories, protein, carbs, fat &amp; weight to <strong>Apple Health</strong>. Use a free 3-step Apple Shortcut to push them here automatically every day.</p>
            ${signedIn ? `
              <div class="card-eyebrow">YOUR PERSONAL WEBHOOK URL</div>
              <input class="input" id="ah-webhook-url" readonly value="${esc(ahTokenData ? ahTokenData.webhook_url : 'Loading webhook URL...')}" />
              <div class="btn-grid-2">
                <button class="btn btn-cyan btn-sm" id="btn-copy-ah">Copy Webhook URL</button>
                <button class="btn btn-ghost btn-sm" id="btn-rotate-ah">Rotate Token</button>
              </div>
              <div class="card-sub" style="line-height:1.5">
                <strong>iPhone Shortcut Setup (1 min):</strong><br/>
                1. In MyFitnessPal → <em>More → Apps &amp; Devices → Apple Health</em> → enable <strong>Write Nutrition &amp; Weight</strong>.<br/>
                2. Open iPhone <strong>Shortcuts</strong> → New Shortcut → add <strong>Find Health Samples</strong> for today's <em>Dietary Energy, Protein, Carbohydrates, Total Fat, Weight</em>.<br/>
                3. Add <strong>Get Contents of URL</strong> → paste your Webhook URL above → Method: <strong>POST</strong> → Body: <strong>JSON</strong> with keys <code>calories</code>, <code>protein_g</code>, <code>carbs_g</code>, <code>fat_g</code>, <code>weight_kg</code>.<br/>
                4. Optional: Add a <strong>Personal Automation</strong> (Time of Day, e.g. 9 PM) to run it silently every evening!
              </div>
            ` : `
              <p class="card-sub">Sign in to your IronPulse Cloud Account to generate your personal iPhone Shortcut webhook URL.</p>
              <button class="btn btn-primary btn-full" id="btn-mfp-signin">Sign In to Get Webhook URL</button>
            `}
          </div>
        ` : ''}

        ${activeTab === 'android' ? `
          <div class="card stack-sm" style="background:var(--bg-elevated)">
            <div class="card-eyebrow">ANDROID APP</div>
            <p class="card-sub" style="line-height:1.55">
              On Android, food is logged in the <strong>IronPulse app itself</strong> (search, barcode, serving sizes, favourites, recipes), so MyFitnessPal is not needed. On many phones MyFitnessPal does not appear as a source in Health Connect at all.<br/><br/>
              1. Update <strong>IronPulse Android</strong> to <strong>v3.12.0 or later</strong> (open the app → <em>Update Available</em>).<br/>
              2. Open <em>Settings → Health Connect</em> → tap <strong>Allow everything in Health Connect</strong>, then <strong>Allow all</strong> on Android's screen. This brings in steps, heart rate, sleep and weight, and sends your workouts, food and water to Health Connect.<br/>
              3. Prefer MyFitnessPal's diary? In the app set <em>Settings → Health Connect → Food diary source</em> to <strong>MyFitnessPal</strong>. That only works if MyFitnessPal shows up in Health Connect on your phone; otherwise use <strong>CSV Import</strong> here.<br/><br/>
              Food logged in the Android app stays on the phone; it does not appear on this website.
            </p>
          </div>
        ` : ''}
      `, (root) => {
        root.querySelector('#modal-close').onclick = closeModal;
        root.querySelectorAll('[data-mfp-tab]').forEach((b) => {
          b.onclick = () => {
            activeTab = b.dataset.mfpTab;
            renderMfp();
          };
        });

        const btnSignIn = root.querySelector('#btn-mfp-signin');
        if (btnSignIn) btnSignIn.onclick = () => { closeModal(); openSyncModal(); };

        if (activeTab === 'apple' && signedIn && !ahTokenData) {
          apiFetch('/api/v1/integrations/apple-health/token')
            .then((d) => {
              ahTokenData = d;
              const urlInp = root.querySelector('#ah-webhook-url');
              if (urlInp) urlInp.value = d.webhook_url;
            })
            .catch(() => {});
        }

        const btnCopy = root.querySelector('#btn-copy-ah');
        if (btnCopy) {
          btnCopy.onclick = async () => {
            const urlInp = root.querySelector('#ah-webhook-url');
            if (!urlInp || !urlInp.value.startsWith('http')) return;
            try {
              await navigator.clipboard.writeText(urlInp.value);
              showToast('Webhook URL copied!');
            } catch (_) {
              urlInp.select();
              document.execCommand('copy');
              showToast('Webhook URL copied!');
            }
          };
        }

        const btnRotate = root.querySelector('#btn-rotate-ah');
        if (btnRotate) {
          btnRotate.onclick = async () => {
            try {
              ahTokenData = await apiFetch('/api/v1/integrations/apple-health/token/rotate', { method: 'POST' });
              const urlInp = root.querySelector('#ah-webhook-url');
              if (urlInp) urlInp.value = ahTokenData.webhook_url;
              showToast('Webhook token rotated!');
            } catch (e) {
              showToast(e.message);
            }
          };
        }

        const btnPull = root.querySelector('#btn-mfp-pull-cloud');
        if (btnPull) {
          btnPull.onclick = async () => {
            const added = await syncCloudNutrition();
            render();
            showToast(added ? `Synced ${added} new meals from cloud!` : 'Meals are up to date.');
          };
        }

        const btnImport = root.querySelector('#btn-mfp-import');
        if (btnImport) {
          btnImport.onclick = async () => {
            const fileInput = root.querySelector('#mfp-file');
            const statusEl = root.querySelector('#mfp-status');
            const unitEl = root.querySelector('#mfp-unit');
            const file = fileInput && fileInput.files && fileInput.files[0];
            if (!file) {
              statusEl.textContent = 'Please select a MyFitnessPal .csv file first.';
              return;
            }
            statusEl.textContent = 'Reading CSV...';
            try {
              const csvText = await file.text();
              const weightUnit = (unitEl && unitEl.value) || 'kg';
              if (state.auth.token) {
                const res = await apiFetch('/api/v1/integrations/myfitnesspal/import-csv', {
                  method: 'POST',
                  body: JSON.stringify({ csv_text: csvText, filename: file.name, weight_unit: weightUnit }),
                });
                await syncCloudNutrition();
                render();
                const summary = res.detected_type === 'nutrition'
                  ? `Imported ${res.nutrition_imported} meals (${res.nutrition_skipped} duplicates skipped).`
                  : res.detected_type === 'measurement'
                    ? `Imported ${res.measurements_imported} weight measurements.`
                    : res.detected_type === 'exercise'
                      ? `Imported ${res.exercises_imported} exercises.`
                      : (res.warnings && res.warnings[0]) || 'Unrecognized CSV format.';
                statusEl.textContent = summary;
                showToast(summary);
              } else {
                const localRes = parseMfpCsvLocal(csvText, file.name, weightUnit);
                render();
                const summary = localRes.detectedType === 'nutrition'
                  ? `Imported ${localRes.nutritionAdded} meals locally!`
                  : localRes.detectedType === 'measurement'
                    ? `Imported ${localRes.weightsAdded} weight entries locally!`
                    : 'Unrecognized CSV. Upload MyFitnessPal Nutrition-Summary or Measurement-Summary CSV.';
                statusEl.textContent = summary;
                showToast(summary);
              }
            } catch (e) {
              statusEl.textContent = `Import failed: ${e.message}`;
            }
          };
        }
      });
    };

    renderMfp();
  }

  const MEAL_SLOTS = ['breakfast', 'lunch', 'dinner', 'snacks'];
  const slotName = (s) => s[0].toUpperCase() + s.slice(1);

  /**
   * Food window: barcode, search (suggestions, favourites, recents), quick add and saved meals.
   * opts.dateKey: the day to log to. opts.onPick: choose an ingredient instead of logging
   * (receives { name, grams, calories, protein, carbs, fat }); opts.onCancel runs on Close.
   */
  function openBarcodeModal(defaultSlot = 'snacks', initialTab = 'scan', opts = {}) {
    let tab = initialTab; // scan | search | quick | meals
    let mealSlot = defaultSlot;
    let selectedProduct = null;
    let searchResults = [];
    let searchQuery = '';
    let searched = false;
    let suggestSeq = 0;
    let searchSeq = 0;
    const dateKey = opts.dateKey || todayKey();
    const onPick = opts.onPick || null;
    const close = () => { if (opts.onCancel) opts.onCancel(); else closeModal(); };
    const me = {};
    const modalOpts = { owner: me, onBackdrop: close };
    const showing = () => modalOwner === me; // false once closed or replaced by another window
    const dayNote = dateKey === todayKey() ? '' : ` (${L.dayLabel(dateKey, todayKey())})`;

    const finish = (item, product) => {
      if (onPick) {
        onPick(item);
        return;
      }
      addFoodEntry({ dateKey, mealSlot, ...item, ...(product ? { product: compactProduct(product) } : { unit: 'portion' }) });
      closeModal();
      render();
      showToast(`Logged ${item.name} (${item.calories} kcal)${dayNote}`);
    };

    function renderScannerModal() {
      stopActiveScanner();
      const slotChips = onPick ? '' : `
        <div class="chip-row">
          ${MEAL_SLOTS.map((s) => `<button class="chip ${mealSlot === s ? 'active' : ''}" data-slot="${s}">${slotName(s)}</button>`).join('')}
        </div>`;

      if (selectedProduct) {
        const prod = selectedProduct;
        let grams = prod.servingGrams || 100;
        const sc = L.scaleProduct(prod, grams);
        const presets = [];
        (prod.servings || []).forEach((s) => {
          const shown = /\d\s*(g|ml)\b/i.test(s.label) ? s.label : `${s.label} (${Math.round(s.grams)}g)`;
          if (!presets.some((x) => x.grams === s.grams)) presets.push({ label: shown, grams: s.grams });
        });
        [50, 100, 150, 200].forEach((g) => {
          if (!presets.some((x) => x.grams === g)) presets.push({ label: `${g}g`, grams: g });
        });

        openModal(`
          <div class="row-between">
            <div>
              <span class="badge badge-cyan">${esc(prod.source || 'Database')}</span>
              ${prod.nutriScore ? `<span class="badge badge-emerald">Nutri-Score ${esc(prod.nutriScore)}</span>` : ''}
            </div>
            <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
          </div>
          <div>
            <h2 class="card-title">${esc(prod.name)}</h2>
            ${prod.brand ? `<p class="card-sub">${esc(prod.brand)}</p>` : ''}
          </div>
          ${prod.halalWarning ? `<div class="list-item" style="border-color:rgba(244,63,94,0.45);color:#fda4af">⚠️ Halal Check — ${esc(prod.halalWarning)}</div>` : ''}
          <div class="macro-grid" id="prod-macros">
            <div class="metric-tile"><div class="metric-label">Calories</div><div class="metric-val tabular" id="m-kcal">${sc.calories} kcal</div></div>
            <div class="metric-tile"><div class="metric-label">Protein</div><div class="metric-val tabular" id="m-pro">${sc.protein}g</div></div>
            <div class="metric-tile"><div class="metric-label">Carbs / Fat</div><div class="metric-val tabular" id="m-cf">${sc.carbs}g / ${sc.fat}g</div></div>
          </div>
          ${slotChips}
          <div>
            <label class="field-label" for="grams-input">Portion (grams / ml — supports math e.g. 40*2 or 150+75)</label>
            <input class="input" id="grams-input" inputmode="decimal" value="${Math.round(grams * 10) / 10}" />
          </div>
          <div class="chip-row" id="serving-chips">
            ${presets.map((x) => `<button class="chip" data-preset-g="${x.grams}">${esc(x.label)}</button>`).join('')}
          </div>
          <div class="btn-grid-2">
            <button class="btn btn-ghost" id="btn-save-vault">${isFavourite(prod) ? '★ Favourite' : '☆ Add Favourite'}</button>
            <button class="btn btn-primary" id="btn-log-prod">${onPick ? 'Add to Meal' : `Log to ${slotName(mealSlot)}${esc(dayNote)}`}</button>
          </div>
          <button class="btn btn-ghost btn-full btn-sm" id="btn-back-scan">← Back</button>
        `, (root) => {
          root.querySelector('#modal-close').onclick = close;
          root.querySelector('#btn-back-scan').onclick = () => { selectedProduct = null; renderScannerModal(); };
          root.querySelectorAll('[data-slot]').forEach((b) => {
            b.onclick = () => { mealSlot = b.dataset.slot; renderScannerModal(); };
          });
          const gInput = root.querySelector('#grams-input');
          const refreshNumbers = () => {
            const val = evalMath(gInput.value);
            grams = val && val > 0 ? Math.min(val, 5000) : (prod.servingGrams || 100);
            const s = L.scaleProduct(prod, grams);
            root.querySelector('#m-kcal').textContent = `${s.calories} kcal`;
            root.querySelector('#m-pro').textContent = `${s.protein}g`;
            root.querySelector('#m-cf').textContent = `${s.carbs}g / ${s.fat}g`;
          };
          gInput.oninput = refreshNumbers;
          root.querySelectorAll('[data-preset-g]').forEach((b) => {
            b.onclick = () => { gInput.value = b.dataset.presetG; refreshNumbers(); };
          });
          const favBtn = root.querySelector('#btn-save-vault');
          favBtn.onclick = () => {
            const on = toggleFavourite(prod);
            favBtn.textContent = on ? '★ Favourite' : '☆ Add Favourite';
            showToast(on ? 'Added to favourites' : 'Removed from favourites');
          };
          root.querySelector('#btn-log-prod').onclick = () => {
            const s = L.scaleProduct(prod, grams);
            finish({ name: prod.name, brand: prod.brand || '', grams: Math.round(grams * 10) / 10, ...s }, prod);
          };
        }, modalOpts);
        return;
      }

      const tabs = [['scan', 'Barcode'], ['search', 'Search'], ['quick', 'Quick Add']];
      if (!onPick) tabs.push(['meals', 'My Meals']);
      const recents = L.recentFoods(state.nutritionLogs, 10);
      const favourites = state.vaultFoods.slice(0, 10);

      openModal(`
        <div class="row-between">
          <h2 class="card-title">${onPick ? 'Add Ingredient' : `Log Food${esc(dayNote)}`}</h2>
          <button class="btn btn-ghost btn-sm" id="modal-close">${onPick ? 'Back' : 'Close'}</button>
        </div>
        <div class="btn-grid-${tabs.length}">
          ${tabs.map(([key, label]) => `<button class="btn btn-sm ${tab === key ? 'btn-cyan' : 'btn-ghost'}" data-btab="${key}">${label}</button>`).join('')}
        </div>
        ${slotChips}

        ${tab === 'scan' ? `
          <div id="qr-reader"></div>
          <div id="scan-status" class="card-sub">Point rear camera at any food barcode, or type digits below.</div>
          <div class="row-gap">
            <input class="input" id="manual-barcode" inputmode="numeric" placeholder="Type barcode digits (e.g. 5000112637922)" />
            <button class="btn btn-primary btn-sm" id="btn-manual-lookup">Lookup</button>
          </div>
        ` : ''}

        ${tab === 'search' ? `
          <div class="row-gap">
            <input class="input" id="food-search-q" value="${esc(searchQuery)}" placeholder="Search Halal chicken, Greek yogurt, oats..." autocomplete="off" />
            <button class="btn btn-primary btn-sm" id="btn-food-search">Search</button>
          </div>
          <div class="chip-row" id="food-suggest"></div>
          <div id="search-results" class="stack-sm">
            ${searchResults.map((p, idx) => `
              <div class="list-item" data-pick-search="${idx}" style="cursor:pointer">
                <div>
                  <strong>${esc(p.name)}</strong>
                  <p class="card-sub">${p.brand ? `${esc(p.brand)} • ` : ''}${Math.round(p.caloriesPer100g)} kcal • ${Math.round(p.proteinPer100g)}g P / 100g • ${esc(p.source)}</p>
                </div>
                <span class="badge badge-cyan">Select</span>
              </div>
            `).join('') || (searched ? '<p class="card-sub">No foods found. Try a shorter name, or use Quick Add.</p>' : `
              ${favourites.length ? `
                <div class="card-eyebrow">FAVOURITES</div>
                ${favourites.map((f, i) => `
                  <div class="list-item" data-pick-fav="${i}" style="cursor:pointer">
                    <div><strong>${esc(f.name)}</strong><p class="card-sub">${f.brand ? `${esc(f.brand)} • ` : ''}${Math.round(f.caloriesPer100g)} kcal • ${Math.round(f.proteinPer100g)}g P / 100g</p></div>
                    <span class="badge badge-amber">★</span>
                  </div>
                `).join('')}
              ` : ''}
              ${recents.length ? `
                <div class="card-eyebrow">RECENT</div>
                ${recents.map((e, i) => `
                  <div class="list-item" data-pick-recent="${i}" style="cursor:pointer">
                    <div><strong>${esc(e.name)}</strong><p class="card-sub tabular">${e.calories} kcal • ${e.protein}g P${e.product ? ` • ${e.grams}g` : ''}</p></div>
                    <span class="badge badge-emerald">${e.product ? 'Select' : onPick ? 'Add' : 'Log again'}</span>
                  </div>
                `).join('')}
              ` : ''}
              ${!favourites.length && !recents.length ? '<p class="card-sub">Foods you log show up here for one-tap logging. Star a food to keep it as a favourite.</p>' : ''}
            `)}
          </div>
          ${state.auth.token ? '' : '<p class="card-sub">Sign in via <strong>⋮ → Cloud Account</strong> to add FatSecret results with serving sizes and search suggestions.</p>'}
        ` : ''}

        ${tab === 'quick' ? `
          <div class="stack-sm">
            <input class="input" id="qm-name" placeholder="Food / Meal name (e.g. Protein Shake)" />
            <input class="input" id="qm-kcal" placeholder="Calories (supports math e.g. 250+180)" />
            <div class="btn-grid-3">
              <input class="input" id="qm-pro" placeholder="Protein (g)" />
              <input class="input" id="qm-carbs" placeholder="Carbs (g)" />
              <input class="input" id="qm-fat" placeholder="Fat (g)" />
            </div>
            <button class="btn btn-primary btn-full" id="btn-qm-log">${onPick ? 'Add to Meal' : 'Log Quick Macros'}</button>
          </div>
        ` : ''}

        ${tab === 'meals' ? `
          <div class="stack-sm">
            ${state.recipes.map((r, i) => {
              const m = L.recipePortionMacros(r, 1);
              return `
                <div class="list-item">
                  <div>
                    <strong>${esc(r.name)}</strong>
                    <p class="card-sub tabular">${m.calories} kcal • ${m.protein}g P per portion • makes ${esc(r.portions)}</p>
                  </div>
                  <div class="row-gap">
                    <button class="btn btn-ghost btn-sm" data-edit-recipe="${i}">Edit</button>
                    <button class="btn btn-primary btn-sm" data-log-recipe="${i}">Log</button>
                  </div>
                </div>`;
            }).join('') || '<p class="card-sub">Save a meal you eat often (several foods, any number of portions) and log one portion in a tap.</p>'}
            <button class="btn btn-cyan btn-full" id="btn-new-recipe">+ New Saved Meal</button>
          </div>
        ` : ''}
      `, (root) => {
        root.querySelector('#modal-close').onclick = close;
        root.querySelectorAll('[data-btab]').forEach((b) => {
          b.onclick = () => { tab = b.dataset.btab; renderScannerModal(); };
        });
        root.querySelectorAll('[data-slot]').forEach((b) => {
          b.onclick = () => { mealSlot = b.dataset.slot; renderScannerModal(); };
        });

        if (tab === 'scan') {
          const statusEl = root.querySelector('#scan-status');
          const doLookup = async (code) => {
            statusEl.textContent = `Looking up ${code} across databases...`;
            try {
              const prod = await lookupBarcodeWaterfall(code);
              if (!showing()) return;
              playBeep();
              selectedProduct = prod;
              renderScannerModal();
            } catch (e) {
              statusEl.textContent = e.message;
            }
          };

          root.querySelector('#btn-manual-lookup').onclick = () => {
            doLookup(root.querySelector('#manual-barcode').value);
          };

          // Start iOS Safari / Android live camera scanner
          if (window.Html5Qrcode) {
            try {
              const scanner = new window.Html5Qrcode('qr-reader');
              activeScannerInstance = scanner;
              let locked = false;
              scanner.start(
                { facingMode: 'environment' },
                { fps: 10, qrbox: { width: 250, height: 120 } },
                (decodedText) => {
                  if (locked) return;
                  locked = true;
                  stopActiveScanner();
                  doLookup(decodedText);
                },
                () => {}
              ).catch(() => {
                statusEl.textContent = 'Camera unavailable — allow camera access in Safari or type the barcode digits below.';
              });
            } catch (_) {
              statusEl.textContent = 'Camera unavailable — type barcode digits below.';
            }
          } else {
            statusEl.textContent = 'Offline camera fallback — type barcode digits below or search your favourites.';
          }
        }

        if (tab === 'search') {
          const input = root.querySelector('#food-search-q');
          const suggestBox = root.querySelector('#food-suggest');
          const runSearch = async () => {
            const q = input.value.trim();
            if (q.length < 2) return;
            searchQuery = q;
            suggestSeq += 1; // drop suggestions still on their way
            const seq = (searchSeq += 1);
            root.querySelector('#search-results').innerHTML = '<p class="card-sub">Searching databases...</p>';
            const found = await searchFoodsMultiDb(q);
            // An older search finishing late must not swap the foods behind the rows on screen.
            if (seq !== searchSeq || !showing()) return;
            searchResults = found;
            searched = true;
            if (tab === 'search' && !selectedProduct) renderScannerModal();
          };
          root.querySelector('#btn-food-search').onclick = runSearch;
          input.onkeydown = (e) => { if (e.key === 'Enter') runSearch(); };
          let suggestTimer = null;
          input.oninput = () => {
            clearTimeout(suggestTimer);
            const typed = input.value;
            if (searched && !typed.trim()) { searched = false; searchSeq += 1; searchResults = []; searchQuery = ''; renderScannerModal(); return; }
            suggestTimer = setTimeout(async () => {
              const seq = (suggestSeq += 1);
              const list = await fetchFoodSuggestions(typed);
              if (seq !== suggestSeq || !suggestBox.isConnected) return;
              suggestBox.innerHTML = list.map((t) => `<button class="chip" data-suggest="${esc(t)}">${esc(t)}</button>`).join('');
              suggestBox.querySelectorAll('[data-suggest]').forEach((b) => {
                b.onclick = () => { input.value = b.dataset.suggest; runSearch(); };
              });
            }, 250);
          };
          root.querySelectorAll('[data-pick-search]').forEach((el) => {
            el.onclick = () => {
              selectedProduct = searchResults[Number(el.dataset.pickSearch)];
              renderScannerModal();
            };
          });
          root.querySelectorAll('[data-pick-fav]').forEach((el) => {
            el.onclick = () => {
              selectedProduct = favourites[Number(el.dataset.pickFav)];
              renderScannerModal();
            };
          });
          root.querySelectorAll('[data-pick-recent]').forEach((el) => {
            el.onclick = () => {
              const e = recents[Number(el.dataset.pickRecent)];
              if (!e) return;
              if (e.product) {
                // Same food, same amount as last time, still adjustable
                selectedProduct = { ...e.product, servingGrams: Number(e.grams) || e.product.servingGrams };
                renderScannerModal();
              } else {
                finish({ name: e.name, brand: e.brand || '', grams: Number(e.grams) || 1, calories: e.calories, protein: e.protein, carbs: e.carbs, fat: e.fat });
              }
            };
          });
        }

        if (tab === 'quick') {
          root.querySelector('#btn-qm-log').onclick = () => {
            const name = root.querySelector('#qm-name').value.trim() || 'Quick Macros';
            const pro = Math.max(0, evalMath(root.querySelector('#qm-pro').value) || 0);
            const carbs = Math.max(0, evalMath(root.querySelector('#qm-carbs').value) || 0);
            const fat = Math.max(0, evalMath(root.querySelector('#qm-fat').value) || 0);
            const kcalRaw = evalMath(root.querySelector('#qm-kcal').value);
            const kcal = Math.max(0, Math.round(kcalRaw !== null ? kcalRaw : pro * 4 + carbs * 4 + fat * 9));
            finish({ name, brand: '', grams: 1, calories: kcal, protein: pro, carbs, fat });
          };
        }

        if (tab === 'meals') {
          const back = () => openBarcodeModal(mealSlot, 'meals', opts);
          root.querySelector('#btn-new-recipe').onclick = () => openRecipeEditor(null, back);
          root.querySelectorAll('[data-edit-recipe]').forEach((b) => {
            b.onclick = () => openRecipeEditor(state.recipes[Number(b.dataset.editRecipe)], back);
          });
          root.querySelectorAll('[data-log-recipe]').forEach((b) => {
            b.onclick = () => {
              const r = state.recipes[Number(b.dataset.logRecipe)];
              if (!r) return;
              const m = L.recipePortionMacros(r, 1);
              finish({ name: r.name, brand: 'Saved meal', grams: 1, calories: m.calories, protein: m.protein, carbs: m.carbs, fat: m.fat });
            };
          });
        }
      }, modalOpts);
    }
    renderScannerModal();
  }

  /** Create or edit a saved meal: several foods, shared out by portions. [back] reopens the caller. */
  function openRecipeEditor(recipe, back) {
    const draft = recipe
      ? JSON.parse(JSON.stringify(recipe))
      : { id: `meal_${Date.now()}`, name: '', portions: 1, ingredients: [] };
    const isNew = !state.recipes.some((r) => r.id === draft.id);
    const done = () => { if (back) back(); else closeModal(); };

    const draw = () => {
      const m = L.recipePortionMacros(draft, 1);
      openModal(`
        <div class="row-between">
          <h2 class="card-title">${isNew ? 'New Saved Meal' : 'Edit Saved Meal'}</h2>
          <button class="btn btn-ghost btn-sm" id="modal-close">Cancel</button>
        </div>
        <div>
          <label class="field-label" for="rec-name">Name</label>
          <input class="input" id="rec-name" value="${esc(draft.name)}" placeholder="e.g. Chicken &amp; rice bowl" />
        </div>
        <div>
          <label class="field-label" for="rec-portions">Portions this makes</label>
          <input class="input" id="rec-portions" inputmode="decimal" value="${esc(draft.portions)}" />
        </div>
        <div class="card-eyebrow">INGREDIENTS (${draft.ingredients.length})</div>
        <div class="stack-sm">
          ${draft.ingredients.map((ing, i) => `
            <div class="list-item">
              <div>
                <strong>${esc(ing.name)}</strong>
                <div class="card-sub tabular">${ing.grams > 1 ? `${ing.grams}g • ` : ''}${ing.calories} kcal • ${ing.protein}g P</div>
              </div>
              <button class="btn btn-danger btn-sm" data-del-ing="${i}" aria-label="Remove ${esc(ing.name)}">×</button>
            </div>
          `).join('') || '<p class="card-sub">Nothing added yet.</p>'}
        </div>
        <button class="btn btn-cyan btn-full" id="rec-add-ing">+ Add Ingredient</button>
        <div class="card-sub tabular" id="rec-total">One portion: ${m.calories} kcal • ${m.protein}g P • ${m.carbs}g C • ${m.fat}g F</div>
        <div class="btn-grid-2">
          ${isNew ? '<span></span>' : '<button class="btn btn-danger" id="rec-delete">Delete</button>'}
          <button class="btn btn-primary" id="rec-save">Save Meal</button>
        </div>
      `, (root) => {
        const nameEl = root.querySelector('#rec-name');
        const portionsEl = root.querySelector('#rec-portions');
        nameEl.oninput = () => { draft.name = nameEl.value; };
        portionsEl.oninput = () => {
          const v = evalMath(portionsEl.value);
          draft.portions = v && v > 0 ? Math.min(v, 100) : 1;
          const t = L.recipePortionMacros(draft, 1);
          root.querySelector('#rec-total').textContent = `One portion: ${t.calories} kcal • ${t.protein}g P • ${t.carbs}g C • ${t.fat}g F`;
        };
        root.querySelector('#modal-close').onclick = done;
        root.querySelectorAll('[data-del-ing]').forEach((b) => {
          b.onclick = () => { draft.ingredients.splice(Number(b.dataset.delIng), 1); draw(); };
        });
        root.querySelector('#rec-add-ing').onclick = () => {
          openBarcodeModal('snacks', 'search', {
            onPick: (item) => { draft.ingredients.push(item); draw(); },
            onCancel: draw,
          });
        };
        const del = root.querySelector('#rec-delete');
        if (del) {
          del.onclick = () => {
            state.recipes = state.recipes.filter((r) => r.id !== draft.id);
            saveState();
            showToast('Saved meal deleted');
            done();
          };
        }
        root.querySelector('#rec-save').onclick = () => {
          draft.name = draft.name.trim();
          if (!draft.name) { showToast('Give the meal a name'); return; }
          if (!draft.ingredients.length) { showToast('Add at least one ingredient'); return; }
          state.recipes = isNew
            ? [draft, ...state.recipes].slice(0, 100)
            : state.recipes.map((r) => (r.id === draft.id ? draft : r));
          saveState();
          showToast(`Saved ${draft.name}`);
          done();
        };
      }, { onBackdrop: done });
    };
    draw();
  }

  /** Change a logged food: amount, meal, or log it again today. */
  function openEditEntryModal(entryId) {
    const entry = state.nutritionLogs.find((e) => e.id === entryId);
    if (!entry) return;
    if (isPhoneFood(entry)) {
      showToast('Logged in the phone app: change or delete it there');
      return;
    }
    // Foods with a known weight are edited in grams; everything else by number of portions
    const byGrams = !!entry.product && Number(entry.grams) > 0;
    // Always worked out from the source (the food per 100 g, or one portion as first logged),
    // never from the last rounded result, so changing the amount back gives the same numbers back.
    const onePortion = entry.perPortion || {
      calories: Number(entry.calories) || 0,
      protein: Number(entry.protein) || 0,
      carbs: Number(entry.carbs) || 0,
      fat: Number(entry.fat) || 0,
    };
    const baseAmount = byGrams ? Number(entry.grams) : (entry.perPortion && Number(entry.portions) > 0 ? Number(entry.portions) : 1);
    let amount = baseAmount;
    let slot = entry.mealSlot || 'snacks';
    const scaled = () => {
      if (byGrams) return L.scaleProduct(entry.product, amount);
      return {
        calories: Math.round(onePortion.calories * amount),
        protein: Math.round(onePortion.protein * amount * 10) / 10,
        carbs: Math.round(onePortion.carbs * amount * 10) / 10,
        fat: Math.round(onePortion.fat * amount * 10) / 10,
      };
    };
    const line = (m) => `${m.calories} kcal • ${m.protein}g P • ${m.carbs}g C • ${m.fat}g F`;

    openModal(`
      <div class="row-between">
        <div>
          <div class="card-eyebrow">${esc(L.dayLabel(entry.dateKey, todayKey()).toUpperCase())}</div>
          <h2 class="card-title">${esc(entry.name)}</h2>
        </div>
        <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
      </div>
      <div class="card-sub tabular" id="edit-macros">${line(scaled())}</div>
      <div>
        <label class="field-label" for="edit-amount">${byGrams ? 'Grams / ml' : 'Portions (1 = as logged)'} — supports math</label>
        <input class="input" id="edit-amount" inputmode="decimal" value="${baseAmount}" />
      </div>
      <div class="chip-row">
        ${MEAL_SLOTS.map((s) => `<button class="chip ${slot === s ? 'active' : ''}" data-edit-slot="${s}">${slotName(s)}</button>`).join('')}
      </div>
      <div class="btn-grid-2">
        <button class="btn btn-danger" id="edit-delete">Delete</button>
        <button class="btn btn-primary" id="edit-save">Save</button>
      </div>
      ${entry.dateKey === todayKey() ? '' : '<button class="btn btn-ghost btn-full btn-sm" id="edit-again">Log Again Today</button>'}
    `, (root) => {
      root.querySelector('#modal-close').onclick = closeModal;
      const input = root.querySelector('#edit-amount');
      input.oninput = () => {
        const v = evalMath(input.value);
        amount = v && v > 0 ? Math.min(v, byGrams ? 5000 : 50) : baseAmount;
        root.querySelector('#edit-macros').textContent = line(scaled());
      };
      root.querySelectorAll('[data-edit-slot]').forEach((b) => {
        b.onclick = () => {
          slot = b.dataset.editSlot;
          root.querySelectorAll('[data-edit-slot]').forEach((x) => x.classList.toggle('active', x.dataset.editSlot === slot));
        };
      });
      root.querySelector('#edit-delete').onclick = () => {
        state.nutritionLogs = state.nutritionLogs.filter((e) => e.id !== entryId);
        // A food that came from the account stays deleted when the account is read again
        if (entry.externalId) state.hiddenSynced = [entry.externalId, ...(state.hiddenSynced || [])].slice(0, 500);
        saveState();
        closeModal();
        render();
      };
      root.querySelector('#edit-save').onclick = () => {
        const amountChanged = amount !== baseAmount;
        if (amountChanged) Object.assign(entry, scaled());
        entry.mealSlot = slot;
        if (byGrams) entry.grams = Math.round(amount * 10) / 10;
        else if (amountChanged) { entry.perPortion = onePortion; entry.portions = amount; }
        if (amountChanged && entry.externalId) entry.editedHere = true; // the account's copy no longer overwrites it
        saveState();
        closeModal();
        render();
        showToast('Updated');
      };
      const again = root.querySelector('#edit-again');
      if (again) {
        again.onclick = () => {
          const { id, externalId, source, editedHere, perPortion, portions, ...rest } = entry;
          addFoodEntry({ ...rest, ...scaled(), dateKey: todayKey(), mealSlot: slot, grams: byGrams ? Math.round(amount * 10) / 10 : entry.grams });
          closeModal();
          render();
          showToast(`Logged ${entry.name} today`);
        };
      }
    });
  }

  const WEEKDAY_CHIPS = [[1, 'Mon'], [2, 'Tue'], [3, 'Wed'], [4, 'Thu'], [5, 'Fri'], [6, 'Sat'], [0, 'Sun']];

  /** Calorie target settings: training/rest day carb cycling and the adaptive target. */
  function openTargetsModal() {
    const draw = () => {
      const s = state.settings;
      const days = s.trainingWeekdays || [];
      const adaptive = getAdaptive();
      const t = getMacroTargets();
      const adaptiveCalories = s.adaptiveTarget && adaptive.hasEnoughData ? adaptive.suggestedCalories : null;
      const dayTarget = (training) => L.macroTargets(state.profile, {
        adaptiveCalories, carbCycling: true, isTrainingDay: training, trainingDaysPerWeek: days.length,
      });
      const trainT = dayTarget(true);
      const restT = dayTarget(false);
      openModal(`
        <div class="row-between">
          <div>
            <div class="card-eyebrow">TARGETS</div>
            <h2 class="card-title">Today: ${t.calories.toLocaleString()} kcal</h2>
          </div>
          <button class="btn btn-ghost btn-sm" id="modal-close">Done</button>
        </div>
        <div class="card stack-sm" style="background:var(--bg-elevated)">
          <div class="card-eyebrow">TRAINING DAYS</div>
          <p class="card-sub">Pick the days you normally train.</p>
          <div class="chip-row">
            ${WEEKDAY_CHIPS.map(([d, label]) => `<button class="chip ${days.includes(d) ? 'active' : ''}" data-weekday="${d}">${label}</button>`).join('')}
          </div>
          <div class="row-between">
            <div>
              <strong>More carbs on training days</strong>
              <p class="card-sub">${days.length > 0 && days.length < 7
                ? `Training days ${trainT.calories.toLocaleString()} kcal, rest days ${restT.calories.toLocaleString()} kcal. The week's total stays the same.`
                : 'Pick between 1 and 6 training days to use this.'}</p>
            </div>
            <button class="btn btn-sm ${s.carbCycling ? 'btn-primary' : 'btn-ghost'}" id="tg-cycle">${s.carbCycling ? 'On' : 'Off'}</button>
          </div>
        </div>
        <div class="card stack-sm" style="background:var(--bg-elevated)">
          <div class="card-eyebrow">ADAPTIVE TARGET</div>
          <div class="row-between">
            <div>
              <strong>Learn from my weight and food</strong>
              <p class="card-sub">${adaptive.hasEnoughData
                ? `You burn about ${adaptive.tdee.toLocaleString()} kcal a day (formula says ${Math.round(L.macroTargets(state.profile).tdee).toLocaleString()}). Trend weight ${adaptive.trendWeight} kg, ${adaptive.weeklyDeltaKg >= 0 ? '+' : ''}${adaptive.weeklyDeltaKg} kg a week. Suggested target ${adaptive.suggestedCalories.toLocaleString()} kcal.`
                : `Needs 3 full days of logged food and two weigh-ins one to four weeks apart, the latest in the last two weeks. So far: ${adaptive.weighIns} weigh-in${adaptive.weighIns === 1 ? '' : 's'}, ${adaptive.daysLogged} day${adaptive.daysLogged === 1 ? '' : 's'}. Until then the formula is used.`}</p>
            </div>
            <button class="btn btn-sm ${s.adaptiveTarget ? 'btn-primary' : 'btn-ghost'}" id="tg-adaptive">${s.adaptiveTarget ? 'On' : 'Off'}</button>
          </div>
        </div>
      `, (root) => {
        root.querySelector('#modal-close').onclick = () => { closeModal(); render(); };
        root.querySelectorAll('[data-weekday]').forEach((b) => {
          b.onclick = () => {
            const d = Number(b.dataset.weekday);
            state.settings.trainingWeekdays = days.includes(d) ? days.filter((x) => x !== d) : [...days, d];
            saveState();
            draw();
          };
        });
        root.querySelector('#tg-cycle').onclick = () => { state.settings.carbCycling = !s.carbCycling; saveState(); draw(); };
        root.querySelector('#tg-adaptive').onclick = () => { state.settings.adaptiveTarget = !s.adaptiveTarget; saveState(); draw(); };
      });
    };
    draw();
  }

  async function openSwapExerciseModal(context, routineId, exerciseIdx, currentExercise) {
    await ensureExercisesLoaded();
    let query = '';
    let alsoUpdatePlan = context === 'plan';
    const initialBp = getExerciseBodyPart(currentExercise);
    let bodyPart = BODY_PART_GROUPS.includes(initialBp) ? initialBp : 'All';
    let equipType = 'All';

    openModal(`
      <div class="row-between">
        <div>
          <div class="card-eyebrow">SWAP EXERCISE</div>
          <h2 class="card-title">Replace ${esc(currentExercise.name)}</h2>
        </div>
        <button class="btn btn-ghost btn-sm" id="modal-close">Cancel</button>
      </div>
      ${context === 'workout' ? `
        <div class="chip-row">
          <button class="chip ${!alsoUpdatePlan ? 'active' : ''}" id="sw-today">Today Only</button>
          <button class="chip ${alsoUpdatePlan ? 'active' : ''}" id="sw-plan">Also Update My Plan</button>
        </div>
      ` : ''}
      <div>
        <div class="ex-filter-label">Body Part</div>
        <div class="chip-scroll" id="sw-bp-chips"></div>
      </div>
      <div>
        <div class="ex-filter-label">Equipment</div>
        <div class="chip-scroll" id="sw-eq-chips"></div>
      </div>
      <input class="input" id="sw-search" value="" placeholder="Search 876+ exercises (e.g. dumbbell, cable, chest)..." />
      <div id="sw-list" class="stack-sm"></div>
    `, (root) => {
      root.querySelector('#modal-close').onclick = closeModal;
      const tBtn = root.querySelector('#sw-today');
      const pBtn = root.querySelector('#sw-plan');
      const bpWrap = root.querySelector('#sw-bp-chips');
      const eqWrap = root.querySelector('#sw-eq-chips');
      const inp = root.querySelector('#sw-search');
      const listEl = root.querySelector('#sw-list');

      if (tBtn && pBtn) {
        tBtn.onclick = () => { alsoUpdatePlan = false; tBtn.classList.add('active'); pBtn.classList.remove('active'); };
        pBtn.onclick = () => { alsoUpdatePlan = true; pBtn.classList.add('active'); tBtn.classList.remove('active'); };
      }

      const drawChips = () => {
        bpWrap.innerHTML = BODY_PART_GROUPS.map((bp) =>
          `<button class="chip ${bodyPart === bp ? 'active' : ''}" data-sw-bp="${esc(bp)}">${esc(bp)}</button>`
        ).join('');
        eqWrap.innerHTML = EQUIP_TYPE_GROUPS.map((eq) =>
          `<button class="chip ${equipType === eq ? 'active' : ''}" data-sw-eq="${esc(eq)}">${esc(eq)}</button>`
        ).join('');
        bpWrap.querySelectorAll('[data-sw-bp]').forEach((b) => {
          b.onclick = () => { bodyPart = b.dataset.swBp; drawChips(); drawList(); };
        });
        eqWrap.querySelectorAll('[data-sw-eq]').forEach((b) => {
          b.onclick = () => { equipType = b.dataset.swEq; drawChips(); drawList(); };
        });
      };

      const drawList = () => {
        const res = filterAndGroupExercises(exercisesCache, {
          query,
          bodyPart,
          equipType,
          maxItems: 60,
        });
        listEl.innerHTML = renderGroupedExerciseHtml(res, {
          actionLabel: 'Swap',
          actionClass: 'badge-amber',
          dataAttr: 'data-pick-swap',
        }) || '<p class="card-sub">No matching exercises found. Try switching Body Part or Equipment to All.</p>';

        listEl.querySelectorAll('[data-pick-swap]').forEach((el) => {
          el.onclick = () => {
            const chosen = res.flatItems[Number(el.dataset.pickSwap)];
            if (!chosen) return;
            const muscle = (chosen.primary_muscles && chosen.primary_muscles[0]) || currentExercise.muscle || '';
            const cardio = isCardioExercise(chosen);
            const inWorkout = context === 'workout' && state.activeWorkout;
            // The plan can be edited while a workout is open, so find its exercise by id, not position
            const oldId = inWorkout ? state.activeWorkout.exercises[exerciseIdx].id : currentExercise.id;
            if (inWorkout) {
              const old = state.activeWorkout.exercises[exerciseIdx];
              let sets = old.sets;
              if (!!old.cardio !== cardio) {
                // Weight and reps cannot become time and distance (or back): start the sets again
                const ticked = old.sets.filter((x) => x.done).length;
                if (ticked && !window.confirm(`${chosen.name} is logged differently, so the ${ticked} set${ticked === 1 ? '' : 's'} you have ticked off for ${old.name} will be cleared. Swap anyway?`)) return;
                const reps = L.parseRepRange(old.targetReps || 10)[0];
                sets = old.sets.map(() => blankSet(reps, cardio));
              }
              state.activeWorkout.exercises[exerciseIdx] = {
                ...old,
                id: chosen.id,
                name: chosen.name,
                muscle,
                muscles: chosen.primary_muscles || [],
                cardio,
                sets,
              };
            }
            if (alsoUpdatePlan && routineId) {
              state.plan.routines = state.plan.routines.map((r) => {
                if (r.id !== routineId) return r;
                const nextEx = [...r.exercises];
                const at = inWorkout ? nextEx.findIndex((e) => e.id === oldId) : exerciseIdx;
                if (nextEx[at]) {
                  nextEx[at] = { ...nextEx[at], id: chosen.id, name: chosen.name, muscle, muscles: chosen.primary_muscles || [], cardio };
                }
                return { ...r, exercises: nextEx };
              });
              state.plan.customized = true;
            }
            saveState();
            closeModal();
            render();
            showToast(`Swapped to ${chosen.name}`);
          };
        });
      };

      inp.oninput = () => { query = inp.value; drawList(); };
      drawChips();
      drawList();
    });
  }

  // ==================== TRAINING HELPERS & WINDOWS ====================
  const isLbUnit = () => String(state.profile.weightUnit).toLowerCase() === 'lb';

  function exInfo(id) {
    return exercisesCache.find((e) => e.id === id) || null;
  }

  function isCardioExercise(info) {
    return !!info && String(info.category || '').toLowerCase() === 'cardio';
  }

  function blankSet(reps, cardio) {
    return cardio ? { minutes: '', distance: '', done: false } : { weight: '', reps: String(reps), done: false };
  }

  function planExercise(routineId, exerciseId) {
    const routine = state.plan.routines.find((r) => r.id === routineId);
    return routine ? routine.exercises.find((e) => e.id === exerciseId) || null : null;
  }

  /** Library picker shared by the workout and the plan editor. onPick gets { id, name, muscle, muscles, cardio }. */
  async function openExercisePicker(title, onPick) {
    await ensureExercisesLoaded();
    let bodyPart = 'All';
    let equipType = 'All';
    openModal(`
      <div class="row-between"><h2 class="card-title">${esc(title)}</h2><button class="btn btn-ghost btn-sm" id="modal-close">Close</button></div>
      <div>
        <div class="ex-filter-label">Body Part</div>
        <div class="chip-scroll" id="add-bp-chips"></div>
      </div>
      <div>
        <div class="ex-filter-label">Equipment</div>
        <div class="chip-scroll" id="add-eq-chips"></div>
      </div>
      <input class="input" id="add-ex-q" placeholder="Search 876+ exercises..." />
      <div id="add-ex-list" class="stack-sm"></div>
    `, (root) => {
      root.querySelector('#modal-close').onclick = closeModal;
      const bpWrap = root.querySelector('#add-bp-chips');
      const eqWrap = root.querySelector('#add-eq-chips');
      const listEl = root.querySelector('#add-ex-list');
      const inp = root.querySelector('#add-ex-q');

      const drawChips = () => {
        bpWrap.innerHTML = BODY_PART_GROUPS.map((bp) =>
          `<button class="chip ${bodyPart === bp ? 'active' : ''}" data-add-bp="${esc(bp)}">${esc(bp)}</button>`
        ).join('');
        eqWrap.innerHTML = EQUIP_TYPE_GROUPS.map((eq) =>
          `<button class="chip ${equipType === eq ? 'active' : ''}" data-add-eq="${esc(eq)}">${esc(eq)}</button>`
        ).join('');
        bpWrap.querySelectorAll('[data-add-bp]').forEach((b) => {
          b.onclick = () => { bodyPart = b.dataset.addBp; drawChips(); draw(); };
        });
        eqWrap.querySelectorAll('[data-add-eq]').forEach((b) => {
          b.onclick = () => { equipType = b.dataset.addEq; drawChips(); draw(); };
        });
      };

      const draw = () => {
        const rawQ = inp.value.trim();
        const res = filterAndGroupExercises(exercisesCache, { query: rawQ, bodyPart, equipType, maxItems: 60 });
        const rowsHtml = renderGroupedExerciseHtml(res, {
          actionLabel: '+ Add',
          actionClass: 'badge-emerald',
          dataAttr: 'data-pick-add',
        });
        const customHtml = rawQ ? `
          <div class="list-item" id="pick-add-custom" style="cursor:pointer;border-style:dashed">
            <div>
              <strong>Add "${esc(rawQ)}"</strong>
              <div class="card-sub">Custom exercise</div>
            </div>
            <span class="badge badge-cyan">+ Custom</span>
          </div>
        ` : '';
        listEl.innerHTML = rowsHtml || (customHtml || '<p class="card-sub">No matching exercises found.</p>');
        if (rowsHtml && customHtml && res.flatItems.length < 5) listEl.innerHTML += customHtml;
        listEl.querySelectorAll('[data-pick-add]').forEach((row) => {
          row.onclick = () => {
            const chosen = res.flatItems[Number(row.dataset.pickAdd)];
            if (!chosen) return;
            closeModal();
            onPick({
              id: chosen.id,
              name: chosen.name,
              muscle: (chosen.primary_muscles || [])[0] || '',
              muscles: chosen.primary_muscles || [],
              cardio: isCardioExercise(chosen),
            });
          };
        });
        const customBtn = listEl.querySelector('#pick-add-custom');
        if (customBtn) {
          customBtn.onclick = () => {
            const customName = inp.value.trim();
            if (!customName) return;
            closeModal();
            onPick({ id: `custom_${Date.now()}`, name: customName, muscle: 'custom', muscles: [], cardio: false });
          };
        }
      };
      inp.oninput = draw;
      drawChips();
      draw();
    });
  }

  /** Ways past a lift that has stopped improving, or null (also null while its card is snoozed). */
  function stallAdviceFor(ex) {
    if (!ex || ex.cardio) return null;
    if (((state.settings.stallSnoozedUntil || {})[ex.id] || 0) > Date.now()) return null;
    const points = L.exercisePoints(ex.id, state.history);
    if (!L.isStalled(points)) return null;
    const info = exInfo(ex.id);
    const muscle = L.exerciseMuscles(info ? { muscles: info.primary_muscles } : ex)[0] || null;
    const volume = L.setsPerMuscle(state.history, todayKey(), 7).find((v) => v.muscle === muscle);
    const loggedIds = new Set(state.history.flatMap((h) => (h.exercises || []).map((e) => e.id)));
    const alternatives = info ? L.stallSwapCandidates(info, exercisesCache, loggedIds) : [];
    return L.stallAdvice(points, muscle, muscle ? (volume ? volume.sets : 0) : null, alternatives, ex.targetReps || 10);
  }

  function applyStallFix(exIdx, fix) {
    const wk = state.activeWorkout;
    const ex = wk && wk.exercises[exIdx];
    if (!ex) return;
    const advice = stallAdviceFor(ex);
    const option = advice && advice.options.find((o) => o.fix === fix);
    const inPlan = planExercise(wk.routineId, ex.id);
    // Whatever is picked, the card rests for three weeks so the change gets a fair run
    state.settings.stallSnoozedUntil = {
      ...(state.settings.stallSnoozedUntil || {}),
      [ex.id]: Date.now() + L.STALL_SNOOZE_DAYS * 86400000,
    };
    let message = 'Hidden for 3 weeks';
    if (option && fix === 'add_set') {
      const prev = ex.sets[ex.sets.length - 1] || blankSet(10, false);
      ex.sets.push({ ...prev, done: false });
      if (inPlan) { inPlan.sets = Math.min(10, (Number(inPlan.sets) || 3) + 1); state.plan.customized = true; }
      message = `Added a set to ${ex.name}`;
    } else if (option && fix === 'swap' && option.swapTo) {
      const alt = option.swapTo;
      const swapped = { id: alt.id, name: alt.name, muscle: (alt.primary_muscles || [])[0] || ex.muscle, muscles: alt.primary_muscles || [] };
      if (inPlan) { Object.assign(inPlan, swapped); state.plan.customized = true; }
      Object.assign(ex, swapped);
      message = `Swapped to ${alt.name}`;
    } else if (option && fix === 'rep_range') {
      const [minReps] = L.parseRepRange(option.newRepRange);
      ex.targetReps = option.newRepRange;
      ex.sets.forEach((st) => { if (!st.done) st.reps = String(minReps); });
      if (inPlan) { inPlan.reps = option.newRepRange; state.plan.customized = true; }
      message = `${ex.name} is now ${option.newRepRange} reps`;
    }
    saveState();
    render();
    showToast(message);
  }

  /** What to load on each side of the bar for a target weight. */
  function openPlateModal(startTarget) {
    const lb = isLbUnit();
    const unit = lb ? 'lb' : 'kg';
    const standard = L.standardPlates(lb);
    const barChoices = lb ? [45, 35, 15] : [20, 15, 10, 7.5];
    let target = startTarget > 0 ? startTarget : (lb ? 135 : 60);

    const resultHtml = () => {
      const s = state.settings;
      const bar = s.barWeight > 0 && barChoices.includes(s.barWeight) ? s.barWeight : barChoices[0];
      const load = L.plateLoad(target, bar, L.usablePlates(lb, s.platesOwned));
      const side = load.perSide.length ? load.perSide.map(L.formatWeight).join(' + ') : 'nothing — bar only';
      if (target < bar) return `<strong>${L.formatWeight(target)} ${unit} is lighter than the ${L.formatWeight(bar)} ${unit} bar.</strong>`;
      return `
        <div class="card-eyebrow">EACH SIDE</div>
        <div class="card-title tabular" id="plate-side">${esc(side)}</div>
        <div class="card-sub tabular">${load.exact
          ? `Total ${L.formatWeight(load.total)} ${unit} with a ${L.formatWeight(bar)} ${unit} bar.`
          : `Can't make ${L.formatWeight(target)} ${unit} with these plates. This loads ${L.formatWeight(load.total)} ${unit}${load.nearestAbove != null ? `; the next step up is ${L.formatWeight(load.nearestAbove)} ${unit}` : ''}.`}</div>`;
    };

    const draw = () => {
      const s = state.settings;
      const bar = s.barWeight > 0 && barChoices.includes(s.barWeight) ? s.barWeight : barChoices[0];
      const usable = L.usablePlates(lb, s.platesOwned);
      openModal(`
        <div class="row-between">
          <h2 class="card-title">Plate Calculator</h2>
          <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
        </div>
        <div>
          <label class="field-label" for="plate-target">Target weight (${unit})</label>
          <input class="input" id="plate-target" inputmode="decimal" value="${L.formatWeight(target)}" />
        </div>
        <div class="list-item" id="plate-result" style="display:block">${resultHtml()}</div>
        <div>
          <div class="ex-filter-label">Bar</div>
          <div class="chip-row">
            ${barChoices.map((b) => `<button class="chip ${b === bar ? 'active' : ''}" data-bar="${b}">${L.formatWeight(b)} ${unit}</button>`).join('')}
          </div>
        </div>
        <div>
          <div class="ex-filter-label">Plates you have</div>
          <div class="chip-row">
            ${standard.map((p) => `<button class="chip ${usable.includes(p) ? 'active' : ''}" data-plate="${p}">${L.formatWeight(p)}</button>`).join('')}
          </div>
        </div>
      `, (root) => {
        root.querySelector('#modal-close').onclick = closeModal;
        const input = root.querySelector('#plate-target');
        input.oninput = () => {
          const v = evalMath(input.value);
          target = v && v > 0 ? v : 0;
          root.querySelector('#plate-result').innerHTML = resultHtml();
        };
        root.querySelectorAll('[data-bar]').forEach((b) => {
          b.onclick = () => { state.settings.barWeight = Number(b.dataset.bar); saveState(); draw(); };
        });
        root.querySelectorAll('[data-plate]').forEach((b) => {
          b.onclick = () => {
            const plate = Number(b.dataset.plate);
            const next = usable.includes(plate) ? usable.filter((x) => x !== plate) : [...usable, plate];
            // Unticking the last plate would mean "all of them" again, so keep at least one
            if (next.length) { state.settings.platesOwned = next; saveState(); draw(); }
          };
        });
      });
    };
    draw();
  }

  /** Past sessions of one exercise, newest first. */
  function openExerciseHistoryModal(ex) {
    const unit = state.profile.weightUnit;
    const points = L.exercisePoints(ex.id, state.history).reverse();
    const best = points.reduce((a, p) => Math.max(a, p.bestE1Rm), 0);
    openModal(`
      <div class="row-between">
        <div>
          <div class="card-eyebrow">HISTORY</div>
          <h2 class="card-title">${esc(ex.name)}</h2>
        </div>
        <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
      </div>
      ${points.length ? `
        <div class="macro-grid">
          <div class="metric-tile"><div class="metric-label">Sessions</div><div class="metric-val tabular">${points.length}</div></div>
          <div class="metric-tile"><div class="metric-label">Best est. 1RM</div><div class="metric-val tabular">${L.formatWeight(best)} ${esc(unit)}</div></div>
          <div class="metric-tile"><div class="metric-label">Last best set</div><div class="metric-val tabular">${esc(points[0].bestSetLabel)}</div></div>
        </div>
        <div class="stack-sm">
          ${points.slice(0, 30).map((p) => `
            <div class="list-item">
              <div>
                <strong>${esc(L.dayLabel(p.dateKey, todayKey()))}</strong>
                <div class="card-sub tabular">${p.sets.map((s) => `${L.formatWeight(s.weight)}×${s.reps}`).join(', ')}</div>
              </div>
              <span class="badge ${p.bestE1Rm >= best ? 'badge-emerald' : 'badge-cyan'} tabular">${L.formatWeight(p.bestE1Rm)}</span>
            </div>
          `).join('')}
        </div>
      ` : '<p class="card-sub">No finished sets for this exercise yet. Finish a workout with it and it will show up here.</p>'}
    `, (root) => {
      root.querySelector('#modal-close').onclick = closeModal;
    });
  }

  /** One line per exercise for the summary and the share picture. */
  function exerciseSummaryLine(ex, unit) {
    const done = (ex.sets || []).filter((s) => s.done);
    const cardio = done.filter(L.isCardioSet);
    if (cardio.length) {
      const longest = cardio.reduce((a, s) => (L.num(s.durationSec) + L.num(s.distanceM) > L.num(a.durationSec) + L.num(a.distanceM) ? s : a));
      return L.cardioLabel(longest, unit);
    }
    const hard = done.filter(L.isHardSet);
    if (!hard.length) return '';
    const best = hard.reduce((a, s) => (L.estimate1Rm(s.weight, s.reps) > L.estimate1Rm(a.weight, a.reps) ? s : a));
    const top = L.num(best.weight) > 0 ? `${L.formatWeight(best.weight)} ${unit} × ${Math.round(L.num(best.reps))}` : `${Math.round(L.num(best.reps))} reps`;
    return `${hard.length} set${hard.length === 1 ? '' : 's'} • best ${top}`;
  }

  /** Draws the workout as a picture and hands it to the share sheet (or downloads it). */
  function shareWorkoutCard(record) {
    const unit = state.profile.weightUnit;
    const canvas = document.createElement('canvas');
    canvas.width = 1080;
    canvas.height = 1350;
    const c = canvas.getContext('2d');
    const bg = c.createLinearGradient(0, 0, 0, canvas.height);
    bg.addColorStop(0, '#0b0f17');
    bg.addColorStop(1, '#131a26');
    c.fillStyle = bg;
    c.fillRect(0, 0, canvas.width, canvas.height);
    const font = (px, weight = 700) => { c.font = `${weight} ${px}px -apple-system, "Segoe UI", Roboto, Helvetica, Arial, sans-serif`; };
    const fit = (text, maxWidth) => {
      let t = String(text);
      while (t.length > 3 && c.measureText(t).width > maxWidth) t = `${t.slice(0, -2).trimEnd()}…`;
      return t;
    };
    c.textBaseline = 'top';
    c.fillStyle = '#22d3ee';
    font(40, 800);
    c.fillText('IRONPULSE', 72, 72);
    c.fillStyle = '#94a3b8';
    font(34, 600);
    c.fillText(L.keyToDate(record.dateKey).toLocaleDateString('en-GB', { weekday: 'long', day: 'numeric', month: 'long' }), 72, 132);
    c.fillStyle = '#f4f7fc';
    let titleSize = 72; // long routine names shrink before they are cut short
    font(titleSize, 800);
    while (titleSize > 44 && c.measureText(record.name).width > 936) {
      titleSize -= 4;
      font(titleSize, 800);
    }
    c.fillText(fit(record.name, 936), 72, 200);

    const stats = [
      [`${record.durationMin || 1}`, 'MIN'],
      [`${record.completedSets || 0}`, 'SETS'],
      [`${(record.totalVolume || 0).toLocaleString()}`, `${String(unit).toUpperCase()} LIFTED`],
    ];
    stats.forEach(([value, label], i) => {
      const x = 72 + i * 316;
      c.fillStyle = '#1b2435';
      c.fillRect(x, 330, 296, 170);
      c.fillStyle = '#10b981';
      font(64, 800);
      c.fillText(fit(value, 256), x + 20, 356);
      c.fillStyle = '#94a3b8';
      font(26, 700);
      c.fillText(label, x + 20, 440);
    });

    let y = 550;
    if (record.prCount > 0) {
      c.fillStyle = '#f59e0b';
      font(40, 800);
      c.fillText(`${record.prCount} personal record${record.prCount === 1 ? '' : 's'}`, 72, y);
      y += 76;
    }
    (record.exercises || []).map((ex) => [ex.name, exerciseSummaryLine(ex, unit)]).filter(([, line]) => line).slice(0, 8).forEach(([name, line]) => {
      c.fillStyle = '#f4f7fc';
      font(38, 700);
      c.fillText(fit(name, 936), 72, y);
      c.fillStyle = '#94a3b8';
      font(30, 500);
      c.fillText(fit(line, 936), 72, y + 48);
      y += 104;
    });
    c.fillStyle = '#64748b';
    font(28, 600);
    c.fillText('Tracked with IronPulse', 72, 1260);

    canvas.toBlob(async (blob) => {
      if (!blob) { showToast('Could not make the picture'); return; }
      const file = new File([blob], 'ironpulse-workout.png', { type: 'image/png' });
      try {
        if (navigator.canShare && navigator.canShare({ files: [file] })) {
          await navigator.share({ files: [file], title: record.name });
          return;
        }
      } catch (e) {
        if (e && e.name === 'AbortError') return; // share sheet closed
      }
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = 'ironpulse-workout.png';
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 2000);
      showToast('Picture saved to your downloads');
    }, 'image/png');
  }

  /** A finished workout: numbers, each exercise, and sharing. fresh = just finished. */
  function openWorkoutSummary(record, fresh) {
    const unit = state.profile.weightUnit;
    const cardioMin = L.cardioMinutes([record]);
    const lines = (record.exercises || []).map((ex) => [ex, exerciseSummaryLine(ex, unit)]).filter(([, line]) => line);
    const fuel = fresh ? L.postWorkoutFuel(getMacroTargets().protein, getTodayNutrition().summary.protein) : '';
    openModal(`
      <div class="row-between">
        <div>
          <div class="card-eyebrow">${fresh ? 'WORKOUT SAVED' : esc(L.dayLabel(record.dateKey, todayKey()).toUpperCase())}</div>
          <h2 class="card-title">${esc(record.name)}</h2>
        </div>
        <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
      </div>
      <div class="macro-grid">
        <div class="metric-tile"><div class="metric-label">Time</div><div class="metric-val tabular">${record.durationMin || 1} min</div></div>
        <div class="metric-tile"><div class="metric-label">Sets</div><div class="metric-val tabular">${record.completedSets || 0}</div></div>
        <div class="metric-tile"><div class="metric-label">Volume</div><div class="metric-val tabular">${(record.totalVolume || 0).toLocaleString()} ${esc(unit)}</div></div>
      </div>
      ${record.prCount > 0 ? `<div class="coach-line" id="summary-prs">🏆 ${record.prCount} personal record${record.prCount === 1 ? '' : 's'}</div>` : ''}
      ${cardioMin > 0 ? `<div class="card-sub">${cardioMin} min of cardio</div>` : ''}
      ${fuel ? `<div class="coach-line" id="summary-fuel">${esc(fuel)}</div>` : ''}
      <div class="stack-sm">
        ${lines.map(([ex, line]) => `
          <div class="list-item">
            <div>
              <strong>${esc(ex.name)}</strong>
              <div class="card-sub tabular">${esc(line)}</div>
            </div>
            ${(ex.sets || []).some((s) => s.pr) ? '<span class="badge badge-amber">PR</span>' : ''}
          </div>
        `).join('') || '<p class="card-sub">No finished sets in this workout.</p>'}
      </div>
      <div class="btn-grid-2">
        ${fresh ? '<span></span>' : '<button class="btn btn-danger" id="summary-delete">Delete</button>'}
        <button class="btn btn-primary" id="summary-share">Share Picture</button>
      </div>
    `, (root) => {
      root.querySelector('#modal-close').onclick = closeModal;
      root.querySelector('#summary-share').onclick = () => shareWorkoutCard(record);
      const del = root.querySelector('#summary-delete');
      if (del) {
        del.onclick = () => {
          if (!window.confirm(`Delete "${record.name}" from your history?`)) return;
          state.history = state.history.filter((h) => h.id !== record.id);
          saveState();
          closeModal();
          render();
          showToast('Workout deleted');
        };
      }
    });
  }

  // ==================== TAB RENDERERS ====================
  function renderTodayTab() {
    const targets = getMacroTargets();
    const { summary } = getTodayNutrition();
    const waterMl = getTodayWater();
    const waterPct = Math.min(100, Math.round((waterMl / targets.waterGoalMl) * 100));
    const calPct = Math.min(100, Math.round((summary.calories / targets.calories) * 100));
    const remCals = targets.calories - summary.calories;
    const t = todayKey();
    const doneHabits = state.reminders.filter((r) => (r.completedDates || []).includes(t)).length;
    const todayDoneWk = state.history.find((h) => h.dateKey === t);
    const nextRoutine = state.plan.routines[L.nextRoutineIndex(state.plan, state.history)];
    const fuelTags = [targets.goalLabel];
    if (targets.dayType) fuelTags.push(targets.dayType === 'training' ? 'Training Day' : 'Rest Day');
    if (targets.adaptiveApplied) fuelTags.push('Adaptive');
    const nudge = new Date().getHours() >= 17
      ? L.proteinNudge(summary.protein, targets.protein, getTodayNutrition().entries.length)
      : null;
    const showInstallBanner = !isStandaloneMode() && (isIosSafari() || deferredInstallPrompt);

    return `
      ${showInstallBanner ? `
        <div class="install-banner">
          <div>
            <strong style="font-size:13px">Add IronPulse to Home Screen</strong>
            <div style="font-size:12px;color:var(--text-secondary)">Full-screen app experience on iPhone &amp; Android — \$0</div>
          </div>
          <button class="btn btn-cyan btn-sm" id="btn-banner-install">How</button>
        </div>
      ` : ''}

      <!-- Daily Fuel Card -->
      <section class="card card-hero stack-md">
        <div class="row-between">
          <div>
            <div class="card-eyebrow">DAILY FUEL • ${esc(fuelTags.join(' • ').toUpperCase())}</div>
            <div class="hero-number tabular">${summary.calories.toLocaleString()} <span style="font-size:15px;color:var(--text-secondary)">/ ${targets.calories.toLocaleString()} kcal</span></div>
          </div>
          <span class="badge ${remCals >= 0 ? 'badge-emerald' : 'badge-amber'} tabular">${remCals >= 0 ? `${remCals} left` : `${-remCals} over`}</span>
        </div>
        <div class="progress-track"><div class="progress-fill fill-emerald" style="width:${calPct}%"></div></div>
        <div class="macro-grid">
          <div class="metric-tile">
            <div class="metric-label">Protein</div>
            <div class="metric-val tabular">${Math.round(summary.protein)} / ${targets.protein}g</div>
            <div class="progress-track"><div class="progress-fill fill-emerald" style="width:${Math.min(100, Math.round((summary.protein / targets.protein) * 100))}%"></div></div>
          </div>
          <div class="metric-tile">
            <div class="metric-label">Carbs</div>
            <div class="metric-val tabular">${Math.round(summary.carbs)} / ${targets.carbs}g</div>
            <div class="progress-track"><div class="progress-fill fill-cyan" style="width:${Math.min(100, Math.round((summary.carbs / targets.carbs) * 100))}%"></div></div>
          </div>
          <div class="metric-tile">
            <div class="metric-label">Fat</div>
            <div class="metric-val tabular">${Math.round(summary.fat)} / ${targets.fat}g</div>
            <div class="progress-track"><div class="progress-fill fill-amber" style="width:${Math.min(100, Math.round((summary.fat / targets.fat) * 100))}%"></div></div>
          </div>
        </div>
        ${nudge ? `<div class="coach-line" id="today-protein-nudge">${esc(nudge)}</div>` : ''}
        <div class="btn-grid-2">
          <button class="btn btn-primary" id="today-scan-btn">Scan Barcode</button>
          <button class="btn btn-ghost" id="today-recipes-btn">500 Halal Recipes</button>
        </div>
      </section>

      <!-- Quick Hydration Card (+250ml, +500ml, +1L) -->
      <section class="card stack-sm">
        <div class="row-between">
          <div>
            <div class="card-eyebrow">HYDRATION TRACKER</div>
            <div class="card-title tabular">${waterMl.toLocaleString()} / ${targets.waterGoalMl.toLocaleString()} ml</div>
          </div>
          <span class="badge ${waterPct >= 100 ? 'badge-emerald' : 'badge-cyan'} tabular">${waterPct}%</span>
        </div>
        <div class="progress-track"><div class="progress-fill fill-cyan" style="width:${waterPct}%"></div></div>
        <div class="btn-grid-4">
          <button class="btn btn-ghost btn-sm" data-water="-250">−250</button>
          <button class="btn btn-ghost btn-sm" data-water="250">+250ml</button>
          <button class="btn btn-cyan btn-sm" data-water="500">+500ml</button>
          <button class="btn btn-primary btn-sm" data-water="1000">+1L</button>
        </div>
      </section>

      <!-- Daily Reminders & Habits -->
      <section class="card stack-sm">
        <div class="row-between">
          <div>
            <div class="card-eyebrow">DAILY REMINDERS</div>
            <h2 class="card-title">${doneHabits} / ${state.reminders.length} Completed Today</h2>
          </div>
          <button class="btn btn-ghost btn-sm" id="btn-manage-rem">Edit</button>
        </div>
        <div class="stack-sm">
          ${state.reminders.map((r) => {
            const done = (r.completedDates || []).includes(t);
            return `
              <div class="habit-row ${done ? 'done' : ''}" data-toggle-rem="${esc(r.id)}">
                <span class="habit-check">${done ? '✓' : ''}</span>
                <span class="habit-title">${esc(r.emoji)} ${esc(r.title)}</span>
              </div>
            `;
          }).join('')}
        </div>
      </section>

      <!-- Today's Workout Status -->
      <section class="card stack-sm">
        <div class="row-between">
          <div>
            <div class="card-eyebrow">TRAINING TODAY</div>
            <h2 class="card-title">${state.activeWorkout ? `Live: ${esc(state.activeWorkout.name)}` : todayDoneWk ? `✓ Done: ${esc(todayDoneWk.name)}` : esc(nextRoutine?.name || 'Ready to Train')}</h2>
            <p class="card-sub">${todayDoneWk ? `${todayDoneWk.completedSets} sets • ${todayDoneWk.totalVolume.toLocaleString()} ${state.profile.weightUnit} volume` : 'Tap below to start tracking sets, rest timers & swaps.'}</p>
          </div>
        </div>
        <button class="btn ${state.activeWorkout ? 'btn-primary' : 'btn-orange'} btn-full" id="today-start-wk">
          ${state.activeWorkout ? 'Resume Active Workout' : 'Start Workout'}
        </button>
      </section>

      <!-- Fitbit Air & Activity Metrics -->
      <section class="card stack-sm">
        <div class="row-between">
          <div>
            <div class="card-eyebrow">FITBIT AIR &amp; BIOMETRICS</div>
            <h2 class="card-title">${state.fitbit ? `${(state.fitbit.steps || 0).toLocaleString()} Steps` : 'Connect Fitbit Air'}</h2>
          </div>
          <button class="btn btn-ghost btn-sm" id="btn-today-fitbit-sync">↻ Sync</button>
        </div>
        ${state.fitbit ? `
          <div class="macro-grid">
            <div class="metric-tile"><div class="metric-label">Resting HR</div><div class="metric-val tabular">${state.fitbit.resting_heart_rate || '—'} bpm</div></div>
            <div class="metric-tile"><div class="metric-label">Sleep</div><div class="metric-val tabular">${state.fitbit.sleep_hours ? `${Number(state.fitbit.sleep_hours).toFixed(1)}h` : '—'}</div></div>
            <div class="metric-tile"><div class="metric-label">Readiness</div><div class="metric-val tabular">${state.fitbit.readiness_score || '—'}</div></div>
          </div>
        ` : `<p class="card-sub">Sign in to your IronPulse account to pull Fitbit Air steps, resting HR, HRV, sleep &amp; readiness directly over HTTPS.</p>`}
      </section>
    `;
  }

  function renderWorkoutTab() {
    const wk = state.activeWorkout;
    if (!wk) {
      const nextIdx = L.nextRoutineIndex(state.plan, state.history);
      return `
        <section class="card stack-sm">
          <div class="card-eyebrow">START TRAINING</div>
          <h2 class="card-title">${esc(state.plan.name)}</h2>
          <p class="card-sub">Pick a routine below or launch a quick freestyle session. You can swap any exercise mid-workout if a machine is taken.</p>
          <button class="btn btn-primary btn-full" id="btn-start-empty">+ Start Quick Empty Workout</button>
        </section>
        ${state.plan.routines.map((r, i) => `
          <section class="card stack-sm">
            <div class="row-between">
              <div>
                ${i === nextIdx ? '<span class="badge badge-emerald">Up next</span>' : ''}
                <h3 class="card-title">${esc(r.name)}</h3>
                <p class="card-sub">${r.exercises.length} exercises • ${esc(r.exercises.map((e) => e.name).slice(0, 3).join(', '))}</p>
              </div>
              <button class="btn btn-cyan btn-sm" data-start-routine="${i}">Start</button>
            </div>
          </section>
        `).join('')}
      `;
    }

    const unit = state.profile.weightUnit;
    const distUnit = L.distanceUnit(unit).toUpperCase();
    const bestBefore = L.bestE1RmByExercise(state.history);
    const mins = Math.floor((Date.now() - wk.startedAt) / 60000);
    return `
      <section class="card card-hero stack-sm">
        <div class="row-between">
          <div>
            <div class="card-eyebrow">ACTIVE SESSION • ${mins} MIN</div>
            <h2 class="card-title">${esc(wk.name)}</h2>
          </div>
          <span id="rest-timer-pill" class="badge badge-amber ${restRemaining > 0 ? '' : 'hidden'}">Rest ${restRemaining}s</span>
        </div>
        <div class="chip-row">
          <button class="chip" data-rest="60">Rest 60s</button>
          <button class="chip" data-rest="90">Rest 90s</button>
          <button class="chip" data-rest="120">Rest 2m</button>
          <button class="chip" data-rest="180">Rest 3m</button>
        </div>
        <div class="btn-grid-2">
          <button class="btn btn-primary" id="btn-finish-wk">Finish &amp; Save</button>
          <button class="btn btn-danger" id="btn-discard-wk">Discard</button>
        </div>
      </section>

      ${wk.exercises.map((ex, exIdx) => {
        const linked = L.supersetContinues(wk.exercises, exIdx);
        const target = ex.cardio ? null : L.nextTarget(
          L.lastSessionSets(ex.id, state.history), ex.targetReps || 10, L.loadIncrement(exInfo(ex.id), unit)
        );
        const stall = stallAdviceFor(ex);
        const best = bestBefore[ex.id] || 0;
        return `
        <section class="card stack-sm ${ex.supersetGroup ? 'superset-card' : ''}" data-ex-card="${exIdx}">
          <div class="row-between">
            <div>
              ${ex.supersetGroup ? `<span class="badge badge-amber">Superset ${esc(ex.supersetGroup)}</span>` : ''}
              <h3 class="card-title">${esc(ex.name)}</h3>
              ${ex.muscle ? `<div class="card-sub">${esc(ex.muscle)}${ex.cardio ? '' : ` • target ${esc(ex.targetReps || 10)} reps`}</div>` : ''}
            </div>
            <button class="btn btn-orange btn-sm" data-swap-wk="${exIdx}">⇄ Swap</button>
          </div>
          ${target ? `<div class="coach-line" data-target-line="${exIdx}"><strong>Last time:</strong> ${esc(target.last)}${target.weight > 0 ? ` ${esc(unit)}` : ' reps'}. ${esc(target.text)}.</div>` : ''}
          ${stall ? `
            <div class="stall-card" data-stall-card="${exIdx}">
              <strong>No progress in ${stall.sessions} sessions</strong>
              <p class="card-sub">Your best is still about ${L.formatWeight(stall.bestE1Rm)} ${esc(unit)} for one rep, even after a lighter session. Change one thing:</p>
              ${stall.options.map((o) => `
                <div class="list-item" data-stall-fix="${exIdx}:${o.fix}" style="cursor:pointer">
                  <div><strong>${esc(o.title)}</strong><p class="card-sub">${esc(o.detail)}</p></div>
                  <span class="badge badge-cyan">Do it</span>
                </div>
              `).join('')}
              <button class="chip" data-stall-fix="${exIdx}:later">Not now</button>
            </div>
          ` : ''}
          <div class="chip-row">
            ${ex.cardio ? '' : `<button class="chip" data-plates="${exIdx}">Plates</button>`}
            <button class="chip" data-ex-history="${exIdx}">History</button>
            <button class="chip" data-ex-mode="${exIdx}">${ex.cardio ? 'Log weight × reps' : 'Log time / distance'}</button>
            ${exIdx < wk.exercises.length - 1 ? `<button class="chip ${linked ? 'active' : ''}" data-ex-link="${exIdx}">${linked ? 'Unlink superset' : 'Superset with next'}</button>` : ''}
          </div>
          <div class="set-row" style="font-size:11px;color:var(--text-muted);font-weight:700">
            <div style="text-align:center">SET</div>
            <div style="text-align:center">${ex.cardio ? 'MIN' : esc(String(unit).toUpperCase())}</div>
            <div style="text-align:center">${ex.cardio ? distUnit : 'REPS'}</div>
            <div style="text-align:center">DONE</div>
          </div>
          ${ex.sets.map((st, sIdx) => {
            if (ex.cardio) {
              return `
            <div class="set-row">
              <div class="set-num">${sIdx + 1}</div>
              <input class="set-input" type="number" step="1" min="0" placeholder="0" value="${esc(st.minutes)}" data-set-min="${exIdx}:${sIdx}" aria-label="Minutes" />
              <input class="set-input" type="number" step="0.1" min="0" placeholder="0" value="${esc(st.distance)}" data-set-dist="${exIdx}:${sIdx}" aria-label="Distance" />
              <button class="set-done-btn ${st.done ? 'checked' : ''}" data-set-done="${exIdx}:${sIdx}">✓</button>
            </div>`;
            }
            const isPr = st.done && best > 0 && L.estimate1Rm(st.weight, st.reps) > best + 1e-6;
            return `
            <div class="set-row">
              <div class="set-num">${sIdx + 1}${isPr ? '<span class="pr-tag">PR</span>' : ''}</div>
              <input class="set-input" type="number" step="0.5" placeholder="${target && target.weight > 0 ? L.formatWeight(target.weight) : '0'}" value="${esc(st.weight)}" data-set-w="${exIdx}:${sIdx}" aria-label="Weight" />
              <input class="set-input" type="number" placeholder="10" value="${esc(st.reps)}" data-set-r="${exIdx}:${sIdx}" aria-label="Reps" />
              <button class="set-done-btn ${st.done ? 'checked' : ''}" data-set-done="${exIdx}:${sIdx}">✓</button>
            </div>`;
          }).join('')}
          <button class="btn btn-ghost btn-sm" data-add-set="${exIdx}">+ Add ${ex.cardio ? 'Interval' : 'Set'}</button>
        </section>`;
      }).join('')}

      <button class="btn btn-cyan btn-full" id="btn-add-wk-exercise">+ Add Exercise from 876+ Library</button>
    `;
  }

  function renderMealsTab() {
    const today = todayKey();
    const mealsDateKey = mealsDay();
    const viewingToday = mealsDateKey === today;
    const dayName = L.dayLabel(mealsDateKey, today);
    const targets = getMacroTargets(mealsDateKey);
    const { entries, summary } = getDayNutrition(mealsDateKey);
    const prevKey = L.addDays(mealsDateKey, -1);
    const prevName = L.dayLabel(prevKey, today);
    const prevEntries = getDayNutrition(prevKey).entries;
    const waterMl = getTodayWater();
    const remCals = targets.calories - Math.round(summary.calories);
    const nudge = viewingToday && new Date().getHours() >= 17
      ? L.proteinNudge(summary.protein, targets.protein, entries.length)
      : null;
    const slots = [
      ['breakfast', 'Breakfast'],
      ['lunch', 'Lunch'],
      ['dinner', 'Dinner'],
      ['snacks', 'Snacks'],
    ];
    const g = (v) => Math.round(Number(v) || 0);

    return `
      <div class="segmented">
        <button class="seg-btn ${mealsSubTab === 'tracker' ? 'active' : ''}" data-msub="tracker">Macro Tracker</button>
        <button class="seg-btn ${mealsSubTab === 'cooking' ? 'active' : ''}" data-msub="cooking">Clean Cooking (500)</button>
      </div>

      ${mealsSubTab === 'cooking' ? `
        <div class="cooking-frame-wrap">
          <iframe class="cooking-frame" src="/cooking/" title="Clean Cooking 500 High-Protein Halal Recipes"></iframe>
        </div>
      ` : `
        <div class="date-bar">
          <button class="btn btn-ghost btn-sm" id="meals-prev" aria-label="Previous day">‹</button>
          <button class="date-bar-label" id="meals-today" title="Back to today">${esc(dayName)}</button>
          <button class="btn btn-ghost btn-sm" id="meals-next" aria-label="Next day" ${viewingToday ? 'disabled' : ''}>›</button>
        </div>

        <section class="card card-hero stack-sm">
          <div class="row-between">
            <div>
              <div class="card-eyebrow">${esc(dayName.toUpperCase())}'S MACROS${targets.dayType ? ` • ${targets.dayType === 'training' ? 'TRAINING DAY' : 'REST DAY'}` : ''}${targets.adaptiveApplied ? ' • ADAPTIVE' : ''}</div>
              <div class="hero-number tabular">${g(summary.calories)} <span style="font-size:15px;color:var(--text-secondary)">/ ${targets.calories} kcal</span></div>
            </div>
            <span class="badge ${remCals >= 0 ? 'badge-emerald' : 'badge-amber'} tabular">${remCals >= 0 ? `${remCals} left` : `${-remCals} over`}</span>
          </div>
          <div class="card-sub tabular">Protein ${g(summary.protein)} / ${targets.protein}g • Carbs ${g(summary.carbs)} / ${targets.carbs}g • Fat ${g(summary.fat)} / ${targets.fat}g</div>
          ${nudge ? `<div class="coach-line">${esc(nudge)}</div>` : ''}
          <div class="btn-grid-3">
            <button class="btn btn-primary btn-sm" data-open-scan="scan">Scan Barcode</button>
            <button class="btn btn-ghost btn-sm" data-open-scan="search">Search Food</button>
            <button class="btn btn-ghost btn-sm" data-open-scan="quick">Quick Add</button>
          </div>
          <div class="btn-grid-2">
            <button class="btn btn-ghost btn-sm" data-open-scan="meals">My Meals (${state.recipes.length})</button>
            <button class="btn btn-ghost btn-sm" id="btn-open-targets">Targets</button>
          </div>
          <button class="btn btn-cyan btn-sm btn-full" id="btn-open-mfp">MyFitnessPal &amp; Apple Health Sync</button>
        </section>

        ${viewingToday ? `
          <section class="card stack-sm">
            <div class="row-between">
              <h3 class="card-title">Water Intake</h3>
              <span class="badge badge-cyan tabular">${waterMl.toLocaleString()} / ${targets.waterGoalMl.toLocaleString()} ml</span>
            </div>
            <div class="btn-grid-4">
              <button class="btn btn-ghost btn-sm" data-water="-250">−250</button>
              <button class="btn btn-ghost btn-sm" data-water="250">+250ml</button>
              <button class="btn btn-cyan btn-sm" data-water="500">+500ml</button>
              <button class="btn btn-primary btn-sm" data-water="1000">+1L</button>
            </div>
          </section>
        ` : ''}

        ${slots.map(([key, label]) => {
          const slotItems = entries.filter((e) => e.mealSlot === key);
          const slotCals = slotItems.reduce((a, e) => a + (Number(e.calories) || 0), 0);
          const prevItems = prevEntries.filter((e) => e.mealSlot === key);
          return `
            <section class="card stack-sm">
              <div class="row-between">
                <div>
                  <h3 class="card-title">${label}</h3>
                  <div class="card-sub tabular">${g(slotCals)} kcal</div>
                </div>
                <button class="btn btn-ghost btn-sm" data-slot-scan="${key}">+ Add</button>
              </div>
              ${slotItems.map((e) => `
                <div class="list-item" data-edit-food="${esc(e.id)}" style="cursor:pointer">
                  <div>
                    <strong>${esc(e.name)}</strong>
                    <div class="card-sub tabular">${e.product && e.grams ? `${esc(e.grams)}g • ` : ''}${g(e.calories)} kcal • ${g(e.protein)}g P • ${g(e.carbs)}g C • ${g(e.fat)}g F</div>
                  </div>
                  <button class="btn btn-danger btn-sm" data-del-food="${esc(e.id)}" aria-label="Delete ${esc(e.name)}">×</button>
                </div>
              `).join('') || '<div class="card-sub">Nothing logged yet</div>'}
              ${!slotItems.length && prevItems.length ? `<button class="btn btn-ghost btn-sm btn-full" data-copy-slot="${key}">Copy ${esc(prevName)}'s ${label} (${prevItems.length})</button>` : ''}
              ${slotItems.length >= 2 ? `<button class="btn btn-ghost btn-sm btn-full" data-save-slot="${key}">Save These as a Meal</button>` : ''}
            </section>
          `;
        }).join('')}
      `}
    `;
  }

  function renderPlansTab() {
    return `
      <div class="btn-grid-3">
        <button class="btn btn-sm ${plansSubTab === 'plan' ? 'btn-cyan' : 'btn-ghost'}" data-psub="plan">My Plan</button>
        <button class="btn btn-sm ${plansSubTab === 'discover' ? 'btn-cyan' : 'btn-ghost'}" data-psub="discover">Programs</button>
        <button class="btn btn-sm ${plansSubTab === 'exercises' ? 'btn-cyan' : 'btn-ghost'}" data-psub="exercises">876+ Exercises</button>
      </div>

      ${plansSubTab === 'plan' ? `
        <section class="card stack-sm">
          <div class="card-eyebrow">ACTIVE PLAN${state.plan.customized ? ' • EDITED' : ''}</div>
          <h2 class="card-title">${esc(state.plan.name)}</h2>
          <p class="card-sub">Tap <strong>Edit</strong> on a routine to add, remove and reorder exercises, change sets and reps, or link supersets.</p>
        </section>
        ${state.plan.routines.map((r, rIdx) => (editingRoutineId === r.id ? `
          <section class="card stack-sm editor-card" id="routine-editor">
            <div class="row-between">
              <div class="card-eyebrow">EDITING ROUTINE</div>
              <button class="btn btn-primary btn-sm" id="rt-done">Done</button>
            </div>
            <input class="input" id="rt-name" value="${esc(r.name)}" placeholder="Routine name" aria-label="Routine name" />
            ${r.exercises.map((ex, exIdx) => {
              const linked = L.supersetContinues(r.exercises, exIdx);
              return `
              <div class="editor-row">
                <div class="row-between">
                  <div>
                    ${ex.supersetGroup ? `<span class="badge badge-amber">Superset ${esc(ex.supersetGroup)}</span>` : ''}
                    <strong>${esc(ex.name)}</strong>
                  </div>
                  <div class="row-gap">
                    <button class="mini-btn" data-rt-up="${exIdx}" aria-label="Move ${esc(ex.name)} up" ${exIdx === 0 ? 'disabled' : ''}>↑</button>
                    <button class="mini-btn" data-rt-down="${exIdx}" aria-label="Move ${esc(ex.name)} down" ${exIdx === r.exercises.length - 1 ? 'disabled' : ''}>↓</button>
                    <button class="mini-btn mini-danger" data-rt-del="${exIdx}" aria-label="Remove ${esc(ex.name)}">×</button>
                  </div>
                </div>
                <div class="editor-fields">
                  <label>Sets <input class="set-input" type="number" min="1" max="10" value="${esc(ex.sets || 3)}" data-rt-sets="${exIdx}" /></label>
                  <label>Reps <input class="set-input" value="${esc(ex.reps || 10)}" placeholder="8-12" data-rt-reps="${exIdx}" /></label>
                  ${exIdx < r.exercises.length - 1 ? `<button class="chip ${linked ? 'active' : ''}" data-rt-link="${exIdx}">${linked ? 'Linked with next' : 'Superset with next'}</button>` : ''}
                </div>
              </div>`;
            }).join('') || '<p class="card-sub">No exercises yet.</p>'}
            <button class="btn btn-cyan btn-full" id="rt-add-ex">+ Add Exercise</button>
            <button class="btn btn-danger btn-sm btn-full" id="rt-delete">Delete Routine</button>
          </section>
        ` : `
          <section class="card stack-sm">
            <div class="row-between">
              <h3 class="card-title">${esc(r.name)}</h3>
              <div class="row-gap">
                <button class="btn btn-ghost btn-sm" data-edit-routine="${esc(r.id)}">Edit</button>
                <button class="btn btn-primary btn-sm" data-start-routine="${rIdx}">Start</button>
              </div>
            </div>
            ${r.exercises.map((ex, exIdx) => `
              <div class="list-item">
                <div>
                  <strong>${esc(ex.name)}</strong>
                  <div class="card-sub">${ex.supersetGroup ? `Superset ${esc(ex.supersetGroup)} • ` : ''}${ex.cardio ? `${esc(ex.sets || 3)} intervals` : `${esc(ex.sets || 3)} × ${esc(ex.reps || 10)}`} ${ex.muscle ? `• ${esc(ex.muscle)}` : ''}</div>
                </div>
                <button class="btn btn-orange btn-sm" data-swap-plan="${esc(r.id)}:${exIdx}">⇄ Swap</button>
              </div>
            `).join('') || '<p class="card-sub">No exercises yet. Tap Edit to add some.</p>'}
          </section>
        `)).join('')}
        <button class="btn btn-ghost btn-full" id="btn-add-routine">+ New Routine</button>
      ` : ''}

      ${plansSubTab === 'discover' ? `
        <section class="card stack-sm" id="discover-list">
          <div class="card-eyebrow">COMMUNITY PROGRAMS</div>
          ${programsCache.length ? programsCache.map((p, idx) => `
            <div class="list-item">
              <div>
                <strong>${esc(p.name)}</strong>
                <p class="card-sub">${p.daysPerWeek || 4} days/wk • ${esc(p.goal || 'Strength')}</p>
              </div>
              <button class="btn btn-primary btn-sm" data-adopt-prog="${idx}">Adopt</button>
            </div>
          `).join('') : '<p class="card-sub">Loading programs...</p>'}
        </section>
      ` : ''}

      ${plansSubTab === 'exercises' ? (() => {
        const libRes = filterAndGroupExercises(exercisesCache, {
          query: libSearchQuery,
          bodyPart: libBodyPartFilter,
          equipType: libEquipFilter,
          maxItems: 80,
        });
        return `
        <section class="card stack-sm">
          <div>
            <div class="ex-filter-label">Body Part</div>
            <div class="chip-scroll" id="ex-lib-bp-chips">
              ${BODY_PART_GROUPS.map((bp) => `<button class="chip ${libBodyPartFilter === bp ? 'active' : ''}" data-lib-bp="${esc(bp)}">${esc(bp)}</button>`).join('')}
            </div>
          </div>
          <div>
            <div class="ex-filter-label">Equipment</div>
            <div class="chip-scroll" id="ex-lib-eq-chips">
              ${EQUIP_TYPE_GROUPS.map((eq) => `<button class="chip ${libEquipFilter === eq ? 'active' : ''}" data-lib-eq="${esc(eq)}">${esc(eq)}</button>`).join('')}
            </div>
          </div>
          <input class="input" id="ex-lib-search" value="${esc(libSearchQuery)}" placeholder="Search 876+ exercises by name, muscle or equipment..." />
          <div id="ex-lib-results" class="stack-sm">
            ${exercisesCache.length
              ? (renderGroupedExerciseHtml(libRes) || '<p class="card-sub">No matching exercises found.</p>')
              : '<p class="card-sub">Loading 876+ exercises...</p>'}
          </div>
        </section>
      `;
      })() : ''}
    `;
  }

  function renderProgressTab() {
    const p = state.profile;
    const unit = p.weightUnit;
    const fi = cmToFtIn(p.heightCm);
    const totalSets = state.history.reduce((a, h) => a + (h.completedSets || 0), 0);
    const targets = getMacroTargets();
    const review = L.weeklyReview({
      history: state.history,
      measurements: state.measurements,
      logs: state.nutritionLogs,
      planned: (state.settings.trainingWeekdays || []).length,
      targetCalories: targets.calories,
      targetProtein: targets.protein,
      goal: p.goal,
      endKey: todayKey(),
      foodEndKey: L.addDays(todayKey(), -1), // today is still being logged
    });
    const trend = L.weightTrend(state.measurements);
    const latestTrend = trend.length ? trend[trend.length - 1] : null;
    const change = review.weightChange;
    const statusClass = { low: 'fill-amber', good: 'fill-emerald', high: 'fill-orange' };
    const statusWord = { low: 'low', good: 'on track', high: 'a lot' };

    return `
      <section class="card card-hero stack-sm" id="weekly-review">
        <div class="card-eyebrow">YOUR WEEK • LAST 7 DAYS</div>
        <h2 class="card-title">${review.workoutsDone}${review.workoutsPlanned ? ` / ${review.workoutsPlanned}` : ''} workout${review.workoutsDone === 1 && !review.workoutsPlanned ? '' : 's'} • ${review.prCount} record${review.prCount === 1 ? '' : 's'}</h2>
        <div class="macro-grid">
          <div class="metric-tile"><div class="metric-label">Volume</div><div class="metric-val tabular">${Math.round(review.totalVolume).toLocaleString()} ${esc(unit)}</div></div>
          <div class="metric-tile"><div class="metric-label">Avg food (${review.daysFoodLogged} full days)</div><div class="metric-val tabular">${review.daysFoodLogged ? `${review.avgCalories} kcal` : '—'}</div></div>
          <div class="metric-tile"><div class="metric-label">Weight trend</div><div class="metric-val tabular">${change == null ? '—' : `${change > 0 ? '+' : ''}${change} kg`}</div></div>
        </div>
        ${review.daysFoodLogged ? `<div class="card-sub tabular">Protein averaged ${review.avgProtein}g against ${targets.protein}g.</div>` : ''}
        ${review.topLift ? `<div class="card-sub tabular">Best gain: ${esc(review.topLift.exerciseName)}, ${L.formatWeight(Math.round(review.topLift.from * 10) / 10)} → ${L.formatWeight(Math.round(review.topLift.to * 10) / 10)} ${esc(unit)} estimated 1-rep max.</div>` : ''}
        ${review.cardioMinutes ? `<div class="card-sub tabular">${review.cardioMinutes} min of cardio.</div>` : ''}
        <div class="coach-line" id="review-suggestion"><strong>Next step:</strong> ${esc(review.suggestion)}</div>
      </section>

      <section class="card stack-sm" id="muscle-sets">
        <div class="row-between">
          <h3 class="card-title">Sets per Muscle</h3>
          <span class="badge badge-cyan">last 7 days</span>
        </div>
        ${review.volumes.length ? review.volumes.slice().reverse().map((v) => `
          <div class="muscle-row">
            <div class="row-between">
              <span class="muscle-name">${esc(v.muscle)}</span>
              <span class="card-sub tabular">${v.sets} set${v.sets === 1 ? '' : 's'} • ${statusWord[v.status]}</span>
            </div>
            <div class="progress-track"><div class="progress-fill ${statusClass[v.status]}" style="width:${Math.min(100, Math.round((v.sets / L.HIGH_SETS) * 100))}%"></div></div>
          </div>
        `).join('') : '<p class="card-sub">Finish a workout to see how many hard sets each muscle got.</p>'}
        <p class="card-sub">${L.LOW_SETS}–${L.HIGH_SETS} hard sets a week per muscle is the usual guide.</p>
      </section>

      <section class="card stack-sm">
        <div class="card-eyebrow">ALL TIME</div>
        <div class="macro-grid">
          <div class="metric-tile"><div class="metric-label">Workouts</div><div class="metric-val tabular">${state.history.length}</div></div>
          <div class="metric-tile"><div class="metric-label">Total Sets</div><div class="metric-val tabular">${totalSets}</div></div>
          <div class="metric-tile"><div class="metric-label">Height</div><div class="metric-val tabular">${fi.ft}ft ${fi.inch}in</div></div>
        </div>
      </section>

      <section class="card stack-sm">
        <div class="row-between">
          <h3 class="card-title">Log Body Weight</h3>
          <span class="badge badge-cyan tabular">Current: ${p.weightKg} kg</span>
        </div>
        <div class="row-gap">
          <input class="input" id="bw-input" type="number" step="0.1" placeholder="Weight in kg" value="${p.weightKg}" />
          <button class="btn btn-primary btn-sm" id="btn-log-bw">Save</button>
        </div>
        ${latestTrend && trend.length >= 2 ? `<div class="card-sub tabular" id="weight-trend-line">Trend weight ${latestTrend.trend} kg over ${trend.length} weigh-ins. It smooths out day-to-day swings.</div>` : '<div class="card-sub">Weigh in a few times a week to see your trend and unlock the adaptive target.</div>'}
        <button class="btn btn-ghost btn-sm btn-full" id="btn-prog-targets">Calorie Targets &amp; Training Days</button>
      </section>

      <section class="card stack-sm">
        <div class="row-between">
          <h3 class="card-title">Recent Workouts</h3>
          <button class="btn btn-ghost btn-sm" id="btn-prog-sync">Cloud Sync</button>
        </div>
        ${state.history.slice(0, 12).map((h) => `
          <div class="list-item" data-open-wk="${esc(h.id)}" style="cursor:pointer">
            <div>
              <strong>${esc(h.name)}</strong>
              <div class="card-sub tabular">${esc(L.dayLabel(h.dateKey, todayKey()))} • ${h.completedSets} sets • ${(h.totalVolume || 0).toLocaleString()} ${esc(unit)}${h.prCount ? ` • ${h.prCount} PR` : ''}</div>
            </div>
            <span class="badge badge-emerald">${h.durationMin || 1}m</span>
          </div>
        `).join('') || '<p class="card-sub">No completed workouts yet — finish your first session to see stats here!</p>'}
      </section>

      <section class="card stack-sm">
        <h3 class="card-title">Quick Settings</h3>
        <div class="btn-grid-2">
          <button class="btn btn-ghost" id="btn-prog-profile">Edit Profile (ft/in)</button>
          <button class="btn btn-ghost" id="btn-prog-install">iPhone Install Guide</button>
        </div>
      </section>
    `;
  }

  // ==================== MAIN RENDER & BINDING ====================
  function render() {
    renderedDay = todayKey();
    const main = document.getElementById('main-content');
    const liveBadge = document.getElementById('live-workout-badge');
    liveBadge.classList.toggle('hidden', !state.activeWorkout);

    const installTopBtn = document.getElementById('btn-top-install');
    installTopBtn.classList.toggle('hidden', isStandaloneMode() || (!isIosSafari() && !deferredInstallPrompt));

    document.querySelectorAll('.nav-btn').forEach((b) => {
      b.classList.toggle('active', b.dataset.tab === currentTab);
    });

    if (currentTab === 'today') main.innerHTML = renderTodayTab();
    else if (currentTab === 'workout') {
      main.innerHTML = renderWorkoutTab();
      if (state.activeWorkout && !exercisesCache.length && !render.libraryAsked) {
        render.libraryAsked = true;
        ensureExercisesLoaded().then((list) => {
          const typing = document.activeElement && document.activeElement.tagName === 'INPUT';
          if (list.length && currentTab === 'workout' && !typing) render();
        });
      }
    }
    else if (currentTab === 'meals') main.innerHTML = renderMealsTab();
    else if (currentTab === 'plans') main.innerHTML = renderPlansTab();
    else if (currentTab === 'progress') main.innerHTML = renderProgressTab();

    bindCurrentTabEvents(main);
  }

  function bindCurrentTabEvents(main) {
    // Shared water buttons
    main.querySelectorAll('[data-water]').forEach((b) => {
      b.onclick = () => addWater(Number(b.dataset.water));
    });

    // Start routine buttons
    main.querySelectorAll('[data-start-routine]').forEach((b) => {
      b.onclick = () => {
        const r = state.plan.routines[Number(b.dataset.startRoutine)];
        if (r) startRoutineWorkout(r);
      };
    });

    if (currentTab === 'today') {
      const bInst = main.querySelector('#btn-banner-install');
      if (bInst) bInst.onclick = openIosInstallModal;
      const bScan = main.querySelector('#today-scan-btn');
      if (bScan) bScan.onclick = () => openBarcodeModal(L.mealSlotForHour(new Date().getHours()), 'scan');
      const bRec = main.querySelector('#today-recipes-btn');
      if (bRec) bRec.onclick = () => { currentTab = 'meals'; mealsSubTab = 'cooking'; render(); };
      const bRem = main.querySelector('#btn-manage-rem');
      if (bRem) bRem.onclick = openRemindersModal;
      main.querySelectorAll('[data-toggle-rem]').forEach((row) => {
        row.onclick = () => toggleReminder(row.dataset.toggleRem);
      });
      const bWk = main.querySelector('#today-start-wk');
      if (bWk) {
        bWk.onclick = () => {
          if (state.activeWorkout) { currentTab = 'workout'; render(); }
          else {
            const next = state.plan.routines[L.nextRoutineIndex(state.plan, state.history)];
            if (next) startRoutineWorkout(next);
            else startEmptyWorkout();
          }
        };
      }
      const bFit = main.querySelector('#btn-today-fitbit-sync');
      if (bFit) bFit.onclick = syncFitbitNow;
    }

    if (currentTab === 'workout') {
      const bEmpty = main.querySelector('#btn-start-empty');
      if (bEmpty) bEmpty.onclick = startEmptyWorkout;
      const bFin = main.querySelector('#btn-finish-wk');
      if (bFin) bFin.onclick = finishActiveWorkout;
      const bDisc = main.querySelector('#btn-discard-wk');
      if (bDisc) bDisc.onclick = () => { state.activeWorkout = null; saveState(); render(); showToast('Workout discarded'); };
      main.querySelectorAll('[data-rest]').forEach((b) => {
        b.onclick = () => startRestTimer(Number(b.dataset.rest));
      });
      const bindSetField = (attr, key, field) => {
        main.querySelectorAll(`[${attr}]`).forEach((inp) => {
          inp.oninput = () => {
            const [ei, si] = inp.dataset[key].split(':').map(Number);
            state.activeWorkout.exercises[ei].sets[si][field] = inp.value;
            saveState();
          };
        });
      };
      bindSetField('data-set-w', 'setW', 'weight');
      bindSetField('data-set-r', 'setR', 'reps');
      bindSetField('data-set-min', 'setMin', 'minutes');
      bindSetField('data-set-dist', 'setDist', 'distance');
      main.querySelectorAll('[data-set-done]').forEach((b) => {
        b.onclick = () => {
          const [ei, si] = b.dataset.setDone.split(':').map(Number);
          const exercises = state.activeWorkout.exercises;
          const ex = exercises[ei];
          const st = ex.sets[si];
          st.done = !st.done;
          if (st.done && !ex.cardio && String(st.weight).trim() === '') {
            // An empty weight box shows the suggested weight; ticking the set accepts it
            const hint = Number(b.closest('.set-row').querySelector('[data-set-w]').placeholder);
            if (hint > 0) st.weight = String(hint);
          }
          saveState();
          // In a superset the rest comes after the last exercise of the group
          if (st.done && !ex.cardio && !L.supersetContinues(exercises, ei)) startRestTimer(90);
          render();
        };
      });
      main.querySelectorAll('[data-add-set]').forEach((b) => {
        b.onclick = () => {
          const ex = state.activeWorkout.exercises[Number(b.dataset.addSet)];
          const prev = ex.sets[ex.sets.length - 1] || blankSet(L.parseRepRange(ex.targetReps || 10)[0], ex.cardio);
          ex.sets.push(ex.cardio ? blankSet(0, true) : { weight: prev.weight, reps: prev.reps, done: false });
          saveState();
          render();
        };
      });
      main.querySelectorAll('[data-swap-wk]').forEach((b) => {
        b.onclick = () => {
          const ei = Number(b.dataset.swapWk);
          openSwapExerciseModal('workout', state.activeWorkout.routineId, ei, state.activeWorkout.exercises[ei]);
        };
      });
      main.querySelectorAll('[data-plates]').forEach((b) => {
        b.onclick = () => {
          const ex = state.activeWorkout.exercises[Number(b.dataset.plates)];
          const next = ex.sets.find((st) => !st.done && Number(st.weight) > 0) || ex.sets.find((st) => Number(st.weight) > 0);
          const card = b.closest('[data-ex-card]');
          const hint = card ? Number((card.querySelector('[data-set-w]') || {}).placeholder) : 0;
          openPlateModal(next ? Number(next.weight) : hint);
        };
      });
      main.querySelectorAll('[data-ex-history]').forEach((b) => {
        b.onclick = () => openExerciseHistoryModal(state.activeWorkout.exercises[Number(b.dataset.exHistory)]);
      });
      main.querySelectorAll('[data-ex-mode]').forEach((b) => {
        b.onclick = () => {
          const wk = state.activeWorkout;
          const ex = wk.exercises[Number(b.dataset.exMode)];
          const filled = ex.sets.filter((x) => x.done || [x.weight, x.minutes, x.distance].some((v) => v !== '' && v != null)).length;
          if (filled && !window.confirm(`Switching clears the ${filled} set${filled === 1 ? '' : 's'} you have filled in for ${ex.name}. Switch anyway?`)) return;
          ex.cardio = !ex.cardio;
          const reps = L.parseRepRange(ex.targetReps || 10)[0];
          ex.sets = ex.sets.map(() => blankSet(reps, ex.cardio));
          const inPlan = planExercise(wk.routineId, ex.id);
          if (inPlan) inPlan.cardio = ex.cardio; // remembered for next time
          saveState();
          render();
        };
      });
      main.querySelectorAll('[data-ex-link]').forEach((b) => {
        b.onclick = () => {
          const wk = state.activeWorkout;
          wk.exercises = L.toggleSupersetWithNext(wk.exercises, Number(b.dataset.exLink));
          saveState();
          render();
        };
      });
      main.querySelectorAll('[data-stall-fix]').forEach((b) => {
        b.onclick = () => {
          const [idx, fix] = b.dataset.stallFix.split(':');
          applyStallFix(Number(idx), fix);
        };
      });
      const bAddEx = main.querySelector('#btn-add-wk-exercise');
      if (bAddEx) {
        bAddEx.onclick = () => openExercisePicker('Add Exercise', (picked) => {
          if (!state.activeWorkout) return;
          state.activeWorkout.exercises.push({
            ...picked,
            supersetGroup: null,
            targetReps: '10',
            sets: [0, 1, 2].map(() => blankSet(10, picked.cardio)),
          });
          saveState();
          render();
        });
      }
    }

    if (currentTab === 'meals') {
      main.querySelectorAll('[data-msub]').forEach((b) => {
        b.onclick = () => { mealsSubTab = b.dataset.msub; render(); };
      });
      const foodOpts = () => ({ dateKey: mealsDay() });
      const defaultSlot = () => (mealsDay() === todayKey() ? L.mealSlotForHour(new Date().getHours()) : 'snacks');
      main.querySelectorAll('[data-open-scan]').forEach((b) => {
        b.onclick = () => openBarcodeModal(defaultSlot(), b.dataset.openScan, foodOpts());
      });
      const btnMfp = main.querySelector('#btn-open-mfp');
      if (btnMfp) btnMfp.onclick = () => openMyFitnessPalModal('csv');
      const btnTargets = main.querySelector('#btn-open-targets');
      if (btnTargets) btnTargets.onclick = openTargetsModal;
      const goDay = (key) => { mealsPastDay = key >= todayKey() ? null : key; render(); };
      const bPrev = main.querySelector('#meals-prev');
      if (bPrev) bPrev.onclick = () => goDay(L.addDays(mealsDay(), -1));
      const bNext = main.querySelector('#meals-next');
      if (bNext) bNext.onclick = () => goDay(L.addDays(mealsDay(), 1));
      const bToday = main.querySelector('#meals-today');
      if (bToday) bToday.onclick = () => goDay(todayKey());
      main.querySelectorAll('[data-slot-scan]').forEach((b) => {
        b.onclick = () => openBarcodeModal(b.dataset.slotScan, 'search', foodOpts());
      });
      main.querySelectorAll('[data-edit-food]').forEach((row) => {
        row.onclick = () => openEditEntryModal(row.dataset.editFood);
      });
      main.querySelectorAll('[data-del-food]').forEach((b) => {
        b.onclick = (ev) => {
          ev.stopPropagation();
          const target = state.nutritionLogs.find((e) => e.id === b.dataset.delFood);
          if (isPhoneFood(target)) { showToast('Logged in the phone app: delete it there'); return; }
          state.nutritionLogs = state.nutritionLogs.filter((e) => e.id !== b.dataset.delFood);
          saveState();
          render();
        };
      });
      main.querySelectorAll('[data-copy-slot]').forEach((b) => {
        b.onclick = () => {
          const from = getDayNutrition(L.addDays(mealsDay(), -1)).entries.filter((e) => e.mealSlot === b.dataset.copySlot);
          // Oldest first so the copies keep the order they were eaten in
          from.slice().reverse().forEach((e) => {
            const { id, externalId, source, ...rest } = e;
            addFoodEntry({ ...rest, dateKey: mealsDay() });
          });
          render();
          showToast(`Copied ${from.length} item${from.length === 1 ? '' : 's'}`);
        };
      });
      main.querySelectorAll('[data-save-slot]').forEach((b) => {
        b.onclick = () => {
          const items = getDayNutrition(mealsDay()).entries.filter((e) => e.mealSlot === b.dataset.saveSlot);
          openRecipeEditor({
            id: `meal_${Date.now()}`,
            name: '',
            portions: 1,
            ingredients: items.slice().reverse().map((e) => ({
              name: e.name,
              grams: e.product ? Number(e.grams) || 0 : 1,
              calories: Math.round(Number(e.calories) || 0),
              protein: Number(e.protein) || 0,
              carbs: Number(e.carbs) || 0,
              fat: Number(e.fat) || 0,
            })),
          }, () => { closeModal(); render(); });
        };
      });
    }

    if (currentTab === 'plans') {
      main.querySelectorAll('[data-psub]').forEach((b) => {
        b.onclick = async () => {
          plansSubTab = b.dataset.psub;
          render();
          if (plansSubTab === 'discover' && !programsCache.length) { await ensureProgramsLoaded(); render(); }
          if (plansSubTab === 'exercises' && !exercisesCache.length) { await ensureExercisesLoaded(); render(); }
        };
      });
      main.querySelectorAll('[data-swap-plan]').forEach((b) => {
        b.onclick = () => {
          const [rid, idxStr] = b.dataset.swapPlan.split(':');
          const r = state.plan.routines.find((x) => x.id === rid);
          if (r) openSwapExerciseModal('plan', rid, Number(idxStr), r.exercises[Number(idxStr)]);
        };
      });

      // ----- Routine editor -----
      main.querySelectorAll('[data-edit-routine]').forEach((b) => {
        b.onclick = () => { editingRoutineId = b.dataset.editRoutine; render(); };
      });
      const bAddRoutine = main.querySelector('#btn-add-routine');
      if (bAddRoutine) {
        bAddRoutine.onclick = () => {
          const routine = { id: `r_${Date.now()}`, name: `Routine ${state.plan.routines.length + 1}`, exercises: [] };
          state.plan.routines.push(routine);
          state.plan.customized = true;
          editingRoutineId = routine.id;
          saveState();
          render();
        };
      }
      const editing = state.plan.routines.find((r) => r.id === editingRoutineId);
      if (editing && main.querySelector('#routine-editor')) {
        const touch = (redraw = true) => {
          state.plan.customized = true;
          saveState();
          if (redraw) render();
        };
        main.querySelector('#rt-done').onclick = () => {
          if (!editing.name.trim()) editing.name = 'Routine';
          editingRoutineId = null;
          touch();
        };
        const nameEl = main.querySelector('#rt-name');
        nameEl.oninput = () => { editing.name = nameEl.value; touch(false); };
        main.querySelectorAll('[data-rt-sets]').forEach((inp) => {
          inp.oninput = () => {
            const v = Math.round(Number(inp.value));
            if (v >= 1 && v <= 10) { editing.exercises[Number(inp.dataset.rtSets)].sets = v; touch(false); }
          };
        });
        main.querySelectorAll('[data-rt-reps]').forEach((inp) => {
          inp.oninput = () => {
            const text = inp.value.trim().replace(/\s+/g, '');
            if (!/^\d{1,2}(-\d{1,2})?$/.test(text)) return; // a number or a range like 8-12
            const [lo, hi] = L.parseRepRange(text);
            if (lo < 1) return;
            editing.exercises[Number(inp.dataset.rtReps)].reps = lo === hi ? lo : `${lo}-${hi}`;
            touch(false);
          };
        });
        const move = (from, to) => {
          const list = editing.exercises;
          if (to < 0 || to >= list.length) return;
          list.splice(to, 0, list.splice(from, 1)[0]);
          editing.exercises = L.normalizeSupersets(list);
          touch();
        };
        main.querySelectorAll('[data-rt-up]').forEach((b) => {
          b.onclick = () => move(Number(b.dataset.rtUp), Number(b.dataset.rtUp) - 1);
        });
        main.querySelectorAll('[data-rt-down]').forEach((b) => {
          b.onclick = () => move(Number(b.dataset.rtDown), Number(b.dataset.rtDown) + 1);
        });
        main.querySelectorAll('[data-rt-del]').forEach((b) => {
          b.onclick = () => {
            editing.exercises.splice(Number(b.dataset.rtDel), 1);
            editing.exercises = L.normalizeSupersets(editing.exercises);
            touch();
          };
        });
        main.querySelectorAll('[data-rt-link]').forEach((b) => {
          b.onclick = () => {
            editing.exercises = L.toggleSupersetWithNext(editing.exercises, Number(b.dataset.rtLink));
            touch();
          };
        });
        main.querySelector('#rt-add-ex').onclick = () => openExercisePicker('Add to Routine', (picked) => {
          editing.exercises.push({ ...picked, sets: 3, reps: 10, supersetGroup: null });
          touch();
        });
        main.querySelector('#rt-delete').onclick = () => {
          if (!window.confirm(`Delete "${editing.name}" from your plan?`)) return;
          state.plan.routines = state.plan.routines.filter((r) => r.id !== editing.id);
          editingRoutineId = null;
          touch();
        };
      }

      main.querySelectorAll('[data-adopt-prog]').forEach((b) => {
        b.onclick = () => {
          const prog = programsCache[Number(b.dataset.adoptProg)];
          if (!prog) return;
          const routines = (prog.routines || []).map((r, i) => ({
            id: r.id || `r_${i}`,
            name: r.name || `Day ${i + 1}`,
            exercises: (r.exercises || []).map((ex) => ({
              id: ex.exerciseId || ex.id || ex.name,
              name: ex.exerciseName || ex.name || 'Exercise',
              muscle: ex.muscle || '',
              sets: ex.targetSets || ex.sets || 3,
              reps: ex.targetReps || ex.reps || 10,
            })),
          }));
          if (!routines.length) return;
          if (state.plan.customized && !window.confirm(`Replace your edited plan with ${prog.name}? The changes you made to "${state.plan.name}" will be lost.`)) return;
          state.plan = { name: prog.name, routines };
          editingRoutineId = null;
          saveState();
          plansSubTab = 'plan';
          render();
          showToast(`Adopted ${prog.name}!`);
        };
      });
      const updateLibResults = () => {
        const res = filterAndGroupExercises(exercisesCache, {
          query: libSearchQuery,
          bodyPart: libBodyPartFilter,
          equipType: libEquipFilter,
          maxItems: 80,
        });
        const box = main.querySelector('#ex-lib-results');
        if (box) {
          box.innerHTML = renderGroupedExerciseHtml(res) || '<p class="card-sub">No exercises matched.</p>';
        }
      };
      main.querySelectorAll('[data-lib-bp]').forEach((b) => {
        b.onclick = () => {
          libBodyPartFilter = b.dataset.libBp;
          main.querySelectorAll('[data-lib-bp]').forEach((x) => x.classList.toggle('active', x.dataset.libBp === libBodyPartFilter));
          updateLibResults();
        };
      });
      main.querySelectorAll('[data-lib-eq]').forEach((b) => {
        b.onclick = () => {
          libEquipFilter = b.dataset.libEq;
          main.querySelectorAll('[data-lib-eq]').forEach((x) => x.classList.toggle('active', x.dataset.libEq === libEquipFilter));
          updateLibResults();
        };
      });
      const exSearch = main.querySelector('#ex-lib-search');
      if (exSearch) {
        exSearch.oninput = () => {
          libSearchQuery = exSearch.value;
          updateLibResults();
        };
      }
    }

    if (currentTab === 'progress') {
      const btnBw = main.querySelector('#btn-log-bw');
      if (btnBw) {
        btnBw.onclick = () => {
          const v = Number(main.querySelector('#bw-input').value);
          if (!Number.isFinite(v) || v < 25 || v > 300) return;
          state.profile.weightKg = v;
          // One weigh-in a day: a second save replaces the first
          state.measurements = [
            { dateKey: todayKey(), weightKg: v },
            ...state.measurements.filter((m) => m.dateKey !== todayKey()),
          ].slice(0, 400);
          saveState();
          render();
          showToast(`Saved ${v} kg`);
        };
      }
      const btnSync = main.querySelector('#btn-prog-sync');
      if (btnSync) btnSync.onclick = openSyncModal;
      const btnProf = main.querySelector('#btn-prog-profile');
      if (btnProf) btnProf.onclick = openOnboardingModal;
      const btnInst = main.querySelector('#btn-prog-install');
      if (btnInst) btnInst.onclick = openIosInstallModal;
      const btnTargets = main.querySelector('#btn-prog-targets');
      if (btnTargets) btnTargets.onclick = openTargetsModal;
      main.querySelectorAll('[data-open-wk]').forEach((row) => {
        row.onclick = () => {
          const record = state.history.find((h) => h.id === row.dataset.openWk);
          if (record) openWorkoutSummary(record, false);
        };
      });
    }
  }

  // ==================== BOOTSTRAP ====================
  async function init() {
    // Register Service Worker for offline PWA + Home Screen launch
    if ('serviceWorker' in navigator) {
      navigator.serviceWorker.register('/sw.js').catch(() => {});
    }

    window.addEventListener('beforeinstallprompt', (e) => {
      e.preventDefault();
      deferredInstallPrompt = e;
      render();
    });

    // Listen for Clean Cooking recipe log bridge
    window.addEventListener('message', (event) => {
      const d = event.data;
      if (d && d.type === 'ironpulse_log_recipe' && d.name) {
        state.nutritionLogs.unshift({
          id: `recipe_${Date.now()}`,
          dateKey: todayKey(),
          mealSlot: d.mealSlot || 'lunch',
          name: d.name,
          brand: 'Clean Cooking',
          grams: 100,
          calories: Number(d.calories) || 0,
          protein: Number(d.protein) || 0,
          carbs: Number(d.carbs) || 0,
          fat: Number(d.fat) || 0,
        });
        saveState();
        showToast(`Logged ${d.name} to Meals!`);
      }
    });

    // Top bar & bottom nav listeners
    document.getElementById('btn-top-scan').onclick = () => openBarcodeModal(L.mealSlotForHour(new Date().getHours()), 'scan');
    document.getElementById('btn-top-install').onclick = openIosInstallModal;
    document.getElementById('live-workout-badge').onclick = () => { currentTab = 'workout'; render(); };

    const menuPop = document.getElementById('top-menu-popover');
    document.getElementById('btn-top-menu').onclick = (e) => {
      e.stopPropagation();
      menuPop.classList.toggle('hidden');
    };
    document.addEventListener('click', () => menuPop.classList.add('hidden'));
    menuPop.querySelectorAll('[data-menu]').forEach((item) => {
      item.onclick = () => {
        menuPop.classList.add('hidden');
        const m = item.dataset.menu;
        if (m === 'guide') openFeatureGuideModal();
        else if (m === 'ios-install') openIosInstallModal();
        else if (m === 'reminders') openRemindersModal();
        else if (m === 'sync') openSyncModal();
        else if (m === 'mfp') openMyFitnessPalModal('csv');
        else if (m === 'targets') openTargetsModal();
        else if (m === 'settings' || m === 'onboarding') openOnboardingModal();
      };
    });

    document.querySelectorAll('.nav-btn').forEach((b) => {
      b.onclick = () => {
        currentTab = b.dataset.tab;
        render();
      };
    });

    // Pull any synced MyFitnessPal / Health Connect / Apple Health meals if signed in
    if (state.auth.token) {
      syncCloudNutrition().then((n) => { if (n > 0) render(); scheduleFoodUpload(1000); });
    }

    // Handle PWA Home Screen Shortcuts
    const params = new URLSearchParams(window.location.search);
    const action = params.get('action');
    if (action === 'water500') addWater(500);
    else if (action === 'workout') currentTab = 'workout';
    else if (action === 'recipes') { currentTab = 'meals'; mealsSubTab = 'cooking'; }
    else if (action === 'scan') setTimeout(() => openBarcodeModal('snacks', 'scan'), 200);

    render();

    // Left open overnight: show the new day when the app comes back to the front
    let lastFoodPull = Date.now();
    document.addEventListener('visibilitychange', () => {
      if (document.visibilityState !== 'visible') return;
      // Back to the front: pick up food logged in the phone app meanwhile (at most once a minute)
      if (state.auth.token && Date.now() - lastFoodPull > 60000) {
        lastFoodPull = Date.now();
        syncCloudNutrition().then((n) => {
          const modalOpen = !document.getElementById('modal-root').classList.contains('hidden');
          if (n > 0 && !modalOpen) render();
        });
      }
      if (todayKey() === renderedDay) return;
      const modalOpen = !document.getElementById('modal-root').classList.contains('hidden');
      const typing = document.activeElement && ['INPUT', 'TEXTAREA'].includes(document.activeElement.tagName);
      if (!modalOpen && !typing) render();
    });

    if (!state.profile.hasCompletedOnboarding) {
      openOnboardingModal();
    }

    // Keep elapsed timer ticking if workout active
    elapsedInterval = setInterval(() => {
      if (state.activeWorkout && currentTab === 'workout') {
        const el = document.querySelector('.card-eyebrow');
        if (el && el.textContent.startsWith('ACTIVE SESSION')) {
          const mins = Math.floor((Date.now() - state.activeWorkout.startedAt) / 60000);
          el.textContent = `ACTIVE SESSION • ${mins} MIN`;
        }
      }
    }, 30000);
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
  else init();
})();
