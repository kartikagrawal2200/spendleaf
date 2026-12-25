'use strict';

/*
 * SpendLeaf Web — plain HTML/CSS/JS companion to KapexSpend.
 * No build step required; served directly by GitHub Pages.
 *
 * Backend configuration (no API keys belong in the frontend!):
 * The Render URL matches KapexSpend/gradle.properties (SPENDLEAF_AI_URL).
 */
const RENDER_BACKEND_URL = 'https://spendleaf.onrender.com';
const AI_HEALTH_ENDPOINT = '/health';
const AI_ADVICE_ENDPOINT = '/v1/advice';
// Option A (default): keep bill photos stored locally on this device only (no server upload).
// Set this to a backend upload path (e.g. '/v1/upload') only if you later add Option B on Render.
const IMAGE_UPLOAD_ENDPOINT = null;
const IMAGE_UPLOAD_FIELD = 'image';

const AI_TIMEOUT_MS = 75_000; // Free Render instances can take up to ~60s to wake up.
const MAX_BUDGET = 1_000_000_000;
const MAX_QUESTION_CHARS = 300;
const MAX_PHOTO_SIDE_PX = 1600;
const STORAGE_KEY = 'spendleaf_web_state_v1';

const BRAND = {
  app: 'SpendLeaf',
  company: 'KApex',
  parent: 'KApex Tech',
  founder: 'Kartik Agrawal',
  email: 'kapex.support@gmail.com',
  linkedin: 'https://www.linkedin.com/in/kartikagrawal2200/',
  instagram: 'https://www.instagram.com/kapex_tech/',
  version: '2.2.1',
};

const CATEGORIES = ['Food', 'Travel', 'Shopping', 'Bills', 'Health', 'Fun', 'Other'];
const CURRENCIES = ['₹', '$', '€', '£'];
const CATEGORY_COLORS = [
  '#0B7A5E',
  '#2EC07A',
  '#2E86AB',
  '#F18F01',
  '#C73E1D',
  '#7A5AF8',
  '#6B7C74',
];

const THEME_MODES = [
  { id: 3, key: 'white', label: 'White (default)' },
  { id: 0, key: 'system', label: 'System default' },
  { id: 1, key: 'light', label: 'Light green' },
  { id: 2, key: 'dark', label: 'Dark mode' },
];

const SUGGESTIONS = [
  'How should I spend the rest of this month?',
  'Where can I cut back?',
  'Am I on track?',
];

// ---------------------------------------------------------------- date helpers (UTC epoch days)
const MS_PER_DAY = 86_400_000;

function todayLocal() {
  const now = new Date();
  return new Date(now.getFullYear(), now.getMonth(), now.getDate());
}

function dateToEpochDay(d) {
  return Math.floor(Date.UTC(d.getFullYear(), d.getMonth(), d.getDate()) / MS_PER_DAY);
}

function epochDayToDate(epochDay) {
  const d = new Date(epochDay * MS_PER_DAY);
  return new Date(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate());
}

function daysInMonth(year, monthIndex) {
  return new Date(year, monthIndex + 1, 0).getDate();
}

function toIsoDate(d) {
  const y = String(d.getFullYear()).padStart(4, '0');
  const m = String(d.getMonth() + 1).padStart(2, '0');
  const day = String(d.getDate()).padStart(2, '0');
  return `${y}-${m}-${day}`;
}

function fromIsoDate(iso) {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(iso || '').trim());
  if (!match) return null;
  const y = Number(match[1]);
  const m = Number(match[2]) - 1;
  const day = Number(match[3]);
  const d = new Date(y, m, day);
  if (d.getFullYear() !== y || d.getMonth() !== m || d.getDate() !== day) return null;
  return d;
}

function formatUserDate(dateOrEpoch) {
  const d = typeof dateOrEpoch === 'number' ? epochDayToDate(dateOrEpoch) : dateOrEpoch;
  const dd = String(d.getDate()).padStart(2, '0');
  const mm = String(d.getMonth() + 1).padStart(2, '0');
  return `${dd}/${mm}/${d.getFullYear()}`;
}

function parseUserDate(input) {
  const m = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(String(input || '').trim());
  if (!m) return null;
  const day = Number(m[1]);
  const month = Number(m[2]) - 1;
  const year = Number(m[3]);
  const d = new Date(year, month, day);
  if (d.getFullYear() !== year || d.getMonth() !== month || d.getDate() !== day) return null;
  return d;
}

function formatShortDate(d) {
  return d.toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
}

function formatFullDate(d) {
  return d.toLocaleDateString(undefined, { day: 'numeric', month: 'short', year: 'numeric' });
}

function formatMonthYear(year, monthIndex) {
  return new Date(year, monthIndex, 1).toLocaleDateString(undefined, { month: 'long', year: 'numeric' });
}

function monthLabelEnglish(d) {
  return d.toLocaleDateString('en-US', { month: 'long', year: 'numeric' });
}

function money(symbol, v) {
  const n = Number(v) || 0;
  return symbol + n.toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

function whole(symbol, v) {
  return symbol + Math.round(Number(v) || 0).toLocaleString('en-US');
}

function compactMoney(symbol, v) {
  const n = Number(v) || 0;
  if (n >= 1_000_000) return `${symbol}${(n / 1_000_000).toFixed(1)}M`;
  if (n >= 10_000) return `${symbol}${(n / 1_000).toFixed(0)}k`;
  if (n >= 1_000) return `${symbol}${(n / 1_000).toFixed(1)}k`;
  if (Number.isInteger(n)) return `${symbol}${n}`;
  return `${symbol}${n.toFixed(0)}`;
}

function formatExpenseAmount(symbol, expense) {
  return expense.amount <= 0 ? 'Amount not added' : money(symbol, expense.amount);
}

function round2(v) {
  return Math.round((Number(v) || 0) * 100) / 100;
}

function escapeHtml(str) {
  return String(str ?? '')
    .replaceAll('&', '&amp;')
    .replaceAll('<', '&lt;')
    .replaceAll('>', '&gt;')
    .replaceAll('"', '&quot;')
    .replaceAll("'", '&#39;');
}

function makeInstallId() {
  if (window.crypto && crypto.randomUUID) return crypto.randomUUID();
  return 'web-' + Math.random().toString(36).slice(2) + Date.now().toString(36);
}

// ---------------------------------------------------------------- state & persistence
function loadState() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw);
      return {
        expenses: Array.isArray(parsed.expenses) ? parsed.expenses : [],
        currency: CURRENCIES.includes(parsed.currency) ? parsed.currency : '₹',
        themeMode: typeof parsed.themeMode === 'number' ? parsed.themeMode : 3,
        monthlyBudget: Number(parsed.monthlyBudget) > 0 ? Number(parsed.monthlyBudget) : 0,
        aiConsent: Boolean(parsed.aiConsent),
        billCameraEnabled: Boolean(parsed.billCameraEnabled),
        installId: typeof parsed.installId === 'string' && parsed.installId.length >= 8
          ? parsed.installId
          : makeInstallId(),
      };
    }
  } catch {
    // Ignore corrupt localStorage and start fresh.
  }
  return {
    expenses: [],
    currency: '₹',
    themeMode: 3, // White (default)
    monthlyBudget: 0,
    aiConsent: false,
    billCameraEnabled: false,
    installId: makeInstallId(),
  };
}

const store = loadState();
const ui = {
  tab: 'home',
  selectedEpochDay: dateToEpochDay(todayLocal()),
  calYear: todayLocal().getFullYear(),
  calMonth: todayLocal().getMonth(),
  calManualDate: formatUserDate(todayLocal()),
  calManualError: '',
  calRangeEnabled: false,
  calRangeFrom: formatUserDate(new Date(todayLocal().getFullYear(), todayLocal().getMonth(), 1)),
  calRangeTo: formatUserDate(new Date(todayLocal().getFullYear(), todayLocal().getMonth() + 1, 0)),
  dashPeriod: 'THIS_MONTH',
  dashAnchorEpoch: dateToEpochDay(todayLocal()),
  dashCustomFrom: formatUserDate(new Date(todayLocal().getFullYear(), todayLocal().getMonth(), 1)),
  dashCustomTo: formatUserDate(todayLocal()),
  selectedBarIdx: -1,
  selectedMonthIdx: todayLocal().getMonth(),
  chatMessages: [],
  chatLoading: false,
  wokeUp: false,
  uploadStatus: null, // { type: 'ok' | 'error' | 'info', text: string }
  settingsDoc: null, // null | 'terms' | 'privacy'
};

function saveState() {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(store));
    return true;
  } catch {
    showToast('Storage is full. Try removing old bill photos or exporting a backup.');
    return false;
  }
}

function applyTheme() {
  let key = 'white';
  if (store.themeMode === 1) key = 'light';
  else if (store.themeMode === 2) key = 'dark';
  else if (store.themeMode === 0) {
    try {
      key = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
    } catch {
      key = 'light';
    }
  }
  document.documentElement.setAttribute('data-theme', key);
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute('content', key === 'dark' ? '#0E1512' : '#0B7A5E');
}

try {
  if (typeof window !== 'undefined' && window.matchMedia) {
    const darkMq = window.matchMedia('(prefers-color-scheme: dark)');
    const onSchemeChange = () => { if (store.themeMode === 0) applyTheme(); };
    if (darkMq.addEventListener) darkMq.addEventListener('change', onSchemeChange);
    else if (darkMq.addListener) darkMq.addListener(onSchemeChange);
  }
} catch {
  // Ignore matchMedia errors on older browsers.
}

// ---------------------------------------------------------------- budget & analytics logic (matches Budget.kt & Analytics.kt)
function parseBudgetInput(input) {
  const cleaned = String(input || '').trim().replaceAll(',', '').replaceAll(' ', '');
  if (!/^\d{1,10}(\.\d{1,2})?$/.test(cleaned)) return null;
  const val = Number(cleaned);
  if (!Number.isFinite(val) || val <= 0 || val > MAX_BUDGET) return null;
  return val;
}

function computeBudgetStatus(expenses, limit, today) {
  const y = today.getFullYear();
  const m = today.getMonth();
  const startEpoch = dateToEpochDay(new Date(y, m, 1));
  const totalDays = daysInMonth(y, m);
  const endEpoch = dateToEpochDay(new Date(y, m, totalDays));
  const spent = expenses
    .filter((e) => e.epochDay >= startEpoch && e.epochDay <= endEpoch)
    .reduce((acc, e) => acc + (Number(e.amount) || 0), 0);

  const daysElapsed = Math.max(1, Math.min(today.getDate(), totalDays));
  const daysLeft = Math.max(1, totalDays - daysElapsed + 1);
  const hasLimit = limit > 0;
  const remaining = hasLimit ? limit - spent : 0;
  const percentUsed = hasLimit ? (spent / limit) * 100 : 0;
  const safePerDay = hasLimit ? Math.max(0, remaining) / daysLeft : 0;
  const projectedTotal = (spent / daysElapsed) * totalDays;

  let level = 'no_limit';
  if (hasLimit) {
    if (percentUsed >= 100) level = 'over';
    else if (percentUsed >= 80) level = 'near_limit';
    else if (projectedTotal > limit) level = 'watch';
    else level = 'on_track';
  }

  return {
    limit: hasLimit ? limit : 0,
    spent,
    remaining,
    daysInMonth: totalDays,
    daysElapsed,
    daysLeft,
    percentUsed,
    safePerDay,
    projectedTotal,
    level,
  };
}

function budgetHeadline(symbol, s) {
  if (s.level === 'no_limit') return 'Set a monthly limit to see how much you can still spend.';
  if (s.level === 'over') return `Over budget by ${whole(symbol, -s.remaining)}.`;
  return `${whole(symbol, s.remaining)} left of ${whole(symbol, s.limit)}.`;
}

function budgetSubline(symbol, s) {
  const daysText = s.daysLeft === 1 ? 'today' : `the next ${s.daysLeft} days`;
  if (s.level === 'no_limit') return 'Your spending is still tracked without a limit.';
  if (s.level === 'over') return `You have passed your limit with ${daysText} still to go.`;
  if (s.level === 'near_limit') {
    return `Careful: ${Math.floor(s.percentUsed)}% used. About ${whole(symbol, s.safePerDay)} per day is safe for ${daysText}.`;
  }
  if (s.level === 'watch') {
    return `At your current pace you will pass the limit. Aim for ${whole(symbol, s.safePerDay)} per day for ${daysText}.`;
  }
  return `You are on track. About ${whole(symbol, s.safePerDay)} per day is safe for ${daysText}.`;
}

function categoryBreakdown(expenses) {
  const total = expenses.reduce((acc, e) => acc + (Number(e.amount) || 0), 0);
  if (!expenses.length || total <= 0) return [];
  const map = new Map();
  for (const e of expenses) {
    map.set(e.category, (map.get(e.category) || 0) + (Number(e.amount) || 0));
  }
  return [...map.entries()]
    .map(([category, amount]) => ({
      category,
      amount,
      percentage: (amount / total) * 100,
    }))
    .sort((a, b) => b.amount - a.amount);
}

function offlineAdvice(symbol, s, categories) {
  if (s.level === 'no_limit') {
    return 'Set a monthly limit and I will work out a safe daily amount for the rest of the month.';
  }
  const parts = [];
  const daysText = s.daysLeft === 1 ? 'today' : `the remaining ${s.daysLeft} days`;
  const top = categories[0];

  if (s.level === 'over') {
    parts.push(`You are ${whole(symbol, -s.remaining)} over your ${whole(symbol, s.limit)} limit.`);
    parts.push(`Try to keep ${daysText} to essentials only (bills, food, health).`);
  } else if (s.level === 'near_limit') {
    parts.push(`You have used ${Math.floor(s.percentUsed)}% of your limit, with ${whole(symbol, s.remaining)} left.`);
    parts.push(`Spending about ${whole(symbol, s.safePerDay)} per day keeps you inside the limit for ${daysText}.`);
  } else if (s.level === 'watch') {
    parts.push(`You have ${whole(symbol, s.remaining)} left for ${daysText}.`);
    parts.push(`At your current pace you would spend about ${whole(symbol, s.projectedTotal)} this month, which is above your ${whole(symbol, s.limit)} limit.`);
    parts.push(`Cutting back to about ${whole(symbol, s.safePerDay)} per day fixes that.`);
  } else {
    parts.push(`You have ${whole(symbol, s.remaining)} left for ${daysText}.`);
    parts.push(`About ${whole(symbol, s.safePerDay)} per day is a comfortable amount to spend.`);
  }

  if (top && top.percentage >= 35 && s.level !== 'on_track') {
    parts.push(`${top.category} is your biggest category (${Math.floor(top.percentage)}% of spending), so that is the easiest place to save.`);
  }
  return parts.join(' ');
}

function cleanAiText(raw) {
  return String(raw || '')
    .replaceAll('**', '')
    .replaceAll('__', '')
    .split('\n')
    .map((line) => line.trimEnd().replace(/^\s{0,3}#{1,6}\s*/, '').replace(/^\s*[*-]\s+/, '• '))
    .join('\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

function validateDateRange(fromText, toText) {
  const from = parseUserDate(fromText);
  const to = parseUserDate(toText);
  const fromError = from ? '' : 'Enter valid date (dd/MM/yyyy)';
  let toError = to ? '' : 'Enter valid date (dd/MM/yyyy)';
  if (from && to && dateToEpochDay(from) > dateToEpochDay(to)) {
    toError = 'To date must be on or after From date';
  }
  return { from, to, fromError, toError, isValid: !fromError && !toError };
}

function periodBoundsFor(period, anchorDate) {
  if (period === 'TODAY') return [anchorDate, anchorDate];
  if (period === 'THIS_WEEK') {
    const dow = (anchorDate.getDay() + 6) % 7; // Monday = 0
    const start = new Date(anchorDate.getFullYear(), anchorDate.getMonth(), anchorDate.getDate() - dow);
    const end = new Date(start.getFullYear(), start.getMonth(), start.getDate() + 6);
    return [start, end];
  }
  const start = new Date(anchorDate.getFullYear(), anchorDate.getMonth(), 1);
  const end = new Date(anchorDate.getFullYear(), anchorDate.getMonth() + 1, 0);
  return [start, end];
}

function computePeriodStats(allExpenses, startDate, endDate, refYear, refMonth) {
  const startEpoch = dateToEpochDay(startDate);
  const endEpoch = dateToEpochDay(endDate);
  const inRange = startEpoch <= endEpoch
    ? allExpenses.filter((e) => e.epochDay >= startEpoch && e.epochDay <= endEpoch)
    : [];

  const total = inRange.reduce((acc, e) => acc + (Number(e.amount) || 0), 0);
  const mStart = dateToEpochDay(new Date(refYear, refMonth, 1));
  const mLen = daysInMonth(refYear, refMonth);
  const mEnd = dateToEpochDay(new Date(refYear, refMonth, mLen));
  const monthlyTotal = allExpenses
    .filter((e) => e.epochDay >= mStart && e.epochDay <= mEnd)
    .reduce((acc, e) => acc + (Number(e.amount) || 0), 0);
  const monthlyAverage = monthlyTotal / Math.max(1, mLen);

  const byDay = new Map();
  for (const e of inRange) {
    byDay.set(e.epochDay, (byDay.get(e.epochDay) || 0) + (Number(e.amount) || 0));
  }
  const daysWithEntries = byDay.size;
  const dailyAverage = daysWithEntries > 0 ? total / daysWithEntries : 0;

  let highestSpendDay = null;
  let highestSpendAmount = 0;
  for (const [day, amt] of byDay.entries()) {
    if (amt > highestSpendAmount) {
      highestSpendAmount = amt;
      highestSpendDay = epochDayToDate(day);
    }
  }

  return {
    total,
    monthlyTotal,
    monthlyAverage,
    dailyAverage,
    expenseCount: inRange.length,
    daysWithEntries,
    highestSpendDay,
    highestSpendAmount,
  };
}

function buildPeriodSummarySentence(period, symbol, stats, startDate, endDate) {
  if (stats.expenseCount === 0) {
    if (period === 'TODAY') return 'You have not recorded any expenses today.';
    if (period === 'THIS_WEEK') return 'No expenses recorded for this week yet.';
    if (period === 'THIS_MONTH') return 'No expenses recorded for this month yet.';
    return `No expenses recorded between ${formatShortDate(startDate)} and ${formatShortDate(endDate)}.`;
  }
  const totalStr = whole(symbol, stats.total);
  if (period === 'TODAY') {
    const noun = stats.expenseCount === 1 ? 'expense' : 'expenses';
    return `You spent ${totalStr} today across ${stats.expenseCount} ${noun}.`;
  }
  if (period === 'THIS_WEEK') {
    return `You spent ${totalStr} this week, about ${whole(symbol, stats.total / 7)} per day.`;
  }
  if (period === 'THIS_MONTH') {
    const mDays = daysInMonth(startDate.getFullYear(), startDate.getMonth());
    return `You spent ${totalStr} this month, about ${whole(symbol, stats.total / mDays)} per day.`;
  }
  const spanDays = Math.max(1, dateToEpochDay(endDate) - dateToEpochDay(startDate) + 1);
  return `You spent ${totalStr} over ${spanDays} ${spanDays === 1 ? 'day' : 'days'}, about ${whole(symbol, stats.total / spanDays)} per day.`;
}

function dailySpendingSeries(expenses, startDate, endDate) {
  const start = dateToEpochDay(startDate);
  const end = dateToEpochDay(endDate);
  if (start > end) return [];
  const byDay = new Map();
  for (const e of expenses) {
    if (e.epochDay >= start && e.epochDay <= end) {
      byDay.set(e.epochDay, (byDay.get(e.epochDay) || 0) + (Number(e.amount) || 0));
    }
  }
  const series = [];
  for (let d = start; d <= end; d += 1) {
    series.push({ date: epochDayToDate(d), amount: byDay.get(d) || 0 });
  }
  return series;
}

function monthlySpendingSeries(expenses, year) {
  const totals = new Array(12).fill(0);
  for (const e of expenses) {
    const d = epochDayToDate(e.epochDay);
    if (d.getFullYear() === year) totals[d.getMonth()] += Number(e.amount) || 0;
  }
  return totals.map((amount, idx) => ({
    monthIdx: idx,
    label: new Date(year, idx, 1).toLocaleDateString(undefined, { month: 'narrow' }),
    fullName: new Date(year, idx, 1).toLocaleDateString(undefined, { month: 'long' }),
    amount,
  }));
}

// ---------------------------------------------------------------- backend fetch calls (Render)
function friendlyNetworkError(err, endpoint) {
  if (err && err.name === 'AbortError') {
    return 'The AI server is waking up. Try again in 30 seconds.';
  }
  return `The AI server is waking up. Try again in 30 seconds. (Could not reach ${RENDER_BACKEND_URL}${endpoint}.)`;
}

async function wakeUpBackend() {
  if (ui.wokeUp) return;
  ui.wokeUp = true;
  try {
    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), 15_000);
    await fetch(`${RENDER_BACKEND_URL}${AI_HEALTH_ENDPOINT}`, {
      method: 'GET',
      mode: 'cors',
      signal: controller.signal,
    });
    clearTimeout(timer);
  } catch {
    // Warm-up ping only; errors are shown on real user actions.
  }
}

async function requestAiAdvice(question) {
  const today = todayLocal();
  const status = computeBudgetStatus(store.expenses, store.monthlyBudget, today);
  const mStart = dateToEpochDay(new Date(today.getFullYear(), today.getMonth(), 1));
  const mEnd = dateToEpochDay(new Date(today.getFullYear(), today.getMonth() + 1, 0));
  const categories = categoryBreakdown(
    store.expenses.filter((e) => e.epochDay >= mStart && e.epochDay <= mEnd)
  );
  const history = ui.chatMessages
    .filter((m) => !m.offline)
    .slice(-6)
    .map((m) => ({ role: m.fromUser ? 'user' : 'model', text: m.text.slice(0, 600) }));

  const payload = {
    installId: store.installId,
    currency: store.currency,
    month: monthLabelEnglish(today),
    limit: round2(status.limit),
    spent: round2(status.spent),
    remaining: round2(status.remaining),
    daysLeft: status.daysLeft,
    daysInMonth: status.daysInMonth,
    safePerDay: round2(status.safePerDay),
    projectedTotal: round2(status.projectedTotal),
    categories: categories.slice(0, 6).map((c) => ({ name: c.category, amount: round2(c.amount) })),
    history,
    question: question.slice(0, MAX_QUESTION_CHARS),
  };

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), AI_TIMEOUT_MS);
  try {
    const res = await fetch(`${RENDER_BACKEND_URL}${AI_ADVICE_ENDPOINT}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify(payload),
      signal: controller.signal,
    });
    clearTimeout(timer);
    if (!res.ok) {
      let detail = `HTTP ${res.status}`;
      try {
        const errJson = await res.json();
        if (errJson && errJson.error) detail += ` (${errJson.error})`;
      } catch { /* non-JSON body */ }
      if (res.status === 429) return { ok: false, error: 'Rate limit reached on the AI backend. Please wait a bit.', status, categories };
      if (res.status === 503) return { ok: false, error: 'AI service is temporarily unavailable (503).', status, categories };
      return { ok: false, error: `Backend returned ${detail}.`, status, categories };
    }
    const data = await res.json();
    const reply = cleanAiText(data.reply || '');
    if (!reply) return { ok: false, error: 'Backend returned an empty reply.', status, categories };
    return { ok: true, text: reply, status, categories };
  } catch (err) {
    clearTimeout(timer);
    return { ok: false, error: friendlyNetworkError(err, AI_ADVICE_ENDPOINT), status, categories };
  }
}

async function uploadBillImageToBackend(file) {
  if (!IMAGE_UPLOAD_ENDPOINT) {
    return { ok: false, error: 'Bill photo upload is disabled. Photos are stored on this device only.' };
  }
  const formData = new FormData();
  formData.append(IMAGE_UPLOAD_FIELD, file, file.name || 'bill.jpg');

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), AI_TIMEOUT_MS);
  try {
    const res = await fetch(`${RENDER_BACKEND_URL}${IMAGE_UPLOAD_ENDPOINT}`, {
      method: 'POST',
      body: formData,
      signal: controller.signal,
    });
    clearTimeout(timer);
    if (!res.ok) {
      let bodyText = '';
      try { bodyText = await res.text(); } catch { /* ignore */ }
      const snippet = bodyText.slice(0, 120).trim();
      if (res.status === 404) {
        return {
          ok: false,
          error: `Upload endpoint not found (404) at ${RENDER_BACKEND_URL}${IMAGE_UPLOAD_ENDPOINT}. Note: the current spendleaf-ai-backend/server.js only serves GET /health and POST /v1/advice. Your bill photo is still saved locally on this device.`,
        };
      }
      return {
        ok: false,
        error: `Backend returned HTTP ${res.status}${snippet ? `: ${snippet}` : ''}.`,
      };
    }
    const data = await res.json().catch(() => ({}));
    return { ok: true, data };
  } catch (err) {
    clearTimeout(timer);
    return { ok: false, error: friendlyNetworkError(err, IMAGE_UPLOAD_ENDPOINT) };
  }
}

// ---------------------------------------------------------------- image compression (local bill photo)
function compressImageFile(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error('Could not read image file.'));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error('Unsupported image format.'));
      img.onload = () => {
        let { width, height } = img;
        const longSide = Math.max(width, height);
        if (longSide > MAX_PHOTO_SIDE_PX) {
          const ratio = MAX_PHOTO_SIDE_PX / longSide;
          width = Math.max(1, Math.round(width * ratio));
          height = Math.max(1, Math.round(height * ratio));
        }
        const canvas = document.createElement('canvas');
        canvas.width = width;
        canvas.height = height;
        const ctx = canvas.getContext('2d');
        ctx.drawImage(img, 0, 0, width, height);
        resolve(canvas.toDataURL('image/jpeg', 0.8));
      };
      img.src = reader.result;
    };
    reader.readAsDataURL(file);
  });
}

// ---------------------------------------------------------------- backup & export
function downloadFile(filename, content, mime) {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

function saveJsonBackup() {
  const payload = {
    version: 1,
    app: BRAND.app,
    exportedAt: new Date().toISOString(),
    currency: store.currency,
    themeMode: store.themeMode,
    monthlyBudget: store.monthlyBudget,
    expenses: store.expenses.map(({ id, epochDay, amount, category, note }) => ({
      id,
      epochDay,
      amount,
      category,
      note,
    })),
  };
  downloadFile('spendleaf_backup.json', JSON.stringify(payload, null, 2), 'application/json');
  showToast('Backup saved as spendleaf_backup.json');
}

function exportCsv(startDate, endDate) {
  const startEpoch = dateToEpochDay(startDate);
  const endEpoch = dateToEpochDay(endDate);
  const rows = store.expenses
    .filter((e) => e.epochDay >= startEpoch && e.epochDay <= endEpoch)
    .sort((a, b) => b.epochDay - a.epochDay || b.id - a.id);

  const esc = (v) => `"${String(v ?? '').replaceAll('"', '""')}"`;
  const lines = ['Date,Category,Note,Amount'];
  for (const e of rows) {
    lines.push([formatUserDate(e.epochDay), e.category, e.note || '', e.amount.toFixed(2)].map(esc).join(','));
  }
  const fname = `spendleaf_${toIsoDate(startDate)}_to_${toIsoDate(endDate)}.csv`;
  downloadFile(fname, lines.join('\n'), 'text/csv;charset=utf-8');
  showToast(`Exported ${rows.length} expenses to CSV.`);
}

function exportPrintablePdf(startDate, endDate) {
  const startEpoch = dateToEpochDay(startDate);
  const endEpoch = dateToEpochDay(endDate);
  const rows = store.expenses
    .filter((e) => e.epochDay >= startEpoch && e.epochDay <= endEpoch)
    .sort((a, b) => b.epochDay - a.epochDay || b.id - a.id);
  const total = rows.reduce((acc, e) => acc + (Number(e.amount) || 0), 0);

  const win = window.open('', '_blank', 'width=820,height=680');
  if (!win) {
    showToast('Popup blocked. Allow popups to print or save as PDF.');
    return;
  }
  const tableRows = rows.map((e) => `
    <tr>
      <td>${escapeHtml(formatUserDate(e.epochDay))}</td>
      <td>${escapeHtml(e.category)}</td>
      <td>${escapeHtml(e.note || (e.photoDataUrl ? 'Bill photo' : '—'))}</td>
      <td style="text-align:right">${escapeHtml(formatExpenseAmount(store.currency, e))}</td>
    </tr>
  `).join('');

  win.document.write(`<!doctype html><html><head><title>SpendLeaf Report</title>
    <style>
      body{font-family:system-ui,sans-serif;padding:28px;color:#121212}
      h1{margin:0 0 4px;color:#0B7A5E}
      table{width:100%;border-collapse:collapse;margin-top:16px}
      th,td{border-bottom:1px solid #ddd;padding:8px 6px;font-size:13px;text-align:left}
      .total{margin-top:14px;font-size:16px;font-weight:700;text-align:right;color:#0B7A5E}
      .photos{margin-top:20px;display:grid;grid-template-columns:repeat(2,1fr);gap:12px}
      .photos img{width:100%;max-height:260px;object-fit:contain;border:1px solid #ddd;border-radius:8px}
    </style></head><body>
    <h1>SpendLeaf Expense Report</h1>
    <div>${escapeHtml(formatUserDate(startDate))} – ${escapeHtml(formatUserDate(endDate))}</div>
    <table><thead><tr><th>Date</th><th>Category</th><th>Note</th><th style="text-align:right">Amount</th></tr></thead>
    <tbody>${tableRows || '<tr><td colspan="4">No expenses in this range.</td></tr>'}</tbody></table>
    <div class="total">Total: ${escapeHtml(money(store.currency, total))}</div>
    ${rows.some((e) => e.photoDataUrl) ? `<div class="photos">${rows.filter((e) => e.photoDataUrl).map((e) => `<div><div style="font-size:12px;margin-bottom:4px">${escapeHtml(formatUserDate(e.epochDay))} — ${escapeHtml(e.note || e.category)}</div><img src="${e.photoDataUrl}" alt="Bill photo"></div>`).join('')}</div>` : ''}
    <script>window.onload=()=>window.print();</script></body></html>`);
  win.document.close();
}

// ---------------------------------------------------------------- UI helpers
let toastTimer = null;
function showToast(msg) {
  const el = document.getElementById('toast');
  if (!el) return;
  el.textContent = msg;
  el.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { el.hidden = true; }, 3200);
}

function setTab(tab) {
  ui.tab = tab;
  if (tab !== 'settings') ui.settingsDoc = null;
  document.querySelectorAll('[data-tab]').forEach((btn) => {
    btn.classList.toggle('is-active', btn.dataset.tab === tab);
  });
  const fab = document.getElementById('fab-add');
  if (fab) fab.hidden = !['home', 'calendar', 'dashboard'].includes(tab);
  if (tab === 'advisor') wakeUpBackend();
  render();
  document.getElementById('main-content').scrollTop = 0;
}

function renderBudgetCard(includeAdvisorBtn) {
  const today = todayLocal();
  const status = computeBudgetStatus(store.expenses, store.monthlyBudget, today);
  const pct = Math.max(0, Math.min(100, status.percentUsed));

  return `
    <div class="card">
      <div class="kpi-label">Monthly budget</div>
      <div style="font-size:17px;font-weight:600;margin-top:6px;">${escapeHtml(budgetHeadline(store.currency, status))}</div>
      ${status.level !== 'no_limit' ? `
        <div class="progress-track" role="progressbar" aria-valuenow="${Math.round(pct)}" aria-valuemin="0" aria-valuemax="100">
          <div class="progress-fill level-${status.level}" style="width:${pct}%"></div>
        </div>
      ` : ''}
      <div class="field-hint" style="margin-top:8px;">${escapeHtml(budgetSubline(store.currency, status))}</div>
      <div class="action-row" style="margin-top:12px;">
        <button class="btn btn-outlined" type="button" data-action="edit-budget">${store.monthlyBudget > 0 ? 'Edit limit' : 'Set limit'}</button>
        ${includeAdvisorBtn ? `<button class="btn btn-primary" type="button" data-action="open-advisor">Ask AI advisor</button>` : ''}
      </div>
    </div>
  `;
}

function renderExpenseRows(list) {
  return `
    <div class="card expense-table-card">
      <div class="expense-header">
        <span>Date</span>
        <span>Bill / Note</span>
        <span>Amount</span>
      </div>
      ${list.map((e) => `
        <button class="expense-row" type="button" data-edit-id="${e.id}">
          <span class="expense-date">${escapeHtml(formatShortDate(epochDayToDate(e.epochDay)))}</span>
          <span class="expense-main">
            ${e.photoDataUrl ? `<img class="thumb" src="${e.photoDataUrl}" alt="Bill photo" data-view-photo="${e.id}">` : ''}
            <span class="expense-text">
              <div class="expense-title">${escapeHtml(e.note || (e.photoDataUrl ? 'Bill photo' : e.category))}</div>
              ${(e.note || e.photoDataUrl) ? `<div class="expense-cat">${escapeHtml(e.category)}</div>` : ''}
            </span>
          </span>
          <span class="expense-amount ${e.amount <= 0 ? 'is-empty' : ''}">${escapeHtml(formatExpenseAmount(store.currency, e))}</span>
        </button>
      `).join('')}
    </div>
  `;
}

// ---------------------------------------------------------------- Views
function renderHome() {
  const today = todayLocal();
  const y = today.getFullYear();
  const m = today.getMonth();
  const monthStart = new Date(y, m, 1);
  const monthEnd = new Date(y, m, daysInMonth(y, m));

  const todayStats = computePeriodStats(store.expenses, today, today, y, m);
  const monthStats = computePeriodStats(store.expenses, monthStart, monthEnd, y, m);
  const recentBills = [...store.expenses]
    .sort((a, b) => b.epochDay - a.epochDay || b.id - a.id)
    .slice(0, 10);

  return `
    <div class="page-header">
      <div>
        <h1 class="page-title">${BRAND.app}</h1>
        <p class="page-subtitle">Personal expense tracker · Data saved locally</p>
      </div>
      <button class="icon-btn" type="button" data-action="export-month" title="Export this month" aria-label="Export this month">
        <svg viewBox="0 0 24 24"><path d="M18 16.08c-.76 0-1.44.3-1.96.77L8.91 12.7a3.27 3.27 0 0 0 0-1.39l7.05-4.11A2.99 2.99 0 1 0 14 5c0 .24.04.47.09.7L7.04 9.81a3 3 0 1 0 0 4.38l7.12 4.16c-.05.21-.08.43-.08.65a2.92 2.92 0 1 0 3.92-2.92z"/></svg>
      </button>
    </div>

    <div class="grid-desktop-2">
      <div class="stack-md">
        <div class="hero-card">
          <div class="hero-label">Spent this month</div>
          <div class="hero-value">${escapeHtml(money(store.currency, monthStats.total))}</div>
          <div class="hero-caption">${escapeHtml(buildPeriodSummarySentence('THIS_MONTH', store.currency, monthStats, monthStart, monthEnd))}</div>
        </div>

        <div class="grid-2">
          <div class="card">
            <div class="kpi-label">Today</div>
            <div class="kpi-value">${escapeHtml(money(store.currency, todayStats.total))}</div>
            <div class="kpi-hint">${todayStats.expenseCount} ${todayStats.expenseCount === 1 ? 'entry' : 'entries'}</div>
          </div>
          <div class="card">
            <div class="kpi-label">Monthly avg / day</div>
            <div class="kpi-value">${escapeHtml(money(store.currency, monthStats.monthlyAverage))}</div>
            <div class="kpi-hint">${daysInMonth(y, m)} days in month</div>
          </div>
        </div>

        ${renderBudgetCard(true)}

        <div class="action-row">
          <button class="btn btn-primary grow" type="button" data-action="add-expense">
            <span class="btn-icon">+</span> Add Expense
          </button>
          <button class="btn btn-outlined" type="button" data-action="open-calendar">Calendar</button>
        </div>

        ${store.billCameraEnabled ? `
          <button class="btn btn-outlined btn-block" type="button" data-action="add-bill-photo">
            + Add bill photo
          </button>
        ` : ''}

        <button class="btn btn-outlined btn-block" type="button" data-action="open-dashboard">
          Open Analytics Dashboard
        </button>

        ${ui.uploadStatus ? `
          <div class="status-banner is-${ui.uploadStatus.type}">${escapeHtml(ui.uploadStatus.text)}</div>
        ` : ''}
      </div>

      <div>
        <div class="section-title" style="margin-top:0;">Recent expenses</div>
        ${recentBills.length === 0 ? `
          <div class="card empty-state">
            <p>No expenses yet. Click + to add one.</p>
            <button class="btn btn-outlined" type="button" data-action="restore-backup">Restore Local Backup</button>
          </div>
        ` : renderExpenseRows(recentBills)}
      </div>
    </div>
  `;
}

function renderCalendar() {
  const todayEpoch = dateToEpochDay(todayLocal());
  const y = ui.calYear;
  const m = ui.calMonth;
  const len = daysInMonth(y, m);
  const firstDow = new Date(y, m, 1).getDay();

  const dayTotals = new Map();
  for (const e of store.expenses) {
    dayTotals.set(e.epochDay, (dayTotals.get(e.epochDay) || 0) + (Number(e.amount) || 0));
  }
  let monthTotal = 0;
  for (let d = 1; d <= len; d += 1) {
    monthTotal += dayTotals.get(dateToEpochDay(new Date(y, m, d))) || 0;
  }

  const rangeVal = validateDateRange(ui.calRangeFrom, ui.calRangeTo);
  const rangeStart = ui.calRangeEnabled && rangeVal.isValid ? rangeVal.from : new Date(y, m, 1);
  const rangeEnd = ui.calRangeEnabled && rangeVal.isValid ? rangeVal.to : new Date(y, m, len);
  const rangeStartEpoch = dateToEpochDay(rangeStart);
  const rangeEndEpoch = dateToEpochDay(rangeEnd);
  const rangeTotal = store.expenses
    .filter((e) => e.epochDay >= rangeStartEpoch && e.epochDay <= rangeEndEpoch)
    .reduce((acc, e) => acc + (Number(e.amount) || 0), 0);

  const selectedDate = epochDayToDate(ui.selectedEpochDay);
  const selectedDayExpenses = store.expenses
    .filter((e) => e.epochDay === ui.selectedEpochDay)
    .sort((a, b) => b.id - a.id);

  const cells = [];
  for (let i = 0; i < firstDow; i += 1) cells.push('<div></div>');
  for (let day = 1; day <= len; day += 1) {
    const ed = dateToEpochDay(new Date(y, m, day));
    const total = dayTotals.get(ed) || 0;
    const cls = [
      'day-cell',
      total > 0 ? 'has-spend' : '',
      ui.calRangeEnabled && rangeVal.isValid && ed >= rangeStartEpoch && ed <= rangeEndEpoch ? 'in-range' : '',
      ed === todayEpoch ? 'is-today' : '',
      ed === ui.selectedEpochDay ? 'is-selected' : '',
    ].filter(Boolean).join(' ');
    cells.push(`
      <button class="${cls}" type="button" data-select-day="${ed}">
        <span class="day-num-row">${day}${total > 0 ? '<span class="day-dot"></span>' : ''}</span>
        ${total > 0 ? `<span class="day-amt">${escapeHtml(compactMoney(store.currency, total))}</span>` : ''}
      </button>
    `);
  }

  return `
    <div class="page-header">
      <h1 class="page-title">Spending Calendar</h1>
      <button class="btn btn-outlined" type="button" data-action="export-calendar">Export</button>
    </div>

    <div class="grid-desktop-2">
      <div class="stack-md">
        <div class="card stack-sm">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
            <span class="chip is-selected">Selected: ${escapeHtml(formatUserDate(selectedDate))}</span>
            <button class="btn btn-text" type="button" data-action="cal-today">Today</button>
          </div>
          <div style="display:flex;gap:8px;align-items:flex-start;">
            <div class="field" style="flex:1;">
              <label for="cal-jump-input">Enter date (dd/MM/yyyy)</label>
              <input id="cal-jump-input" class="input ${ui.calManualError ? 'has-error' : ''}" type="text" maxlength="10" placeholder="dd/MM/yyyy" value="${escapeHtml(ui.calManualDate)}">
              ${ui.calManualError ? `<div class="field-error">${escapeHtml(ui.calManualError)}</div>` : ''}
            </div>
            <button class="btn btn-primary" style="margin-top:23px;" type="button" data-action="cal-jump">Go</button>
          </div>
          <hr style="border:none;border-top:1px solid var(--outline-variant);margin:6px 0;">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;">
            <div>
              <div style="font-size:14px;font-weight:600;">Filter &amp; export by date range</div>
              <div class="field-hint">Choose From and To dates</div>
            </div>
            <label class="switch">
              <input id="cal-range-toggle" type="checkbox" ${ui.calRangeEnabled ? 'checked' : ''}>
              <span class="slider"></span>
            </label>
          </div>
          ${ui.calRangeEnabled ? `
            <div class="grid-2" style="margin-top:6px;">
              <div class="field">
                <label for="cal-from-input">From date</label>
                <input id="cal-from-input" class="input ${rangeVal.fromError ? 'has-error' : ''}" type="text" maxlength="10" value="${escapeHtml(ui.calRangeFrom)}">
                ${rangeVal.fromError ? `<div class="field-error">${escapeHtml(rangeVal.fromError)}</div>` : ''}
              </div>
              <div class="field">
                <label for="cal-to-input">To date</label>
                <input id="cal-to-input" class="input ${rangeVal.toError ? 'has-error' : ''}" type="text" maxlength="10" value="${escapeHtml(ui.calRangeTo)}">
                ${rangeVal.toError ? `<div class="field-error">${escapeHtml(rangeVal.toError)}</div>` : ''}
              </div>
            </div>
            ${rangeVal.isValid ? `
              <div style="font-size:14px;font-weight:600;color:var(--primary);margin-top:4px;">
                Range total (${escapeHtml(formatUserDate(rangeStart))} – ${escapeHtml(formatUserDate(rangeEnd))}): ${escapeHtml(money(store.currency, rangeTotal))}
              </div>
            ` : ''}
          ` : ''}
        </div>

        <div class="period-header">
          <button class="icon-btn" type="button" data-action="cal-prev" aria-label="Previous month">
            <svg viewBox="0 0 24 24"><path d="M15.41 7.41L14 6l-6 6 6 6 1.41-1.41L10.83 12z"/></svg>
          </button>
          <div class="period-label">${escapeHtml(formatMonthYear(y, m))}</div>
          <button class="icon-btn" type="button" data-action="cal-next" aria-label="Next month">
            <svg viewBox="0 0 24 24"><path d="M8.59 16.59L10 18l6-6-6-6-1.41 1.41L13.17 12z"/></svg>
          </button>
        </div>

        <div class="hero-card">
          <div class="hero-label">Spent this month</div>
          <div class="hero-value">${escapeHtml(money(store.currency, monthTotal))}</div>
          <div class="hero-caption">Tap any day to view entries · Dot marks days with expenses</div>
        </div>

        <div class="card">
          <div class="calendar-weekdays">
            ${['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].map((d) => `<span>${d}</span>`).join('')}
          </div>
          <div class="calendar-grid">${cells.join('')}</div>
        </div>
      </div>

      <div>
        <div class="section-title" style="margin-top:0;">
          Entries for ${escapeHtml(selectedDate.toLocaleDateString(undefined, { weekday: 'short', day: 'numeric', month: 'short', year: 'numeric' }))}
        </div>
        <div class="card stack-md">
          <div style="display:flex;justify-content:space-between;align-items:center;gap:10px;">
            <div>
              <div class="kpi-label">Day total</div>
              <div style="font-size:20px;font-weight:700;color:var(--primary);">
                ${escapeHtml(money(store.currency, selectedDayExpenses.reduce((a, e) => a + e.amount, 0)))}
              </div>
            </div>
            <button class="btn btn-primary" type="button" data-action="cal-add-day">+ Add</button>
          </div>
          ${selectedDayExpenses.length === 0 ? `
            <p class="field-hint" style="margin:0;">No expenses for this day. Click + or Add to record one.</p>
          ` : selectedDayExpenses.map((e) => `
            <div style="display:flex;align-items:center;gap:10px;padding-top:10px;border-top:1px solid var(--outline-variant);">
              ${e.photoDataUrl ? `<img class="thumb" src="${e.photoDataUrl}" alt="Bill photo" data-view-photo="${e.id}">` : ''}
              <div style="flex:1;min-width:0;cursor:pointer;" data-edit-id="${e.id}">
                <div class="expense-title">${escapeHtml(e.note || (e.photoDataUrl ? 'Bill photo' : e.category))}</div>
                ${(e.note || e.photoDataUrl) ? `<div class="expense-cat">${escapeHtml(e.category)}</div>` : ''}
              </div>
              <div class="expense-amount ${e.amount <= 0 ? 'is-empty' : ''}">${escapeHtml(formatExpenseAmount(store.currency, e))}</div>
              <button class="icon-btn icon-btn-danger" type="button" data-delete-id="${e.id}" aria-label="Delete expense">
                <svg viewBox="0 0 24 24"><path d="M6 19a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z"/></svg>
              </button>
            </div>
          `).join('')}
        </div>
      </div>
    </div>
  `;
}

function renderDonutSvg(categories, total) {
  const r = 64;
  const cx = 85;
  const cy = 85;
  const stroke = 24;
  const circ = 2 * Math.PI * r;
  let offset = 0;

  const segments = categories.map((c, idx) => {
    const frac = total > 0 ? c.amount / total : 0;
    const len = frac * circ;
    const color = CATEGORY_COLORS[idx % CATEGORY_COLORS.length];
    const seg = `<circle cx="${cx}" cy="${cy}" r="${r}" fill="none" stroke="${color}" stroke-width="${stroke}" stroke-dasharray="${len} ${circ}" stroke-dashoffset="${-offset}" transform="rotate(-90 ${cx} ${cy})"/>`;
    offset += len;
    return seg;
  }).join('');

  return `
    <div class="donut-layout">
      <div class="donut-svg-wrap">
        <svg viewBox="0 0 170 170" width="170" height="170" aria-label="Category breakdown donut chart">
          <circle cx="${cx}" cy="${cy}" r="${r}" fill="none" stroke="var(--surface-variant)" stroke-width="${stroke}"/>
          ${segments}
        </svg>
        <div class="donut-center">
          <div class="donut-center-label">Total</div>
          <div class="donut-center-val">${escapeHtml(compactMoney(store.currency, total))}</div>
        </div>
      </div>
      <div class="donut-legend">
        ${categories.map((c, idx) => `
          <div class="donut-legend-row">
            <span class="legend-dot" style="background:${CATEGORY_COLORS[idx % CATEGORY_COLORS.length]}"></span>
            <span class="donut-legend-name">${escapeHtml(c.category)}</span>
            <span class="donut-legend-amt">${escapeHtml(money(store.currency, c.amount))}</span>
            <span class="donut-legend-pct">${Math.round(c.percentage)}%</span>
          </div>
        `).join('')}
      </div>
    </div>
  `;
}

function renderLineChartSvg(monthlyData, selectedIdx) {
  const maxVal = Math.max(1, ...monthlyData.map((d) => d.amount));
  const w = 600;
  const h = 156;
  const padX = 24;
  const padTop = 18;
  const padBot = 28;
  const usableW = w - padX * 2;
  const usableH = h - padTop - padBot;

  const pts = monthlyData.map((d, i) => {
    const x = padX + (usableW * i) / 11;
    const y = padTop + usableH * (1 - d.amount / maxVal);
    return { x, y, ...d };
  });

  const linePath = pts.map((p, i) => `${i === 0 ? 'M' : 'L'}${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ');
  const areaPath = `${linePath} L${pts[pts.length - 1].x.toFixed(1)},${(h - padBot).toFixed(1)} L${pts[0].x.toFixed(1)},${(h - padBot).toFixed(1)} Z`;

  return `
    <svg class="line-chart-svg" viewBox="0 0 ${w} ${h}" role="img" aria-label="Monthly trend line chart">
      ${[0, 0.5, 1].map((f) => {
        const y = padTop + usableH * (1 - f);
        return `<line x1="${padX}" y1="${y}" x2="${w - padX}" y2="${y}" stroke="var(--outline-variant)" stroke-width="1"/>`;
      }).join('')}
      <path d="${areaPath}" fill="var(--primary)" fill-opacity="0.14"/>
      <path d="${linePath}" fill="none" stroke="var(--primary)" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/>
      ${pts.map((p, i) => `
        <circle cx="${p.x}" cy="${p.y}" r="${i === selectedIdx ? 6.5 : 4}" fill="var(--primary)" style="cursor:pointer" data-month-idx="${i}"/>
        <text x="${p.x}" y="${h - 8}" text-anchor="middle" font-size="11" fill="${i === selectedIdx ? 'var(--primary)' : 'var(--on-surface-variant)'}" font-weight="${i === selectedIdx ? '700' : '400'}">${escapeHtml(p.label)}</text>
      `).join('')}
    </svg>
  `;
}

function renderDashboard() {
  const today = todayLocal();
  const anchor = epochDayToDate(ui.dashAnchorEpoch);
  const customVal = validateDateRange(ui.dashCustomFrom, ui.dashCustomTo);
  let startDate;
  let endDate;
  if (ui.dashPeriod === 'CUSTOM') {
    [startDate, endDate] = customVal.isValid ? [customVal.from, customVal.to] : [today, today];
  } else {
    [startDate, endDate] = periodBoundsFor(ui.dashPeriod, anchor);
  }

  const refYear = endDate.getFullYear();
  const refMonth = endDate.getMonth();
  const stats = computePeriodStats(store.expenses, startDate, endDate, refYear, refMonth);
  const startEpoch = dateToEpochDay(startDate);
  const endEpoch = dateToEpochDay(endDate);
  const inRangeBills = store.expenses
    .filter((e) => e.epochDay >= startEpoch && e.epochDay <= endEpoch)
    .sort((a, b) => b.epochDay - a.epochDay || b.id - a.id);

  const dailyData = dailySpendingSeries(store.expenses, startDate, endDate);
  const monthlyData = monthlySpendingSeries(store.expenses, refYear);
  const categories = categoryBreakdown(inRangeBills);
  const maxDaily = Math.max(1, ...dailyData.map((d) => d.amount));

  let selBar = ui.selectedBarIdx;
  if (selBar < 0 || selBar >= dailyData.length) {
    let lastNonZero = -1;
    for (let i = dailyData.length - 1; i >= 0; i -= 1) {
      if (dailyData[i].amount > 0) { lastNonZero = i; break; }
    }
    selBar = lastNonZero >= 0 ? lastNonZero : 0;
  }

  const periodRangeLabel = ui.dashPeriod === 'TODAY'
    ? formatFullDate(startDate)
    : ui.dashPeriod === 'THIS_WEEK'
      ? `${formatShortDate(startDate)} – ${formatFullDate(endDate)}`
      : ui.dashPeriod === 'THIS_MONTH'
        ? formatMonthYear(startDate.getFullYear(), startDate.getMonth())
        : `${formatUserDate(startDate)} – ${formatUserDate(endDate)}`;

  const periods = [
    ['TODAY', 'Today'],
    ['THIS_WEEK', 'This week'],
    ['THIS_MONTH', 'This month'],
    ['CUSTOM', 'Custom range'],
  ];

  const selMonthData = monthlyData[ui.selectedMonthIdx] || monthlyData[0];

  return `
    <div class="page-header">
      <h1 class="page-title">Dashboard</h1>
      <button class="btn btn-outlined" type="button" data-action="export-dash">Export</button>
    </div>

    <div class="chip-scroll" style="margin-bottom:10px;">
      ${periods.map(([key, label]) => `
        <button class="chip ${ui.dashPeriod === key ? 'is-selected' : ''}" type="button" data-dash-period="${key}">${label}</button>
      `).join('')}
    </div>

    ${ui.dashPeriod === 'CUSTOM' ? `
      <div class="card grid-2" style="margin-bottom:12px;">
        <div class="field">
          <label for="dash-from-input">From date</label>
          <input id="dash-from-input" class="input ${customVal.fromError ? 'has-error' : ''}" type="text" maxlength="10" value="${escapeHtml(ui.dashCustomFrom)}">
          ${customVal.fromError ? `<div class="field-error">${escapeHtml(customVal.fromError)}</div>` : ''}
        </div>
        <div class="field">
          <label for="dash-to-input">To date</label>
          <input id="dash-to-input" class="input ${customVal.toError ? 'has-error' : ''}" type="text" maxlength="10" value="${escapeHtml(ui.dashCustomTo)}">
          ${customVal.toError ? `<div class="field-error">${escapeHtml(customVal.toError)}</div>` : ''}
        </div>
      </div>
    ` : `
      <div class="period-header">
        <button class="icon-btn" type="button" data-action="dash-prev" aria-label="Previous period">
          <svg viewBox="0 0 24 24"><path d="M15.41 7.41L14 6l-6 6 6 6 1.41-1.41L10.83 12z"/></svg>
        </button>
        <div class="period-label">${escapeHtml(periodRangeLabel)}</div>
        <button class="icon-btn" type="button" data-action="dash-next" aria-label="Next period">
          <svg viewBox="0 0 24 24"><path d="M8.59 16.59L10 18l6-6-6-6-1.41 1.41L13.17 12z"/></svg>
        </button>
      </div>
    `}

    <div class="hero-card" style="margin-bottom:12px;">
      <div class="hero-label">Total spent</div>
      <div class="hero-value">${escapeHtml(money(store.currency, stats.total))}</div>
      <div class="hero-caption">${escapeHtml(periodRangeLabel)}</div>
    </div>

    <div class="grid-kpi" style="margin-bottom:12px;">
      <div class="card">
        <div class="kpi-label">Monthly average</div>
        <div class="kpi-value">${escapeHtml(money(store.currency, stats.monthlyAverage))}</div>
        <div class="kpi-hint">${daysInMonth(refYear, refMonth)} days</div>
      </div>
      <div class="card">
        <div class="kpi-label">Daily average</div>
        <div class="kpi-value">${escapeHtml(money(store.currency, stats.dailyAverage))}</div>
        <div class="kpi-hint">${stats.daysWithEntries} active ${stats.daysWithEntries === 1 ? 'day' : 'days'}</div>
      </div>
      <div class="card">
        <div class="kpi-label">Number of expenses</div>
        <div class="kpi-value">${stats.expenseCount}</div>
        <div class="kpi-hint">Entries in period</div>
      </div>
      <div class="card">
        <div class="kpi-label">Highest-spend day</div>
        <div class="kpi-value">${stats.highestSpendDay ? escapeHtml(money(store.currency, stats.highestSpendAmount)) : '—'}</div>
        <div class="kpi-hint">${stats.highestSpendDay ? escapeHtml(formatFullDate(stats.highestSpendDay)) : 'No expenses'}</div>
      </div>
    </div>

    <div class="card" style="font-weight:500;margin-bottom:16px;">
      ${escapeHtml(buildPeriodSummarySentence(ui.dashPeriod, store.currency, stats, startDate, endDate))}
    </div>

    ${inRangeBills.length > 0 ? `
      <div class="grid-desktop-2 grid-desktop-equal" style="margin-bottom:16px;">
        <div class="card">
          <div class="chart-header">
            <span class="chart-title">Daily Spending (${escapeHtml(store.currency)})</span>
            <span class="chart-legend-pill"><span class="legend-dot" style="background:var(--primary)"></span>Daily total</span>
          </div>
          ${dailyData[selBar] ? `
            <div class="chart-selected">Selected: ${escapeHtml(formatFullDate(dailyData[selBar].date))} — ${escapeHtml(money(store.currency, dailyData[selBar].amount))}</div>
          ` : ''}
          <div class="bar-chart-wrap">
            <div class="bar-y-axis">
              <span>${escapeHtml(compactMoney(store.currency, maxDaily))}</span>
              <span>${escapeHtml(compactMoney(store.currency, maxDaily / 2))}</span>
              <span>${escapeHtml(store.currency)}0</span>
            </div>
            <div class="bar-scroll">
              ${dailyData.map((d, idx) => {
                const hPct = Math.round((d.amount / maxDaily) * 100);
                return `
                  <button class="bar-col ${idx === selBar ? 'is-selected' : ''}" type="button" data-bar-idx="${idx}">
                    <span class="bar-val">${d.amount > 0 ? escapeHtml(compactMoney(store.currency, d.amount)) : ''}</span>
                    <span class="bar-track"><span class="bar-fill" style="height:${d.amount > 0 ? Math.max(4, hPct) : 0}%"></span></span>
                    <span class="bar-date">${d.date.getDate()}/${d.date.getMonth() + 1}</span>
                  </button>
                `;
              }).join('')}
            </div>
          </div>
          <div class="chart-axis-note">X-axis: Date (d/M) · Y-axis: Amount (${escapeHtml(store.currency)})</div>
        </div>

        <div class="card">
          <div class="chart-header">
            <span class="chart-title">Category breakdown</span>
          </div>
          ${renderDonutSvg(categories, stats.total)}
        </div>
      </div>
    ` : ''}

    <div class="card" style="margin-bottom:16px;">
      <div class="chart-header">
        <span class="chart-title">Monthly trend (${refYear})</span>
        <span class="chart-legend-pill"><span class="legend-dot" style="background:var(--primary)"></span>${refYear} monthly</span>
      </div>
      <div class="chart-selected">${escapeHtml(selMonthData.fullName)} ${refYear}: ${escapeHtml(money(store.currency, selMonthData.amount))} (tap a point)</div>
      ${renderLineChartSvg(monthlyData, ui.selectedMonthIdx)}
      <div class="chart-axis-note">X-axis: Month (J–D) · Y-axis: Monthly Total (${escapeHtml(store.currency)})</div>
    </div>

    <div class="section-title">Bill list</div>
    ${inRangeBills.length === 0 ? `
      <div class="card empty-state">
        <p>No expenses for this period. Click + to add one.</p>
        <button class="btn btn-primary" type="button" data-action="add-expense">+ Add Expense</button>
      </div>
    ` : renderExpenseRows(inRangeBills)}

    <div class="section-title">Period &amp; month summary</div>
    <div class="card">
      <div class="summary-row">
        <span class="label">Monthly total (${escapeHtml(new Date(refYear, refMonth, 1).toLocaleDateString(undefined, { month: 'short', year: 'numeric' }))})</span>
        <span class="value">${escapeHtml(money(store.currency, stats.monthlyTotal))}</span>
      </div>
      <div class="summary-row">
        <span class="label">Monthly average (total / ${daysInMonth(refYear, refMonth)} days)</span>
        <span class="value">${escapeHtml(money(store.currency, stats.monthlyAverage))}</span>
      </div>
      <div class="summary-row">
        <span class="label">Daily average (total / ${stats.daysWithEntries} active days)</span>
        <span class="value">${escapeHtml(money(store.currency, stats.dailyAverage))}</span>
      </div>
      <div class="summary-row is-highlight">
        <span class="label">Selected period total</span>
        <span class="value">${escapeHtml(money(store.currency, stats.total))}</span>
      </div>
    </div>
  `;
}

function renderAdvisor() {
  const today = todayLocal();
  const status = computeBudgetStatus(store.expenses, store.monthlyBudget, today);
  const mStart = dateToEpochDay(new Date(today.getFullYear(), today.getMonth(), 1));
  const mEnd = dateToEpochDay(new Date(today.getFullYear(), today.getMonth() + 1, 0));
  const categories = categoryBreakdown(
    store.expenses.filter((e) => e.epochDay >= mStart && e.epochDay <= mEnd)
  );

  return `
    <div class="page-header">
      <div>
        <h1 class="page-title">AI Budget Advisor</h1>
        <p class="page-subtitle">Ask how to use the money you have left this month. General budgeting tips, not financial advice.</p>
      </div>
    </div>

    <div class="grid-desktop-2">
      <div class="stack-md">
        ${renderBudgetCard(false)}

        <div class="card">
          <div class="kpi-label">Quick tips (works offline)</div>
          <p style="margin:8px 0 0;font-size:15px;">${escapeHtml(offlineAdvice(store.currency, status, categories))}</p>
        </div>

        <div class="card stack-sm">
          <div class="kpi-label">Bill photos</div>
          <p class="field-hint" style="margin:0;">
            ${IMAGE_UPLOAD_ENDPOINT
              ? `Uploads to <code>${escapeHtml(RENDER_BACKEND_URL + IMAGE_UPLOAD_ENDPOINT)}</code> with <code>multipart/form-data</code> (field: <code>${IMAGE_UPLOAD_FIELD}</code>).`
              : 'Bill photos are compressed (max 1600 px JPEG) and stored on this device only. They are never uploaded.'}
          </p>
          <button class="btn btn-outlined" type="button" data-action="${IMAGE_UPLOAD_ENDPOINT ? 'upload-bill-backend' : 'add-bill-photo'}">
            ${IMAGE_UPLOAD_ENDPOINT ? 'Select &amp; Upload Bill Image' : 'Attach photo (stored on this device)'}
          </button>
          ${ui.uploadStatus ? `
            <div class="status-banner is-${ui.uploadStatus.type}">${escapeHtml(ui.uploadStatus.text)}</div>
          ` : ''}
        </div>
      </div>

      <div class="card">
        ${!store.aiConsent ? `
          <div style="font-size:16px;font-weight:600;margin-bottom:8px;">Turn on AI advice?</div>
          <p class="field-hint" style="margin:0 0 12px;line-height:1.5;">
            AI advice is optional and needs the internet. When you ask a question, SpendLeaf sends your budget summary
            (limit, total spent, days left and spending per category) and the question you type to our Render server
            (<code>${escapeHtml(RENDER_BACKEND_URL)}</code>), which asks Google Gemini for a reply. Your bill notes are never sent.
            For ages 18 and over. You can switch this off any time in Settings.
          </p>
          <button class="btn btn-primary" type="button" data-action="allow-ai">Allow AI advice</button>
        ` : `
          <div class="chip-scroll" style="margin-bottom:8px;">
            ${SUGGESTIONS.map((s) => `
              <button class="chip" type="button" data-suggestion="${escapeHtml(s)}" ${ui.chatLoading ? 'disabled' : ''}>${escapeHtml(s)}</button>
            `).join('')}
          </div>

          <div class="chat-messages">
            ${ui.chatMessages.length === 0 ? `
              <p class="field-hint" style="margin:8px 0;">Pick a prompt above or ask a question about your budget.</p>
            ` : ui.chatMessages.map((msg) => `
              <div>
                <div class="bubble-row ${msg.fromUser ? 'is-user' : 'is-bot'}">
                  <div class="bubble ${msg.fromUser ? 'is-user' : 'is-bot'}">${escapeHtml(msg.text)}</div>
                </div>
                ${msg.note ? `<div class="bubble-note ${msg.isError ? 'is-error' : ''}">${escapeHtml(msg.note)}</div>` : ''}
              </div>
            `).join('')}
            ${ui.chatLoading ? `
              <div class="loading-row">
                <span class="spinner" aria-hidden="true"></span>
                <span>Thinking... the first answer on free Render can take up to a minute.</span>
              </div>
            ` : ''}
          </div>

          <form class="chat-composer" id="advisor-form">
            <input id="advisor-input" class="input" type="text" maxlength="${MAX_QUESTION_CHARS}" placeholder="Ask about your budget" ${ui.chatLoading ? 'disabled' : ''}>
            <button class="btn btn-primary" type="submit" ${ui.chatLoading ? 'disabled' : ''}>Send</button>
          </form>
        `}
      </div>
    </div>
  `;
}

const LEGAL_DOCS = {
  terms: {
    title: 'Terms of Service',
    sections: [
      ['', 'Last updated: 23 December 2026'],
      ['1. Acceptance of Terms', `By using ${BRAND.app}, you agree to these Terms of Service provided by ${BRAND.company}, a product of ${BRAND.parent}.`],
      ['2. Your Data', 'Expenses and bill photos stay in your browser local storage by default. Only the budget summary and question you send to the optional AI Budget Advisor leave your device.'],
      ['3. Not Financial Advice', 'Totals, averages, charts, budget figures and AI suggestions are for information only and do not constitute financial, tax, legal or investment advice.'],
      ['4. AI Budget Advisor (optional)', 'Available to users aged 18 or over. Replies are generated by an AI model and may be inaccurate or unavailable at times. Do not enter personal or sensitive details.'],
      ['5. Contact', `${BRAND.company} (${BRAND.parent}) — Founder: ${BRAND.founder} — ${BRAND.email}`],
    ],
  },
  privacy: {
    title: 'Privacy Policy',
    sections: [
      ['', 'Last updated: 23 December 2026'],
      ['1. Local Storage', 'By default, SpendLeaf stores your expenses, preferences, and optional bill photos only in your browser localStorage.'],
      ['2. Optional AI Budget Advisor', `When enabled, your budget summary (limit, spent, remaining, days left, category totals, currency, month, recent chat turns, question, and an anonymous ID) is sent over HTTPS to ${RENDER_BACKEND_URL}, which forwards it to Google Gemini. Bill notes are never sent.`],
      ['3. Third Parties', 'No ads and no tracking analytics. The optional AI Advisor uses Render for hosting and Google Gemini API for responses.'],
      ['4. Contact Us', `Questions? Email ${BRAND.email}.`],
    ],
  },
};

function renderSettings() {
  if (ui.settingsDoc && LEGAL_DOCS[ui.settingsDoc]) {
    const doc = LEGAL_DOCS[ui.settingsDoc];
    return `
      <div class="page-header" style="justify-content:flex-start;">
        <button class="icon-btn" type="button" data-action="close-doc" aria-label="Back">
          <svg viewBox="0 0 24 24"><path d="M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z"/></svg>
        </button>
        <h1 class="page-title">${escapeHtml(doc.title)}</h1>
      </div>
      <div class="card stack-md">
        ${doc.sections.map(([h, body]) => `
          <div>
            ${h ? `<div style="font-weight:600;color:var(--primary);margin-bottom:4px;">${escapeHtml(h)}</div>` : ''}
            <p style="margin:0;font-size:15px;color:var(--on-surface);">${escapeHtml(body)}</p>
          </div>
        `).join('')}
      </div>
    `;
  }

  return `
    <div class="page-header">
      <h1 class="page-title">Settings</h1>
    </div>

    <div class="grid-desktop-2">
      <div>
        <div class="section-title" style="margin-top:0;">Appearance</div>
        <div class="card settings-card">
          ${THEME_MODES.map((t) => `
            <button class="setting-row is-clickable" type="button" data-set-theme="${t.id}">
              <span class="setting-icon">●</span>
              <span class="setting-body"><span class="setting-title">${escapeHtml(t.label)}</span></span>
              <input type="radio" name="theme" ${store.themeMode === t.id ? 'checked' : ''} tabindex="-1" aria-hidden="true">
            </button>
          `).join('')}
        </div>

        <div class="section-title">Local Backup &amp; Restore</div>
        <div class="card settings-card">
          <button class="setting-row is-clickable" type="button" data-action="save-backup">
            <span class="setting-body">
              <div class="setting-title">Save local backup now</div>
              <div class="setting-sub">Download spendleaf_backup.json</div>
            </span>
            <span class="setting-arrow">›</span>
          </button>
          <button class="setting-row is-clickable" type="button" data-action="restore-backup">
            <span class="setting-body">
              <div class="setting-title">Restore from backup file</div>
              <div class="setting-sub">Merge expenses from a SpendLeaf JSON backup</div>
            </span>
            <span class="setting-arrow">›</span>
          </button>
        </div>

        <div class="section-title">Legal</div>
        <div class="card settings-card">
          <button class="setting-row is-clickable" type="button" data-open-doc="terms">
            <span class="setting-body"><span class="setting-title">Terms of Service</span></span>
            <span class="setting-arrow">›</span>
          </button>
          <button class="setting-row is-clickable" type="button" data-open-doc="privacy">
            <span class="setting-body"><span class="setting-title">Privacy Policy</span></span>
            <span class="setting-arrow">›</span>
          </button>
        </div>
      </div>

      <div>
        <div class="section-title" style="margin-top:0;">Preferences</div>
        <div class="card settings-card">
          <div class="setting-row" style="flex-direction:column;align-items:flex-start;">
            <div class="setting-title">Currency symbol</div>
            <div class="chip-row" style="margin-top:8px;">
              ${CURRENCIES.map((c) => `
                <button class="chip ${store.currency === c ? 'is-selected' : ''}" type="button" data-set-currency="${escapeHtml(c)}">${escapeHtml(c)}</button>
              `).join('')}
            </div>
          </div>
          <button class="setting-row is-clickable" type="button" data-action="edit-budget">
            <span class="setting-body">
              <div class="setting-title">Monthly budget limit</div>
              <div class="setting-sub">${store.monthlyBudget > 0 ? escapeHtml(money(store.currency, store.monthlyBudget)) : 'Not set'}</div>
            </span>
            <span class="setting-arrow">›</span>
          </button>
          <div class="setting-row">
            <span class="setting-body">
              <div class="setting-title">AI budget advice (online)</div>
              <div class="setting-sub">${store.aiConsent ? 'On: budget summaries sent to Google Gemini via Render' : 'Off: everything stays in your browser'}</div>
            </span>
            <label class="switch">
              <input id="toggle-ai-consent" type="checkbox" ${store.aiConsent ? 'checked' : ''}>
              <span class="slider"></span>
            </label>
          </div>
          <div class="setting-row">
            <span class="setting-body">
              <div class="setting-title">Bill photo camera</div>
              <div class="setting-sub">${store.billCameraEnabled ? 'On: shows "Add bill photo" button on Home' : 'Off: bill photo shortcut hidden'}</div>
            </span>
            <label class="switch">
              <input id="toggle-bill-camera" type="checkbox" ${store.billCameraEnabled ? 'checked' : ''}>
              <span class="slider"></span>
            </label>
          </div>
          <button class="setting-row is-clickable" type="button" data-action="confirm-delete-all">
            <span class="setting-body">
              <div class="setting-title is-danger">Delete all data</div>
              <div class="setting-sub">Remove every saved expense and bill photo from this browser</div>
            </span>
          </button>
        </div>

        <div class="section-title">About</div>
        <div class="card settings-card">
          <div class="setting-row"><span class="setting-body"><div class="setting-title">App</div><div class="setting-sub">${BRAND.app} · v${BRAND.version}</div></span></div>
          <div class="setting-row"><span class="setting-body"><div class="setting-title">Company</div><div class="setting-sub">${BRAND.company} (${BRAND.parent})</div></span></div>
          <div class="setting-row"><span class="setting-body"><div class="setting-title">Founder</div><div class="setting-sub">${BRAND.founder}</div></span></div>
          <a class="setting-row is-clickable" style="text-decoration:none;" href="mailto:${BRAND.email}?subject=SpendLeaf%20support">
            <span class="setting-body"><div class="setting-title">Support</div><div class="setting-sub">${BRAND.email}</div></span>
            <span class="setting-arrow">›</span>
          </a>
          <a class="setting-row is-clickable" style="text-decoration:none;" href="${BRAND.linkedin}" target="_blank" rel="noopener noreferrer">
            <span class="setting-body"><div class="setting-title">LinkedIn</div><div class="setting-sub">Founder: ${BRAND.founder}</div></span>
            <span class="setting-arrow">›</span>
          </a>
          <a class="setting-row is-clickable" style="text-decoration:none;" href="${BRAND.instagram}" target="_blank" rel="noopener noreferrer">
            <span class="setting-body"><div class="setting-title">Follow on Instagram</div><div class="setting-sub">@kapex_tech</div></span>
            <span class="setting-arrow">›</span>
          </a>
        </div>
      </div>
    </div>

    <div class="footer-credit">© 2026 ${BRAND.company}<br>${BRAND.parent}</div>
  `;
}

// ---------------------------------------------------------------- Modals
function closeModal() {
  const root = document.getElementById('modal-root');
  root.hidden = true;
  root.innerHTML = '';
}

function openModal(html, onReady) {
  const root = document.getElementById('modal-root');
  root.innerHTML = `<div class="modal-sheet" role="dialog" aria-modal="true">${html}</div>`;
  root.hidden = false;
  root.onclick = (ev) => {
    if (ev.target === root) closeModal();
  };
  if (onReady) onReady(root);
}

function openExpenseModal(defaultEpochDay, existing = null) {
  const initialDate = epochDayToDate(existing ? existing.epochDay : defaultEpochDay);
  let selectedCat = existing ? existing.category : CATEGORIES[0];
  let photoDataUrl = existing ? existing.photoDataUrl || null : null;
  let rawPhotoFile = null;

  const renderForm = () => {
    openModal(`
      <h2 class="modal-title">${existing ? 'Edit Expense' : 'Add Expense'}</h2>
      <div class="stack-md">
        <div class="field">
          <label for="exp-date">Date</label>
          <input id="exp-date" class="input" type="date" value="${toIsoDate(initialDate)}">
        </div>

        <div class="field">
          <label for="exp-amount">Amount (${escapeHtml(store.currency)})${photoDataUrl ? ' (optional)' : ''}</label>
          <input id="exp-amount" class="input" type="number" step="0.01" min="0" inputmode="decimal" placeholder="0.00" value="${existing && existing.amount > 0 ? existing.amount : ''}">
          ${photoDataUrl ? `<div class="field-hint">Leave blank to keep as "Amount not added".</div>` : ''}
        </div>

        <div class="field">
          <label>Category</label>
          <div class="chip-row" id="exp-cats">
            ${CATEGORIES.map((c) => `
              <button class="chip ${c === selectedCat ? 'is-selected' : ''}" type="button" data-cat="${c}">${c}</button>
            `).join('')}
          </div>
        </div>

        <div class="field">
          <label for="exp-note">Note (optional)</label>
          <input id="exp-note" class="input" type="text" maxlength="60" placeholder="e.g. Lunch, bus ticket" value="${escapeHtml(existing ? existing.note : '')}">
        </div>

        <div class="field">
          <label for="exp-photo">Bill photo (optional, stored locally)</label>
          <input id="exp-photo" class="input" type="file" accept="image/*" style="padding:8px;">
          ${photoDataUrl ? `<img class="modal-photo-preview" src="${photoDataUrl}" alt="Bill preview" style="margin-top:8px;">` : ''}
        </div>

        <button class="btn btn-primary btn-block" type="button" id="exp-save-btn">${existing ? 'Update Expense' : 'Save Expense'}</button>
        ${existing ? `<button class="btn btn-danger-outlined btn-block" type="button" id="exp-del-btn">Delete Expense</button>` : ''}
        <button class="btn btn-text btn-block" type="button" id="exp-cancel-btn">Cancel</button>
      </div>
    `, (root) => {
      root.querySelectorAll('#exp-cats .chip').forEach((chip) => {
        chip.onclick = () => {
          selectedCat = chip.dataset.cat;
          root.querySelectorAll('#exp-cats .chip').forEach((c) => c.classList.toggle('is-selected', c.dataset.cat === selectedCat));
        };
      });

      const photoInput = root.querySelector('#exp-photo');
      photoInput.onchange = async () => {
        const f = photoInput.files && photoInput.files[0];
        if (!f) return;
        rawPhotoFile = f;
        try {
          photoDataUrl = await compressImageFile(f);
          let img = root.querySelector('.modal-photo-preview');
          if (!img) {
            img = document.createElement('img');
            img.className = 'modal-photo-preview';
            img.alt = 'Bill preview';
            img.style.marginTop = '8px';
            photoInput.insertAdjacentElement('afterend', img);
          }
          img.src = photoDataUrl;
        } catch {
          showToast('Could not process that image.');
        }
      };

      root.querySelector('#exp-save-btn').onclick = () => {
        const d = fromIsoDate(root.querySelector('#exp-date').value) || initialDate;
        const amtRaw = root.querySelector('#exp-amount').value.trim();
        const amt = amtRaw === '' ? 0 : Number(amtRaw);
        const note = root.querySelector('#exp-note').value.trim();
        if (!Number.isFinite(amt) || amt < 0) {
          showToast('Enter a valid amount.');
          return;
        }
        if (amt <= 0 && !photoDataUrl) {
          showToast('Enter an amount above 0 (or attach a bill photo).');
          return;
        }
        const ed = dateToEpochDay(d);
        if (existing) {
          const idx = store.expenses.findIndex((e) => e.id === existing.id);
          if (idx >= 0) {
            store.expenses[idx] = { ...store.expenses[idx], epochDay: ed, amount: amt, category: selectedCat, note, photoDataUrl };
          }
        } else {
          const maxId = store.expenses.reduce((m, e) => Math.max(m, Number(e.id) || 0), 0);
          store.expenses.unshift({
            id: Math.max(Date.now(), maxId + 1),
            epochDay: ed,
            amount: amt,
            category: selectedCat,
            note,
            photoDataUrl,
          });
        }
        saveState();
        closeModal();
        render();
        showToast(existing ? 'Expense updated.' : 'Expense saved.');
        if (rawPhotoFile) {
          // Optional note; photo stays local unless user uses Upload in Advisor.
          rawPhotoFile = null;
        }
      };

      if (existing) {
        root.querySelector('#exp-del-btn').onclick = () => {
          store.expenses = store.expenses.filter((e) => e.id !== existing.id);
          saveState();
          closeModal();
          render();
          showToast('Expense deleted.');
        };
      }

      root.querySelector('#exp-cancel-btn').onclick = closeModal;
    });
  };

  renderForm();
}

function openBudgetModal() {
  openModal(`
    <h2 class="modal-title">Monthly spending limit</h2>
    <p class="field-hint" style="margin:0 0 14px;">The most you want to spend in one month. SpendLeaf will show how much is left and a safe amount for each remaining day.</p>
    <div class="field">
      <label for="budget-input">Limit (${escapeHtml(store.currency)})</label>
      <input id="budget-input" class="input" type="text" inputmode="decimal" placeholder="e.g. 20000" value="${store.monthlyBudget > 0 ? store.monthlyBudget : ''}">
      <div id="budget-err" class="field-error" hidden></div>
    </div>
    <div class="action-row" style="margin-top:16px;justify-content:flex-end;">
      ${store.monthlyBudget > 0 ? `<button class="btn btn-text-danger" type="button" id="budget-remove">Remove limit</button>` : ''}
      <button class="btn btn-text" type="button" id="budget-cancel">Cancel</button>
      <button class="btn btn-primary" type="button" id="budget-save">Save</button>
    </div>
  `, (root) => {
    root.querySelector('#budget-cancel').onclick = closeModal;
    const rem = root.querySelector('#budget-remove');
    if (rem) {
      rem.onclick = () => {
        store.monthlyBudget = 0;
        saveState();
        closeModal();
        render();
      };
    }
    root.querySelector('#budget-save').onclick = () => {
      const val = parseBudgetInput(root.querySelector('#budget-input').value);
      const errEl = root.querySelector('#budget-err');
      if (val === null) {
        errEl.textContent = 'Enter an amount above 0 (up to 2 decimals)';
        errEl.hidden = false;
        return;
      }
      store.monthlyBudget = val;
      saveState();
      closeModal();
      render();
    };
  });
}

function openExportModal(startDate, endDate) {
  openModal(`
    <h2 class="modal-title">Export expenses</h2>
    <p class="field-hint" style="margin:0 0 14px;">${escapeHtml(formatUserDate(startDate))} – ${escapeHtml(formatUserDate(endDate))}</p>
    <div class="stack-sm">
      <button class="btn btn-primary btn-block" type="button" id="exp-csv">Export as CSV (text only)</button>
      <button class="btn btn-outlined btn-block" type="button" id="exp-pdf">Print / Save as PDF (includes bill photos)</button>
      <button class="btn btn-text btn-block" type="button" id="exp-close">Cancel</button>
    </div>
  `, (root) => {
    root.querySelector('#exp-csv').onclick = () => { exportCsv(startDate, endDate); closeModal(); };
    root.querySelector('#exp-pdf').onclick = () => { exportPrintablePdf(startDate, endDate); closeModal(); };
    root.querySelector('#exp-close').onclick = closeModal;
  });
}

function openFullPhoto(dataUrl) {
  const overlay = document.createElement('div');
  overlay.className = 'full-photo-overlay';
  overlay.innerHTML = `<img src="${dataUrl}" alt="Full bill photo"><button class="full-photo-close" type="button" aria-label="Close photo">×</button>`;
  overlay.onclick = (e) => {
    if (e.target === overlay || e.target.classList.contains('full-photo-close')) overlay.remove();
  };
  document.body.appendChild(overlay);
}

// ---------------------------------------------------------------- main render & event delegation
function render() {
  const root = document.getElementById('view-root');
  if (ui.tab === 'home') root.innerHTML = renderHome();
  else if (ui.tab === 'calendar') root.innerHTML = renderCalendar();
  else if (ui.tab === 'dashboard') root.innerHTML = renderDashboard();
  else if (ui.tab === 'advisor') root.innerHTML = renderAdvisor();
  else root.innerHTML = renderSettings();
}

async function handleAdvisorSend(question) {
  const q = String(question || '').trim().slice(0, MAX_QUESTION_CHARS);
  if (!q || ui.chatLoading) return;
  ui.chatMessages.push({ fromUser: true, text: q });
  ui.chatLoading = true;
  render();

  const result = await requestAiAdvice(q);
  ui.chatLoading = false;
  if (result.ok) {
    ui.chatMessages.push({ fromUser: false, text: result.text });
  } else {
    ui.chatMessages.push({
      fromUser: false,
      text: offlineAdvice(store.currency, result.status, result.categories),
      offline: true,
      isError: true,
      note: `AI unavailable: ${result.error} Offline estimate shown.`,
    });
  }
  render();
}

let pendingPhotoMode = 'local'; // 'local' | 'backend'

function bindEvents() {
  const billPhotoInput = document.getElementById('bill-photo-input');
  if (billPhotoInput) billPhotoInput.addEventListener('change', async () => {
  const file = billPhotoInput.files && billPhotoInput.files[0];
  billPhotoInput.value = '';
  if (!file) return;

  let compressed = null;
  try {
    compressed = await compressImageFile(file);
  } catch {
    showToast('Could not read that image.');
    return;
  }

  // Always save locally as a bill-photo expense with "Amount not added" (matches HomeScreen.kt)
  const maxId = store.expenses.reduce((m, e) => Math.max(m, Number(e.id) || 0), 0);
  store.expenses.unshift({
    id: Math.max(Date.now(), maxId + 1),
    epochDay: dateToEpochDay(todayLocal()),
    amount: 0,
    category: CATEGORIES[CATEGORIES.length - 1],
    note: '',
    photoDataUrl: compressed,
  });
  saveState();

  if (pendingPhotoMode === 'backend') {
    ui.uploadStatus = { type: 'info', text: `Uploading ${file.name} to ${RENDER_BACKEND_URL}${IMAGE_UPLOAD_ENDPOINT}...` };
    render();
    const res = await uploadBillImageToBackend(file);
    if (res.ok) {
      ui.uploadStatus = { type: 'ok', text: `Uploaded ${file.name} successfully.` };
    } else {
      ui.uploadStatus = { type: 'error', text: res.error };
    }
  } else {
    showToast('Bill photo saved locally.');
  }
  render();
  });

  const restoreInput = document.getElementById('restore-file-input');
  if (restoreInput) restoreInput.addEventListener('change', () => {
  const file = restoreInput.files && restoreInput.files[0];
  restoreInput.value = '';
  if (!file) return;
  const reader = new FileReader();
  reader.onload = () => {
    try {
      const data = JSON.parse(String(reader.result));
      const arr = Array.isArray(data.expenses) ? data.expenses : [];
      const existingIds = new Set(store.expenses.map((e) => e.id));
      let added = 0;
      for (const e of arr) {
        if (typeof e.epochDay !== 'number' || typeof e.amount !== 'number') continue;
        const id = Number(e.id) || Date.now() + added;
        if (existingIds.has(id)) continue;
        existingIds.add(id);
        store.expenses.push({
          id,
          epochDay: e.epochDay,
          amount: e.amount,
          category: CATEGORIES.includes(e.category) ? e.category : 'Other',
          note: String(e.note || ''),
          photoDataUrl: null,
        });
        added += 1;
      }
      if (CURRENCIES.includes(data.currency)) store.currency = data.currency;
      if (typeof data.themeMode === 'number') store.themeMode = data.themeMode;
      saveState();
      applyTheme();
      render();
      showToast(`Restored ${added} expenses from backup.`);
    } catch {
      showToast('Selected file is not a valid SpendLeaf backup.');
    }
  };
  reader.readAsText(file);
  });

  // Navigation clicks
  document.querySelectorAll('[data-tab]').forEach((btn) => {
    btn.addEventListener('click', () => setTab(btn.dataset.tab));
  });
  const sidebarAddBtn = document.getElementById('sidebar-add-btn');
  if (sidebarAddBtn) sidebarAddBtn.addEventListener('click', () => {
    openExpenseModal(ui.tab === 'calendar' ? ui.selectedEpochDay : dateToEpochDay(todayLocal()));
  });
  const fabAdd = document.getElementById('fab-add');
  if (fabAdd) fabAdd.addEventListener('click', () => {
    openExpenseModal(ui.tab === 'calendar' ? ui.selectedEpochDay : dateToEpochDay(todayLocal()));
  });

  // View-root event delegation
  const viewRoot = document.getElementById('view-root');
  if (!viewRoot) return;
  viewRoot.addEventListener('click', (ev) => {
  const viewPhoto = ev.target.closest('[data-view-photo]');
  if (viewPhoto) {
    ev.stopPropagation();
    const exp = store.expenses.find((e) => String(e.id) === viewPhoto.dataset.viewPhoto);
    if (exp && exp.photoDataUrl) openFullPhoto(exp.photoDataUrl);
    return;
  }

  const editEl = ev.target.closest('[data-edit-id]');
  if (editEl) {
    const exp = store.expenses.find((e) => String(e.id) === editEl.dataset.editId);
    if (exp) openExpenseModal(exp.epochDay, exp);
    return;
  }

  const delEl = ev.target.closest('[data-delete-id]');
  if (delEl) {
    const id = delEl.dataset.deleteId;
    store.expenses = store.expenses.filter((e) => String(e.id) !== id);
    saveState();
    render();
    showToast('Expense deleted.');
    return;
  }

  const selectDay = ev.target.closest('[data-select-day]');
  if (selectDay) {
    ui.selectedEpochDay = Number(selectDay.dataset.selectDay);
    ui.calManualDate = formatUserDate(ui.selectedEpochDay);
    ui.calManualError = '';
    render();
    return;
  }

  const dashPeriod = ev.target.closest('[data-dash-period]');
  if (dashPeriod) {
    ui.dashPeriod = dashPeriod.dataset.dashPeriod;
    ui.selectedBarIdx = -1;
    render();
    return;
  }

  const barCol = ev.target.closest('[data-bar-idx]');
  if (barCol) {
    ui.selectedBarIdx = Number(barCol.dataset.barIdx);
    render();
    return;
  }

  const monthPt = ev.target.closest('[data-month-idx]');
  if (monthPt) {
    ui.selectedMonthIdx = Number(monthPt.dataset.monthIdx);
    render();
    return;
  }

  const sug = ev.target.closest('[data-suggestion]');
  if (sug) {
    handleAdvisorSend(sug.dataset.suggestion);
    return;
  }

  const themeBtn = ev.target.closest('[data-set-theme]');
  if (themeBtn) {
    store.themeMode = Number(themeBtn.dataset.setTheme);
    saveState();
    applyTheme();
    render();
    return;
  }

  const curBtn = ev.target.closest('[data-set-currency]');
  if (curBtn) {
    store.currency = curBtn.dataset.setCurrency;
    saveState();
    render();
    return;
  }

  const docBtn = ev.target.closest('[data-open-doc]');
  if (docBtn) {
    ui.settingsDoc = docBtn.dataset.openDoc;
    render();
    return;
  }

  const actionEl = ev.target.closest('[data-action]');
  if (!actionEl) return;
  const action = actionEl.dataset.action;

  if (action === 'add-expense') openExpenseModal(dateToEpochDay(todayLocal()));
  else if (action === 'cal-add-day') openExpenseModal(ui.selectedEpochDay);
  else if (action === 'open-calendar') setTab('calendar');
  else if (action === 'open-dashboard') setTab('dashboard');
  else if (action === 'open-advisor') setTab('advisor');
  else if (action === 'edit-budget') openBudgetModal();
  else if (action === 'allow-ai') {
    store.aiConsent = true;
    saveState();
    wakeUpBackend();
    render();
  } else if (action === 'add-bill-photo') {
    pendingPhotoMode = 'local';
    billPhotoInput.click();
  } else if (action === 'upload-bill-backend') {
    pendingPhotoMode = 'backend';
    billPhotoInput.click();
  } else if (action === 'save-backup') saveJsonBackup();
  else if (action === 'restore-backup') restoreInput.click();
  else if (action === 'close-doc') { ui.settingsDoc = null; render(); }
  else if (action === 'confirm-delete-all') {
    openModal(`
      <h2 class="modal-title">Delete all data?</h2>
      <p class="field-hint" style="margin:0 0 16px;">All saved expenses and bill photos in this browser will be permanently removed. This cannot be undone.</p>
      <div class="action-row" style="justify-content:flex-end;">
        <button class="btn btn-text" type="button" id="del-cancel">Cancel</button>
        <button class="btn btn-danger-outlined" type="button" id="del-confirm">Delete</button>
      </div>
    `, (root) => {
      root.querySelector('#del-cancel').onclick = closeModal;
      root.querySelector('#del-confirm').onclick = () => {
        store.expenses = [];
        saveState();
        closeModal();
        render();
        showToast('All data deleted.');
      };
    });
  } else if (action === 'export-month') {
    const t = todayLocal();
    openExportModal(new Date(t.getFullYear(), t.getMonth(), 1), new Date(t.getFullYear(), t.getMonth() + 1, 0));
  } else if (action === 'export-calendar') {
    const rv = validateDateRange(ui.calRangeFrom, ui.calRangeTo);
    const s = ui.calRangeEnabled && rv.isValid ? rv.from : new Date(ui.calYear, ui.calMonth, 1);
    const e = ui.calRangeEnabled && rv.isValid ? rv.to : new Date(ui.calYear, ui.calMonth + 1, 0);
    openExportModal(s, e);
  } else if (action === 'export-dash') {
    const anchor = epochDayToDate(ui.dashAnchorEpoch);
    const cv = validateDateRange(ui.dashCustomFrom, ui.dashCustomTo);
    const [s, e] = ui.dashPeriod === 'CUSTOM'
      ? (cv.isValid ? [cv.from, cv.to] : [todayLocal(), todayLocal()])
      : periodBoundsFor(ui.dashPeriod, anchor);
    openExportModal(s, e);
  } else if (action === 'cal-today') {
    const t = todayLocal();
    ui.selectedEpochDay = dateToEpochDay(t);
    ui.calYear = t.getFullYear();
    ui.calMonth = t.getMonth();
    ui.calManualDate = formatUserDate(t);
    ui.calManualError = '';
    render();
  } else if (action === 'cal-prev') {
    const d = new Date(ui.calYear, ui.calMonth - 1, 1);
    ui.calYear = d.getFullYear();
    ui.calMonth = d.getMonth();
    render();
  } else if (action === 'cal-next') {
    const d = new Date(ui.calYear, ui.calMonth + 1, 1);
    ui.calYear = d.getFullYear();
    ui.calMonth = d.getMonth();
    render();
  } else if (action === 'cal-jump') {
    const val = document.getElementById('cal-jump-input').value;
    ui.calManualDate = val;
    const parsed = parseUserDate(val);
    if (!parsed) {
      ui.calManualError = 'Invalid date (dd/MM/yyyy)';
    } else {
      ui.calManualError = '';
      ui.selectedEpochDay = dateToEpochDay(parsed);
      ui.calYear = parsed.getFullYear();
      ui.calMonth = parsed.getMonth();
    }
    render();
  } else if (action === 'dash-prev' || action === 'dash-next') {
    const delta = action === 'dash-next' ? 1 : -1;
    const a = epochDayToDate(ui.dashAnchorEpoch);
    let next = a;
    if (ui.dashPeriod === 'TODAY') next = new Date(a.getFullYear(), a.getMonth(), a.getDate() + delta);
    else if (ui.dashPeriod === 'THIS_WEEK') next = new Date(a.getFullYear(), a.getMonth(), a.getDate() + delta * 7);
    else if (ui.dashPeriod === 'THIS_MONTH') next = new Date(a.getFullYear(), a.getMonth() + delta, 1);
    ui.dashAnchorEpoch = dateToEpochDay(next);
    ui.selectedBarIdx = -1;
    render();
  }
});

viewRoot.addEventListener('change', (ev) => {
  if (ev.target.id === 'cal-range-toggle') {
    ui.calRangeEnabled = ev.target.checked;
    render();
  } else if (ev.target.id === 'cal-from-input') {
    ui.calRangeFrom = ev.target.value;
    render();
  } else if (ev.target.id === 'cal-to-input') {
    ui.calRangeTo = ev.target.value;
    render();
  } else if (ev.target.id === 'dash-from-input') {
    ui.dashCustomFrom = ev.target.value;
    render();
  } else if (ev.target.id === 'dash-to-input') {
    ui.dashCustomTo = ev.target.value;
    render();
  } else if (ev.target.id === 'toggle-ai-consent') {
    store.aiConsent = ev.target.checked;
    saveState();
    if (store.aiConsent) wakeUpBackend();
    render();
  } else if (ev.target.id === 'toggle-bill-camera') {
    store.billCameraEnabled = ev.target.checked;
    saveState();
    render();
  }
});

viewRoot.addEventListener('submit', (ev) => {
  if (ev.target.id === 'advisor-form') {
    ev.preventDefault();
    const input = document.getElementById('advisor-input');
    if (!input) return;
    const q = input.value;
    input.value = '';
    handleAdvisorSend(q);
  }
});
}

// Boot safely once DOM is ready; keep #app-fallback visible if startup throws.
function startApp() {
  try {
    applyTheme();
    bindEvents();
    render();
    const fallback = document.getElementById('app-fallback');
    if (fallback) fallback.hidden = true;
  } catch (err) {
    console.error('SpendLeaf failed to start:', err);
  }
}

if (document.readyState === 'loading') {
  document.addEventListener('DOMContentLoaded', startApp);
} else {
  startApp();
}
