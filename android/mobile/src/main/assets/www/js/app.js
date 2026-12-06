// Clean Cooking App — 100% Halal High-Protein Cookbook Companion

const AppState = {
  recipes: [],
  filteredRecipes: [],
  shoppingGuide: null,
  cookbookGuide: null,
  currentTab: 'recipes',
  selectedCategory: 'All',
  selectedSubCategory: 'All',
  searchQuery: '',
  filterMinProtein: 0,
  filterMaxCalories: 1100,
  activeTag: 'All',
  sortBy: 'protein-desc',
  favorites: new Set(JSON.parse(localStorage.getItem('clean_cooking_favorites') || '[]')),
  mealPlan: JSON.parse(localStorage.getItem('clean_cooking_meal_plan') || '{"breakfast":[],"lunch":[],"dinner":[],"snacks":[]}'),
  mealPrep: JSON.parse(localStorage.getItem('clean_cooking_meal_prep') || '{"days":5,"meals":[]}'),
  userProfile: JSON.parse(localStorage.getItem('clean_cooking_user_profile') || '{"weight":80,"height":176,"age":28,"gender":"male","activity":1.55,"unit":"kg","goal":"bulk"}'),
  suggestedPlanCache: null,
  showingAutoSuggest: false,
  shoppingList: JSON.parse(localStorage.getItem('clean_cooking_shopping_list') || '[]'),
  activeModalRecipe: null,
  activeModalScale: 1.0,
  checkedIngredients: new Set(),
  checkedSteps: new Set(),
  checkedIpSteps: new Set(),
  activeTimers: {}, // stepId -> { totalSec, remainingSec, isRunning, intervalId }
  modalActiveTab: 'method', // 'method' or 'instantpot'
  fridgeIngredients: [],
  smartShopGrouped: true
};

const APP_VERSION = '3.3';

function isExcludedRecipe(r) {
  if (!r) return true;
  const blob = [
    r.id || '',
    r.title || '',
    r.subCategory || '',
    r.subcategory || '',
    r.notes || '',
    Array.isArray(r.tags) ? r.tags.join(' ') : ''
  ].join(' ').toLowerCase();
  return blob.includes('sam the cooking guy') || blob.includes('sorted food');
}

function cmToFeetInches(cm) {
  const safeCm = Math.max(90, Math.min(250, Math.round(parseFloat(cm) || 176)));
  const totalInches = Math.round(safeCm / 2.54);
  return { feet: Math.floor(totalInches / 12), inches: totalInches % 12 };
}

function feetInchesToCm(feet, inches) {
  const safeFt = Math.max(3, Math.min(8, parseInt(feet, 10) || 5));
  const safeIn = Math.max(0, Math.min(11, parseInt(inches, 10) || 0));
  return Math.round((safeFt * 12 + safeIn) * 2.54);
}

// Initialize App
document.addEventListener('DOMContentLoaded', async () => {
  try {
    initLucideIcons();
    setupEventListeners();
    renderFridgeChips();
    try { loadUserProfile(); } catch (e) { console.warn('Profile init:', e); }
    await loadData();
    renderApp();
    setTimeout(checkForAppUpdate, 2000);
  } catch (err) {
    console.error('Startup error:', err);
    const countEl = document.getElementById('results-count');
    if (countEl) countEl.textContent = `Load error: ${err.message || err}`;
  }
});

function initLucideIcons() {
  if (window.lucide) {
    window.lucide.createIcons();
  }
}

// Data Fetching & Live Auto-Sync (Mealie VPS — excludes legacy Sam/Sorted dump)
const DEFAULT_GITHUB_RECIPES_URL = '';
const DEFAULT_GITHUB_BASE_URL = '';
const DEFAULT_MEALIE_URL = 'https://meals.kashjelly.vip';

function getSyncSettings() {
  try {
    const saved = JSON.parse(localStorage.getItem('clean_cooking_sync_settings') || '{}');
    // Ignore stale legacy clean-cooking-app GitHub URL that still hosts Sam/Sorted recipes
    const rawGh = saved.githubUrl || '';
    const safeGh = rawGh.includes('clean-cooking-app') ? '' : rawGh;
    return {
      githubUrl: safeGh,
      mealieUrl: saved.mealieUrl || DEFAULT_MEALIE_URL,
      mealieToken: saved.mealieToken || ''
    };
  } catch {
    return { githubUrl: '', mealieUrl: DEFAULT_MEALIE_URL, mealieToken: '' };
  }
}

function mergeRecipeLists(baseList, incomingList, sourceTag) {
  const byId = new Map();
  baseList.filter(r => !isExcludedRecipe(r)).forEach(r => byId.set(r.id, r));
  let added = 0;
  let updated = 0;
  incomingList.forEach(r => {
    if (!r || !r.id || isExcludedRecipe(r)) return;
    const cleaned = { ...r, subCategory: '' };
    if (!byId.has(cleaned.id)) {
      added++;
      byId.set(cleaned.id, cleaned);
    }
  });
  return { merged: Array.from(byId.values()), added, updated };
}

function updateRecipeCountBadges() {
  const all = AppState.recipes || [];
  const count = all.length;
  const navBtn = document.querySelector('.nav-tab-btn[data-tab="recipes"] span');
  if (navBtn) navBtn.textContent = `Recipes (${count})`;
  const subtitle = document.getElementById('brand-recipe-subtitle');
  if (subtitle) subtitle.textContent = `100% Halal • ${count} High-Protein Recipes • By Kash`;

  const counts = {
    All: count,
    Dinner: all.filter(r => r.category === 'Dinner').length,
    Lunch: all.filter(r => r.category === 'Lunch').length,
    Breakfast: all.filter(r => r.category === 'Breakfast').length,
    Snacks: all.filter(r => r.category === 'Snacks').length,
    Drinks: all.filter(r => r.category === 'Drinks').length,
    Hotpot: all.filter(r => r.instantPot && r.instantPot.applicable).length
  };
  const labels = {
    All: `All Halal (${counts.All})`,
    Dinner: `🍗 Dinner (${counts.Dinner})`,
    Lunch: `🥪 Lunch (${counts.Lunch})`,
    Breakfast: `🍳 Breakfast (${counts.Breakfast})`,
    Snacks: `🍪 Snacks & Desserts (${counts.Snacks})`,
    Drinks: `🥤 Shakes & Drinks (${counts.Drinks})`,
    Hotpot: `⚡ Pressure Cooker / Air Fryer (${counts.Hotpot})`
  };
  document.querySelectorAll('.cat-pill-btn').forEach(btn => {
    const cat = btn.dataset.cat;
    if (labels[cat]) btn.textContent = labels[cat];
  });
}

async function loadJsonAsset(relativePath) {
  // Fast native Android asset read (zero network/ServiceWorker overhead, <5ms)
  if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.readAsset === 'function') {
    const raw = window.AndroidMealieBridge.readAsset(relativePath);
    if (raw && raw.length > 2) {
      return JSON.parse(raw);
    }
  }
  const res = await fetch(relativePath);
  if (!res.ok) throw new Error(`Failed to load ${relativePath} (${res.status})`);
  return await res.json();
}

async function loadData() {
  try {
    const [baseRecipesLoaded, shopData, guideData] = await Promise.all([
      loadJsonAsset('data/recipes.json'),
      loadJsonAsset('data/shopping_guide.json'),
      loadJsonAsset('data/cookbook_guide.json')
    ]);

    let baseRecipes = baseRecipesLoaded.filter(r => !isExcludedRecipe(r));
    AppState.shoppingGuide = shopData;
    AppState.cookbookGuide = guideData;

    // Immediately purge any previously cached Sam/Sorted recipes from localStorage and merge clean Mealie recipes
    try {
      const cachedRemote = JSON.parse(localStorage.getItem('clean_cooking_remote_recipes') || '[]');
      if (Array.isArray(cachedRemote) && cachedRemote.length > 0) {
        const cleanCached = cachedRemote.filter(r => !isExcludedRecipe(r));
        localStorage.setItem('clean_cooking_remote_recipes', JSON.stringify(cleanCached));
        if (cleanCached.length > 0) {
          baseRecipes = mergeRecipeLists(baseRecipes, cleanCached, 'cache').merged;
        }
      }
    } catch {}

    AppState.recipes = baseRecipes;
    updateRecipeCountBadges();

    // Fire background auto-sync from Mealie VPS (non-blocking, Sam/Sorted strictly filtered out)
    setTimeout(() => syncRemoteRecipes(false), 600);
  } catch (err) {
    console.error("Error loading JSON data:", err);
    const countEl = document.getElementById('results-count');
    if (countEl) countEl.textContent = `Error: ${err.message || err}`;
    document.getElementById('recipes-grid').innerHTML = `
      <div class="col-span-full py-12 text-center text-slate-400">
        <p class="text-lg font-semibold text-rose-400 mb-2">Error loading recipes database.</p>
        <p class="text-sm">${err.message || 'Please check your app data or connection.'}</p>
      </div>
    `;
  }
}

async function syncRemoteRecipes(showFeedback = false) {
  const settings = getSyncSettings();
  const icon = document.getElementById('sync-nav-icon');
  const statusEl = document.getElementById('sync-status-banner');
  if (icon) icon.classList.add('animate-spin');
  if (statusEl) statusEl.textContent = 'Status: Syncing Halal recipes from Mealie...';

  const statusParts = [];
  let remoteCollected = [];
  let totalAddedCount = 0;

  // 1. Optional custom GitHub raw recipes.json (strictly excludes Sam/Sorted)
  if (settings.githubUrl) {
    try {
      const ghRes = await fetch(settings.githubUrl + '?t=' + Date.now(), { cache: 'no-store' });
      if (ghRes.ok) {
        const ghRecipes = await ghRes.json();
        if (Array.isArray(ghRecipes) && ghRecipes.length > 0) {
          const cleanGh = ghRecipes.filter(r => !isExcludedRecipe(r)).map(r => ({ ...r, subCategory: '' }));
          const res = mergeRecipeLists(AppState.recipes, cleanGh, 'github');
          AppState.recipes = res.merged;
          totalAddedCount += res.added;
          remoteCollected = remoteCollected.concat(cleanGh);
          statusParts.push(`GitHub: OK (+${res.added} new)`);
        }
      }
    } catch (e) {
      statusParts.push('GitHub: Offline / unreachable');
    }
  }

  // 2. Auto-sync from Mealie VPS (Public Explore zero-login + optional personal API token)
  async function mealieFetchJson(url, token) {
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.fetchJson === 'function') {
      const raw = JSON.parse(window.AndroidMealieBridge.fetchJson(url, token || ''));
      if (!raw.ok) throw new Error(`HTTP ${raw.status}`);
      return JSON.parse(raw.body);
    }
    const res = await fetch(url, {
      headers: token ? { 'Authorization': `Bearer ${token}` } : {}
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return await res.json();
  }

  if (settings.mealieUrl) {
    const base = settings.mealieUrl.replace(/\/$/, '');
    const existingMealieSlugs = new Set(AppState.recipes.map(r => r.mealieSlug).filter(Boolean));
    const existingTitles = new Set(AppState.recipes.map(r => (r.title || '').trim().toLowerCase()));

    try {
      const listUrl = settings.mealieToken
        ? `${base}/api/recipes?perPage=50&orderBy=createdAt&orderDirection=desc`
        : `${base}/api/explore/groups/home/recipes?perPage=50&orderBy=createdAt&orderDirection=desc`;
      const mData = await mealieFetchJson(listUrl, settings.mealieToken);
      const items = (mData.items || mData || []).filter(m => {
        const slugMatch = m.slug && existingMealieSlugs.has(m.slug);
        const titleMatch = m.name && existingTitles.has(m.name.trim().toLowerCase());
        return !slugMatch && !titleMatch;
      });

      // Fetch full details (ingredients + instructions + nutrition) only for NEW Mealie recipes
      const detailedItems = [];
      for (let i = 0; i < items.length; i += 5) {
        const batch = items.slice(i, i + 5);
        const batchResults = await Promise.all(batch.map(async (m) => {
          if (!m.slug) return m;
          try {
            const detailUrl = settings.mealieToken
              ? `${base}/api/recipes/${encodeURIComponent(m.slug)}`
              : `${base}/api/explore/groups/home/recipes/${encodeURIComponent(m.slug)}`;
            return await mealieFetchJson(detailUrl, settings.mealieToken);
          } catch {
            return m;
          }
        }));
        detailedItems.push(...batchResults);
      }

      const mealieMapped = detailedItems.map((m, idx) => {
        const rawCategory = (m.recipeCategory && m.recipeCategory[0] && m.recipeCategory[0].name) || 'Dinner';
        const catLower = rawCategory.toLowerCase();
        const category = catLower.includes('break') ? 'Breakfast'
          : catLower.includes('lunch') ? 'Lunch'
          : catLower.includes('snack') || catLower.includes('dessert') ? 'Snacks'
          : catLower.includes('drink') || catLower.includes('shake') || catLower.includes('tea') ? 'Drinks'
          : 'Dinner';

        const ingredients = Array.isArray(m.recipeIngredient) && m.recipeIngredient.length > 0
          ? m.recipeIngredient.map(i => (typeof i === 'string' ? i : (i.display || i.originalText || i.note || '')).trim()).filter(Boolean)
          : ['See Mealie for full ingredients'];

        const instructions = Array.isArray(m.recipeInstructions) && m.recipeInstructions.length > 0
          ? m.recipeInstructions.map(s => (typeof s === 'string' ? s : (s.text || '')).trim()).filter(Boolean)
          : [m.description || 'Imported from Mealie'];

        const parseNum = (v, fallback) => {
          const match = String(v || '').match(/(\d+(?:\.\d+)?)/);
          return match ? parseFloat(match[1]) : fallback;
        };

        const cals = Math.round(parseNum(m.nutrition && m.nutrition.calories, 450));
        const pro = parseNum(m.nutrition && m.nutrition.proteinContent, 30);
        const carbs = parseNum(m.nutrition && m.nutrition.carbohydrateContent, 40);
        const fat = parseNum(m.nutrition && m.nutrition.fatContent, 12);
        const serv = m.recipeYield || '1 serving';

        return {
          id: `mealie-${m.slug || m.id || idx}`,
          mealieId: m.id,
          mealieSlug: m.slug,
          number: 900 + idx,
          title: m.name || 'Mealie Recipe',
          category,
          subCategory: '',
          nutrition: {
            calories: cals,
            protein: pro,
            carbs: carbs,
            fat: fat,
            servings: serv,
            proteinDensity: cals > 0 ? Math.round((pro / cals) * 1000) / 10 : 0
          },
          calories: cals,
          protein: pro,
          carbs: carbs,
          fat: fat,
          servings: serv,
          image: m.id ? `${base}/api/media/recipes/${m.id}/images/min-original.webp` : 'images/icon-512.png',
          ingredients,
          ingredientSections: [{ name: 'Ingredients', items: ingredients }],
          instructions,
          notes: m.description || `Synced live from ${base}`,
          tags: ['100% Halal', ...(pro >= 40 ? ['Ultra High Protein', 'High Protein'] : pro >= 30 ? ['High Protein'] : []), ...(Array.isArray(m.tags) ? m.tags.map(t => t.name || t).filter(Boolean) : [])]
        };
      }).filter(r => !isExcludedRecipe(r));

      const res = mergeRecipeLists(AppState.recipes, mealieMapped, 'mealie');
      AppState.recipes = res.merged;
      totalAddedCount += res.added;
      remoteCollected = remoteCollected.concat(mealieMapped);
      statusParts.push(`Mealie VPS: OK (+${res.added} new)`);
    } catch (e) {
      statusParts.push(settings.mealieToken ? `Mealie: ${e.message || 'Connection error'}` : 'Mealie VPS: Photos live (add token for private recipes)');
    }
  }

  if (remoteCollected.length > 0) {
    try {
      localStorage.setItem('clean_cooking_remote_recipes', JSON.stringify(remoteCollected));
    } catch {}
    if (totalAddedCount > 0 || showFeedback) {
      updateRecipeCountBadges();
      renderApp();
    }
  }

  if (icon) icon.classList.remove('animate-spin');
  const summary = statusParts.join(' • ');
  if (statusEl) statusEl.textContent = `Status: ${summary}`;
  if (showFeedback && typeof showToast === 'function') {
    showToast(`Sync complete! ${AppState.recipes.length} total recipes ready.`);
  }
}

function updateMealieLoginHref() {
  const input = document.getElementById('sync-mealie-url');
  const link = document.getElementById('mealie-login-link');
  if (!link) return;
  const base = ((input && input.value.trim()) || DEFAULT_MEALIE_URL).replace(/\/$/, '');
  link.href = `${base}/login`;
}

function openSyncModal() {
  const modal = document.getElementById('sync-modal');
  if (!modal) return;
  const s = getSyncSettings();
  document.getElementById('sync-github-url').value = s.githubUrl;
  document.getElementById('sync-mealie-url').value = s.mealieUrl;
  document.getElementById('sync-mealie-token').value = s.mealieToken;
  updateMealieLoginHref();
  modal.classList.remove('hidden');
  modal.classList.add('flex');
  initLucideIcons();
}

function closeSyncModal() {
  const modal = document.getElementById('sync-modal');
  if (!modal) return;
  modal.classList.add('hidden');
  modal.classList.remove('flex');
}

async function saveAndSyncNow() {
  const githubUrl = document.getElementById('sync-github-url').value.trim() || DEFAULT_GITHUB_RECIPES_URL;
  const mealieUrl = document.getElementById('sync-mealie-url').value.trim() || DEFAULT_MEALIE_URL;
  const mealieToken = document.getElementById('sync-mealie-token').value.trim();
  localStorage.setItem('clean_cooking_sync_settings', JSON.stringify({ githubUrl, mealieUrl, mealieToken }));
  await syncRemoteRecipes(true);
}

// Audio notification chime for timers
function playTimerChime() {
  try {
    const ctx = new (window.AudioContext || window.webkitAudioContext)();
    const notes = [523.25, 659.25, 783.99, 1046.50]; // C5, E5, G5, C6
    notes.forEach((freq, idx) => {
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.setValueAtTime(freq, ctx.currentTime + idx * 0.12);
      gain.gain.setValueAtTime(0.3, ctx.currentTime + idx * 0.12);
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + idx * 0.12 + 0.8);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start(ctx.currentTime + idx * 0.12);
      osc.stop(ctx.currentTime + idx * 0.12 + 0.85);
    });
  } catch (e) {
    console.log('Audio chime not supported:', e);
  }
}

// Detect cooking duration from instruction step string
function extractStepDuration(text) {
  const rangeMinMatch = text.match(/(\d+(?:\.\d+)?)\s*[-–to]\s*(\d+(?:\.\d+)?)\s*(?:minutes?|mins?|m\b)/i);
  if (rangeMinMatch) {
    const avgMins = Math.round((parseFloat(rangeMinMatch[1]) + parseFloat(rangeMinMatch[2])) / 2);
    return avgMins * 60;
  }
  const singleMinMatch = text.match(/(\d+(?:\.\d+)?)\s*(?:minutes?|mins?|m\b)/i);
  if (singleMinMatch) {
    return Math.round(parseFloat(singleMinMatch[1]) * 60);
  }
  const secMatch = text.match(/(\d+)\s*(?:seconds?|secs?|s\b)/i);
  if (secMatch) {
    return parseInt(secMatch[1]);
  }
  return null;
}

function formatTime(seconds) {
  const m = Math.floor(seconds / 60);
  const s = seconds % 60;
  return `${m}:${s < 10 ? '0' : ''}${s}`;
}

// Event Listeners
function setupEventListeners() {
  document.querySelectorAll('.nav-tab-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      const tab = e.currentTarget.dataset.tab;
      switchTab(tab);
    });
  });

  const searchInput = document.getElementById('search-input');
  let searchDebounceTimer = null;
  if (searchInput) {
    searchInput.addEventListener('input', (e) => {
      const val = e.target.value.toLowerCase().trim();
      clearTimeout(searchDebounceTimer);
      searchDebounceTimer = setTimeout(() => {
        AppState.searchQuery = val;
        filterAndRenderRecipes();
      }, 150);
    });
  }

  const clearSearchBtn = document.getElementById('clear-search-btn');
  if (clearSearchBtn) {
    clearSearchBtn.addEventListener('click', () => {
      if (searchInput) searchInput.value = '';
      AppState.searchQuery = '';
      filterAndRenderRecipes();
    });
  }

  document.querySelectorAll('.cat-pill-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      document.querySelectorAll('.cat-pill-btn').forEach(b => b.classList.remove('active-cat'));
      e.currentTarget.classList.add('active-cat');
      AppState.selectedCategory = e.currentTarget.dataset.cat;
      AppState.selectedSubCategory = 'All';
      renderSubcategoryPills();
      filterAndRenderRecipes();
    });
  });

  const proteinSlider = document.getElementById('min-protein-slider');
  const proteinDisplay = document.getElementById('min-protein-display');
  if (proteinSlider) {
    proteinSlider.addEventListener('input', (e) => {
      AppState.filterMinProtein = parseInt(e.target.value);
      if (proteinDisplay) proteinDisplay.innerText = `${AppState.filterMinProtein}g`;
      filterAndRenderRecipes();
    });
  }

  const calSlider = document.getElementById('max-cal-slider');
  const calDisplay = document.getElementById('max-cal-display');
  if (calSlider) {
    calSlider.addEventListener('input', (e) => {
      AppState.filterMaxCalories = parseInt(e.target.value);
      if (calDisplay) calDisplay.innerText = `${AppState.filterMaxCalories} kcal`;
      filterAndRenderRecipes();
    });
  }

  const sortSelect = document.getElementById('sort-select');
  if (sortSelect) {
    sortSelect.addEventListener('change', (e) => {
      AppState.sortBy = e.target.value;
      filterAndRenderRecipes();
    });
  }

  document.querySelectorAll('.quick-tag-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      document.querySelectorAll('.quick-tag-btn').forEach(b => b.classList.remove('active-tag'));
      const tag = e.currentTarget.dataset.tag;
      if (AppState.activeTag === tag) {
        AppState.activeTag = 'All';
      } else {
        AppState.activeTag = tag;
        e.currentTarget.classList.add('active-tag');
      }
      filterAndRenderRecipes();
    });
  });

  const closeModalBtn = document.getElementById('close-modal-btn');
  if (closeModalBtn) {
    closeModalBtn.addEventListener('click', closeRecipeModal);
  }
  const modalOverlay = document.getElementById('recipe-modal');
  if (modalOverlay) {
    modalOverlay.addEventListener('click', (e) => {
      if (e.target === modalOverlay) closeRecipeModal();
    });
  }

  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') closeRecipeModal();
  });

  setupConversionEvents();
  setupPlannerEvents();
  setupShoppingListEvents();
}

function switchTab(tab) {
  AppState.currentTab = tab;
  document.querySelectorAll('.nav-tab-btn').forEach(b => {
    if (b.dataset.tab === tab) {
      b.classList.add('text-emerald-400', 'border-emerald-500', 'bg-emerald-500/10');
      b.classList.remove('text-slate-400', 'border-transparent');
    } else {
      b.classList.remove('text-emerald-400', 'border-emerald-500', 'bg-emerald-500/10');
      b.classList.add('text-slate-400', 'border-transparent');
    }
  });

  document.querySelectorAll('.tab-view').forEach(view => view.classList.add('hidden'));
  const targetView = document.getElementById(`view-${tab}`);
  if (targetView) targetView.classList.remove('hidden');

  if (tab === 'recipes') {
    filterAndRenderRecipes();
  } else if (tab === 'drinks') {
    AppState.selectedCategory = 'Drinks';
    AppState.selectedSubCategory = 'All';
    document.querySelectorAll('.cat-pill-btn').forEach(b => {
      if (b.dataset.cat === 'Drinks') b.classList.add('active-cat');
      else b.classList.remove('active-cat');
    });
    renderSubcategoryPills();
    switchTab('recipes');
  } else if (tab === 'planner') {
    renderPlannerView();
  } else if (tab === 'shopping') {
    renderShoppingView();
  } else if (tab === 'guide') {
    renderGuideView();
  }
}

function renderSubcategoryPills() {
  // Grouping removed — keep recipe browsing clean and flat
  const container = document.getElementById('subcategory-chips-container');
  if (container) {
    container.innerHTML = '';
    container.classList.add('hidden');
  }
}

function filterAndRenderRecipes() {
  let list = [...AppState.recipes].filter(r => !isExcludedRecipe(r));

  if (AppState.selectedCategory === 'Favorites') {
    list = list.filter(r => AppState.favorites.has(r.id));
  } else if (AppState.selectedCategory === 'Hotpot') {
    list = list.filter(r => r.instantPot && r.instantPot.applicable);
  } else if (AppState.selectedCategory !== 'All') {
    list = list.filter(r => r.category === AppState.selectedCategory);
  }

  if (AppState.searchQuery) {
    const q = AppState.searchQuery;
    list = list.filter(r => {
      const matchTitle = r.title.toLowerCase().includes(q);
      const matchCat = r.category && r.category.toLowerCase().includes(q);
      const matchIngr = r.ingredients.some(ing => ing.toLowerCase().includes(q));
      const matchTags = r.tags.some(t => t.toLowerCase().includes(q));
      return matchTitle || matchCat || matchIngr || matchTags;
    });
  }

  if (AppState.filterMinProtein > 0) {
    list = list.filter(r => r.nutrition.protein >= AppState.filterMinProtein);
  }
  if (AppState.filterMaxCalories < 1100) {
    list = list.filter(r => r.nutrition.calories <= AppState.filterMaxCalories);
  }

  if (AppState.activeTag !== 'All') {
    list = list.filter(r => r.tags.includes(AppState.activeTag));
  }

  // What's in My Fridge? Multi-ingredient filter (matches ALL selected ingredients)
  if (AppState.fridgeIngredients && AppState.fridgeIngredients.length > 0) {
    list = list.filter(r => {
      const ingBlob = ((r.ingredients || []).join(' ') + ' ' + (r.title || '')).toLowerCase();
      return AppState.fridgeIngredients.every(fi => ingBlob.includes(fi));
    });
  }

  switch (AppState.sortBy) {
    case 'protein-desc':
      list.sort((a, b) => b.nutrition.protein - a.nutrition.protein);
      break;
    case 'calories-asc':
      list.sort((a, b) => a.nutrition.calories - b.nutrition.calories);
      break;
    case 'calories-desc':
      list.sort((a, b) => b.nutrition.calories - a.nutrition.calories);
      break;
    case 'efficiency':
      list.sort((a, b) => (b.nutrition.proteinDensity || 0) - (a.nutrition.proteinDensity || 0));
      break;
    case 'title':
      list.sort((a, b) => a.title.localeCompare(b.title));
      break;
    default:
      list.sort((a, b) => a.number - b.number);
      break;
  }

  AppState.filteredRecipes = list;

  const countEl = document.getElementById('results-count');
  if (countEl) {
    countEl.innerHTML = `Showing <span class="font-bold text-emerald-400">${list.length}</span> 100% Halal high-protein recipes • Metric units`;
  }

  const grid = document.getElementById('recipes-grid');
  if (!grid) return;

  if (list.length === 0) {
    grid.innerHTML = `
      <div class="col-span-full py-16 text-center text-slate-400">
        <i data-lucide="search-x" class="w-12 h-12 mx-auto mb-3 text-slate-500"></i>
        <p class="text-xl font-bold text-slate-300">No matching halal recipes found</p>
        <p class="text-sm mt-1">Try relaxing your search terms or macro filter thresholds.</p>
        <button onclick="resetFilters()" class="mt-4 px-4 py-2 bg-emerald-500/20 text-emerald-400 border border-emerald-500/40 rounded-lg hover:bg-emerald-500/30 text-sm font-semibold transition">
          Reset All Filters
        </button>
      </div>
    `;
    initLucideIcons();
    return;
  }

  // Progressive / Infinite-Scroll Rendering (24 cards at a time for instant mobile performance)
  AppState.renderedRecipeCount = 0;
  grid.innerHTML = '';
  ensureRecipesGridDelegation(grid);
  appendNextRecipeBatch();
}

const RECIPE_PAGE_SIZE = 24;
let recipesScrollObserver = null;
let recipesGridDelegated = false;

function ensureRecipesGridDelegation(grid) {
  if (recipesGridDelegated) return;
  recipesGridDelegated = true;
  grid.addEventListener('click', (e) => {
    const favBtn = e.target.closest('.fav-btn');
    if (favBtn) {
      e.stopPropagation();
      toggleFavorite(favBtn.dataset.id);
      return;
    }
    if (e.target.closest('.card-action-btn') || e.target.closest('#load-more-recipes-btn')) return;
    const card = e.target.closest('.recipe-card');
    if (card && card.dataset.id) {
      openRecipeModal(card.dataset.id);
    }
  });
}

function appendNextRecipeBatch() {
  const grid = document.getElementById('recipes-grid');
  if (!grid) return;

  const oldSentinel = document.getElementById('recipes-load-sentinel');
  if (oldSentinel) oldSentinel.remove();
  if (recipesScrollObserver) {
    recipesScrollObserver.disconnect();
    recipesScrollObserver = null;
  }

  const list = AppState.filteredRecipes || [];
  const start = AppState.renderedRecipeCount || 0;
  if (start >= list.length) return;

  const end = Math.min(start + RECIPE_PAGE_SIZE, list.length);
  const batchHtml = list.slice(start, end).map(recipe => renderRecipeCard(recipe)).join('');
  grid.insertAdjacentHTML('beforeend', batchHtml);
  AppState.renderedRecipeCount = end;

  if (end < list.length) {
    const remaining = list.length - end;
    grid.insertAdjacentHTML('beforeend', `
      <div id="recipes-load-sentinel" class="col-span-full py-6 flex justify-center">
        <button id="load-more-recipes-btn" onclick="appendNextRecipeBatch()" class="px-6 py-2.5 rounded-xl bg-slate-800/90 hover:bg-slate-700 border border-emerald-500/30 text-emerald-400 font-bold text-xs transition shadow">
          Load More Recipes (${remaining} remaining)
        </button>
      </div>
    `);
    const sentinel = document.getElementById('recipes-load-sentinel');
    if (sentinel && 'IntersectionObserver' in window) {
      recipesScrollObserver = new IntersectionObserver((entries) => {
        if (entries[0] && entries[0].isIntersecting) {
          appendNextRecipeBatch();
        }
      }, { rootMargin: '400px' });
      recipesScrollObserver.observe(sentinel);
    }
  }

  initLucideIcons();
}

function renderRecipeCard(r) {
  const isFav = AppState.favorites.has(r.id);
  const isIp = r.instantPot && r.instantPot.applicable;

  return `
    <div class="recipe-card glass-card rounded-2xl overflow-hidden cursor-pointer flex flex-col group border border-slate-800/80 hover:border-emerald-500/40" data-id="${r.id}">
      <div class="recipe-img-container relative bg-slate-950">
        <img src="${r.image}" alt="${r.title}" loading="lazy" decoding="async" class="recipe-img object-cover w-full h-full" onerror="this.src='https://images.unsplash.com/photo-1546069901-ba9599a7e63c?w=600&auto=format&fit=crop&q=80'">
        
        <div class="absolute inset-0 bg-gradient-to-t from-slate-950 via-transparent to-black/30"></div>

        <div class="absolute top-3 left-3 right-3 flex justify-between items-center z-10">
          <div class="flex items-center gap-1.5">
            <span class="px-2.5 py-1 rounded-full text-xs font-semibold bg-slate-900/90 backdrop-blur-md text-emerald-400 border border-emerald-500/40 shadow flex items-center gap-1">
              <i data-lucide="shield-check" class="w-3 h-3 text-emerald-400"></i> Halal
            </span>
            ${isIp ? `
              <span class="px-2 py-0.5 rounded-full text-[10px] font-bold bg-amber-500/20 text-amber-300 border border-amber-500/30 backdrop-blur-md flex items-center gap-1" title="Pressure Cooker & Air Fryer instructions available">
                <i data-lucide="gauge" class="w-3 h-3 text-amber-400"></i> Instant Pot / Air Fryer
              </span>
            ` : ''}
          </div>
          <div class="flex items-center gap-1.5">
            <button onclick="event.stopPropagation(); quickAddRecipeToMealPrep('${r.id}')" class="p-1.5 px-2 rounded-full bg-slate-900/85 backdrop-blur-md text-slate-300 hover:text-amber-300 hover:bg-slate-800 border border-white/10 transition flex items-center gap-1 text-[10px] font-bold" title="Add to Meal Prep">
              <i data-lucide="chef-hat" class="w-3.5 h-3.5 text-amber-400"></i> Prep
            </button>
            <button class="card-action-btn fav-btn p-2 rounded-full bg-slate-900/80 backdrop-blur-md text-slate-300 hover:text-rose-400 border border-white/10 transition" data-id="${r.id}" title="Save to favorites">
              <i data-lucide="heart" class="w-4 h-4 ${isFav ? 'fill-rose-500 text-rose-500' : ''}"></i>
            </button>
          </div>
        </div>

        <div class="absolute bottom-2.5 left-3 right-3 flex items-center justify-between text-xs text-slate-300 z-10">
          <span class="font-semibold text-emerald-300 bg-black/60 px-2 py-0.5 rounded text-[11px]">${r.category}</span>
          <span class="bg-black/60 px-2 py-0.5 rounded text-[11px] text-slate-300 flex items-center gap-1">
            <i data-lucide="users" class="w-3 h-3"></i> ${r.nutrition.servings}
          </span>
        </div>
      </div>

      <div class="p-4 flex-1 flex flex-col justify-between">
        <div>
          <h3 class="font-heading font-bold text-lg text-slate-100 group-hover:text-emerald-400 transition-colors line-clamp-1 mb-1">
            ${r.title}
          </h3>
          <p class="text-xs text-slate-400 line-clamp-1 mb-3">
            ${r.ingredients.slice(0, 3).join(', ')}...
          </p>
        </div>

        <div class="pt-2 border-t border-slate-800/80">
          <div class="grid grid-cols-4 gap-1.5 text-center">
            <div class="bg-amber-500/10 border border-amber-500/20 rounded-lg p-1">
              <span class="block text-[10px] text-amber-400 uppercase font-bold">Cals</span>
              <span class="font-heading font-extrabold text-xs text-amber-300">${r.nutrition.calories}</span>
            </div>
            <div class="bg-emerald-500/15 border border-emerald-500/30 rounded-lg p-1">
              <span class="block text-[10px] text-emerald-400 uppercase font-bold">Protein</span>
              <span class="font-heading font-extrabold text-xs text-emerald-300">${r.nutrition.protein}g</span>
            </div>
            <div class="bg-blue-500/10 border border-blue-500/20 rounded-lg p-1">
              <span class="block text-[10px] text-blue-400 uppercase font-bold">Carbs</span>
              <span class="font-heading font-extrabold text-xs text-blue-300">${r.nutrition.carbs}g</span>
            </div>
            <div class="bg-rose-500/10 border border-rose-500/20 rounded-lg p-1">
              <span class="block text-[10px] text-rose-400 uppercase font-bold">Fat</span>
              <span class="font-heading font-extrabold text-xs text-rose-300">${r.nutrition.fat}g</span>
            </div>
          </div>
        </div>
      </div>
    </div>
  `;
}

function resetFilters() {
  AppState.searchQuery = '';
  const searchInput = document.getElementById('search-input');
  if (searchInput) searchInput.value = '';

  AppState.selectedCategory = 'All';
  document.querySelectorAll('.cat-pill-btn').forEach(b => {
    if (b.dataset.cat === 'All') b.classList.add('active-cat');
    else b.classList.remove('active-cat');
  });

  AppState.selectedSubCategory = 'All';

  AppState.filterMinProtein = 0;
  const pSlider = document.getElementById('min-protein-slider');
  if (pSlider) pSlider.value = 0;
  const pDisp = document.getElementById('min-protein-display');
  if (pDisp) pDisp.innerText = '0g';

  AppState.filterMaxCalories = 1100;
  const cSlider = document.getElementById('max-cal-slider');
  if (cSlider) cSlider.value = 1100;
  const cDisp = document.getElementById('max-cal-display');
  if (cDisp) cDisp.innerText = '1100 kcal';

  AppState.activeTag = 'All';
  document.querySelectorAll('.quick-tag-btn').forEach(b => b.classList.remove('active-tag'));

  AppState.sortBy = 'protein-desc';
  const sortSel = document.getElementById('sort-select');
  if (sortSel) sortSel.value = 'protein-desc';

  if (AppState.fridgeIngredients && AppState.fridgeIngredients.length > 0) {
    AppState.fridgeIngredients = [];
    if (typeof renderFridgeChips === 'function') renderFridgeChips();
  }

  filterAndRenderRecipes();
}

function toggleFavorite(id) {
  if (AppState.favorites.has(id)) {
    AppState.favorites.delete(id);
  } else {
    AppState.favorites.add(id);
  }
  localStorage.setItem('clean_cooking_favorites', JSON.stringify([...AppState.favorites]));

  if (AppState.selectedCategory === 'Favorites') {
    filterAndRenderRecipes();
  } else {
    document.querySelectorAll(`.fav-btn[data-id="${id}"]`).forEach(btn => {
      const isFav = AppState.favorites.has(id);
      btn.innerHTML = `<i data-lucide="heart" class="w-4 h-4 ${isFav ? 'fill-rose-500 text-rose-500' : ''}"></i>`;
    });
    initLucideIcons();
  }
}

function openRecipeModal(id) {
  const recipe = AppState.recipes.find(r => r.id === id);
  if (!recipe) return;

  clearAllTimers();

  AppState.activeModalRecipe = recipe;
  AppState.activeModalScale = 1.0;
  AppState.checkedIngredients.clear();
  AppState.checkedSteps.clear();
  AppState.checkedIpSteps.clear();
  AppState.modalActiveTab = 'method';

  renderModalContent();
  const modal = document.getElementById('recipe-modal');
  if (modal) {
    modal.classList.remove('hidden');
    modal.classList.add('flex');
    document.body.style.overflow = 'hidden';
  }
}

function closeRecipeModal() {
  clearAllTimers();
  const modal = document.getElementById('recipe-modal');
  if (modal) {
    modal.classList.add('hidden');
    modal.classList.remove('flex');
    document.body.style.overflow = '';
  }
  AppState.activeModalRecipe = null;
}

function clearAllTimers() {
  Object.values(AppState.activeTimers).forEach(t => {
    if (t.intervalId) clearInterval(t.intervalId);
  });
  AppState.activeTimers = {};
}

function scaleQuantityText(itemText, factor) {
  if (factor === 1.0) return itemText;
  return itemText.replace(/^(\d+(?:\.\d+)?|\d+\/\d+)\s*([a-zA-Z%°]*)/, (match, num, unit) => {
    let val = 0;
    if (num.includes('/')) {
      const [n, d] = num.split('/').map(Number);
      val = n / d;
    } else {
      val = parseFloat(num);
    }
    const scaled = Math.round(val * factor * 10) / 10;
    const formatted = scaled % 1 === 0 ? scaled.toFixed(0) : scaled.toFixed(1);
    return `${formatted} ${unit}`.trim();
  });
}

function renderModalContent() {
  const r = AppState.activeModalRecipe;
  if (!r) return;

  const scale = AppState.activeModalScale;
  const scaledCals = Math.round(r.nutrition.calories * scale);
  const scaledPro = Math.round(r.nutrition.protein * scale * 10) / 10;
  const scaledCarbs = Math.round(r.nutrition.carbs * scale * 10) / 10;
  const scaledFat = Math.round(r.nutrition.fat * scale * 10) / 10;

  document.getElementById('modal-title').innerText = r.title;
  document.getElementById('modal-category-badge').innerHTML = `
    <span class="flex items-center gap-1.5">
      <i data-lucide="shield-check" class="w-3.5 h-3.5 text-emerald-400"></i>
      100% Halal • ${r.category} • ${r.nutrition.protein}g Protein
    </span>
  `;
  document.getElementById('modal-image').src = r.image;

  document.getElementById('modal-servings-text').innerText = `${r.nutrition.servings} ${scale !== 1.0 ? `(Scaled x${scale})` : ''}`;

  document.getElementById('modal-cals').innerText = scaledCals;
  document.getElementById('modal-protein').innerText = `${scaledPro}g`;
  document.getElementById('modal-carbs').innerText = `${scaledCarbs}g`;
  document.getElementById('modal-fat').innerText = `${scaledFat}g`;

  const totalMacroCals = (scaledPro * 4) + (scaledCarbs * 4) + (scaledFat * 9) || 1;
  const proPct = Math.round((scaledPro * 4 / totalMacroCals) * 100);
  const carbPct = Math.round((scaledCarbs * 4 / totalMacroCals) * 100);
  const fatPct = Math.round((scaledFat * 9 / totalMacroCals) * 100);

  document.getElementById('macro-bar-pro').style.width = `${proPct}%`;
  document.getElementById('macro-bar-carb').style.width = `${carbPct}%`;
  document.getElementById('macro-bar-fat').style.width = `${fatPct}%`;

  document.getElementById('macro-pct-pro').innerText = `${proPct}%`;
  document.getElementById('macro-pct-carb').innerText = `${carbPct}%`;
  document.getElementById('macro-pct-fat').innerText = `${fatPct}%`;

  const scaleBtns = [0.5, 1.0, 2.0, 3.0, 4.0];
  const scaleContainer = document.getElementById('modal-scale-buttons');
  scaleContainer.innerHTML = scaleBtns.map(s => `
    <button class="scale-btn px-2.5 py-1 text-xs font-bold rounded-lg border transition ${s === scale ? 'bg-emerald-500 text-slate-950 border-emerald-400 font-extrabold shadow' : 'bg-slate-800 text-slate-300 border-slate-700 hover:bg-slate-700'}" data-scale="${s}">
      ${s}x
    </button>
  `).join('');

  scaleContainer.querySelectorAll('.scale-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      AppState.activeModalScale = parseFloat(e.currentTarget.dataset.scale);
      renderModalContent();
    });
  });

  const methodTabBtn = document.getElementById('tab-btn-method');
  const ipTabBtn = document.getElementById('tab-btn-instantpot');
  const methodContent = document.getElementById('modal-method-section');
  const ipContent = document.getElementById('modal-instantpot-section');

  if (methodTabBtn && ipTabBtn) {
    if (AppState.modalActiveTab === 'method') {
      methodTabBtn.className = "px-4 py-2 rounded-xl text-xs sm:text-sm font-bold bg-emerald-500 text-slate-950 shadow";
      ipTabBtn.className = "px-4 py-2 rounded-xl text-xs sm:text-sm font-bold bg-slate-800 text-slate-300 hover:bg-slate-700 border border-slate-700";
      methodContent.classList.remove('hidden');
      ipContent.classList.add('hidden');
    } else {
      ipTabBtn.className = "px-4 py-2 rounded-xl text-xs sm:text-sm font-bold bg-amber-500 text-slate-950 shadow";
      methodTabBtn.className = "px-4 py-2 rounded-xl text-xs sm:text-sm font-bold bg-slate-800 text-slate-300 hover:bg-slate-700 border border-slate-700";
      methodContent.classList.add('hidden');
      ipContent.classList.remove('hidden');
    }

    methodTabBtn.onclick = () => { AppState.modalActiveTab = 'method'; renderModalContent(); };
    ipTabBtn.onclick = () => { AppState.modalActiveTab = 'instantpot'; renderModalContent(); };
  }

  const ingContainer = document.getElementById('modal-ingredients-list');
  let ingHtml = '';

  if (r.ingredientSections && r.ingredientSections.length > 0) {
    r.ingredientSections.forEach((sec, secIdx) => {
      if (sec.name && sec.name.toLowerCase() !== 'ingredients') {
        ingHtml += `<h4 class="text-xs uppercase font-bold text-emerald-400 mt-3 mb-1.5 tracking-wider">${sec.name}</h4>`;
      }
      sec.items.forEach((item, itemIdx) => {
        const itemKey = `${secIdx}-${itemIdx}`;
        const isChecked = AppState.checkedIngredients.has(itemKey);
        const scaledText = scaleQuantityText(item, scale);
        ingHtml += `
          <label class="flex items-start gap-2.5 py-1.5 px-2 rounded-lg hover:bg-slate-800/50 cursor-pointer select-none group">
            <input type="checkbox" class="custom-checkbox ing-checkbox mt-0.5" data-key="${itemKey}" ${isChecked ? 'checked' : ''}>
            <span class="text-sm text-slate-200 group-hover:text-white transition ${isChecked ? 'checked-item' : ''}">
              ${scaledText}
            </span>
          </label>
        `;
      });
    });
  } else {
    r.ingredients.forEach((item, idx) => {
      const isChecked = AppState.checkedIngredients.has(idx.toString());
      const scaledText = scaleQuantityText(item, scale);
      ingHtml += `
        <label class="flex items-start gap-2.5 py-1.5 px-2 rounded-lg hover:bg-slate-800/50 cursor-pointer select-none group">
          <input type="checkbox" class="custom-checkbox ing-checkbox mt-0.5" data-key="${idx}" ${isChecked ? 'checked' : ''}>
          <span class="text-sm text-slate-200 group-hover:text-white transition ${isChecked ? 'checked-item' : ''}">
            ${scaledText}
          </span>
        </label>
      `;
    });
  }
  ingContainer.innerHTML = ingHtml;

  ingContainer.querySelectorAll('.ing-checkbox').forEach(cb => {
    cb.addEventListener('change', (e) => {
      const key = e.target.dataset.key;
      const span = e.target.closest('label').querySelector('span');
      if (e.target.checked) {
        AppState.checkedIngredients.add(key);
        span.classList.add('checked-item');
      } else {
        AppState.checkedIngredients.delete(key);
        span.classList.remove('checked-item');
      }
    });
  });

  renderMethodStepsWithTimers(r);
  renderInstantPotSection(r);

  const notesContainer = document.getElementById('modal-notes-container');
  if (r.notes && r.notes.trim()) {
    notesContainer.classList.remove('hidden');
    document.getElementById('modal-notes-text').innerText = r.notes;
  } else {
    notesContainer.classList.add('hidden');
  }

  const tagsContainer = document.getElementById('modal-tags-container');
  tagsContainer.innerHTML = r.tags.map(t => `
    <span class="px-2.5 py-1 rounded-full text-xs font-medium bg-slate-800 text-slate-300 border border-slate-700">
      #${t}
    </span>
  `).join('');

  setupModalActionButtons(r, scale);
  initLucideIcons();
}

function renderMethodStepsWithTimers(r) {
  const stepsContainer = document.getElementById('modal-instructions-list');
  const totalSteps = r.instructions.length;
  const completedCount = AppState.checkedSteps.size;
  const progressPct = totalSteps > 0 ? Math.round((completedCount / totalSteps) * 100) : 0;

  let stepsHtml = `
    <button onclick="startGuidedCooking('method')" class="w-full mb-3 py-3.5 px-4 rounded-2xl bg-gradient-to-r from-emerald-500 to-lime-400 hover:from-emerald-400 hover:to-lime-300 text-slate-950 font-heading font-black text-sm flex items-center justify-center gap-2 shadow-lg shadow-emerald-500/25 transition active:scale-[0.99]">
      <i data-lucide="play-circle" class="w-5 h-5"></i>
      <span>Start Guided Cooking (Preheat & Step Timers)</span>
    </button>
    <div class="p-3 mb-3 rounded-xl bg-slate-900 border border-slate-800 flex items-center justify-between gap-3">
      <div class="flex items-center gap-2">
        <i data-lucide="check-circle-2" class="w-4 h-4 text-emerald-400"></i>
        <span class="text-xs font-bold text-slate-200">
          Step Completion: <span class="text-emerald-400 font-mono">${completedCount} of ${totalSteps}</span>
        </span>
      </div>
      <div class="w-36 bg-slate-800 h-2 rounded-full overflow-hidden">
        <div class="bg-emerald-500 h-full transition-all duration-300" style="width: ${progressPct}%"></div>
      </div>
    </div>
  `;

  stepsHtml += r.instructions.map((step, idx) => {
    const isChecked = AppState.checkedSteps.has(idx);
    const duration = extractStepDuration(step);
    const stepKey = `step-${idx}`;
    const timerState = AppState.activeTimers[stepKey];

    return `
      <div class="step-card p-4 rounded-xl border transition-all duration-200 ${isChecked ? 'bg-emerald-950/20 border-emerald-500/40 opacity-75' : 'bg-slate-800/40 border-slate-700/60 hover:border-slate-600'}">
        <div class="flex items-start gap-3.5">
          <label class="flex items-center cursor-pointer mt-0.5 select-none" title="Mark step complete">
            <input type="checkbox" class="custom-checkbox step-tick-cb w-5 h-5" data-step="${idx}" ${isChecked ? 'checked' : ''}>
          </label>

          <div class="flex-1 space-y-2">
            <div class="flex items-baseline justify-between gap-2">
              <span class="text-[11px] font-heading font-black tracking-wider uppercase ${isChecked ? 'text-emerald-400' : 'text-slate-400'}">
                Step ${idx + 1}
              </span>
              ${duration ? `
                <span class="text-[10px] text-amber-400 bg-amber-500/10 border border-amber-500/20 px-2 py-0.5 rounded-full font-mono flex items-center gap-1">
                  <i data-lucide="clock" class="w-3 h-3"></i> ~${Math.round(duration / 60)} min
                </span>
              ` : ''}
            </div>

            <p class="text-sm leading-relaxed text-slate-200 ${isChecked ? 'line-through text-slate-400' : ''}">
              ${step}
            </p>

            ${duration ? `
              <div class="pt-2 border-t border-slate-700/40 flex items-center gap-2">
                ${!timerState ? `
                  <button class="start-timer-btn px-3 py-1.5 rounded-lg bg-amber-500/15 hover:bg-amber-500/25 text-amber-300 border border-amber-500/30 text-xs font-bold flex items-center gap-1.5 transition" data-step-key="${stepKey}" data-duration="${duration}">
                    <i data-lucide="play" class="w-3.5 h-3.5"></i> Start ${Math.round(duration / 60)}m Timer
                  </button>
                ` : `
                  <div class="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-slate-900 border border-amber-500/50 shadow-md">
                    <i data-lucide="timer" class="w-4 h-4 text-amber-400 ${timerState.isRunning ? 'animate-pulse' : ''}"></i>
                    <span class="font-mono font-black text-sm text-amber-300 w-14 text-center">
                      ${formatTime(timerState.remainingSec)}
                    </span>
                    <button class="timer-toggle-btn p-1 rounded hover:bg-slate-800 text-slate-300" data-step-key="${stepKey}" title="${timerState.isRunning ? 'Pause' : 'Resume'}">
                      <i data-lucide="${timerState.isRunning ? 'pause' : 'play'}" class="w-3.5 h-3.5"></i>
                    </button>
                    <button class="timer-reset-btn p-1 rounded hover:bg-slate-800 text-slate-400 hover:text-rose-400" data-step-key="${stepKey}" data-duration="${duration}" title="Reset">
                      <i data-lucide="rotate-ccw" class="w-3.5 h-3.5"></i>
                    </button>
                  </div>
                `}
              </div>
            ` : ''}

          </div>
        </div>
      </div>
    `;
  }).join('');

  stepsContainer.innerHTML = stepsHtml;

  stepsContainer.querySelectorAll('.step-tick-cb').forEach(cb => {
    cb.addEventListener('change', (e) => {
      const stepIdx = parseInt(e.target.dataset.step);
      if (e.target.checked) {
        AppState.checkedSteps.add(stepIdx);
      } else {
        AppState.checkedSteps.delete(stepIdx);
      }
      renderMethodStepsWithTimers(r);
      initLucideIcons();
    });
  });

  stepsContainer.querySelectorAll('.start-timer-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      const key = e.currentTarget.dataset.stepKey;
      const duration = parseInt(e.currentTarget.dataset.duration);
      startTimer(key, duration, r);
    });
  });

  stepsContainer.querySelectorAll('.timer-toggle-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      const key = e.currentTarget.dataset.stepKey;
      toggleTimer(key, r);
    });
  });

  stepsContainer.querySelectorAll('.timer-reset-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      const key = e.currentTarget.dataset.stepKey;
      const duration = parseInt(e.currentTarget.dataset.duration);
      resetTimer(key, duration, r);
    });
  });

  initLucideIcons();
}

function refreshActiveStepsView(recipe) {
  if (AppState.modalActiveTab === 'instantpot') {
    renderInstantPotSection(recipe);
  } else {
    renderMethodStepsWithTimers(recipe);
  }
}

function requestBrowserNotificationPermission() {
  try {
    if ('Notification' in window && Notification.permission === 'default') {
      Notification.requestPermission().catch(() => {});
    }
  } catch {}
}

function sendTimerNotification(title, message) {
  // 1. Native Android heads-up notification (with sound & vibration)
  try {
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.notifyTimerComplete === 'function') {
      window.AndroidMealieBridge.notifyTimerComplete(title, message);
      return;
    }
  } catch {}

  // 2. Browser / PWA Notification API fallback
  try {
    if ('Notification' in window && Notification.permission === 'granted') {
      new Notification(title, {
        body: message,
        icon: 'images/icon-192.png',
        badge: 'images/icon-192.png'
      });
    }
  } catch {}
}

function startTimer(key, duration, recipe) {
  requestBrowserNotificationPermission();
  if (AppState.activeTimers[key] && AppState.activeTimers[key].intervalId) {
    clearInterval(AppState.activeTimers[key].intervalId);
  }

  AppState.activeTimers[key] = {
    totalSec: duration,
    remainingSec: duration,
    isRunning: true,
    isReady: false,
    recipeTitle: recipe ? recipe.title : 'Recipe',
    recipeId: recipe ? recipe.id : null,
    label: key.replace(/^ip-step-/, 'IP Step ').replace(/^step-/, 'Step '),
    intervalId: null
  };

  AppState.activeTimers[key].intervalId = setInterval(() => {
    if (AppState.activeTimers[key].remainingSec > 0) {
      AppState.activeTimers[key].remainingSec--;
      refreshActiveStepsView(recipe);
      renderPinnedTopTimerBar();
    } else {
      clearInterval(AppState.activeTimers[key].intervalId);
      AppState.activeTimers[key].isRunning = false;
      AppState.activeTimers[key].isReady = true;
      playTimerChime();
      if (navigator.vibrate) navigator.vibrate([300, 150, 300, 150, 500]);
      sendTimerNotification('Clean Cooking — Timer Ready!', `Step timer finished for ${recipe.title}!`);
      showToast(`⏰ Step Timer Complete for ${recipe.title}!`);
      refreshActiveStepsView(recipe);
      renderPinnedTopTimerBar();
    }
  }, 1000);

  refreshActiveStepsView(recipe);
  renderPinnedTopTimerBar();
}

function toggleTimer(key, recipe) {
  const t = AppState.activeTimers[key];
  if (!t) return;

  if (t.isRunning) {
    clearInterval(t.intervalId);
    t.isRunning = false;
  } else {
    t.isRunning = true;
    t.intervalId = setInterval(() => {
      if (t.remainingSec > 0) {
        t.remainingSec--;
        refreshActiveStepsView(recipe);
      } else {
        clearInterval(t.intervalId);
        t.isRunning = false;
        playTimerChime();
        showToast(`⏰ Step Timer Complete for ${recipe.title}!`);
        refreshActiveStepsView(recipe);
      }
    }, 1000);
  }
  refreshActiveStepsView(recipe);
}

function resetTimer(key, duration, recipe) {
  if (AppState.activeTimers[key] && AppState.activeTimers[key].intervalId) {
    clearInterval(AppState.activeTimers[key].intervalId);
  }
  delete AppState.activeTimers[key];
  refreshActiveStepsView(recipe);
}

function renderInstantPotSection(r) {
  const container = document.getElementById('modal-instantpot-section');
  if (!container) return;

  const ip = r.instantPot;
  if (!ip) {
    container.innerHTML = `<p class="text-sm text-slate-400">No pressure cooker instructions available.</p>`;
    return;
  }

  const totalSteps = ip.steps ? ip.steps.length : 0;
  const completedCount = AppState.checkedIpSteps.size;
  const progressPct = totalSteps > 0 ? Math.round((completedCount / totalSteps) * 100) : 0;

  container.innerHTML = `
    <div class="space-y-4">
      <button onclick="startGuidedCooking('instantpot')" class="w-full py-3.5 px-4 rounded-2xl bg-gradient-to-r from-amber-500 to-orange-400 hover:from-amber-400 hover:to-orange-300 text-slate-950 font-heading font-black text-sm flex items-center justify-center gap-2 shadow-lg shadow-amber-500/25 transition active:scale-[0.99]">
        <i data-lucide="play-circle" class="w-5 h-5"></i>
        <span>Start Guided Instant Pot Cooking (Preheat & Step Timers)</span>
      </button>
      <!-- 4-Card Pro Specs Grid -->
      <div class="p-3.5 rounded-2xl bg-amber-500/10 border border-amber-500/25 grid grid-cols-2 sm:grid-cols-4 gap-2.5">
        <div class="p-2.5 rounded-xl bg-slate-900/70 border border-slate-800">
          <span class="block text-[10px] text-amber-400 uppercase font-bold tracking-wider">Appliance & Mode</span>
          <span class="font-heading font-extrabold text-xs sm:text-sm text-white line-clamp-1" title="${ip.mode}">${ip.mode}</span>
        </div>
        <div class="p-2.5 rounded-xl bg-slate-900/70 border border-slate-800">
          <span class="block text-[10px] text-blue-400 uppercase font-bold tracking-wider">Pressure / Heat</span>
          <span class="font-heading font-extrabold text-xs sm:text-sm text-blue-300">${ip.pressureLevel || 'High Pressure'}</span>
        </div>
        <div class="p-2.5 rounded-xl bg-slate-900/70 border border-slate-800">
          <span class="block text-[10px] text-emerald-400 uppercase font-bold tracking-wider">Cook Duration</span>
          <span class="font-heading font-extrabold text-xs sm:text-sm text-emerald-300 font-mono">${ip.cookTime || 'N/A'}</span>
        </div>
        <div class="p-2.5 rounded-xl bg-slate-900/70 border border-slate-800">
          <span class="block text-[10px] text-purple-400 uppercase font-bold tracking-wider">Steam Release / Lid</span>
          <span class="font-heading font-extrabold text-xs sm:text-sm text-purple-300">${ip.release || 'Quick Release'}</span>
        </div>
      </div>

      <!-- Liquid & Steam Requirement Alert -->
      <div class="p-3 rounded-xl bg-slate-900/90 border border-amber-500/30 flex items-center gap-3 text-xs text-slate-300">
        <div class="w-8 h-8 rounded-lg bg-amber-500/20 text-amber-400 flex items-center justify-center flex-shrink-0">
          <i data-lucide="droplet" class="w-4 h-4"></i>
        </div>
        <div>
          <span class="font-bold text-amber-300">Liquid / Hotpot Broth Requirement:</span>
          <span class="text-slate-200 ml-1">${ip.liquidRequired || 'Minimum 120ml (1/2 cup) cooking broth or water'}</span>
        </div>
      </div>

      <!-- Completion Bar -->
      <div class="p-3 rounded-xl bg-slate-900 border border-slate-800 flex items-center justify-between gap-3">
        <div class="flex items-center gap-2">
          <i data-lucide="gauge" class="w-4 h-4 text-amber-400"></i>
          <span class="text-xs font-bold text-slate-200">
            Pressure Cooker / Hotpot Progress: <span class="text-amber-400 font-mono">${completedCount} of ${totalSteps}</span>
          </span>
        </div>
        <div class="w-36 bg-slate-800 h-2 rounded-full overflow-hidden">
          <div class="bg-amber-500 h-full transition-all duration-300" style="width: ${progressPct}%"></div>
        </div>
      </div>

      <!-- Steps with Checkboxes and Timers -->
      <div class="space-y-2.5">
        <h4 class="font-heading font-bold text-sm text-slate-200 flex items-center gap-2">
          <i data-lucide="list-ordered" class="w-4 h-4 text-amber-400"></i>
          Pressure Cooker & Hotpot (Instant Pot Pro) Directions
        </h4>

        <div class="space-y-2" id="ip-steps-list">
          ${ip.steps.map((step, idx) => {
            const isChecked = AppState.checkedIpSteps.has(idx);
            const duration = extractStepDuration(step);
            const stepKey = `ip-step-${idx}`;
            const timerState = AppState.activeTimers[stepKey];

            return `
              <div class="step-card p-4 rounded-xl border transition-all duration-200 ${isChecked ? 'bg-amber-950/20 border-amber-500/40 opacity-75' : 'bg-slate-800/40 border-slate-700/60 hover:border-slate-600'}">
                <div class="flex items-start gap-3.5">
                  <label class="flex items-center cursor-pointer mt-0.5 select-none" title="Mark step complete">
                    <input type="checkbox" class="custom-checkbox ip-step-tick-cb w-5 h-5 accent-amber-500" data-step="${idx}" ${isChecked ? 'checked' : ''}>
                  </label>

                  <div class="flex-1 space-y-2">
                    <div class="flex items-baseline justify-between gap-2">
                      <span class="text-[11px] font-heading font-black tracking-wider uppercase ${isChecked ? 'text-amber-400' : 'text-slate-400'}">
                        Step ${idx + 1}
                      </span>
                      ${duration ? `
                        <span class="text-[10px] text-amber-400 bg-amber-500/10 border border-amber-500/20 px-2 py-0.5 rounded-full font-mono flex items-center gap-1">
                          <i data-lucide="clock" class="w-3 h-3"></i> ~${Math.round(duration / 60)} min
                        </span>
                      ` : ''}
                    </div>

                    <p class="text-sm leading-relaxed text-slate-200 ${isChecked ? 'line-through text-slate-400' : ''}">
                      ${step}
                    </p>

                    ${duration ? `
                      <div class="pt-2 border-t border-slate-700/40 flex items-center gap-2">
                        ${!timerState ? `
                          <button class="ip-start-timer-btn px-3 py-1.5 rounded-lg bg-amber-500/15 hover:bg-amber-500/25 text-amber-300 border border-amber-500/30 text-xs font-bold flex items-center gap-1.5 transition" data-step-key="${stepKey}" data-duration="${duration}">
                            <i data-lucide="play" class="w-3.5 h-3.5"></i> Start ${Math.round(duration / 60)}m Timer
                          </button>
                        ` : `
                          <div class="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-slate-900 border border-amber-500/50 shadow-md">
                            <i data-lucide="timer" class="w-4 h-4 text-amber-400 ${timerState.isRunning ? 'animate-pulse' : ''}"></i>
                            <span class="font-mono font-black text-sm text-amber-300 w-14 text-center">
                              ${formatTime(timerState.remainingSec)}
                            </span>
                            <button class="ip-timer-toggle-btn p-1 rounded hover:bg-slate-800 text-slate-300" data-step-key="${stepKey}" title="${timerState.isRunning ? 'Pause' : 'Resume'}">
                              <i data-lucide="${timerState.isRunning ? 'pause' : 'play'}" class="w-3.5 h-3.5"></i>
                            </button>
                            <button class="ip-timer-reset-btn p-1 rounded hover:bg-slate-800 text-slate-400 hover:text-rose-400" data-step-key="${stepKey}" data-duration="${duration}" title="Reset">
                              <i data-lucide="rotate-ccw" class="w-3.5 h-3.5"></i>
                            </button>
                          </div>
                        `}
                      </div>
                    ` : ''}

                  </div>
                </div>
              </div>
            `;
          }).join('')}
        </div>
      </div>

      <!-- Pressure Cooker & Hotpot Pro Tips -->
      <div class="p-3.5 rounded-xl bg-slate-900/80 border border-slate-800 text-xs text-slate-400 space-y-1.5">
        <p class="flex items-center gap-1.5 font-bold text-amber-300">
          <i data-lucide="shield-alert" class="w-4 h-4"></i> Pressure Cooker & Hotpot Pro Tips:
        </p>
        <p>• <strong>Pressure Cooker Mode:</strong> Always ensure the steam release valve is set to <em>Sealing</em> and there is minimum 120ml liquid in the pot before sealing to avoid the <em>Food Burn</em> warning.</p>
        <p>• <strong>Hotpot Mode:</strong> Use <em>Sauté / Hotpot</em> (Med/High) with lid off (or glass lid) for tabletop hotpot simmering, searing, reducing broths, or melting cheese.</p>
        <p>• <strong>Steaming / Baking:</strong> Use the stainless steel trivet with 250ml water beneath for delicate cakes, puddings, oats, and tender steamed proteins.</p>
      </div>
    </div>
  `;

  // Attach event listeners for Instant Pot checkboxes and timers
  container.querySelectorAll('.ip-step-tick-cb').forEach(cb => {
    cb.addEventListener('change', (e) => {
      const stepIdx = parseInt(e.target.dataset.step);
      if (e.target.checked) {
        AppState.checkedIpSteps.add(stepIdx);
      } else {
        AppState.checkedIpSteps.delete(stepIdx);
      }
      renderInstantPotSection(r);
      initLucideIcons();
    });
  });

  container.querySelectorAll('.ip-start-timer-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      const key = e.currentTarget.dataset.stepKey;
      const duration = parseInt(e.currentTarget.dataset.duration);
      startTimer(key, duration, r);
    });
  });

  container.querySelectorAll('.ip-timer-toggle-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      const key = e.currentTarget.dataset.stepKey;
      toggleTimer(key, r);
    });
  });

  container.querySelectorAll('.ip-timer-reset-btn').forEach(btn => {
    btn.addEventListener('click', (e) => {
      const key = e.currentTarget.dataset.stepKey;
      const duration = parseInt(e.currentTarget.dataset.duration);
      resetTimer(key, duration, r);
    });
  });

  initLucideIcons();
}

function setupModalActionButtons(recipe, scale) {
  const addPrepBtn = document.getElementById('modal-add-prep-btn');
  if (addPrepBtn) {
    addPrepBtn.onclick = () => {
      addToMealPrep(recipe, 1);
    };
  }

  const addShopBtn = document.getElementById('modal-add-shopping-btn');
  if (addShopBtn) {
    addShopBtn.onclick = () => {
      const itemsToAdd = recipe.ingredients.map(ing => ({
        id: 'shop-' + Date.now() + '-' + Math.random().toString(36).substr(2, 5),
        text: scaleQuantityText(ing, scale),
        recipeTitle: recipe.title,
        completed: false
      }));

      AppState.shoppingList.push(...itemsToAdd);
      saveShoppingList();
      showToast(`Added ${itemsToAdd.length} ingredients to Shopping List!`);
    };
  }

  const planSlotBtns = document.querySelectorAll('.plan-slot-add-btn');
  planSlotBtns.forEach(btn => {
    btn.onclick = (e) => {
      const slot = e.currentTarget.dataset.slot;
      addToMealPlan(slot, recipe, scale);
    };
  });
}

function addToMealPlan(slot, recipe, scale) {
  const entry = {
    planId: 'plan-' + Date.now(),
    recipeId: recipe.id,
    title: recipe.title,
    category: recipe.category,
    image: recipe.image,
    scale: scale,
    slot: slot,
    nutrition: {
      calories: Math.round(recipe.nutrition.calories * scale),
      protein: Math.round(recipe.nutrition.protein * scale * 10) / 10,
      carbs: Math.round(recipe.nutrition.carbs * scale * 10) / 10,
      fat: Math.round(recipe.nutrition.fat * scale * 10) / 10
    }
  };
  AppState.mealPlan[slot].push(entry);

  saveMealPlan();
  try {
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.onRecipeLogged === 'function') {
      window.AndroidMealieBridge.onRecipeLogged(JSON.stringify(entry));
    }
  } catch (e) { console.warn('IronPulse macro bridge:', e); }
  showToast(`Logged to IronPulse & today's ${slot.toUpperCase()}!`);
}

window.applyIronPulseProfile = function(rawJson) {
  try {
    const incoming = typeof rawJson === 'string' ? JSON.parse(rawJson) : rawJson;
    if (!incoming) return;
    AppState.userProfile = { ...AppState.userProfile, ...incoming };
    localStorage.setItem('clean_cooking_user_profile', JSON.stringify(AppState.userProfile));
    if (incoming.prepDays && incoming.prepDays >= 1 && incoming.prepDays <= 7) {
      AppState.mealPrep.days = incoming.prepDays;
      localStorage.setItem('clean_cooking_meal_prep', JSON.stringify(AppState.mealPrep));
    }
    if (typeof loadUserProfile === 'function') loadUserProfile();
  } catch (e) { console.warn('applyIronPulseProfile:', e); }
};

function showToast(msg) {
  let toast = document.getElementById('app-toast');
  if (!toast) {
    toast = document.createElement('div');
    toast.id = 'app-toast';
    toast.className = 'fixed bottom-6 right-6 z-50 px-4 py-2.5 rounded-xl bg-emerald-600 text-slate-950 font-bold text-sm shadow-xl flex items-center gap-2 transform transition-all duration-300';
    document.body.appendChild(toast);
  }
  toast.innerHTML = `<i data-lucide="check-circle" class="w-4 h-4"></i> ${msg}`;
  initLucideIcons();
  toast.style.opacity = '1';
  toast.style.transform = 'translateY(0)';

  setTimeout(() => {
    toast.style.opacity = '0';
    toast.style.transform = 'translateY(10px)';
  }, 2500);
}

// ================= MEAL PREP & BMR CALCULATOR ENGINE =================

function calculateBmrAndTargets() {
  const p = AppState.userProfile;
  const w = parseFloat(p.weight) || 80;
  const h = parseFloat(p.height) || 178;
  const a = parseInt(p.age) || 25;
  const g = p.gender || 'male';
  const act = parseFloat(p.activity) || 1.55;

  // Mifflin-St Jeor Formula
  let bmr = (10 * w) + (6.25 * h) - (5 * a);
  if (g === 'male') {
    bmr += 5;
  } else {
    bmr -= 161;
  }
  bmr = Math.round(bmr);

  const tdee = Math.round(bmr * act);
  let targetCals = tdee;
  let goalLabel = 'Maintenance';

  if (p.goal === 'bulk') {
    targetCals = tdee + 350; // Optimal lean bulking surplus
    goalLabel = '+350 kcal Lean Surplus';
  } else if (p.goal === 'cut') {
    targetCals = Math.max(1200, tdee - 500); // Sustainable fat loss deficit
    goalLabel = '-500 kcal Fat Loss Deficit';
  }

  const targetPro = Math.round(w * 2.2); // 2.2g per kg
  const days = AppState.mealPrep.days || 5;

  return {
    bmr,
    tdee,
    targetCals,
    targetPro,
    goalLabel,
    days,
    batchTargetCals: targetCals * days,
    batchTargetPro: targetPro * days
  };
}

function updateBmrCalculation() {
  const genderEl = document.getElementById('prep-gender');
  const ageEl = document.getElementById('prep-age');
  const heightFtEl = document.getElementById('prep-height-ft');
  const heightInEl = document.getElementById('prep-height-in');
  const heightHintEl = document.getElementById('prep-height-cm-hint');
  const weightEl = document.getElementById('prep-weight');
  const actEl = document.getElementById('prep-activity');
  const goalEl = document.getElementById('prep-goal');

  if (genderEl) AppState.userProfile.gender = genderEl.value;
  if (ageEl) AppState.userProfile.age = parseInt(ageEl.value) || 28;
  if (heightFtEl || heightInEl) {
    const ft = parseInt(heightFtEl ? heightFtEl.value : '5', 10);
    const inch = parseInt(heightInEl ? heightInEl.value : '0', 10);
    const safeFt = isNaN(ft) ? 5 : Math.max(3, Math.min(8, ft));
    const safeIn = isNaN(inch) ? 0 : Math.max(0, Math.min(11, inch));
    const cm = feetInchesToCm(safeFt, safeIn);
    AppState.userProfile.height = cm;
    if (heightHintEl) heightHintEl.textContent = `${cm} cm`;
  }
  if (weightEl) AppState.userProfile.weight = parseFloat(weightEl.value) || 80;
  if (actEl) AppState.userProfile.activity = parseFloat(actEl.value) || 1.55;
  if (goalEl) AppState.userProfile.goal = goalEl.value;

  localStorage.setItem('clean_cooking_user_profile', JSON.stringify(AppState.userProfile));

  const stats = calculateBmrAndTargets();

  const bmrEl = document.getElementById('stat-bmr');
  const tdeeEl = document.getElementById('stat-tdee');
  const calsEl = document.getElementById('stat-target-cals');
  const proEl = document.getElementById('stat-target-pro');
  const batchCalsEl = document.getElementById('stat-batch-cals');
  const batchProEl = document.getElementById('stat-batch-pro');
  const goalBadgeEl = document.getElementById('stat-goal-badge');

  if (bmrEl) bmrEl.innerText = stats.bmr.toLocaleString();
  if (tdeeEl) tdeeEl.innerText = stats.tdee.toLocaleString();
  if (calsEl) calsEl.innerText = stats.targetCals.toLocaleString();
  if (proEl) proEl.innerText = stats.targetPro.toLocaleString();
  if (batchCalsEl) batchCalsEl.innerText = `${stats.batchTargetCals.toLocaleString()} kcal for ${stats.days} days`;
  if (batchProEl) batchProEl.innerText = `${stats.batchTargetPro.toLocaleString()}g protein for ${stats.days} days`;
  if (goalBadgeEl) goalBadgeEl.innerText = stats.goalLabel;

  renderMealPrepSection();
}

function setMealPrepDays(days) {
  AppState.mealPrep.days = parseInt(days) || 5;
  saveMealPrep();

  document.querySelectorAll('.prep-days-pill').forEach(btn => {
    btn.className = "prep-days-pill px-3 py-1.5 rounded-lg text-xs font-bold transition text-slate-400 hover:text-white";
  });

  const activeBtn = document.getElementById(`prep-days-btn-${days}`);
  if (activeBtn) {
    activeBtn.className = "prep-days-pill px-3 py-1.5 rounded-lg text-xs font-bold transition bg-emerald-500 text-slate-950 font-extrabold shadow";
  }

  updateBmrCalculation();
  showToast(`Updated to ${days}-Day Meal Prep Batch!`);
}

function promptCustomPrepDays() {
  const input = prompt("Enter number of meal prep days (e.g. 4, 10, 14):", AppState.mealPrep.days || 5);
  if (input) {
    const days = parseInt(input);
    if (!isNaN(days) && days >= 1 && days <= 60) {
      setMealPrepDays(days);
    } else {
      alert("Please enter a valid number of days between 1 and 60.");
    }
  }
}

function saveMealPrep() {
  localStorage.setItem('clean_cooking_meal_prep', JSON.stringify(AppState.mealPrep));
}

function addToMealPrep(recipe, servingsPerDay = 1) {
  if (!AppState.mealPrep.meals) AppState.mealPrep.meals = [];

  const existing = AppState.mealPrep.meals.find(m => m.recipeId === recipe.id);
  if (existing) {
    existing.servingsPerDay = (existing.servingsPerDay || 1) + servingsPerDay;
    showToast(`Increased ${recipe.title} to ${existing.servingsPerDay} servings/day!`);
  } else {
    AppState.mealPrep.meals.push({
      prepId: 'prep-' + Date.now() + '-' + Math.random().toString(36).substr(2, 4),
      recipeId: recipe.id,
      title: recipe.title,
      category: recipe.category,
      subCategory: recipe.subCategory,
      image: recipe.image,
      servingsPerDay: servingsPerDay,
      scale: 1.0,
      nutrition: { ...recipe.nutrition },
      instantPot: recipe.instantPot
    });
    showToast(`Added ${recipe.title} to your ${AppState.mealPrep.days || 5}-Day Meal Prep!`);
  }
  AppState.showingAutoSuggest = false;
  saveMealPrep();
  if (AppState.currentTab === 'planner') {
    renderPlannerView();
  }
}

function quickAddRecipeToMealPrep(id) {
  const recipe = AppState.recipes.find(r => r.id === id);
  if (recipe) {
    addToMealPrep(recipe, 1);
  }
}

function adjustMealPrepServings(prepId, delta) {
  const item = AppState.mealPrep.meals.find(m => m.prepId === prepId);
  if (!item) return;

  item.servingsPerDay = Math.max(1, (item.servingsPerDay || 1) + delta);
  saveMealPrep();
  renderMealPrepSection();
}

function removeMealFromPrep(prepId) {
  AppState.mealPrep.meals = AppState.mealPrep.meals.filter(m => m.prepId !== prepId);
  saveMealPrep();
  renderMealPrepSection();
  showToast("Removed meal from prep list.");
}

function clearEntireMealPrep() {
  if (confirm("Are you sure you want to clear your meal prep list?")) {
    AppState.mealPrep.meals = [];
    AppState.showingAutoSuggest = false;
    saveMealPrep();
    renderMealPrepSection();
    showToast("Meal prep list cleared.");
  }
}

function getSuggestedMealPlan(goal, targetCals, targetPro) {
  const breakfasts = AppState.recipes.filter(r => r.category === 'Breakfast');
  const lunches = AppState.recipes.filter(r => r.category === 'Lunch');
  const dinners = AppState.recipes.filter(r => r.category === 'Dinner');
  const snacks = AppState.recipes.filter(r => r.category === 'Drinks' || r.category === 'Snacks');

  if (goal === 'bulk') {
    breakfasts.sort((a,b) => b.nutrition.calories - a.nutrition.calories);
    lunches.sort((a,b) => b.nutrition.calories - a.nutrition.calories);
    dinners.sort((a,b) => b.nutrition.calories - a.nutrition.calories);
    snacks.sort((a,b) => b.nutrition.calories - a.nutrition.calories);
  } else {
    breakfasts.sort((a,b) => b.nutrition.proteinCalPct - a.nutrition.proteinCalPct);
    lunches.sort((a,b) => b.nutrition.proteinCalPct - a.nutrition.proteinCalPct);
    dinners.sort((a,b) => b.nutrition.proteinCalPct - a.nutrition.proteinCalPct);
    snacks.sort((a,b) => b.nutrition.proteinCalPct - a.nutrition.proteinCalPct);
  }

  const bTop = breakfasts.slice(0, 15);
  const lTop = lunches.slice(0, 15);
  const dTop = dinners.slice(0, 15);
  const sTop = snacks.slice(0, 15);

  let bestCombo = null;
  let bestDiff = 999999;

  for (let i = 0; i < 40; i++) {
    const b = bTop[Math.floor(Math.random() * bTop.length)];
    const l = lTop[Math.floor(Math.random() * lTop.length)];
    const d = dTop[Math.floor(Math.random() * dTop.length)];
    const s = sTop[Math.floor(Math.random() * sTop.length)];

    const cals = b.nutrition.calories + l.nutrition.calories + d.nutrition.calories + s.nutrition.calories;
    const pro = b.nutrition.protein + l.nutrition.protein + d.nutrition.protein + s.nutrition.protein;

    const diff = Math.abs(cals - targetCals) + (pro < targetPro ? (targetPro - pro) * 15 : 0);
    if (diff < bestDiff) {
      bestDiff = diff;
      bestCombo = [b, l, d, s];
    }
  }

  AppState.suggestedPlanCache = bestCombo || [breakfasts[0], lunches[0], dinners[0], snacks[0]];
  return AppState.suggestedPlanCache;
}

function triggerAutoSuggestPlan() {
  const stats = calculateBmrAndTargets();
  getSuggestedMealPlan(AppState.userProfile.goal, stats.targetCals, stats.targetPro);
  AppState.showingAutoSuggest = true;
  renderMealPrepSection();
  showToast("✨ Generated fresh personalized meal suggestions!");
}

function acceptSuggestedMealPlan() {
  if (!AppState.suggestedPlanCache || AppState.suggestedPlanCache.length === 0) {
    const stats = calculateBmrAndTargets();
    getSuggestedMealPlan(AppState.userProfile.goal, stats.targetCals, stats.targetPro);
  }

  AppState.suggestedPlanCache.forEach(r => {
    addToMealPrep(r, 1);
  });

  AppState.showingAutoSuggest = false;
  renderMealPrepSection();
  showToast(`✅ Locked in ${AppState.suggestedPlanCache.length} meals for ${AppState.mealPrep.days || 5} days!`);
}

function exportMealPrepToShoppingList() {
  if (!AppState.mealPrep.meals || AppState.mealPrep.meals.length === 0) {
    showToast("Your meal prep list is empty! Add or auto-suggest meals first.");
    return;
  }

  const days = AppState.mealPrep.days || 5;
  let addedCount = 0;

  AppState.mealPrep.meals.forEach(m => {
    const orig = AppState.recipes.find(r => r.id === m.recipeId);
    if (!orig) return;

    const totalServings = (m.servingsPerDay || 1) * days;
    orig.ingredients.forEach(ing => {
      AppState.shoppingList.push({
        id: 'shop-' + Date.now() + '-' + Math.random().toString(36).substr(2, 5),
        text: scaleQuantityText(ing, totalServings),
        recipeTitle: `${orig.title} (${days}-Day Meal Prep: ${totalServings} servings)`,
        completed: false
      });
      addedCount++;
    });
  });

  saveShoppingList();
  showToast(`🛒 Exported ${addedCount} batch ingredients for ${days} days to your Shopping List!`);
}

function renderMealPrepSection() {
  const container = document.getElementById('meal-prep-container');
  if (!container) return;

  const stats = calculateBmrAndTargets();
  const days = stats.days;
  const meals = AppState.mealPrep.meals || [];

  if (meals.length === 0 || AppState.showingAutoSuggest) {
    // Show Auto-Suggest View
    const suggested = AppState.suggestedPlanCache || getSuggestedMealPlan(AppState.userProfile.goal, stats.targetCals, stats.targetPro);
    let sugCals = 0;
    let sugPro = 0;
    let sugCarbs = 0;
    let sugFat = 0;
    suggested.forEach(r => {
      sugCals += r.nutrition.calories;
      sugPro += r.nutrition.protein;
      sugCarbs += r.nutrition.carbs;
      sugFat += r.nutrition.fat;
    });

    container.innerHTML = `
      <div class="glass-panel p-6 rounded-2xl border border-emerald-500/30 bg-gradient-to-b from-emerald-950/20 to-slate-900/60 space-y-5">
        <div class="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3 pb-4 border-b border-slate-800">
          <div>
            <span class="px-2.5 py-0.5 rounded-full text-xs font-bold bg-emerald-500/20 text-emerald-300 border border-emerald-500/30 flex items-center gap-1.5 inline-flex mb-1.5">
              <i data-lucide="sparkles" class="w-3.5 h-3.5 text-emerald-400"></i> Auto-Suggested Halal Plan
            </span>
            <h3 class="font-heading font-black text-xl text-white">Curated Meal Prep for Your ${AppState.userProfile.goal === 'bulk' ? 'Lean Muscle Gain' : 'Fat Loss'} Target</h3>
            <p class="text-xs text-slate-300 mt-1">
              You haven't added meals yet. We've handpicked these 4 complementary Halal recipes to hit your exact <strong>${stats.targetCals} kcal</strong> and <strong>${stats.targetPro}g protein</strong> target!
            </p>
          </div>
          <div class="flex items-center gap-2">
            <button onclick="triggerAutoSuggestPlan()" class="px-3.5 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-200 border border-slate-700 text-xs font-bold transition flex items-center gap-1.5">
              <i data-lucide="refresh-cw" class="w-3.5 h-3.5"></i> Shuffle
            </button>
            <button onclick="acceptSuggestedMealPlan()" class="px-4 py-2 rounded-xl bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-black text-xs shadow-lg shadow-emerald-500/25 transition flex items-center gap-1.5">
              <i data-lucide="check" class="w-4 h-4"></i> Accept & Add to ${days}-Day Prep
            </button>
          </div>
        </div>

        <!-- Suggested Daily Macro Summary Bar -->
        <div class="p-3.5 rounded-xl bg-slate-950/80 border border-slate-800 flex flex-wrap items-center justify-between gap-3 text-xs">
          <div class="flex items-center gap-4">
            <div>
              <span class="text-slate-400 block text-[10px] uppercase font-bold">Plan Calories:</span>
              <span class="font-heading font-black text-amber-300 text-base">${sugCals} <span class="text-xs font-normal text-slate-400">/ ${stats.targetCals} kcal</span></span>
            </div>
            <div>
              <span class="text-slate-400 block text-[10px] uppercase font-bold">Plan Protein:</span>
              <span class="font-heading font-black text-emerald-300 text-base">${Math.round(sugPro)}g <span class="text-xs font-normal text-slate-400">/ ${stats.targetPro}g</span></span>
            </div>
            <div>
              <span class="text-slate-400 block text-[10px] uppercase font-bold">Carbs:</span>
              <span class="font-heading font-bold text-blue-300 text-sm">${Math.round(sugCarbs)}g</span>
            </div>
            <div>
              <span class="text-slate-400 block text-[10px] uppercase font-bold">Fat:</span>
              <span class="font-heading font-bold text-rose-300 text-sm">${Math.round(sugFat)}g</span>
            </div>
          </div>
          <span class="px-2.5 py-1 rounded-lg text-xs font-bold ${Math.abs(sugCals - stats.targetCals) <= 150 ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/30' : 'bg-amber-500/20 text-amber-300 border border-amber-500/30'}">
            🎯 Match Accuracy: ${Math.round((1 - Math.abs(sugCals - stats.targetCals) / stats.targetCals) * 100)}%
          </span>
        </div>

        <!-- 4 Suggested Cards Grid -->
        <div class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          ${suggested.map((r, i) => `
            <div class="glass-card rounded-2xl overflow-hidden border border-slate-800 flex flex-col justify-between group hover:border-emerald-500/40 transition">
              <div class="relative h-36 bg-slate-950">
                <img src="${r.image}" alt="" class="w-full h-full object-cover">
                <div class="absolute inset-0 bg-gradient-to-t from-slate-950 via-transparent"></div>
                <div class="absolute top-2 left-2 flex items-center gap-1">
                  <span class="px-2 py-0.5 rounded-full text-[10px] font-bold bg-slate-900/90 text-emerald-400 border border-emerald-500/30">
                    Slot ${i + 1}: ${r.category}
                  </span>
                </div>
              </div>
              <div class="p-3.5 flex-1 flex flex-col justify-between space-y-2">
                <div>
                  <h4 class="font-heading font-bold text-sm text-slate-100 group-hover:text-emerald-400 transition line-clamp-1">${r.title}</h4>
                  <p class="text-[11px] text-slate-400 line-clamp-1">${r.category} • 100% Halal</p>
                </div>
                <div class="grid grid-cols-2 gap-1.5 p-2 rounded-xl bg-slate-900/90 text-center text-xs">
                  <div>
                    <span class="text-[10px] text-amber-400 font-bold block">Cals</span>
                    <span class="font-mono font-bold text-amber-300 text-xs">${r.nutrition.calories}</span>
                  </div>
                  <div>
                    <span class="text-[10px] text-emerald-400 font-bold block">Protein</span>
                    <span class="font-mono font-bold text-emerald-300 text-xs">${r.nutrition.protein}g</span>
                  </div>
                </div>
                <button onclick="addToMealPrep(AppState.recipes.find(rec => rec.id === '${r.id}'), 1)" class="w-full py-1.5 rounded-xl bg-slate-800 hover:bg-emerald-600 hover:text-slate-950 text-slate-200 text-xs font-bold transition flex items-center justify-center gap-1">
                  <i data-lucide="plus" class="w-3.5 h-3.5"></i> Add This Meal
                </button>
              </div>
            </div>
          `).join('')}
        </div>
      </div>
    `;
    initLucideIcons();
    return;
  }

  // Active Meal Prep List View
  let dailyCals = 0;
  let dailyPro = 0;
  let dailyCarbs = 0;
  let dailyFat = 0;

  meals.forEach(m => {
    const mult = m.servingsPerDay || 1;
    dailyCals += m.nutrition.calories * mult;
    dailyPro += m.nutrition.protein * mult;
    dailyCarbs += m.nutrition.carbs * mult;
    dailyFat += m.nutrition.fat * mult;
  });

  const calPct = Math.min(Math.round((dailyCals / stats.targetCals) * 100), 125);
  const proPct = Math.min(Math.round((dailyPro / stats.targetPro) * 100), 125);
  const calDiff = dailyCals - stats.targetCals;

  container.innerHTML = `
    <!-- Macro Tracking Dashboard for Meal Prep -->
    <div class="glass-panel p-5 rounded-2xl border border-slate-800 space-y-4">
      <div class="flex flex-col sm:flex-row items-start sm:items-center justify-between gap-3 pb-3 border-b border-slate-800">
        <div class="flex items-center gap-2">
          <i data-lucide="pie-chart" class="w-5 h-5 text-emerald-400"></i>
          <h3 class="font-heading font-extrabold text-lg text-white">Daily Prep Intake vs BMR Target</h3>
        </div>
        <div class="flex items-center gap-2 text-xs">
          <span class="px-3 py-1 rounded-xl font-bold ${Math.abs(calDiff) <= 120 ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/40' : calDiff > 0 ? 'bg-amber-500/20 text-amber-300 border border-amber-500/30' : 'bg-blue-500/20 text-blue-300 border border-blue-500/30'}">
            ${Math.abs(calDiff) <= 120 ? '🎯 Perfectly On Target!' : calDiff > 0 ? `+${calDiff} kcal above target` : `${calDiff} kcal remaining`}
          </span>
        </div>
      </div>

      <div class="grid grid-cols-2 md:grid-cols-4 gap-4">
        <div class="p-3.5 rounded-xl bg-slate-900/90 border border-slate-800 space-y-1.5">
          <div class="flex justify-between items-baseline text-xs">
            <span class="text-amber-400 font-bold uppercase text-[10px]">Daily Calories</span>
            <span class="font-mono text-slate-400">${dailyCals} / ${stats.targetCals}</span>
          </div>
          <div class="w-full bg-slate-800 h-2 rounded-full overflow-hidden">
            <div class="bg-amber-400 h-full transition-all duration-300" style="width: ${calPct}%"></div>
          </div>
        </div>

        <div class="p-3.5 rounded-xl bg-slate-900/90 border border-slate-800 space-y-1.5">
          <div class="flex justify-between items-baseline text-xs">
            <span class="text-emerald-400 font-bold uppercase text-[10px]">Daily Protein (2.2g/kg)</span>
            <span class="font-mono text-slate-400">${Math.round(dailyPro)}g / ${stats.targetPro}g</span>
          </div>
          <div class="w-full bg-slate-800 h-2 rounded-full overflow-hidden">
            <div class="bg-emerald-400 h-full transition-all duration-300" style="width: ${proPct}%"></div>
          </div>
        </div>

        <div class="p-3.5 rounded-xl bg-slate-900/90 border border-slate-800 space-y-1">
          <span class="text-blue-400 font-bold uppercase text-[10px] block">Daily Carbs</span>
          <span class="font-heading font-black text-blue-300 text-lg">${Math.round(dailyCarbs)}g</span>
        </div>

        <div class="p-3.5 rounded-xl bg-slate-900/90 border border-slate-800 space-y-1">
          <span class="text-rose-400 font-bold uppercase text-[10px] block">Daily Fat</span>
          <span class="font-heading font-black text-rose-300 text-lg">${Math.round(dailyFat)}g</span>
        </div>
      </div>

      <!-- Batch Multiplier Alert -->
      <div class="p-3 rounded-xl bg-amber-500/10 border border-amber-500/25 flex flex-col sm:flex-row items-start sm:items-center justify-between gap-2 text-xs">
        <div class="flex items-center gap-2">
          <i data-lucide="layers" class="w-4 h-4 text-amber-400"></i>
          <span class="text-amber-200">
            <strong>${days}-Day Batch Total:</strong> ${meals.reduce((acc, m) => acc + (m.servingsPerDay || 1) * days, 0)} containers • ${(dailyCals * days).toLocaleString()} total kcal • ${(Math.round(dailyPro * days)).toLocaleString()}g total protein
          </span>
        </div>
        <button onclick="exportMealPrepToShoppingList()" class="text-amber-300 hover:text-white font-bold flex items-center gap-1">
          <i data-lucide="shopping-bag" class="w-3.5 h-3.5"></i> Export ${days}-Day Ingredients →
        </button>
      </div>
    </div>

    <!-- Active Meals in Prep List -->
    <div class="space-y-3">
      <div class="flex items-center justify-between">
        <h3 class="font-heading font-bold text-base text-white flex items-center gap-2">
          <i data-lucide="chef-hat" class="w-5 h-5 text-emerald-400"></i>
          Your Saved Meal Prep Items (${meals.length})
        </h3>
        <div class="flex items-center gap-2">
          <button onclick="openMealPrepPickerModal()" class="px-3 py-1.5 rounded-lg bg-emerald-500/15 hover:bg-emerald-500/25 text-emerald-300 border border-emerald-500/30 text-xs font-bold transition flex items-center gap-1">
            <i data-lucide="plus" class="w-3.5 h-3.5"></i> Add Another Meal
          </button>
          <button onclick="triggerAutoSuggestPlan()" class="px-3 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-300 text-xs font-semibold transition flex items-center gap-1">
            <i data-lucide="sparkles" class="w-3.5 h-3.5 text-amber-400"></i> Auto-Suggest Combo
          </button>
        </div>
      </div>

      <div class="grid grid-cols-1 md:grid-cols-2 gap-4">
        ${meals.map(item => {
          const s = item.servingsPerDay || 1;
          const totalServings = s * days;
          const batchCals = item.nutrition.calories * totalServings;
          const batchPro = item.nutrition.protein * totalServings;

          return `
            <div class="glass-panel p-4 rounded-2xl border border-slate-800 flex gap-4 relative group hover:border-emerald-500/40 transition">
              <img src="${item.image}" alt="" class="w-24 h-24 rounded-xl object-cover bg-slate-950 flex-shrink-0 cursor-pointer" onclick="openRecipeModal('${item.recipeId}')">

              <div class="flex-1 flex flex-col justify-between space-y-2">
                <div>
                  <div class="flex items-center justify-between gap-2">
                    <span class="text-[10px] font-bold uppercase tracking-wider text-emerald-400">${item.category}</span>
                    <button onclick="removeMealFromPrep('${item.prepId}')" class="text-slate-500 hover:text-rose-400 p-1 transition" title="Remove from meal prep">
                      <i data-lucide="trash-2" class="w-4 h-4"></i>
                    </button>
                  </div>
                  <h4 class="font-heading font-bold text-sm text-white line-clamp-1 cursor-pointer hover:text-emerald-400 transition" onclick="openRecipeModal('${item.recipeId}')">
                    ${item.title}
                  </h4>
                  <div class="text-[11px] text-slate-400 font-mono mt-0.5">
                    1 Serving: ${item.nutrition.calories} kcal • ${item.nutrition.protein}g Protein
                  </div>
                </div>

                <!-- Servings & Batch Multiplier Controls -->
                <div class="pt-2 border-t border-slate-800/80 flex items-center justify-between text-xs">
                  <div class="flex items-center gap-2">
                    <span class="text-slate-400 text-[11px]">Daily:</span>
                    <div class="flex items-center bg-slate-900 border border-slate-700 rounded-lg overflow-hidden">
                      <button onclick="adjustMealPrepServings('${item.prepId}', -1)" class="px-2 py-0.5 hover:bg-slate-800 text-slate-300">-</button>
                      <span class="px-2.5 py-0.5 font-bold font-mono text-emerald-300">${s}</span>
                      <button onclick="adjustMealPrepServings('${item.prepId}', 1)" class="px-2 py-0.5 hover:bg-slate-800 text-slate-300">+</button>
                    </div>
                  </div>

                  <div class="text-right">
                    <span class="text-[11px] font-bold text-amber-300 block">
                      ${totalServings} containers (${days}d)
                    </span>
                    <span class="text-[10px] text-slate-400 font-mono">
                      ${batchCals.toLocaleString()} kcal | ${batchPro.toFixed(0)}g P
                    </span>
                  </div>
                </div>

              </div>
            </div>
          `;
        }).join('')}
      </div>
    </div>
  `;

  initLucideIcons();
}

function renderPlannerView() {
  updateBmrCalculation();
}

// ================= RECIPE PICKER MODAL FOR MEAL PREP =================
let pickerActiveCat = 'All';

function openMealPrepPickerModal() {
  const modal = document.getElementById('meal-prep-picker-modal');
  if (!modal) return;

  modal.classList.remove('hidden');
  modal.classList.add('flex');
  document.body.style.overflow = 'hidden';
  filterPickerRecipes();
  initLucideIcons();
}

function closeMealPrepPickerModal() {
  const modal = document.getElementById('meal-prep-picker-modal');
  if (!modal) return;

  modal.classList.add('hidden');
  modal.classList.remove('flex');
  document.body.style.overflow = '';
}

function setPickerCategory(cat) {
  pickerActiveCat = cat;
  document.querySelectorAll('.picker-cat-btn').forEach(btn => {
    if (btn.dataset.pcat === cat) {
      btn.className = "picker-cat-btn px-3 py-1.5 rounded-lg text-xs font-bold bg-emerald-500 text-slate-950";
    } else {
      btn.className = "picker-cat-btn px-3 py-1.5 rounded-lg text-xs font-bold bg-slate-800 text-slate-300";
    }
  });
  filterPickerRecipes();
}

function filterPickerRecipes() {
  const container = document.getElementById('picker-results-container');
  if (!container) return;

  const searchInput = document.getElementById('picker-search-input');
  const q = searchInput ? searchInput.value.toLowerCase().trim() : '';

  let list = AppState.recipes;
  if (pickerActiveCat !== 'All') {
    list = list.filter(r => r.category === pickerActiveCat);
  }
  if (q) {
    list = list.filter(r => r.title.toLowerCase().includes(q) || r.ingredients.some(ing => ing.toLowerCase().includes(q)));
  }

  container.innerHTML = list.slice(0, 30).map(r => `
    <div class="py-2.5 flex items-center justify-between gap-3 hover:bg-slate-900/50 p-2 rounded-xl transition">
      <div class="flex items-center gap-3">
        <img src="${r.image}" alt="" class="w-12 h-12 rounded-xl object-cover bg-slate-950 flex-shrink-0">
        <div>
          <h4 class="font-heading font-bold text-sm text-white line-clamp-1">${r.title}</h4>
          <span class="text-xs text-slate-400 font-mono">${r.category} • ${r.nutrition.calories} kcal • ${r.nutrition.protein}g Protein</span>
        </div>
      </div>
      <button onclick="addToMealPrep(AppState.recipes.find(rec => rec.id === '${r.id}'), 1)" class="px-3 py-1.5 rounded-lg bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-bold text-xs flex items-center gap-1 transition shadow">
        <i data-lucide="plus" class="w-3.5 h-3.5"></i> Add
      </button>
    </div>
  `).join('');

  initLucideIcons();
}

function saveMealPlan() {
  localStorage.setItem('clean_cooking_meal_plan', JSON.stringify(AppState.mealPlan));
}

function classifyGroceryAisle(text) {
  const t = text.toLowerCase();
  if (/\b(chicken|beef|steak|mince|ground|lamb|turkey|salmon|tuna|shrimp|prawn|fish|sausage|meatball|brisket)\b/.test(t)) return 'Meat & Seafood';
  if (/\b(egg|milk|cheese|mozzarella|cheddar|parmesan|feta|halloumi|butter|cream|yogh?urt|skyr|cottage|sour cream|ricotta)\b/.test(t)) return 'Dairy & Eggs';
  if (/\b(onion|garlic|tomato|avocado|pepper|chilli|chili|lettuce|spinach|broccoli|potato|carrot|lemon|lime|coriander|cilantro|parsley|basil|ginger|mushroom|cucumber|apple|berry|banana|mango|spring onion|scallion|cabbage|celery|courgette|zucchini)\b/.test(t)) return 'Produce & Fresh Herbs';
  if (/\b(rice|pasta|spaghetti|noodle|bread|bun|bagel|tortilla|wrap|pita|naan|oat|flour|taco|panko|breadcrumb|crouton)\b/.test(t)) return 'Grains, Pasta & Bread';
  return 'Spices, Sauces & Pantry';
}

function normalizeGroceryKey(text) {
  const cleaned = text
    .toLowerCase()
    .replace(/\([^)]*\)/g, '')
    .replace(/^\s*\d+(?:[.,\/]\d+)?\s*(?:g|kg|ml|l|tbsp|tsp|cup|cups|oz|lb|lbs|cloves?|slices?|pieces?|large|medium|small|whole|cans?|packs?)?\b\s*/i, '')
    .replace(/[^a-z\s]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  return cleaned || text.toLowerCase().trim();
}

function parseLeadingQtyUnit(text) {
  const m = text.trim().match(/^(\d+(?:\.\d+)?)\s*(g|ml|kg|l|tbsp|tsp)\b/i);
  if (!m) return null;
  return { qty: parseFloat(m[1]), unit: m[2].toLowerCase() };
}

function buildSmartMergedShopping(items) {
  const groups = new Map();
  items.forEach(item => {
    const key = normalizeGroceryKey(item.text);
    const aisle = classifyGroceryAisle(item.text);
    const parsed = parseLeadingQtyUnit(item.text);
    if (!groups.has(key)) {
      groups.set(key, {
        key,
        aisle,
        ids: [item.id],
        texts: [item.text],
        qty: parsed ? parsed.qty : null,
        unit: parsed ? parsed.unit : null,
        recipes: new Set(item.recipeTitle ? [item.recipeTitle] : []),
        allCompleted: item.completed
      });
    } else {
      const g = groups.get(key);
      g.ids.push(item.id);
      g.texts.push(item.text);
      if (parsed && g.unit && parsed.unit === g.unit) {
        g.qty = Math.round((g.qty + parsed.qty) * 10) / 10;
      } else {
        g.qty = null;
        g.unit = null;
      }
      if (item.recipeTitle) g.recipes.add(item.recipeTitle);
      g.allCompleted = g.allCompleted && item.completed;
    }
  });

  const byAisle = {};
  groups.forEach(g => {
    const displayText = (g.ids.length > 1 && g.qty !== null && g.unit)
      ? `${g.qty}${g.unit} ${g.key}`
      : (g.ids.length > 1 ? `${g.texts[0]} (×${g.ids.length})` : g.texts[0]);
    if (!byAisle[g.aisle]) byAisle[g.aisle] = [];
    byAisle[g.aisle].push({ ...g, displayText });
  });
  return byAisle;
}

function toggleSmartShoppingMode() {
  AppState.smartShopGrouped = !AppState.smartShopGrouped;
  renderShoppingView();
}

function toggleMergedShopGroup(idsStr, checked) {
  const ids = idsStr.split(',');
  AppState.shoppingList.forEach(it => {
    if (ids.includes(it.id)) it.completed = checked;
  });
  saveShoppingList();
  renderShoppingView();
}

function removeMergedShopGroup(idsStr) {
  const ids = new Set(idsStr.split(','));
  AppState.shoppingList = AppState.shoppingList.filter(it => !ids.has(it.id));
  saveShoppingList();
  renderShoppingView();
}

function renderShoppingView() {
  const container = document.getElementById('shopping-items-list');
  if (!container) return;

  const items = AppState.shoppingList;
  if (items.length === 0) {
    container.innerHTML = `
      <div class="py-12 text-center text-slate-400">
        <i data-lucide="shopping-bag" class="w-10 h-10 mx-auto mb-2 text-slate-500"></i>
        <p class="font-semibold text-slate-300">Your shopping list is empty.</p>
        <p class="text-xs text-slate-500 mt-1">Add items from recipes or meal plans, or enter custom groceries below.</p>
      </div>
    `;
    initLucideIcons();
    return;
  }

  const toggleBar = `
    <div class="flex items-center justify-between pb-2 mb-2 border-b border-slate-800">
      <span class="text-xs text-slate-400 font-semibold">${items.length} total items</span>
      <button onclick="toggleSmartShoppingMode()" class="px-3 py-1 rounded-lg text-xs font-bold border transition ${AppState.smartShopGrouped ? 'bg-emerald-500/20 text-emerald-300 border-emerald-500/40' : 'bg-slate-800 text-slate-300 border-slate-700'}">
        ${AppState.smartShopGrouped ? '✨ Smart Aisles & Auto-Merged: ON' : 'Flat List View (Switch to Smart Aisles)'}
      </button>
    </div>
  `;

  if (AppState.smartShopGrouped) {
    const byAisle = buildSmartMergedShopping(items);
    const aisleOrder = ['Meat & Seafood', 'Produce & Fresh Herbs', 'Dairy & Eggs', 'Grains, Pasta & Bread', 'Spices, Sauces & Pantry'];
    let html = toggleBar;
    aisleOrder.forEach(aisle => {
      const groupItems = byAisle[aisle];
      if (!groupItems || groupItems.length === 0) return;
      html += `
        <div class="space-y-1.5 pt-2">
          <h4 class="text-[11px] font-heading font-black uppercase tracking-wider text-emerald-400 px-1">${aisle} (${groupItems.length})</h4>
          ${groupItems.map(g => {
            const idList = g.ids.join(',');
            const recStr = Array.from(g.recipes).slice(0, 2).join(', ') + (g.recipes.size > 2 ? ` +${g.recipes.size - 2} more` : '');
            return `
              <div class="flex items-center justify-between p-2.5 rounded-xl bg-slate-800/40 hover:bg-slate-800/70 border border-slate-700/50 transition">
                <label class="flex items-center gap-3 cursor-pointer select-none flex-1">
                  <input type="checkbox" class="custom-checkbox" onchange="toggleMergedShopGroup('${idList}', this.checked)" ${g.allCompleted ? 'checked' : ''}>
                  <div>
                    <span class="text-sm font-medium text-slate-200 ${g.allCompleted ? 'line-through text-slate-500' : ''}">${g.displayText}</span>
                    ${recStr ? `<span class="block text-[10px] text-emerald-400/80">${recStr}</span>` : ''}
                  </div>
                </label>
                <button onclick="removeMergedShopGroup('${idList}')" class="p-1 text-slate-400 hover:text-rose-400 transition" title="Delete item">
                  <i data-lucide="x" class="w-4 h-4"></i>
                </button>
              </div>
            `;
          }).join('')}
        </div>
      `;
    });
    container.innerHTML = html;
    initLucideIcons();
    return;
  }

  container.innerHTML = toggleBar + items.map((item) => `
    <div class="flex items-center justify-between p-2.5 rounded-xl bg-slate-800/40 hover:bg-slate-800/70 border border-slate-700/50 transition">
      <label class="flex items-center gap-3 cursor-pointer select-none flex-1">
        <input type="checkbox" class="custom-checkbox shop-item-cb" data-id="${item.id}" ${item.completed ? 'checked' : ''}>
        <div>
          <span class="text-sm font-medium text-slate-200 ${item.completed ? 'line-through text-slate-500' : ''}">${item.text}</span>
          ${item.recipeTitle ? `<span class="block text-[10px] text-emerald-400/80">${item.recipeTitle}</span>` : ''}
        </div>
      </label>
      <button onclick="removeShoppingItem('${item.id}')" class="p-1 text-slate-400 hover:text-rose-400 transition" title="Delete item">
        <i data-lucide="x" class="w-4 h-4"></i>
      </button>
    </div>
  `).join('');

  container.querySelectorAll('.shop-item-cb').forEach(cb => {
    cb.addEventListener('change', (e) => {
      const id = e.target.dataset.id;
      const targetItem = AppState.shoppingList.find(it => it.id === id);
      if (targetItem) {
        targetItem.completed = e.target.checked;
        saveShoppingList();
        renderShoppingView();
      }
    });
  });

  initLucideIcons();
}

function addCustomShoppingItem() {
  const input = document.getElementById('custom-shopping-input');
  if (!input || !input.value.trim()) return;

  AppState.shoppingList.push({
    id: 'shop-' + Date.now(),
    text: input.value.trim(),
    recipeTitle: 'Custom Grocery Item',
    completed: false
  });

  input.value = '';
  saveShoppingList();
  renderShoppingView();
}

function removeShoppingItem(id) {
  AppState.shoppingList = AppState.shoppingList.filter(it => it.id !== id);
  saveShoppingList();
  renderShoppingView();
}

function clearCompletedShoppingItems() {
  AppState.shoppingList = AppState.shoppingList.filter(it => !it.completed);
  saveShoppingList();
  renderShoppingView();
}

function copyShoppingListToClipboard() {
  const lines = AppState.shoppingList.map(it => `[${it.completed ? 'X' : ' '}] ${it.text} ${it.recipeTitle ? `(${it.recipeTitle})` : ''}`);
  navigator.clipboard.writeText("CLEAN COOKING SHOPPING LIST (METRIC):\n" + lines.join("\n"));
  showToast("Shopping list copied to clipboard!");
}

function saveShoppingList() {
  localStorage.setItem('clean_cooking_shopping_list', JSON.stringify(AppState.shoppingList));
}

function renderGuideView() {
  renderShoppingGuideCategories();
  renderCookbookFaqs();
}

function renderShoppingGuideCategories() {
  const container = document.getElementById('shopping-guide-accordion');
  if (!container || !AppState.shoppingGuide) return;

  const sg = AppState.shoppingGuide;
  const sections = [
    { key: 'meats', title: 'Cold Ingredients - Halal Meats & Poultry', icon: 'drumstick' },
    { key: 'eggs_and_dairy', title: 'Cold Ingredients - Eggs & High-Protein Dairy', icon: 'egg' },
    { key: 'breads_and_wraps', title: 'Breads, Bagels & Low-Cal Tortillas', icon: 'sandwich' },
    { key: 'sauces_and_cooking', title: 'Low-Cal Sauces, Pastes & Cooking Condiments', icon: 'flame' },
    { key: 'produce_and_frozen', title: 'Fresh Produce & Frozen Fruits / Veg', icon: 'apple' },
    { key: 'pantry_and_grains', title: 'Pantry Grains, Flours, Pastas & Oils', icon: 'wheat' },
    { key: 'baking_and_sweet', title: 'Sweeteners, 0 Cal Syrups & Baking Staples', icon: 'sparkles' },
    { key: 'seasonings_and_protein', title: 'Seasonings, Bulk Herbs & Whey Powders', icon: 'dumbbell' }
  ];

  container.innerHTML = sections.map((sec, idx) => `
    <div class="border border-slate-800 rounded-xl overflow-hidden bg-slate-900/60">
      <button class="w-full p-4 flex items-center justify-between text-left font-heading font-bold text-slate-200 hover:text-emerald-400 transition" onclick="toggleAccordion('guide-sec-${idx}')">
        <span class="flex items-center gap-2.5">
          <i data-lucide="${sec.icon}" class="w-4 h-4 text-emerald-400"></i>
          ${sec.title}
        </span>
        <i data-lucide="chevron-down" class="w-4 h-4 text-slate-500"></i>
      </button>
      <div id="guide-sec-${idx}" class="p-4 pt-0 border-t border-slate-800/60 ${idx === 0 ? '' : 'hidden'}">
        <div class="grid grid-cols-1 md:grid-cols-2 gap-2 text-xs pt-2">
          ${(sg[sec.key] || []).map(item => `
            <div class="p-2 rounded-lg bg-slate-800/40 border border-slate-700/40 flex justify-between items-center">
              <span class="font-semibold text-slate-200">${item.item}</span>
              <span class="text-[11px] text-emerald-400 bg-emerald-500/10 px-2 py-0.5 rounded font-mono">${item.source}</span>
            </div>
          `).join('')}
        </div>
      </div>
    </div>
  `).join('');

  initLucideIcons();
}

function toggleAccordion(id) {
  const el = document.getElementById(id);
  if (el) el.classList.toggle('hidden');
}

function renderCookbookFaqs() {
  const container = document.getElementById('faqs-container');
  if (!container || !AppState.cookbookGuide) return;

  container.innerHTML = AppState.cookbookGuide.faqs.map(faq => `
    <div class="p-4 rounded-xl bg-slate-800/40 border border-slate-800">
      <h4 class="font-heading font-bold text-slate-100 text-sm mb-1 text-emerald-400">${faq.q}</h4>
      <p class="text-xs text-slate-300 leading-relaxed">${faq.a}</p>
    </div>
  `).join('');
}

function setupConversionEvents() {
  const fIn = document.getElementById('conv-temp-f');
  const cFanIn = document.getElementById('conv-temp-c-fan');
  const cConvIn = document.getElementById('conv-temp-c-conv');

  if (cFanIn) {
    cFanIn.addEventListener('input', (e) => {
      const c = parseFloat(e.target.value);
      if (!isNaN(c)) {
        if (fIn) fIn.value = Math.round((c * 9/5) + 32);
        if (cConvIn) cConvIn.value = c + 20;
      }
    });
  }

  const gIn = document.getElementById('conv-weight-g');
  const ozIn = document.getElementById('conv-weight-oz');
  if (gIn) {
    gIn.addEventListener('input', (e) => {
      const g = parseFloat(e.target.value);
      if (!isNaN(g) && ozIn) ozIn.value = (g / 28.3495).toFixed(1);
    });
  }
  if (ozIn) {
    ozIn.addEventListener('input', (e) => {
      const oz = parseFloat(e.target.value);
      if (!isNaN(oz) && gIn) gIn.value = Math.round(oz * 28.3495);
    });
  }
}

function loadUserProfile() {
  const p = AppState.userProfile;
  const genderEl = document.getElementById('prep-gender');
  const ageEl = document.getElementById('prep-age');
  const heightFtEl = document.getElementById('prep-height-ft');
  const heightInEl = document.getElementById('prep-height-in');
  const heightHintEl = document.getElementById('prep-height-cm-hint');
  const weightEl = document.getElementById('prep-weight');
  const actEl = document.getElementById('prep-activity');
  const goalEl = document.getElementById('prep-goal');

  if (genderEl && p.gender) genderEl.value = p.gender;
  if (ageEl && p.age) ageEl.value = p.age;
  const ftIn = cmToFeetInches(p.height || 176);
  if (heightFtEl) heightFtEl.value = ftIn.feet;
  if (heightInEl) heightInEl.value = ftIn.inches;
  if (heightHintEl) heightHintEl.textContent = `${Math.round(p.height || 176)} cm`;
  if (weightEl && p.weight) weightEl.value = p.weight;
  if (actEl && p.activity) actEl.value = p.activity;
  if (goalEl && p.goal) goalEl.value = p.goal;

  const days = AppState.mealPrep.days || 5;
  document.querySelectorAll('.prep-days-pill').forEach(btn => {
    btn.className = "prep-days-pill px-3 py-1.5 rounded-lg text-xs font-bold transition text-slate-400 hover:text-white";
  });
  const activeBtn = document.getElementById(`prep-days-btn-${days}`);
  if (activeBtn) {
    activeBtn.className = "prep-days-pill px-3 py-1.5 rounded-lg text-xs font-bold transition bg-emerald-500 text-slate-950 font-extrabold shadow";
  }

  updateBmrCalculation();
}

function setupPlannerEvents() {
  // Inputs have real-time oninput and onchange handlers calling updateBmrCalculation()
}

function setupShoppingListEvents() {
  const addBtn = document.getElementById('add-custom-shopping-btn');
  if (addBtn) {
    addBtn.addEventListener('click', addCustomShoppingItem);
  }

  const customInput = document.getElementById('custom-shopping-input');
  if (customInput) {
    customInput.addEventListener('keydown', (e) => {
      if (e.key === 'Enter') addCustomShoppingItem();
    });
  }
}

function renderApp() {
  renderSubcategoryPills();
  filterAndRenderRecipes();
}

// =========================================================================
// GUIDED COOKING MODE (Auto Preheat Timer -> "READY!" -> Next Step Flow)
// =========================================================================

const GuidedCookState = {
  active: false,
  recipe: null,
  mode: 'method', // 'method' or 'instantpot'
  steps: [], // [{ label, badge, text, durationSec, sourceStepIdx, isPreheat }]
  currentIdx: 0,
  remainingSec: 0,
  totalSec: 0,
  isRunning: false,
  isReady: false,
  voiceEnabled: false,
  intervalId: null
};

// Native Android Foreground Timer Service + Voice TTS Helpers
function startNativeForegroundTimer(seconds, title, message) {
  try {
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.startNativeTimer === 'function') {
      window.AndroidMealieBridge.startNativeTimer(Math.max(1, Math.round(seconds)), title, message);
    }
  } catch {}
}

function stopNativeForegroundTimer() {
  try {
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.stopNativeTimer === 'function') {
      window.AndroidMealieBridge.stopNativeTimer();
    }
  } catch {}
}

function speakText(text) {
  if (!GuidedCookState.voiceEnabled || !text) return;
  try {
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.speak === 'function') {
      window.AndroidMealieBridge.speak(text);
      return;
    }
    if ('speechSynthesis' in window) {
      window.speechSynthesis.cancel();
      const u = new SpeechSynthesisUtterance(text);
      u.rate = 0.98;
      window.speechSynthesis.speak(u);
    }
  } catch {}
}

function toggleGuidedVoice() {
  GuidedCookState.voiceEnabled = !GuidedCookState.voiceEnabled;
  const btn = document.getElementById('guided-voice-btn');
  const lbl = document.getElementById('guided-voice-label');
  if (btn) {
    btn.className = GuidedCookState.voiceEnabled
      ? 'px-2.5 py-2 rounded-xl bg-emerald-500/20 text-emerald-300 border border-emerald-500/40 text-xs font-bold flex items-center gap-1 transition'
      : 'px-2.5 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-300 border border-slate-700 text-xs font-bold flex items-center gap-1 transition';
  }
  if (lbl) lbl.textContent = GuidedCookState.voiceEnabled ? 'Voice On' : 'Voice Off';
  if (GuidedCookState.voiceEnabled) {
    const st = GuidedCookState.steps[GuidedCookState.currentIdx];
    if (st) speakText(`${st.label}. ${st.text}`);
  } else if ('speechSynthesis' in window) {
    window.speechSynthesis.cancel();
  }
}

// What's in My Fridge? Multi-Ingredient Finder
const FRIDGE_QUICK_CHIPS = ['chicken', 'beef', 'eggs', 'rice', 'pasta', 'cheese', 'avocado', 'potato', 'garlic', 'tortilla'];

function renderFridgeChips() {
  const container = document.getElementById('fridge-chips-container');
  const clearBtn = document.getElementById('fridge-clear-btn');
  if (!container) return;

  const activeSet = new Set(AppState.fridgeIngredients || []);
  const allChips = Array.from(new Set([...AppState.fridgeIngredients, ...FRIDGE_QUICK_CHIPS]));

  if (clearBtn) {
    if (activeSet.size > 0) clearBtn.classList.remove('hidden');
    else clearBtn.classList.add('hidden');
  }

  container.innerHTML = allChips.map(ing => {
    const isSelected = activeSet.has(ing);
    return `
      <button onclick="toggleFridgeIngredient('${ing.replace(/'/g, "\\'")}')" class="px-2.5 py-1 rounded-full text-[11px] font-bold border transition ${isSelected ? 'bg-emerald-500 text-slate-950 border-emerald-400 shadow' : 'bg-slate-900/80 text-slate-300 border-slate-700 hover:border-emerald-500/40'}">
        ${isSelected ? '✓ ' : '+ '}${ing.charAt(0).toUpperCase() + ing.slice(1)}
      </button>
    `;
  }).join('');
}

function toggleFridgeIngredient(ing) {
  const clean = ing.toLowerCase().trim();
  const idx = AppState.fridgeIngredients.indexOf(clean);
  if (idx >= 0) AppState.fridgeIngredients.splice(idx, 1);
  else AppState.fridgeIngredients.push(clean);
  renderFridgeChips();
  filterAndRenderRecipes();
}

function addCustomFridgeIngredient() {
  const input = document.getElementById('fridge-custom-input');
  if (!input || !input.value.trim()) return;
  const clean = input.value.toLowerCase().trim();
  if (!AppState.fridgeIngredients.includes(clean)) {
    AppState.fridgeIngredients.push(clean);
  }
  input.value = '';
  renderFridgeChips();
  filterAndRenderRecipes();
}

function clearFridgeIngredients() {
  AppState.fridgeIngredients = [];
  renderFridgeChips();
  filterAndRenderRecipes();
}

// In-App GitHub Release Update Checker
async function checkForAppUpdate() {
  try {
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.isIronPulseHost === 'function' && window.AndroidMealieBridge.isIronPulseHost()) {
      return;
    }
    const url = 'https://api.github.com/repos/kashifameen/clean-cooking-app/releases/latest';
    let data = null;
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.fetchJson === 'function') {
      const raw = JSON.parse(window.AndroidMealieBridge.fetchJson(url, ''));
      if (raw.ok) data = JSON.parse(raw.body);
    } else {
      const res = await fetch(url);
      if (res.ok) data = await res.json();
    }
    if (!data || !data.tag_name) return;
    const latestVer = data.tag_name.replace(/^v/i, '');
    if (latestVer !== APP_VERSION && parseFloat(latestVer) > parseFloat(APP_VERSION)) {
      const banner = document.getElementById('app-update-banner');
      if (!banner) return;
      const apkAsset = (data.assets || []).find(a => a.name && a.name.endsWith('.apk'));
      const dlUrl = (apkAsset && apkAsset.browser_download_url) || data.html_url;
      banner.classList.remove('hidden');
      banner.innerHTML = `
        <div class="max-w-7xl mx-auto flex items-center justify-between gap-2">
          <span>🚀 New version <strong>${data.tag_name}</strong> is available!</span>
          <div class="flex items-center gap-2">
            <a href="${dlUrl}" target="_blank" rel="noopener noreferrer" class="px-3 py-1 rounded-lg bg-emerald-500 text-slate-950 font-black text-[11px]">Download APK</a>
            <button onclick="document.getElementById('app-update-banner').classList.add('hidden')" class="text-slate-400 hover:text-white">✕</button>
          </div>
        </div>
      `;
    }
  } catch {}
}

function detectPreheatStage(rawSteps, mode) {
  const joined = rawSteps.join(' ');
  const tempMatch = joined.match(/(\d{3})\s*°?\s*C/i);
  const tempLabel = tempMatch ? ` to ${tempMatch[1]}°C` : '';

  if (mode === 'instantpot') {
    if (/saut[eé]|hotpot|sear|brown/i.test(joined)) {
      return {
        label: 'Preheat Instant Pot / Hotpot',
        badge: 'PREHEAT',
        text: `Press 'Sauté / Hotpot' and let the inner pot preheat until it displays HOT (approx. 3 minutes).`,
        durationSec: 180,
        sourceStepIdx: -1,
        isPreheat: true
      };
    }
    return {
      label: 'Prepare & Preheat Instant Pot',
      badge: 'PREHEAT',
      text: `Add required liquid/trivet to the Instant Pot inner pot and get ready to start pressure cooking.`,
      durationSec: 120,
      sourceStepIdx: -1,
      isPreheat: true
    };
  }

  if (/preheat.*oven|oven.*\d{3}|bake\s+for|baking\s+tray|muffin\s+tin/i.test(joined)) {
    return {
      label: `Preheat Oven${tempLabel}`,
      badge: 'PREHEAT OVEN',
      text: `Turn your oven on${tempLabel || ' to 180°C'} now. While the timer ticks down, gather your ingredients and prep your tray.`,
      durationSec: 600, // 10 min default oven preheat
      sourceStepIdx: -1,
      isPreheat: true
    };
  }

  if (/air\s*fry/i.test(joined)) {
    return {
      label: `Preheat Air Fryer${tempLabel}`,
      badge: 'PREHEAT AIR FRYER',
      text: `Preheat your air fryer${tempLabel || ' to 190°C'} so it's piping hot and ready for crispy results.`,
      durationSec: 180, // 3 min air fryer preheat
      sourceStepIdx: -1,
      isPreheat: true
    };
  }

  if (/heat\s+(a\s+)?(pan|skillet|wok|pot|griddle)|medium\s+heat|high\s+heat/i.test(joined)) {
    return {
      label: 'Preheat Pan / Skillet',
      badge: 'PREHEAT PAN',
      text: `Place your pan over heat with light cooking spray and let it warm up before adding ingredients.`,
      durationSec: 120, // 2 min pan preheat
      sourceStepIdx: -1,
      isPreheat: true
    };
  }

  return null;
}

function buildGuidedSteps(recipe, mode) {
  const rawSteps = mode === 'instantpot'
    ? ((recipe.instantPot && recipe.instantPot.steps) || [])
    : (recipe.instructions || []);

  const stages = [];
  const preheat = detectPreheatStage(rawSteps, mode);
  if (preheat) {
    stages.push(preheat);
  }

  rawSteps.forEach((stepText, idx) => {
    const dur = extractStepDuration(stepText);
    stages.push({
      label: `Step ${idx + 1}`,
      badge: dur ? `TIMED STEP • ~${Math.max(1, Math.round(dur / 60))} MIN` : `STEP ${idx + 1}`,
      text: stepText,
      durationSec: dur || 0,
      sourceStepIdx: idx,
      isPreheat: false
    });
  });

  return stages;
}

function stopGuidedInterval() {
  if (GuidedCookState.intervalId) {
    clearInterval(GuidedCookState.intervalId);
    GuidedCookState.intervalId = null;
  }
  GuidedCookState.isRunning = false;
}

function setAndroidKeepScreenOn(enabled) {
  try {
    if (window.AndroidMealieBridge && typeof window.AndroidMealieBridge.setKeepScreenOn === 'function') {
      window.AndroidMealieBridge.setKeepScreenOn(Boolean(enabled));
    }
  } catch {}
}

function startGuidedCooking(mode = 'method') {
  const recipe = AppState.activeModalRecipe;
  if (!recipe) return;

  stopGuidedInterval();
  const stages = buildGuidedSteps(recipe, mode);
  if (stages.length === 0) {
    showToast('No cooking steps found for this recipe.');
    return;
  }

  GuidedCookState.active = true;
  GuidedCookState.recipe = recipe;
  GuidedCookState.mode = mode;
  GuidedCookState.steps = stages;
  GuidedCookState.currentIdx = 0;

  setAndroidKeepScreenOn(true);
  requestBrowserNotificationPermission();

  const modal = document.getElementById('guided-cook-modal');
  if (modal) {
    modal.classList.remove('hidden');
    modal.classList.add('flex');
  }

  loadGuidedStage(0, true);
}

function loadGuidedStage(idx, autoStartTimer = true) {
  stopGuidedInterval();
  GuidedCookState.currentIdx = idx;
  GuidedCookState.isReady = false;

  if (idx >= GuidedCookState.steps.length) {
    // Finished all stages!
    GuidedCookState.totalSec = 0;
    GuidedCookState.remainingSec = 0;
    playTimerChime();
    if (navigator.vibrate) navigator.vibrate([200, 100, 200, 100, 400]);
    renderGuidedCooking();
    return;
  }

  const stage = GuidedCookState.steps[idx];
  GuidedCookState.totalSec = stage.durationSec || 0;
  GuidedCookState.remainingSec = stage.durationSec || 0;

  speakText(`${stage.label}. ${stage.text}`);

  if (autoStartTimer && stage.durationSec > 0) {
    startGuidedInterval();
  } else {
    stopNativeForegroundTimer();
  }

  renderGuidedCooking();
}

function startGuidedInterval() {
  stopGuidedInterval();
  if (GuidedCookState.remainingSec <= 0) return;
  GuidedCookState.isRunning = true;
  GuidedCookState.isReady = false;

  const curStage = GuidedCookState.steps[GuidedCookState.currentIdx];
  const stLabel = curStage ? curStage.label : 'Cooking Timer';
  startNativeForegroundTimer(
    GuidedCookState.remainingSec,
    `⏰ ${stLabel} — READY!`,
    `${stLabel} finished for ${GuidedCookState.recipe ? GuidedCookState.recipe.title : 'your recipe'}! Tap to continue.`
  );

  GuidedCookState.intervalId = setInterval(() => {
    if (GuidedCookState.remainingSec > 1) {
      GuidedCookState.remainingSec--;
      updateGuidedTimerDomOnly();
    } else {
      GuidedCookState.remainingSec = 0;
      stopGuidedInterval();
      GuidedCookState.isReady = true;

      // Auto-check off the step in the recipe view
      const stage = GuidedCookState.steps[GuidedCookState.currentIdx];
      if (stage && stage.sourceStepIdx >= 0) {
        if (GuidedCookState.mode === 'instantpot') {
          AppState.checkedIpSteps.add(stage.sourceStepIdx);
        } else {
          AppState.checkedSteps.add(stage.sourceStepIdx);
        }
        refreshActiveStepsView(GuidedCookState.recipe);
      }

      playTimerChime();
      if (navigator.vibrate) navigator.vibrate([300, 150, 300, 150, 500]);
      const stageLabel = stage ? stage.label : 'Cooking Timer';
      const notifMsg = stage && stage.isPreheat
        ? `${stageLabel} is READY! Tap to move to the next step for ${GuidedCookState.recipe.title}.`
        : `${stageLabel} is READY! Tap to continue cooking ${GuidedCookState.recipe.title}.`;
      sendTimerNotification(`⏰ ${stageLabel} — READY!`, notifMsg);
      speakText(`${stageLabel} is ready! Tap next step to continue.`);
      showToast(`✅ ${stageLabel} is READY!`);
      renderGuidedCooking();
    }
  }, 1000);
}

function updateGuidedTimerDomOnly() {
  const clockEl = document.getElementById('guided-clock-display');
  const barEl = document.getElementById('guided-timer-bar');
  const pinnedClockEl = document.getElementById('pinned-timer-clock');
  const formatted = formatTime(GuidedCookState.remainingSec);
  if (clockEl) {
    clockEl.textContent = formatted;
  }
  if (pinnedClockEl) {
    pinnedClockEl.textContent = formatted;
  }
  if (barEl && GuidedCookState.totalSec > 0) {
    const elapsedPct = Math.min(100, Math.round(((GuidedCookState.totalSec - GuidedCookState.remainingSec) / GuidedCookState.totalSec) * 100));
    barEl.style.width = `${elapsedPct}%`;
  }
}

function guidedToggleTimer() {
  if (GuidedCookState.isRunning) {
    stopGuidedInterval();
    renderGuidedCooking();
  } else {
    if (GuidedCookState.remainingSec <= 0 && GuidedCookState.totalSec > 0) {
      GuidedCookState.remainingSec = GuidedCookState.totalSec;
    }
    startGuidedInterval();
    renderGuidedCooking();
  }
}

function guidedResetTimer() {
  stopGuidedInterval();
  const stage = GuidedCookState.steps[GuidedCookState.currentIdx];
  GuidedCookState.totalSec = stage ? (stage.durationSec || 0) : 0;
  GuidedCookState.remainingSec = GuidedCookState.totalSec;
  GuidedCookState.isReady = false;
  renderGuidedCooking();
}

function guidedAdjustTimer(deltaSec) {
  const newRem = Math.max(0, GuidedCookState.remainingSec + deltaSec);
  GuidedCookState.remainingSec = newRem;
  if (newRem > GuidedCookState.totalSec) {
    GuidedCookState.totalSec = newRem;
  }
  if (newRem > 0) {
    GuidedCookState.isReady = false;
  }
  renderGuidedCooking();
}

function guidedStartCustomTimer(seconds) {
  GuidedCookState.totalSec = seconds;
  GuidedCookState.remainingSec = seconds;
  GuidedCookState.isReady = false;
  startGuidedInterval();
  renderGuidedCooking();
}

function guidedNextStep() {
  const curStage = GuidedCookState.steps[GuidedCookState.currentIdx];
  if (curStage && curStage.sourceStepIdx >= 0) {
    if (GuidedCookState.mode === 'instantpot') {
      AppState.checkedIpSteps.add(curStage.sourceStepIdx);
    } else {
      AppState.checkedSteps.add(curStage.sourceStepIdx);
    }
    refreshActiveStepsView(GuidedCookState.recipe);
  }
  loadGuidedStage(GuidedCookState.currentIdx + 1, true);
}

function guidedPrevStep() {
  if (GuidedCookState.currentIdx > 0) {
    loadGuidedStage(GuidedCookState.currentIdx - 1, false);
  }
}

function minimizeGuidedCooking() {
  const modal = document.getElementById('guided-cook-modal');
  if (modal) {
    modal.classList.add('hidden');
    modal.classList.remove('flex');
  }
  renderPinnedTopTimerBar();
}

function reopenGuidedCooking() {
  if (!GuidedCookState.active || !GuidedCookState.recipe) return;
  const modal = document.getElementById('guided-cook-modal');
  if (modal) {
    modal.classList.remove('hidden');
    modal.classList.add('flex');
  }
  renderGuidedCooking();
}

function closeGuidedCooking() {
  stopGuidedInterval();
  stopNativeForegroundTimer();
  GuidedCookState.active = false;
  GuidedCookState.isReady = false;
  setAndroidKeepScreenOn(false);
  const modal = document.getElementById('guided-cook-modal');
  if (modal) {
    modal.classList.add('hidden');
    modal.classList.remove('flex');
  }
  renderPinnedTopTimerBar();
}

function renderPinnedTopTimerBar() {
  const bar = document.getElementById('pinned-top-timer-bar');
  if (!bar) return;

  // Priority 1: Active Guided Cooking timer (show global pinned bar whenever Guided modal is minimized)
  const guidedModal = document.getElementById('guided-cook-modal');
  const guidedVisible = guidedModal && !guidedModal.classList.contains('hidden');
  if (GuidedCookState.active && GuidedCookState.recipe && !guidedVisible && (GuidedCookState.isRunning || GuidedCookState.isReady || GuidedCookState.remainingSec > 0)) {
    const stage = GuidedCookState.steps[GuidedCookState.currentIdx];
    const label = stage ? stage.label : 'Cooking Timer';
    const isReady = GuidedCookState.isReady;

    // Show pinned global top bar whenever Guided Cooking is minimized OR running
    bar.classList.remove('hidden');
    bar.className = `fixed top-0 left-0 right-0 z-[75] backdrop-blur-xl shadow-xl transition-colors ${isReady ? 'bg-emerald-950/95 border-b-2 border-emerald-400' : 'bg-slate-950/95 border-b-2 border-amber-500/70'}`;
    bar.innerHTML = `
      <div class="max-w-7xl mx-auto px-3 sm:px-6 py-2 flex items-center justify-between gap-2">
        <div class="flex items-center gap-2.5 min-w-0 cursor-pointer flex-1" onclick="reopenGuidedCooking()">
          <span class="w-2.5 h-2.5 rounded-full flex-shrink-0 ${isReady ? 'bg-emerald-400 animate-ping' : (GuidedCookState.isRunning ? 'bg-amber-400 animate-pulse' : 'bg-slate-500')}"></span>
          <div class="min-w-0">
            <div class="text-xs font-heading font-extrabold ${isReady ? 'text-emerald-300' : 'text-amber-300'} truncate">
              ${isReady ? `READY! • ${label}` : label}
            </div>
            <div class="text-[10px] text-slate-400 truncate">${GuidedCookState.recipe.title}</div>
          </div>
        </div>
        <div class="flex items-center gap-1.5 flex-shrink-0">
          <span id="pinned-timer-clock" class="font-mono font-black text-base sm:text-lg px-2.5 py-0.5 rounded-lg ${isReady ? 'bg-emerald-500 text-slate-950 animate-pulse' : 'bg-slate-900 text-amber-300 border border-amber-500/40'}">
            ${isReady ? 'READY!' : formatTime(GuidedCookState.remainingSec)}
          </span>
          ${isReady ? `
            <button onclick="reopenGuidedCooking(); guidedNextStep();" class="px-2.5 py-1.5 rounded-lg bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-black text-xs transition">Next →</button>
          ` : `
            <button onclick="guidedToggleTimer()" class="p-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-amber-300 border border-slate-700 transition" title="${GuidedCookState.isRunning ? 'Pause' : 'Resume'}">
              <i data-lucide="${GuidedCookState.isRunning ? 'pause' : 'play'}" class="w-3.5 h-3.5"></i>
            </button>
            <button onclick="guidedAdjustTimer(60)" class="px-2 py-1 rounded-lg bg-slate-800 hover:bg-slate-700 text-slate-200 font-mono font-bold text-[11px] border border-slate-700 transition">+1m</button>
          `}
          ${!guidedVisible ? `
            <button onclick="reopenGuidedCooking()" class="px-2 py-1 rounded-lg bg-emerald-500/20 hover:bg-emerald-500/30 text-emerald-300 border border-emerald-500/40 font-bold text-[11px] transition">Open</button>
          ` : ''}
          <button onclick="closeGuidedCooking()" class="p-1.5 rounded-lg bg-slate-800 hover:bg-rose-500/20 text-slate-400 hover:text-rose-400 transition" title="Stop timer">
            <i data-lucide="x" class="w-3.5 h-3.5"></i>
          </button>
        </div>
      </div>
    `;
    initLucideIcons();
    return;
  }

  // Priority 2: Any running or READY individual step timer
  const activeStepEntries = Object.entries(AppState.activeTimers).filter(([, t]) => t && (t.isRunning || t.isReady || t.remainingSec > 0));
  if (activeStepEntries.length > 0) {
    const [key, t] = activeStepEntries[0];
    const isReady = Boolean(t.isReady);
    bar.classList.remove('hidden');
    bar.className = `fixed top-0 left-0 right-0 z-[75] backdrop-blur-xl shadow-xl transition-colors ${isReady ? 'bg-emerald-950/95 border-b-2 border-emerald-400' : 'bg-slate-950/95 border-b-2 border-amber-500/70'}`;
    bar.innerHTML = `
      <div class="max-w-7xl mx-auto px-3 sm:px-6 py-2 flex items-center justify-between gap-2">
        <div class="flex items-center gap-2.5 min-w-0 flex-1">
          <span class="w-2.5 h-2.5 rounded-full flex-shrink-0 ${isReady ? 'bg-emerald-400 animate-ping' : (t.isRunning ? 'bg-amber-400 animate-pulse' : 'bg-slate-500')}"></span>
          <div class="min-w-0">
            <div class="text-xs font-heading font-extrabold ${isReady ? 'text-emerald-300' : 'text-amber-300'} truncate">
              ${isReady ? `READY! • ${t.label || 'Timer'}` : (t.label || 'Step Timer')}
            </div>
            <div class="text-[10px] text-slate-400 truncate">${t.recipeTitle || ''}</div>
          </div>
        </div>
        <div class="flex items-center gap-1.5 flex-shrink-0">
          <span class="font-mono font-black text-base sm:text-lg px-2.5 py-0.5 rounded-lg ${isReady ? 'bg-emerald-500 text-slate-950 animate-pulse' : 'bg-slate-900 text-amber-300 border border-amber-500/40'}">
            ${isReady ? 'READY!' : formatTime(t.remainingSec)}
          </span>
          <button onclick="resetTimer('${key}', ${t.totalSec}, AppState.activeModalRecipe); renderPinnedTopTimerBar();" class="p-1.5 rounded-lg bg-slate-800 hover:bg-rose-500/20 text-slate-400 hover:text-rose-400 transition" title="Dismiss timer">
            <i data-lucide="x" class="w-3.5 h-3.5"></i>
          </button>
        </div>
      </div>
    `;
    initLucideIcons();
    return;
  }

  bar.classList.add('hidden');
  bar.innerHTML = '';
}

function renderGuidedCooking() {
  const titleEl = document.getElementById('guided-recipe-title');
  const badgeEl = document.getElementById('guided-mode-badge');
  const counterEl = document.getElementById('guided-step-counter');
  const progressEl = document.getElementById('guided-progress-bar');
  const bodyEl = document.getElementById('guided-cook-body');
  const footerEl = document.getElementById('guided-cook-footer');

  if (!bodyEl || !footerEl || !GuidedCookState.recipe) return;

  const total = GuidedCookState.steps.length;
  const idx = GuidedCookState.currentIdx;
  titleEl.textContent = GuidedCookState.recipe.title;
  badgeEl.textContent = GuidedCookState.mode === 'instantpot' ? 'Instant Pot Pro Cook' : 'Guided Cook Mode';

  // Completion screen
  if (idx >= total) {
    counterEl.textContent = `Completed (${total}/${total})`;
    progressEl.style.width = '100%';
    bodyEl.innerHTML = `
      <div class="py-8 text-center space-y-4">
        <div class="w-20 h-20 mx-auto rounded-full bg-emerald-500/20 border-2 border-emerald-400 flex items-center justify-center shadow-lg shadow-emerald-500/20">
          <i data-lucide="check-circle-2" class="w-10 h-10 text-emerald-400"></i>
        </div>
        <h4 class="font-heading font-black text-2xl text-white">Meal is Ready!</h4>
        <p class="text-sm text-slate-300 max-w-md mx-auto">
          You completed all ${total} stages for <strong class="text-emerald-400">${GuidedCookState.recipe.title}</strong>. Serve up and enjoy your high-protein Halal meal!
        </p>
      </div>
    `;
    footerEl.innerHTML = `
      <button onclick="loadGuidedStage(0, false)" class="px-4 py-2.5 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-300 font-bold text-xs transition">
        Restart Recipe
      </button>
      <button onclick="closeGuidedCooking()" class="flex-1 py-3 px-5 rounded-xl bg-emerald-500 hover:bg-emerald-400 text-slate-950 font-heading font-black text-sm transition">
        Finish & Close
      </button>
    `;
    initLucideIcons();
    return;
  }

  const stage = GuidedCookState.steps[idx];
  const pct = Math.round(((idx + (GuidedCookState.isReady ? 1 : 0)) / total) * 100);
  counterEl.textContent = `Stage ${idx + 1} of ${total}`;
  progressEl.style.width = `${Math.max(8, pct)}%`;

  const hasTimer = GuidedCookState.totalSec > 0;
  const elapsedPct = hasTimer
    ? Math.min(100, Math.round(((GuidedCookState.totalSec - GuidedCookState.remainingSec) / GuidedCookState.totalSec) * 100))
    : 0;

  let timerCardHtml = '';
  if (GuidedCookState.isReady) {
    timerCardHtml = `
      <div class="p-6 rounded-2xl bg-emerald-500/15 border-2 border-emerald-400 text-center space-y-3 shadow-lg shadow-emerald-500/15">
        <div class="inline-flex items-center gap-2 px-4 py-1.5 rounded-full bg-emerald-500 text-slate-950 font-heading font-black text-sm uppercase tracking-wider animate-bounce">
          <i data-lucide="bell-ring" class="w-4 h-4"></i>
          READY!
        </div>
        <div class="font-mono font-black text-5xl text-emerald-300">0:00</div>
        <p class="text-xs font-semibold text-emerald-200">
          ${stage.isPreheat ? 'Preheating complete! Your heat is ready — tap Next Step below.' : 'Timer finished! Tap Next Step to continue.'}
        </p>
      </div>
    `;
  } else if (hasTimer) {
    timerCardHtml = `
      <div class="p-5 sm:p-6 rounded-2xl bg-slate-900/90 border ${GuidedCookState.isRunning ? 'border-amber-500/60 shadow-lg shadow-amber-500/10' : 'border-slate-700'} text-center space-y-4">
        <div class="flex items-center justify-center gap-2 text-xs font-bold uppercase tracking-wider ${GuidedCookState.isRunning ? 'text-amber-400' : 'text-slate-400'}">
          <i data-lucide="timer" class="w-4 h-4 ${GuidedCookState.isRunning ? 'animate-pulse' : ''}"></i>
          <span>${GuidedCookState.isRunning ? (stage.isPreheat ? 'Preheating — Timer Ticking...' : 'Timer Ticking...') : 'Timer Paused'}</span>
        </div>

        <div id="guided-clock-display" class="font-mono font-black text-5xl sm:text-6xl tracking-tight ${GuidedCookState.isRunning ? 'text-amber-300' : 'text-slate-200'}">
          ${formatTime(GuidedCookState.remainingSec)}
        </div>

        <div class="w-full h-2.5 rounded-full bg-slate-800 overflow-hidden">
          <div id="guided-timer-bar" class="h-full bg-gradient-to-r from-amber-500 to-emerald-400 transition-all duration-500" style="width: ${elapsedPct}%"></div>
        </div>

        <div class="flex flex-wrap items-center justify-center gap-2 pt-1">
          <button onclick="guidedAdjustTimer(-60)" class="px-3 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-300 font-mono font-bold text-xs border border-slate-700 transition">-1m</button>
          <button onclick="guidedToggleTimer()" class="px-5 py-2 rounded-xl ${GuidedCookState.isRunning ? 'bg-amber-500 hover:bg-amber-400 text-slate-950' : 'bg-emerald-500 hover:bg-emerald-400 text-slate-950'} font-heading font-black text-xs flex items-center gap-1.5 transition">
            <i data-lucide="${GuidedCookState.isRunning ? 'pause' : 'play'}" class="w-4 h-4"></i>
            ${GuidedCookState.isRunning ? 'Pause' : 'Resume'}
          </button>
          <button onclick="guidedAdjustTimer(60)" class="px-3 py-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-300 font-mono font-bold text-xs border border-slate-700 transition">+1m</button>
          <button onclick="guidedResetTimer()" class="p-2 rounded-xl bg-slate-800 hover:bg-slate-700 text-slate-400 hover:text-rose-400 border border-slate-700 transition" title="Reset Timer">
            <i data-lucide="rotate-ccw" class="w-4 h-4"></i>
          </button>
        </div>
      </div>
    `;
  } else {
    timerCardHtml = `
      <div class="p-4 rounded-2xl bg-slate-900/70 border border-slate-800 flex flex-wrap items-center justify-between gap-2">
        <span class="text-xs text-slate-400 flex items-center gap-1.5">
          <i data-lucide="clock" class="w-4 h-4 text-slate-500"></i>
          No fixed timer for this prep step. Need one?
        </span>
        <div class="flex items-center gap-1.5">
          <button onclick="guidedStartCustomTimer(120)" class="px-2.5 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-amber-300 font-mono font-bold text-xs border border-slate-700">+2m</button>
          <button onclick="guidedStartCustomTimer(300)" class="px-2.5 py-1.5 rounded-lg bg-slate-800 hover:bg-slate-700 text-amber-300 font-mono font-bold text-xs border border-slate-700">+5m</button>
        </div>
      </div>
    `;
  }

  const nextStage = GuidedCookState.steps[idx + 1];
  const stickyTimerSlot = document.getElementById('guided-sticky-timer-slot');

  // Keep the active/ready timer pinned right at the TOP of the Guided Cooking modal!
  if (stickyTimerSlot) {
    if (hasTimer || GuidedCookState.isReady) {
      stickyTimerSlot.classList.remove('hidden');
      stickyTimerSlot.innerHTML = timerCardHtml;
    } else {
      stickyTimerSlot.classList.add('hidden');
      stickyTimerSlot.innerHTML = '';
    }
  }

  bodyEl.innerHTML = `
    <div class="space-y-3">
      <div class="flex items-center gap-2">
        <span class="px-2.5 py-1 rounded-lg text-[11px] font-heading font-black uppercase tracking-wider ${stage.isPreheat ? 'bg-orange-500/20 text-orange-300 border border-orange-500/30' : 'bg-emerald-500/15 text-emerald-300 border border-emerald-500/30'}">
          ${stage.badge}
        </span>
        <span class="font-heading font-extrabold text-base text-white">${stage.label}</span>
      </div>
      <p class="text-base sm:text-lg leading-relaxed text-slate-100 font-medium bg-slate-900/50 p-4 rounded-2xl border border-slate-800/80">
        ${stage.text}
      </p>
    </div>

    ${(!hasTimer && !GuidedCookState.isReady) ? timerCardHtml : ''}

    ${nextStage ? `
      <div class="p-3 rounded-xl bg-slate-900/40 border border-slate-800/60 flex items-center gap-2.5 text-xs text-slate-400">
        <span class="font-bold uppercase text-slate-500 flex-shrink-0">Up Next:</span>
        <span class="truncate text-slate-300">${nextStage.label} — ${nextStage.text}</span>
      </div>
    ` : ''}
  `;

  footerEl.innerHTML = `
    <button onclick="guidedPrevStep()" ${idx === 0 ? 'disabled' : ''} class="px-4 py-3 rounded-xl bg-slate-800 hover:bg-slate-700 disabled:opacity-40 text-slate-200 font-bold text-xs flex items-center gap-1.5 transition">
      <i data-lucide="arrow-left" class="w-4 h-4"></i> Back
    </button>
    <button onclick="guidedNextStep()" class="flex-1 py-3 px-5 rounded-xl ${GuidedCookState.isReady ? 'bg-emerald-400 hover:bg-emerald-300 text-slate-950 ring-2 ring-emerald-300/60 animate-pulse' : 'bg-emerald-500 hover:bg-emerald-400 text-slate-950'} font-heading font-black text-sm flex items-center justify-center gap-2 shadow-lg shadow-emerald-500/20 transition">
      <span>${idx === total - 1 ? 'Finish Recipe ✓' : (GuidedCookState.isReady ? 'Ready! Go to Next Step' : 'Next Step')}</span>
      <i data-lucide="arrow-right" class="w-4 h-4"></i>
    </button>
  `;

  renderPinnedTopTimerBar();
  initLucideIcons();
}
