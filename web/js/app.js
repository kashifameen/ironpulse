(() => {
  'use strict';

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
      fitbit: null,
      fitbitHistory: [],
      quoteOffset: 0,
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
      };
    } catch (_) {
      return defaultState();
    }
  }

  let state = loadState();
  let currentTab = 'today';
  let mealsSubTab = 'tracker'; // tracker | cooking
  let plansSubTab = 'plan'; // plan | discover | exercises
  let quotes = [];
  let exercisesCache = [];
  let programsCache = [];
  let deferredInstallPrompt = null;
  let activeScannerInstance = null;
  let restInterval = null;
  let restRemaining = 0;
  let elapsedInterval = null;

  function saveState() {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch (_) {}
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

  // Daily Macro Targets (Mifflin-St Jeor)
  function getMacroTargets() {
    const p = state.profile;
    const w = Math.max(40, Math.min(250, Number(p.weightKg) || 80));
    const h = Math.max(120, Math.min(230, Number(p.heightCm) || 175));
    const age = Math.max(15, Math.min(90, Number(p.age) || 28));
    const bmr = 10 * w + 6.25 * h - 5 * age + (p.sex === 'female' ? -161 : 5);
    const tdee = bmr * 1.5;
    let delta = 0;
    let goalLabel = 'Recomp';
    let proPerKg = 2.0;
    if (p.goal === 'cut') { delta = -450; goalLabel = 'Fat Loss'; proPerKg = 2.2; }
    else if (p.goal === 'bulk') { delta = 300; goalLabel = 'Lean Bulk'; proPerKg = 1.9; }
    else if (p.goal === 'maintain') { delta = 0; goalLabel = 'Maintain'; proPerKg = 1.8; }

    // Wearable activity bonus if synced today
    let activeBonus = 0;
    if (state.fitbit && state.fitbit.date === todayKey()) {
      const steps = Number(state.fitbit.steps) || 0;
      if (steps > 6000) activeBonus = Math.min(450, Math.round((steps - 6000) * 0.04));
    }

    const calories = Math.max(1400, Math.round(tdee + delta + activeBonus));
    const protein = Math.max(80, Math.min(300, Math.round(w * proPerKg)));
    const fat = Math.max(40, Math.round((calories * 0.25) / 9));
    const carbs = Math.max(50, Math.round((calories - protein * 4 - fat * 9) / 4));
    const waterGoalMl = Math.max(1500, Number(p.waterGoalMl) || 3000);
    return { calories, protein, carbs, fat, waterGoalMl, goalLabel, activeBonus };
  }

  function getTodayNutrition() {
    const t = todayKey();
    const entries = state.nutritionLogs.filter((e) => e.dateKey === t);
    const summary = entries.reduce(
      (acc, e) => ({
        calories: acc.calories + (Number(e.calories) || 0),
        protein: acc.protein + (Number(e.protein) || 0),
        carbs: acc.carbs + (Number(e.carbs) || 0),
        fat: acc.fat + (Number(e.fat) || 0),
      }),
      { calories: 0, protein: 0, carbs: 0, fat: 0 }
    );
    return { entries, summary };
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

  function getDailyQuote() {
    if (!quotes.length) {
      return {
        quote: 'Train the body with consistency; strength is built in the reps nobody sees.',
        author: 'IronPulse',
        category: 'Physical Discipline',
      };
    }
    const dayIdx = Math.floor(Date.now() / 86400000);
    const idx = (dayIdx + (state.quoteOffset || 0)) % quotes.length;
    return quotes[idx];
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

    // 3. IronPulse VPS FatSecret Proxy
    try {
      const fs = await apiFetch(`/api/v1/nutrition/fatsecret/barcode/${encodeURIComponent(code)}?region=GB`);
      if (fs && fs.name) {
        return {
          barcode: code,
          name: fs.name,
          brand: fs.brand || '',
          servingGrams: Number(fs.serving_grams) || 100,
          caloriesPer100g: Number(fs.calories_per_100g) || 0,
          proteinPer100g: Number(fs.protein_per_100g) || 0,
          carbsPer100g: Number(fs.carbs_per_100g) || 0,
          fatPer100g: Number(fs.fat_per_100g) || 0,
          nutriScore: null,
          ingredients: '',
          halalWarning: null,
          source: fs.source || 'FatSecret',
        };
      }
    } catch (_) {}

    throw new Error(`Barcode ${code} not found — add it to your Personal Vault!`);
  }

  async function searchFoodsMultiDb(query) {
    const q = String(query || '').trim();
    if (q.length < 2) return [];
    const results = [];

    // Local Vault matches first
    state.vaultFoods.forEach((f) => {
      if (f.name.toLowerCase().includes(q.toLowerCase()) || (f.brand || '').toLowerCase().includes(q.toLowerCase())) {
        results.push({ ...f, source: 'My Vault' });
      }
    });

    // Parallel OFF + VPS FatSecret
    const tasks = [
      fetch(`https://world.openfoodfacts.org/cgi/search.pl?search_terms=${encodeURIComponent(q)}&search_simple=1&action=process&json=1&page_size=10`)
        .then((r) => (r.ok ? r.json() : null))
        .then((j) => {
          (j?.products || []).forEach((p) => {
            const name = p.product_name_en || p.product_name;
            if (!name) return;
            const n = p.nutriments || {};
            const ing = p.ingredients_text_en || p.ingredients_text || '';
            results.push({
              barcode: p.code || '',
              name,
              brand: p.brands || '',
              servingGrams: parseFloat(p.serving_quantity) || 100,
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
      apiFetch(`/api/v1/nutrition/fatsecret/search?q=${encodeURIComponent(q)}&region=GB`)
        .then((j) => {
          (j?.items || j?.results || []).forEach((f) => {
            results.push({
              barcode: f.barcode || '',
              name: f.name,
              brand: f.brand || '',
              servingGrams: Number(f.serving_grams) || 100,
              caloriesPer100g: Number(f.calories_per_100g) || 0,
              proteinPer100g: Number(f.protein_per_100g) || 0,
              carbsPer100g: Number(f.carbs_per_100g) || 0,
              fatPer100g: Number(f.fat_per_100g) || 0,
              nutriScore: null,
              ingredients: '',
              halalWarning: null,
              source: 'FatSecret',
            });
          });
        })
        .catch(() => {}),
    ];
    await Promise.all(tasks);
    return results.slice(0, 20);
  }

  // ==================== WORKOUT ENGINE ====================
  function startRoutineWorkout(routine) {
    state.activeWorkout = {
      routineId: routine.id,
      name: routine.name,
      startedAt: Date.now(),
      exercises: routine.exercises.map((ex) => ({
        id: ex.id,
        name: ex.name,
        muscle: ex.muscle || '',
        sets: Array.from({ length: ex.sets || 3 }, () => ({
          weight: '',
          reps: String(ex.reps || 10),
          done: false,
        })),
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
    const completedSets = wk.exercises.reduce((s, ex) => s + ex.sets.filter((st) => st.done).length, 0);
    const totalVolume = wk.exercises.reduce(
      (sum, ex) => sum + ex.sets.filter((st) => st.done).reduce((a, st) => a + (Number(st.weight) || 0) * (Number(st.reps) || 0), 0),
      0
    );
    const record = {
      id: `wk_${Date.now()}`,
      name: wk.name,
      dateKey: todayKey(),
      startedAt: wk.startedAt,
      finishedAt: Date.now(),
      durationMin: Math.max(1, Math.round((Date.now() - wk.startedAt) / 60000)),
      completedSets,
      totalVolume: Math.round(totalVolume),
      exercises: wk.exercises,
    };
    state.history = [record, ...state.history].slice(0, 200);
    state.activeWorkout = null;
    clearInterval(restInterval);
    restRemaining = 0;
    saveState();

    // Push to VPS if signed in
    if (state.auth.token) {
      try {
        const flatSets = [];
        wk.exercises.forEach((ex) => {
          ex.sets.forEach((st, idx) => {
            if (st.done) {
              flatSets.push({
                exercise_id: ex.id,
                exercise_name: ex.name,
                set_number: idx + 1,
                weight: Number(st.weight) || 0,
                reps: Number(st.reps) || 0,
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

    currentTab = 'today';
    render();
    showToast(`Workout saved! ${completedSets} sets • ${record.totalVolume.toLocaleString()} ${state.profile.weightUnit}`);
  }

  // ==================== MODALS ====================
  function openModal(html, onBind) {
    stopActiveScanner();
    const root = document.getElementById('modal-root');
    root.innerHTML = `<div class="modal-sheet">${html}</div>`;
    root.classList.remove('hidden');
    root.onclick = (e) => {
      if (e.target === root) closeModal();
    };
    if (onBind) onBind(root);
  }

  function closeModal() {
    stopActiveScanner();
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
        <div class="list-item"><div><strong>Barcode Scanner &amp; Vault</strong><p class="card-sub">Tap the green scan icon in the top bar to scan food barcodes with your camera, search Open Food Facts + FatSecret, and log exact grams.</p></div></div>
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
          <input class="input" id="auth-user" placeholder="Username" autocomplete="username" />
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
        const username = root.querySelector('#auth-user').value.trim();
        const password = root.querySelector('#auth-pass').value;
        if (!username || !password) { statusEl.textContent = 'Enter username and password.'; return; }
        statusEl.textContent = 'Connecting...';
        try {
          const data = await apiFetch(endpoint, { method: 'POST', body: JSON.stringify({ username, password }) });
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
      const rows = await apiFetch('/api/v1/nutrition/logs?days=30');
      if (!Array.isArray(rows) || !rows.length) return 0;
      const existingKeys = new Set(
        state.nutritionLogs.map((e) => e.externalId || e.id)
      );
      let added = 0;
      rows.forEach((r) => {
        const key = r.external_id || `srv_${r.id}`;
        if (existingKeys.has(key)) {
          // Update macros if daily Apple Health summary changed
          const idx = state.nutritionLogs.findIndex((e) => (e.externalId || e.id) === key);
          if (idx >= 0) {
            state.nutritionLogs[idx].calories = Math.round(Number(r.calories) || 0);
            state.nutritionLogs[idx].protein = Math.round(Number(r.protein_g) || 0);
            state.nutritionLogs[idx].carbs = Math.round(Number(r.carbs_g) || 0);
            state.nutritionLogs[idx].fat = Math.round(Number(r.fat_g) || 0);
          }
          return;
        }
        existingKeys.add(key);
        state.nutritionLogs.push({
          id: `srv_${r.id}`,
          externalId: r.external_id || `srv_${r.id}`,
          dateKey: r.date_str || todayKey(),
          mealSlot: r.meal_slot || 'snacks',
          name: r.name || 'Synced Meal',
          calories: Math.round(Number(r.calories) || 0),
          protein: Math.round(Number(r.protein_g) || 0),
          carbs: Math.round(Number(r.carbs_g) || 0),
          fat: Math.round(Number(r.fat_g) || 0),
          source: r.source || 'cloud',
        });
        added += 1;
      });
      saveState();
      return added;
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
          <button class="btn btn-sm ${activeTab === 'android' ? 'btn-cyan' : 'btn-ghost'}" data-mfp-tab="android">Android HC</button>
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
            <div class="card-eyebrow">ANDROID HEALTH CONNECT (AUTOMATIC)</div>
            <p class="card-sub" style="line-height:1.55">
              IronPulse Android (v3.7.0+) automatically reads <strong>MyFitnessPal meals, macros, water &amp; weight</strong> directly from <strong>Android Health Connect</strong> every 30 minutes:<br/><br/>
              1. Open <strong>MyFitnessPal</strong> → <em>More → Apps &amp; Devices → Health Connect</em> → enable <strong>Write Nutrition, Hydration &amp; Weight</strong>.<br/>
              2. Open <strong>IronPulse Android</strong> → <em>Settings → Health Connect</em> → tap <strong>Grant Permissions</strong> (allow Nutrition, Hydration &amp; Weight).<br/>
              3. Every meal you log in MyFitnessPal will automatically populate your IronPulse <strong>Meals</strong>, <strong>Home Screen Macros Widget</strong>, and <strong>Web App</strong>!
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

  function openBarcodeModal(defaultSlot = 'snacks', initialTab = 'scan') {
    let tab = initialTab; // scan | search | quick
    let mealSlot = defaultSlot;
    let selectedProduct = null;
    let searchResults = [];

    function renderScannerModal() {
      stopActiveScanner();
      const slots = ['breakfast', 'lunch', 'dinner', 'snacks'];

      if (selectedProduct) {
        const prod = selectedProduct;
        let grams = prod.servingGrams || 100;
        const scale = (g) => {
          const f = Math.max(1, g) / 100;
          return {
            kcal: Math.round(prod.caloriesPer100g * f),
            pro: Math.round(prod.proteinPer100g * f * 10) / 10,
            carbs: Math.round(prod.carbsPer100g * f * 10) / 10,
            fat: Math.round(prod.fatPer100g * f * 10) / 10,
          };
        };
        const sc = scale(grams);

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
            <div class="metric-tile"><div class="metric-label">Calories</div><div class="metric-val tabular" id="m-kcal">${sc.kcal} kcal</div></div>
            <div class="metric-tile"><div class="metric-label">Protein</div><div class="metric-val tabular" id="m-pro">${sc.pro}g</div></div>
            <div class="metric-tile"><div class="metric-label">Carbs / Fat</div><div class="metric-val tabular" id="m-cf">${sc.carbs}g / ${sc.fat}g</div></div>
          </div>
          <div class="chip-row">
            ${slots.map((s) => `<button class="chip ${mealSlot === s ? 'active' : ''}" data-slot="${s}">${s[0].toUpperCase() + s.slice(1)}</button>`).join('')}
          </div>
          <div>
            <label class="field-label" for="grams-input">Portion (grams / ml — supports math e.g. 150+75)</label>
            <input class="input" id="grams-input" value="${Math.round(grams)}" />
          </div>
          <div class="chip-row">
            ${[50, 100, 150, 200, Math.round(prod.servingGrams || 100)].filter((v, i, a) => a.indexOf(v) === i).map((g) => `<button class="chip" data-preset-g="${g}">${g}g</button>`).join('')}
          </div>
          <div class="btn-grid-2">
            <button class="btn btn-ghost" id="btn-save-vault">Save to Vault</button>
            <button class="btn btn-primary" id="btn-log-prod">Log to ${mealSlot[0].toUpperCase() + mealSlot.slice(1)}</button>
          </div>
          <button class="btn btn-ghost btn-full btn-sm" id="btn-back-scan">← Scan Another</button>
        `, (root) => {
          root.querySelector('#modal-close').onclick = closeModal;
          root.querySelector('#btn-back-scan').onclick = () => { selectedProduct = null; renderScannerModal(); };
          root.querySelectorAll('[data-slot]').forEach((b) => {
            b.onclick = () => { mealSlot = b.dataset.slot; renderScannerModal(); };
          });
          const gInput = root.querySelector('#grams-input');
          const refreshNumbers = () => {
            const val = evalMath(gInput.value);
            grams = val && val > 0 ? val : (prod.servingGrams || 100);
            const s = scale(grams);
            root.querySelector('#m-kcal').textContent = `${s.kcal} kcal`;
            root.querySelector('#m-pro').textContent = `${s.pro}g`;
            root.querySelector('#m-cf').textContent = `${s.carbs}g / ${s.fat}g`;
          };
          gInput.oninput = refreshNumbers;
          root.querySelectorAll('[data-preset-g]').forEach((b) => {
            b.onclick = () => { gInput.value = b.dataset.presetG; refreshNumbers(); };
          });
          root.querySelector('#btn-save-vault').onclick = () => {
            state.vaultFoods = [prod, ...state.vaultFoods.filter((f) => f.barcode !== prod.barcode || !prod.barcode)].slice(0, 200);
            saveState();
            showToast('Saved to Personal Barcode Vault (0ms offline!)');
          };
          root.querySelector('#btn-log-prod').onclick = () => {
            const s = scale(grams);
            state.nutritionLogs.unshift({
              id: `food_${Date.now()}`,
              dateKey: todayKey(),
              mealSlot,
              name: prod.name,
              brand: prod.brand || '',
              grams: Math.round(grams),
              calories: s.kcal,
              protein: s.pro,
              carbs: s.carbs,
              fat: s.fat,
            });
            state.nutritionLogs = state.nutritionLogs.slice(0, 500);
            saveState();
            closeModal();
            render();
            showToast(`Logged ${prod.name} (${s.kcal} kcal)`);
          };
        });
        return;
      }

      openModal(`
        <div class="row-between">
          <h2 class="card-title">Barcode Scanner &amp; Food Log</h2>
          <button class="btn btn-ghost btn-sm" id="modal-close">Close</button>
        </div>
        <div class="btn-grid-3">
          <button class="btn btn-sm ${tab === 'scan' ? 'btn-cyan' : 'btn-ghost'}" data-btab="scan">Barcode</button>
          <button class="btn btn-sm ${tab === 'search' ? 'btn-cyan' : 'btn-ghost'}" data-btab="search">Search</button>
          <button class="btn btn-sm ${tab === 'quick' ? 'btn-cyan' : 'btn-ghost'}" data-btab="quick">Quick / Vault</button>
        </div>
        <div class="chip-row">
          ${slots.map((s) => `<button class="chip ${mealSlot === s ? 'active' : ''}" data-slot="${s}">${s[0].toUpperCase() + s.slice(1)}</button>`).join('')}
        </div>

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
            <input class="input" id="food-search-q" placeholder="Search Halal chicken, Greek yogurt, oats..." />
            <button class="btn btn-primary btn-sm" id="btn-food-search">Search</button>
          </div>
          <div id="search-results" class="stack-sm">
            ${searchResults.map((p, idx) => `
              <div class="list-item" data-pick-search="${idx}" style="cursor:pointer">
                <div>
                  <strong>${esc(p.name)}</strong>
                  <p class="card-sub">${Math.round(p.caloriesPer100g)} kcal • ${Math.round(p.proteinPer100g)}g P / 100g • ${esc(p.source)}</p>
                </div>
                <span class="badge badge-cyan">Select</span>
              </div>
            `).join('') || '<p class="card-sub">Searches Personal Vault, Open Food Facts &amp; FatSecret in parallel.</p>'}
          </div>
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
            <button class="btn btn-primary btn-full" id="btn-qm-log">Log Quick Macros</button>
          </div>
          ${state.vaultFoods.length ? `
            <div class="card-eyebrow" style="margin-top:8px">MY PERSONAL BARCODE VAULT (${state.vaultFoods.length})</div>
            <div class="stack-sm">
              ${state.vaultFoods.slice(0, 12).map((f, i) => `
                <div class="list-item" data-pick-vault="${i}" style="cursor:pointer">
                  <div><strong>${esc(f.name)}</strong><p class="card-sub">${Math.round(f.caloriesPer100g)} kcal • ${f.proteinPer100g}g P / 100g</p></div>
                  <span class="badge badge-emerald">Log</span>
                </div>
              `).join('')}
            </div>
          ` : ''}
        ` : ''}
      `, (root) => {
        root.querySelector('#modal-close').onclick = closeModal;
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
              ).catch((err) => {
                statusEl.textContent = 'Camera unavailable — allow camera access in Safari or type the barcode digits below.';
              });
            } catch (_) {
              statusEl.textContent = 'Camera unavailable — type barcode digits below.';
            }
          } else {
            statusEl.textContent = 'Offline camera fallback — type barcode digits below or search your Vault.';
          }
        }

        if (tab === 'search') {
          root.querySelector('#btn-food-search').onclick = async () => {
            const q = root.querySelector('#food-search-q').value.trim();
            if (q.length < 2) return;
            root.querySelector('#search-results').innerHTML = '<p class="card-sub">Searching databases...</p>';
            searchResults = await searchFoodsMultiDb(q);
            renderScannerModal();
          };
          root.querySelectorAll('[data-pick-search]').forEach((el) => {
            el.onclick = () => {
              selectedProduct = searchResults[Number(el.dataset.pickSearch)];
              renderScannerModal();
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
            state.nutritionLogs.unshift({
              id: `quick_${Date.now()}`,
              dateKey: todayKey(),
              mealSlot,
              name,
              brand: '',
              grams: 100,
              calories: kcal,
              protein: pro,
              carbs,
              fat,
            });
            saveState();
            closeModal();
            render();
            showToast(`Logged ${name} (${kcal} kcal)`);
          };
          root.querySelectorAll('[data-pick-vault]').forEach((el) => {
            el.onclick = () => {
              selectedProduct = state.vaultFoods[Number(el.dataset.pickVault)];
              renderScannerModal();
            };
          });
        }
      });
    }
    renderScannerModal();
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
            if (context === 'workout' && state.activeWorkout) {
              const old = state.activeWorkout.exercises[exerciseIdx];
              state.activeWorkout.exercises[exerciseIdx] = {
                ...old,
                id: chosen.id,
                name: chosen.name,
                muscle,
              };
            }
            if (alsoUpdatePlan && routineId) {
              state.plan.routines = state.plan.routines.map((r) => {
                if (r.id !== routineId) return r;
                const nextEx = [...r.exercises];
                if (nextEx[exerciseIdx]) {
                  nextEx[exerciseIdx] = { ...nextEx[exerciseIdx], id: chosen.id, name: chosen.name, muscle };
                }
                return { ...r, exercises: nextEx };
              });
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
    const quote = getDailyQuote();
    const todayDoneWk = state.history.find((h) => h.dateKey === t);
    const nextRoutine = state.plan.routines[0];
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
            <div class="card-eyebrow">DAILY FUEL • ${esc(targets.goalLabel)}</div>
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

      <!-- 100 Curated Physical Discipline Quotes -->
      <section class="card quote-card" id="quote-card">
        <div class="row-between">
          <div class="card-eyebrow" style="color:var(--accent-amber)">${esc(quote.category || 'DAILY DISCIPLINE')}</div>
          <span style="font-size:11px;color:var(--text-muted)">Tap for next</span>
        </div>
        <p class="quote-text">“${esc(quote.quote)}”</p>
        <div class="quote-author">— ${esc(quote.author)}</div>
      </section>
    `;
  }

  function renderWorkoutTab() {
    const wk = state.activeWorkout;
    if (!wk) {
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
                <h3 class="card-title">${esc(r.name)}</h3>
                <p class="card-sub">${r.exercises.length} exercises • ${r.exercises.map((e) => e.name).slice(0, 3).join(', ')}</p>
              </div>
              <button class="btn btn-cyan btn-sm" data-start-routine="${i}">Start</button>
            </div>
          </section>
        `).join('')}
      `;
    }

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

      ${wk.exercises.map((ex, exIdx) => `
        <section class="card stack-sm">
          <div class="row-between">
            <div>
              <h3 class="card-title">${esc(ex.name)}</h3>
              ${ex.muscle ? `<div class="card-sub">${esc(ex.muscle)}</div>` : ''}
            </div>
            <button class="btn btn-orange btn-sm" data-swap-wk="${exIdx}">⇄ Swap</button>
          </div>
          <div class="set-row" style="font-size:11px;color:var(--text-muted);font-weight:700">
            <div style="text-align:center">SET</div>
            <div style="text-align:center">${esc(state.profile.weightUnit.toUpperCase())}</div>
            <div style="text-align:center">REPS</div>
            <div style="text-align:center">DONE</div>
          </div>
          ${ex.sets.map((st, sIdx) => `
            <div class="set-row">
              <div class="set-num">${sIdx + 1}</div>
              <input class="set-input" type="number" step="0.5" placeholder="0" value="${esc(st.weight)}" data-set-w="${exIdx}:${sIdx}" />
              <input class="set-input" type="number" placeholder="10" value="${esc(st.reps)}" data-set-r="${exIdx}:${sIdx}" />
              <button class="set-done-btn ${st.done ? 'checked' : ''}" data-set-done="${exIdx}:${sIdx}">✓</button>
            </div>
          `).join('')}
          <button class="btn btn-ghost btn-sm" data-add-set="${exIdx}">+ Add Set</button>
        </section>
      `).join('')}

      <button class="btn btn-cyan btn-full" id="btn-add-wk-exercise">+ Add Exercise from 876+ Library</button>
    `;
  }

  function renderMealsTab() {
    const targets = getMacroTargets();
    const { entries, summary } = getTodayNutrition();
    const waterMl = getTodayWater();
    const slots = [
      ['breakfast', 'Breakfast'],
      ['lunch', 'Lunch'],
      ['dinner', 'Dinner'],
      ['snacks', 'Snacks'],
    ];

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
        <section class="card card-hero stack-sm">
          <div class="row-between">
            <div>
              <div class="card-eyebrow">TODAY'S MACROS</div>
              <div class="hero-number tabular">${summary.calories} <span style="font-size:15px;color:var(--text-secondary)">/ ${targets.calories} kcal</span></div>
            </div>
            <span class="badge badge-emerald tabular">${Math.round(summary.protein)}g P</span>
          </div>
          <div class="btn-grid-3">
            <button class="btn btn-primary btn-sm" data-open-scan="scan">Scan Barcode</button>
            <button class="btn btn-ghost btn-sm" data-open-scan="search">Search Food</button>
            <button class="btn btn-ghost btn-sm" data-open-scan="quick">Quick Add</button>
          </div>
          <button class="btn btn-cyan btn-sm btn-full" id="btn-open-mfp">MyFitnessPal &amp; Apple Health Sync</button>
        </section>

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

        ${slots.map(([key, label]) => {
          const slotItems = entries.filter((e) => e.mealSlot === key);
          const slotCals = slotItems.reduce((a, e) => a + (Number(e.calories) || 0), 0);
          return `
            <section class="card stack-sm">
              <div class="row-between">
                <div>
                  <h3 class="card-title">${label}</h3>
                  <div class="card-sub tabular">${slotCals} kcal</div>
                </div>
                <button class="btn btn-ghost btn-sm" data-slot-scan="${key}">+ Add</button>
              </div>
              ${slotItems.map((e) => `
                <div class="list-item">
                  <div>
                    <strong>${esc(e.name)}</strong>
                    <div class="card-sub tabular">${e.calories} kcal • ${e.protein}g P • ${e.carbs}g C • ${e.fat}g F</div>
                  </div>
                  <button class="btn btn-danger btn-sm" data-del-food="${esc(e.id)}">×</button>
                </div>
              `).join('') || '<div class="card-sub">Nothing logged yet</div>'}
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
          <div class="card-eyebrow">ACTIVE PLAN</div>
          <h2 class="card-title">${esc(state.plan.name)}</h2>
          <p class="card-sub">Tap <strong>⇄ Swap</strong> on any exercise to customize your plan anytime.</p>
        </section>
        ${state.plan.routines.map((r, rIdx) => `
          <section class="card stack-sm">
            <div class="row-between">
              <h3 class="card-title">${esc(r.name)}</h3>
              <button class="btn btn-primary btn-sm" data-start-routine="${rIdx}">Start</button>
            </div>
            ${r.exercises.map((ex, exIdx) => `
              <div class="list-item">
                <div>
                  <strong>${esc(ex.name)}</strong>
                  <div class="card-sub">${ex.sets || 3} × ${ex.reps || 10} ${ex.muscle ? `• ${esc(ex.muscle)}` : ''}</div>
                </div>
                <button class="btn btn-orange btn-sm" data-swap-plan="${esc(r.id)}:${exIdx}">⇄ Swap</button>
              </div>
            `).join('')}
          </section>
        `).join('')}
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
    const fi = cmToFtIn(p.heightCm);
    const totalSets = state.history.reduce((a, h) => a + (h.completedSets || 0), 0);

    return `
      <section class="card card-hero stack-sm">
        <div class="card-eyebrow">TRAINING SUMMARY</div>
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
      </section>

      <section class="card stack-sm">
        <div class="row-between">
          <h3 class="card-title">Recent Workouts</h3>
          <button class="btn btn-ghost btn-sm" id="btn-prog-sync">Cloud Sync</button>
        </div>
        ${state.history.slice(0, 12).map((h) => `
          <div class="list-item">
            <div>
              <strong>${esc(h.name)}</strong>
              <div class="card-sub tabular">${esc(h.dateKey)} • ${h.completedSets} sets • ${(h.totalVolume || 0).toLocaleString()} ${esc(p.weightUnit)}</div>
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
    const main = document.getElementById('main-content');
    const liveBadge = document.getElementById('live-workout-badge');
    liveBadge.classList.toggle('hidden', !state.activeWorkout);

    const installTopBtn = document.getElementById('btn-top-install');
    installTopBtn.classList.toggle('hidden', isStandaloneMode() || (!isIosSafari() && !deferredInstallPrompt));

    document.querySelectorAll('.nav-btn').forEach((b) => {
      b.classList.toggle('active', b.dataset.tab === currentTab);
    });

    if (currentTab === 'today') main.innerHTML = renderTodayTab();
    else if (currentTab === 'workout') main.innerHTML = renderWorkoutTab();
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
      if (bScan) bScan.onclick = () => openBarcodeModal('snacks', 'scan');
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
          else if (state.plan.routines[0]) startRoutineWorkout(state.plan.routines[0]);
          else startEmptyWorkout();
        };
      }
      const bFit = main.querySelector('#btn-today-fitbit-sync');
      if (bFit) bFit.onclick = syncFitbitNow;
      const qCard = main.querySelector('#quote-card');
      if (qCard) qCard.onclick = () => { state.quoteOffset = (state.quoteOffset || 0) + 1; saveState(); render(); };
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
      main.querySelectorAll('[data-set-w]').forEach((inp) => {
        inp.oninput = () => {
          const [ei, si] = inp.dataset.setW.split(':').map(Number);
          state.activeWorkout.exercises[ei].sets[si].weight = inp.value;
          saveState();
        };
      });
      main.querySelectorAll('[data-set-r]').forEach((inp) => {
        inp.oninput = () => {
          const [ei, si] = inp.dataset.setR.split(':').map(Number);
          state.activeWorkout.exercises[ei].sets[si].reps = inp.value;
          saveState();
        };
      });
      main.querySelectorAll('[data-set-done]').forEach((b) => {
        b.onclick = () => {
          const [ei, si] = b.dataset.setDone.split(':').map(Number);
          const st = state.activeWorkout.exercises[ei].sets[si];
          st.done = !st.done;
          saveState();
          if (st.done) startRestTimer(90);
          render();
        };
      });
      main.querySelectorAll('[data-add-set]').forEach((b) => {
        b.onclick = () => {
          const ei = Number(b.dataset.addSet);
          const sets = state.activeWorkout.exercises[ei].sets;
          const prev = sets[sets.length - 1] || { weight: '', reps: '10' };
          sets.push({ weight: prev.weight, reps: prev.reps, done: false });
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
      const bAddEx = main.querySelector('#btn-add-wk-exercise');
      if (bAddEx) {
        bAddEx.onclick = async () => {
          await ensureExercisesLoaded();
          let bodyPart = 'All';
          let equipType = 'All';
          openModal(`
            <div class="row-between"><h2 class="card-title">Add Exercise</h2><button class="btn btn-ghost btn-sm" id="modal-close">Close</button></div>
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
              const res = filterAndGroupExercises(exercisesCache, {
                query: rawQ,
                bodyPart,
                equipType,
                maxItems: 60,
              });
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
              if (rowsHtml && customHtml && res.flatItems.length < 5) {
                listEl.innerHTML += customHtml;
              }
              listEl.querySelectorAll('[data-pick-add]').forEach((row) => {
                row.onclick = () => {
                  const chosen = res.flatItems[Number(row.dataset.pickAdd)];
                  if (!chosen) return;
                  state.activeWorkout.exercises.push({
                    id: chosen.id,
                    name: chosen.name,
                    muscle: (chosen.primary_muscles || [])[0] || '',
                    sets: [{ weight: '', reps: '10', done: false }, { weight: '', reps: '10', done: false }, { weight: '', reps: '10', done: false }],
                  });
                  saveState();
                  closeModal();
                  render();
                };
              });
              const customBtn = listEl.querySelector('#pick-add-custom');
              if (customBtn) {
                customBtn.onclick = () => {
                  const customName = inp.value.trim();
                  if (!customName) return;
                  state.activeWorkout.exercises.push({
                    id: `custom_${Date.now()}`,
                    name: customName,
                    muscle: 'custom',
                    sets: [{ weight: '', reps: '10', done: false }, { weight: '', reps: '10', done: false }, { weight: '', reps: '10', done: false }],
                  });
                  saveState();
                  closeModal();
                  render();
                };
              }
            };
            inp.oninput = draw;
            drawChips();
            draw();
          });
        };
      }
    }

    if (currentTab === 'meals') {
      main.querySelectorAll('[data-msub]').forEach((b) => {
        b.onclick = () => { mealsSubTab = b.dataset.msub; render(); };
      });
      main.querySelectorAll('[data-open-scan]').forEach((b) => {
        b.onclick = () => openBarcodeModal('snacks', b.dataset.openScan);
      });
      const btnMfp = main.querySelector('#btn-open-mfp');
      if (btnMfp) btnMfp.onclick = () => openMyFitnessPalModal('csv');
      main.querySelectorAll('[data-slot-scan]').forEach((b) => {
        b.onclick = () => openBarcodeModal(b.dataset.slotScan, 'scan');
      });
      main.querySelectorAll('[data-del-food]').forEach((b) => {
        b.onclick = () => {
          state.nutritionLogs = state.nutritionLogs.filter((e) => e.id !== b.dataset.delFood);
          saveState();
          render();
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
          if (routines.length) {
            state.plan = { name: prog.name, routines };
            saveState();
            plansSubTab = 'plan';
            render();
            showToast(`Adopted ${prog.name}!`);
          }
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
          state.measurements.unshift({ dateKey: todayKey(), weightKg: v });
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
    document.getElementById('btn-top-scan').onclick = () => openBarcodeModal('snacks', 'scan');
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
        else if (m === 'settings' || m === 'onboarding') openOnboardingModal();
      };
    });

    document.querySelectorAll('.nav-btn').forEach((b) => {
      b.onclick = () => {
        currentTab = b.dataset.tab;
        render();
      };
    });

    // Load 100 curated quotes
    try {
      const qr = await fetch('/data/quotes.json');
      if (qr.ok) quotes = await qr.json();
    } catch (_) {}

    // Pull any synced MyFitnessPal / Health Connect / Apple Health meals if signed in
    if (state.auth.token) {
      syncCloudNutrition().then((n) => { if (n > 0) render(); });
    }

    // Handle PWA Home Screen Shortcuts
    const params = new URLSearchParams(window.location.search);
    const action = params.get('action');
    if (action === 'water500') addWater(500);
    else if (action === 'workout') currentTab = 'workout';
    else if (action === 'recipes') { currentTab = 'meals'; mealsSubTab = 'cooking'; }
    else if (action === 'scan') setTimeout(() => openBarcodeModal('snacks', 'scan'), 200);

    render();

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

  document.addEventListener('DOMContentLoaded', init);
})();
