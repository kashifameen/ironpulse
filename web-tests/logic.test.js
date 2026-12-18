// Run with: node --test web-tests/logic.test.js
// Kept outside web/ because the server publishes everything in that folder.
const test = require('node:test');
const assert = require('node:assert/strict');
const L = require('../web/js/logic.js');

const set = (weight, reps, extra = {}) => ({ weight: String(weight), reps: String(reps), done: true, ...extra });
const workout = (dateKey, exercises, extra = {}) => ({
  dateKey,
  finishedAt: L.keyToDate(dateKey).getTime() + 18 * 3600000,
  name: 'Session',
  exercises,
  ...extra,
});
const bench = (sets) => ({ id: 'bench', name: 'Bench Press', muscle: 'chest', sets });

test('dates move by calendar day, across months and years', () => {
  assert.equal(L.addDays('2026-12-31', 1), '2027-01-01');
  assert.equal(L.addDays('2026-03-01', -1), '2026-02-28');
  assert.equal(L.daysBetween('2026-12-01', '2026-12-18'), 17);
  assert.equal(L.dayLabel('2026-12-18', '2026-12-18'), 'Today');
  assert.equal(L.dayLabel('2026-12-17', '2026-12-18'), 'Yesterday');
});

test('sets per muscle counts finished working sets in the last 7 days only', () => {
  const history = [
    workout('2026-12-18', [bench([set(60, 8), set(60, 8), set(60, 0), { weight: '60', reps: '8', done: false }])]),
    workout('2026-12-12', [bench([set(60, 8)])]),
    workout('2026-12-11', [bench([set(60, 8), set(60, 8)])]), // 8 days before the 18th: outside
    workout('2026-12-17', [{ id: 'run', name: 'Run', muscle: 'quadriceps', sets: [{ done: true, durationSec: 1500, distanceM: 5000 }] }]),
  ];
  const volumes = L.setsPerMuscle(history, '2026-12-18');
  assert.deepEqual(volumes, [{ muscle: 'chest', sets: 3, status: 'low' }]);
  assert.deepEqual(L.lowMuscles(volumes), ['chest']);
});

test('one-rep max estimate and rep ranges', () => {
  assert.equal(L.estimate1Rm(100, 1), 100);
  assert.equal(L.estimate1Rm(60, 10), 80);
  assert.equal(L.estimate1Rm(0, 10), 0);
  assert.deepEqual(L.parseRepRange('8-12'), [8, 12]);
  assert.deepEqual(L.parseRepRange(10), [10, 10]);
  assert.deepEqual(L.parseRepRange(''), [8, 8]);
});

test('next target adds a rep until the top of the range, then adds weight', () => {
  const short = L.nextTarget([{ weight: 60, reps: 8 }, { weight: 60, reps: 7 }], '8-10', 2.5);
  assert.equal(short.weight, 60);
  assert.equal(short.reps, 8);
  const full = L.nextTarget([{ weight: 60, reps: 10 }, { weight: 60, reps: 10 }], '8-10', 2.5);
  assert.equal(full.weight, 62.5);
  assert.equal(full.reps, 8);
  assert.equal(L.nextTarget([], '8-10', 2.5), null);
  assert.equal(L.nextTarget([{ weight: 0, reps: 9 }], 10, 1).reps, 10);
});

test('the most recent session is found whatever order the history is in', () => {
  const history = [
    workout('2026-12-10', [bench([set(55, 8)])]),
    workout('2026-12-17', [bench([set(60, 8), set(60, 7)])]),
  ];
  assert.deepEqual(L.lastSessionSets('bench', history), [{ weight: 60, reps: 8 }, { weight: 60, reps: 7 }]);
  assert.equal(L.exercisePoints('bench', history).length, 2);
  assert.equal(L.bestE1RmByExercise(history).bench, L.estimate1Rm(60, 8));
});

test('a lift is stalled only after five flat sessions that include a deload', () => {
  const session = (day, w) => workout(`2026-11-${String(day).padStart(2, '0')}`, [bench([set(w, 8)])]);
  const flat = [session(1, 80), session(4, 80), session(7, 80), session(10, 80), session(13, 80), session(16, 80)];
  assert.equal(L.isStalled(L.exercisePoints('bench', flat)), false, 'no deload yet');
  const withDeload = [session(1, 80), session(4, 80), session(7, 72), session(10, 80), session(13, 80), session(16, 80)];
  const points = L.exercisePoints('bench', withDeload);
  assert.equal(L.isStalled(points), true);
  const rising = [session(1, 80), session(4, 80), session(7, 72), session(10, 80), session(13, 80), session(16, 85)];
  assert.equal(L.isStalled(L.exercisePoints('bench', rising)), false);

  const advice = L.stallAdvice(points, 'chest', 6, [{ id: 'db', name: 'Dumbbell Bench Press' }], '6-8');
  assert.deepEqual(advice.options.map((o) => o.fix), ['add_set', 'swap', 'rep_range']);
  assert.equal(advice.options[2].newRepRange, '8-12');
  assert.equal(L.stallAdvice(points, 'chest', 14, [], '10-12').options[0].newRepRange, '5-8');
});

test('swap candidates keep the same muscle, mechanic and direction', () => {
  const ex = (id, over = {}) => ({
    id, name: id, category: 'strength', equipment: 'barbell', mechanic: 'compound', force: 'push',
    primary_muscles: ['chest'], secondary_muscles: ['triceps', 'shoulders'], ...over,
  });
  const all = [
    ex('bench'),
    ex('db_press', { equipment: 'dumbbell' }),
    ex('fly', { mechanic: 'isolation', secondary_muscles: [] }),
    ex('row', { force: 'pull', primary_muscles: ['lats'] }),
    ex('band_press', { name: 'Band Press', equipment: 'bands' }),
    ex('machine_press', { equipment: 'machine', secondary_muscles: ['triceps'] }),
  ];
  assert.deepEqual(L.stallSwapCandidates(all[0], all, []).map((c) => c.id), ['db_press', 'machine_press']);
  assert.deepEqual(L.stallSwapCandidates(all[0], all, ['machine_press']).map((c) => c.id), ['machine_press', 'db_press']);
});

test('supersets link neighbours, join chains and split without losing other links', () => {
  const names = (list) => list.map((e) => e.supersetGroup || '-').join('');
  let list = [{ id: 1 }, { id: 2 }, { id: 3 }, { id: 4 }];
  list = L.toggleSupersetWithNext(list, 0);
  assert.equal(names(list), 'AA--');
  list = L.toggleSupersetWithNext(list, 1);
  assert.equal(names(list), 'AAA-');
  list = L.toggleSupersetWithNext(list, 2);
  assert.equal(names(list), 'AAAA');
  list = L.toggleSupersetWithNext(list, 1);
  assert.equal(names(list), 'AABB', 'splitting the middle keeps both pairs');
  list = L.toggleSupersetWithNext(list, 0);
  assert.equal(names(list), '--BB');
  assert.equal(L.supersetContinues(list, 2), true);
  assert.equal(L.supersetContinues(list, 3), false);
  assert.equal(names(L.normalizeSupersets([{ supersetGroup: 'A' }, {}, { supersetGroup: 'A' }])), '---');
});

test('cardio labels show time, distance and pace', () => {
  assert.equal(L.cardioLabel({ durationSec: 1500, distanceM: 5000 }, 'kg'), '25 min · 5 km · 5:00 /km');
  assert.equal(L.cardioLabel({ durationSec: 95 }, 'kg'), '1:35');
  assert.equal(L.cardioLabel({ distanceM: 1609.344 }, 'lb'), '1 mi');
  assert.equal(L.cardioLabel({}, 'kg'), '—');
  assert.equal(L.cardioMinutes([workout('2026-12-18', [{ sets: [{ done: true, durationSec: 1500 }, { done: false, durationSec: 600 }] }])]), 25);
});

test('plate calculator uses the fewest plates and reports the nearest loads', () => {
  const exact = L.plateLoad(100, 20, L.standardPlates(false));
  assert.deepEqual(exact.perSide, [25, 15]);
  assert.equal(exact.exact, true);
  const odd = L.plateLoad(101, 20, L.standardPlates(false));
  assert.equal(odd.exact, false);
  assert.equal(odd.nearestBelow, 100);
  assert.equal(odd.nearestAbove, 102.5);
  assert.deepEqual(L.plateLoad(20, 20, L.standardPlates(false)).perSide, []);
  assert.deepEqual(L.plateLoad(135, 45, L.standardPlates(true)).perSide, [45]);
  const limited = L.plateLoad(60, 20, L.usablePlates(false, [20, 10]));
  assert.deepEqual(limited.perSide, [20]);
  assert.deepEqual(L.usablePlates(false, [7]), L.standardPlates(false), 'nothing valid ticked means all plates');
  assert.equal(L.plateLoad(1e12, 20, L.standardPlates(false)).exact, false, 'a huge target must not hang or throw');
});

test('carb cycling keeps the weekly total unchanged', () => {
  for (const t of [1, 2, 3, 4, 5, 6]) {
    const week = t * L.carbCycleFactor(true, t) + (7 - t) * L.carbCycleFactor(false, t);
    assert.ok(Math.abs(week - 7) < 1e-9, `week total for ${t} training days`);
    assert.ok(L.carbCycleFactor(true, t) <= 1.15 + 1e-9);
    assert.ok(L.carbCycleFactor(false, t) >= 0.85 - 1e-9);
  }
  assert.equal(L.carbCycleFactor(true, 0), 1);
  assert.equal(L.carbCycleFactor(true, 7), 1);
});

test('targets: carb cycling moves carbs only, and the adaptive number replaces the formula', () => {
  const profile = { weightKg: 80, heightCm: 180, age: 30, sex: 'male', goal: 'maintain' };
  const base = L.macroTargets(profile);
  assert.equal(base.dayType, '');
  const train = L.macroTargets(profile, { carbCycling: true, isTrainingDay: true, trainingDaysPerWeek: 4 });
  const rest = L.macroTargets(profile, { carbCycling: true, isTrainingDay: false, trainingDaysPerWeek: 4 });
  assert.equal(train.dayType, 'training');
  assert.equal(rest.dayType, 'rest');
  assert.ok(train.calories > base.calories && rest.calories < base.calories);
  assert.equal(train.fat, base.fat);
  assert.equal(train.protein, base.protein);
  assert.ok(train.carbs > rest.carbs);
  assert.ok(Math.abs(4 * train.calories + 3 * rest.calories - 7 * base.calories) <= 7);
  assert.equal(L.macroTargets(profile, { carbCycling: true, isTrainingDay: true, trainingDaysPerWeek: 0 }).dayType, '');

  const adaptive = L.macroTargets(profile, { adaptiveCalories: 2300, activeBonus: 200 });
  assert.equal(adaptive.calories, 2300);
  assert.equal(adaptive.adaptiveApplied, true);
  assert.equal(adaptive.activeBonus, 0);
});

test('weight trend smooths weigh-ins and reads newest-first lists', () => {
  const trend = L.weightTrend([
    { dateKey: '2026-12-03', weightKg: 81 },
    { dateKey: '2026-12-02', weightKg: 80 },
    { dateKey: '2026-12-01', weightKg: 80 },
    { dateKey: '2026-12-01', weightKg: 0 },
  ]);
  assert.deepEqual(trend.map((p) => p.trend), [80, 80, 80.25]);

  // Two weigh-ins on one day: only the later one (listed first) counts.
  const sameDay = L.weightTrend([
    { dateKey: '2026-12-05', weightKg: 81 },
    { dateKey: '2026-12-05', weightKg: 88 },
    { dateKey: '2026-12-01', weightKg: 80 },
  ]);
  assert.deepEqual(sameDay.map((p) => p.raw), [80, 81]);
});

test('adaptive target needs data, then follows intake and weight change', () => {
  const logs = [];
  for (let d = 1; d <= 14; d += 1) logs.push({ dateKey: `2026-12-${String(d).padStart(2, '0')}`, calories: 2500 });
  logs.push({ dateKey: '2026-12-15', calories: 300 }); // today, part-logged: ignored
  const flat = [{ dateKey: '2026-12-14', weightKg: 80 }, { dateKey: '2026-12-01', weightKg: 80 }];
  const few = L.adaptiveExpenditure({ measurements: flat, logs: logs.slice(0, 2), todayKey: '2026-12-15', formulaTdee: 2700, goalDelta: 0 });
  assert.equal(few.hasEnoughData, false);
  assert.equal(few.suggestedCalories, 2700);

  const steady = L.adaptiveExpenditure({ measurements: flat, logs, todayKey: '2026-12-15', formulaTdee: 2700, goalDelta: -450 });
  assert.equal(steady.hasEnoughData, true);
  // Weight held on 2500 kcal, so the real burn is 2500; 85% trust in that against a 2700 formula.
  assert.equal(steady.tdee, Math.round(2500 * 0.85 + 2700 * 0.15));
  assert.equal(steady.suggestedCalories, steady.tdee - 450);

  const losing = L.adaptiveExpenditure({
    measurements: [{ dateKey: '2026-12-14', weightKg: 78 }, { dateKey: '2026-12-01', weightKg: 80 }],
    logs, todayKey: '2026-12-15', formulaTdee: 2700, goalDelta: 0,
  });
  assert.ok(losing.tdee > steady.tdee, 'losing weight on the same intake means a higher burn');
  assert.ok(losing.weeklyDeltaKg < 0);
});

test('adaptive target ignores scale noise: weigh-ins must be a week apart and recent', () => {
  const logs = [];
  for (let d = 1; d <= 14; d += 1) logs.push({ dateKey: `2026-12-${String(d).padStart(2, '0')}`, calories: 2600 });
  const ask = (measurements, todayKey = '2026-12-15') =>
    L.adaptiveExpenditure({ measurements, logs, todayKey, formulaTdee: 2600, goalDelta: -450 });

  // A kilo up overnight is water, not 7,700 kcal of surplus.
  const overnight = ask([{ dateKey: '2026-12-14', weightKg: 81 }, { dateKey: '2026-12-13', weightKg: 80 }]);
  assert.equal(overnight.hasEnoughData, false);
  assert.equal(overnight.suggestedCalories, 2150);

  // A mistyped weigh-in that was corrected the same day must not count.
  const typo = ask([{ dateKey: '2026-12-14', weightKg: 81 }, { dateKey: '2026-12-14', weightKg: 88 }, { dateKey: '2026-12-09', weightKg: 82 }]);
  assert.equal(typo.hasEnoughData, false);
  assert.equal(typo.weighIns, 2);

  // Old weigh-ins say nothing about this month's food.
  const stale = ask([{ dateKey: '2026-10-10', weightKg: 80 }, { dateKey: '2026-10-01', weightKg: 80 }]);
  assert.equal(stale.hasEnoughData, false);
  const farApart = ask([{ dateKey: '2026-12-14', weightKg: 80 }, { dateKey: '2026-08-01', weightKg: 90 }]);
  assert.equal(farApart.hasEnoughData, false);

  const week = ask([{ dateKey: '2026-12-14', weightKg: 80 }, { dateKey: '2026-12-07', weightKg: 80 }]);
  assert.equal(week.hasEnoughData, true);
  assert.equal(week.tdee, 2600);
});

test('weekly food stats average only the days with food logged', () => {
  const logs = [
    { dateKey: '2026-12-18', calories: 2000, protein: 150 },
    { dateKey: '2026-12-18', calories: 500, protein: 30 },
    { dateKey: '2026-12-16', calories: 1500, protein: 100 },
    { dateKey: '2026-12-11', calories: 9000, protein: 900 }, // outside the 7 days
  ];
  const stats = L.weeklyFoodStats(logs, '2026-12-18', 2500, 180);
  assert.deepEqual(stats, { daysLogged: 2, avgCalories: 2000, avgProtein: 140, daysOnCalorieTarget: 1, daysProteinHit: 1 });
});

test('server food answers become a per-100g product with named servings', () => {
  const root = {
    food: {
      food_name: 'Wholemeal Bread',
      brand_name: 'Hovis',
      servings: {
        serving: [
          { serving_description: '1 slice', metric_serving_amount: '40.000', metric_serving_unit: 'g', calories: '88', protein: '4.0', carbohydrate: '15.2', fat: '0.9', is_default: '1' },
          { serving_description: '100 g', metric_serving_amount: '100.000', metric_serving_unit: 'g', calories: '221', protein: '10.0', carbohydrate: '37.8', fat: '1.8' },
          { serving_description: '1 slice', metric_serving_amount: '40.000', metric_serving_unit: 'g', calories: '88' },
        ],
      },
    },
  };
  const p = L.parseFatSecretFood(root, '5010003000131');
  assert.equal(p.name, 'Wholemeal Bread');
  assert.equal(p.brand, 'Hovis');
  assert.equal(p.caloriesPer100g, 221);
  assert.equal(p.servingGrams, 40);
  assert.equal(p.servingLabel, '1 slice');
  assert.deepEqual(p.servings, [{ label: '1 slice', grams: 40 }, { label: '100 g', grams: 100 }]);
  assert.deepEqual(L.scaleProduct(p, 80), { calories: 177, protein: 8, carbs: 30.2, fat: 1.4 });

  const single = L.parseFatSecretFood({ food: { food_name: 'Milk', servings: { serving: { serving_description: '1 cup (250 ml)', calories: '160', protein: '8' } } } });
  assert.equal(single.servingGrams, 250);
  assert.equal(single.caloriesPer100g, 64);

  // A serving lighter than 5 g keeps its real weight in the maths.
  const sugar = L.parseFatSecretFood({ food: { food_name: 'Sugar', servings: { serving: { serving_description: '1 tsp', metric_serving_amount: '4.000', metric_serving_unit: 'g', calories: '16', carbohydrate: '4' } } } });
  assert.equal(sugar.caloriesPer100g, 400);
  assert.equal(sugar.servingGrams, 4);
  assert.equal(L.scaleProduct(sugar, 4).calories, 16);
  assert.equal(L.parseFatSecretFood({ name: 'old flat shape' }), null);
  assert.equal(L.parseFatSecretFood({ food: { food_name: 'No servings' } }), null);
});

test('recents list each food once, newest first, and barcodes ignore leading zeros', () => {
  const logs = [
    { name: 'Oats', brand: 'Quaker', calories: 150 },
    { name: 'oats', brand: 'quaker', calories: 300 },
    { name: 'Milk', product: { barcode: '0123', name: 'Milk' } },
    { name: 'Semi Milk', product: { barcode: '123', name: 'Semi Milk' } },
  ];
  assert.deepEqual(L.recentFoods(logs).map((e) => e.name), ['Oats', 'Milk']);
  assert.equal(L.recentFoods(logs, 1).length, 1);
});

test('a saved meal is shared out by portions', () => {
  const recipe = { portions: 4, ingredients: [
    { grams: 400, calories: 600, protein: 120, carbs: 0, fat: 12 },
    { grams: 300, calories: 1050, protein: 21, carbs: 231, fat: 3 },
  ] };
  assert.deepEqual(L.recipePortionMacros(recipe), { calories: 413, protein: 35.3, carbs: 57.8, fat: 3.8, grams: 175 });
  assert.equal(L.recipePortionMacros(recipe, 2).calories, 825);
});

test('coaching lines', () => {
  assert.equal(L.proteinNudge(0, 180, 0), null, 'nothing logged yet');
  assert.equal(L.proteinNudge(170, 180, 3), null, 'within 90%');
  assert.equal(L.proteinNudge(100, 180, 3), '80g protein left today. Try a chicken breast and a shake.');
  assert.equal(L.postWorkoutProteinGrams(180), 45);
  assert.equal(L.postWorkoutProteinGrams(60), 25);
  assert.match(L.postWorkoutFuel(180, 200), /already hit/);
  assert.equal(L.mealSlotForHour(8), 'breakfast');
  assert.equal(L.mealSlotForHour(23), 'snacks');
});

test('weekly review adds the week up and picks one next step', () => {
  const history = [
    workout('2026-12-18', [bench([set(62.5, 8), set(62.5, 8)])], { totalVolume: 1000, prCount: 1 }),
    workout('2026-12-10', [bench([set(60, 8)])], { totalVolume: 480 }),
  ];
  const logs = [];
  for (let d = 12; d <= 18; d += 1) logs.push({ dateKey: `2026-12-${d}`, calories: 2400, protein: 175 });
  const review = L.weeklyReview({
    history, logs, planned: 1, targetCalories: 2400, targetProtein: 180, goal: 'cut', endKey: '2026-12-18',
    measurements: [{ dateKey: '2026-12-18', weightKg: 80.4 }, { dateKey: '2026-12-13', weightKg: 80 }],
  });
  assert.equal(review.workoutsDone, 1);
  assert.equal(review.totalVolume, 1000);
  assert.equal(review.prCount, 1);
  assert.equal(review.daysFoodLogged, 7);
  assert.equal(review.topLift.exerciseName, 'Bench Press');
  assert.equal(review.weightChange, 0.1);
  assert.match(review.suggestion, /Weight didn't drop/);

  // A part-logged last day can be left out of the food averages
  const partDay = logs.map((e) => (e.dateKey === '2026-12-18' ? { ...e, calories: 300 } : e));
  const args = { history, logs: partDay, planned: 1, targetCalories: 2400, targetProtein: 180, goal: 'cut', endKey: '2026-12-18', measurements: [] };
  assert.equal(L.weeklyReview(args).avgCalories, 2100);
  assert.equal(L.weeklyReview({ ...args, foodEndKey: '2026-12-17' }).avgCalories, 2400);
  assert.equal(L.weeklyReview({ ...args, foodEndKey: '2026-12-17' }).daysFoodLogged, 6);

  assert.match(L.suggest({ daysLogged: 2 }), /Log food/);
  assert.match(L.suggest({ daysLogged: 7, planned: 4, workoutsDone: 2 }), /2 of 4/);
  assert.match(L.suggest({ daysLogged: 7, low: ['calves'] }), /Calves got under 10/);
  assert.equal(L.suggest({ daysLogged: 7 }), 'Solid week. Keep the plan as it is.');
});

test('the next routine follows the one trained last', () => {
  const plan = { routines: [{ id: 'push', name: 'Push' }, { id: 'pull', name: 'Pull' }, { id: 'legs', name: 'Legs' }] };
  assert.equal(L.nextRoutineIndex(plan, []), 0);
  assert.equal(L.nextRoutineIndex(plan, [{ finishedAt: 2, routineId: 'pull' }, { finishedAt: 1, routineId: 'push' }]), 2);
  assert.equal(L.nextRoutineIndex(plan, [{ finishedAt: 5, name: 'Legs' }]), 0);
  assert.equal(L.nextRoutineIndex(plan, [{ finishedAt: 5, name: 'Quick Freestyle Workout' }]), 0);
  assert.equal(L.nextRoutineIndex({ routines: [] }, []), -1);
});
