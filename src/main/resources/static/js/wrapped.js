document.addEventListener('DOMContentLoaded', () => {
    const utils = window.SteamWidget || {};
    const resolveSteamIdInput = utils.resolveSteamIdInput || (async (value) => value?.trim() || null);
    const persistSteamIdInQuery = utils.persistSteamIdInQuery || (() => {});
    const syncNavLinks = utils.syncNavLinks || (() => {});
    const bootstrapSteamId = utils.bootstrapSteamId || (() => null);

    const form = document.getElementById('wrappedForm');
    const steamIdInput = document.getElementById('steamId');
    const themeSelect = document.getElementById('themeSelect');
    const wrappedMessage = document.getElementById('wrappedMessage');
    const wrappedSection = document.getElementById('wrappedSection');
    const activateTrackingCard = document.getElementById('activateTrackingCard');
    const startScreen = document.getElementById('wrappedStartScreen');
    const startBtn = document.getElementById('wrappedStartBtn');
    const startTitle = document.getElementById('wrappedStartTitle');
    const startAvatar = document.getElementById('wrappedStartAvatar');
    const scaler = document.getElementById('wrappedScaler');
    const stage = document.getElementById('wrappedStage');
    const slideContent = document.getElementById('wrappedSlideContent');
    const slideContentExit = document.getElementById('wrappedSlideContentExit');
    const ambient = document.getElementById('wrappedAmbient');
    const progressRow = document.getElementById('wrappedProgressRow');
    const tapPrev = document.getElementById('wrappedTapPrev');
    const tapNext = document.getElementById('wrappedTapNext');
    const restartBtn = document.getElementById('wrappedRestartBtn');
    const downloadBtn = document.getElementById('wrappedDownloadBtn');
    const shareBtn = document.getElementById('wrappedShareBtn');
    const fullscreenBtn = document.getElementById('wrappedFullscreenBtn');
    const controlsBar = document.getElementById('wrappedControlsBar');

    const periodModeInputs = document.querySelectorAll('input[name="periodMode"]');
    const periodYearInput = document.getElementById('periodYear');
    const periodMonthInput = document.getElementById('periodMonth');
    const periodWeekInput = document.getElementById('periodWeek');
    const periodFields = {
        year: document.querySelector('[data-period-field="year"]'),
        month: document.querySelector('[data-period-field="month"]'),
        week: document.querySelector('[data-period-field="week"]')
    };

    const STAGE_WIDTH = 1080;
    const STAGE_HEIGHT = 1920;
    const SLIDE_DURATION_MS = 6000;

    let themeColorsById = {};
    let currentPeriod = null;
    let slides = [];
    let currentIndex = 0;
    let rafId = null;
    let slideStart = 0;
    let elapsedBeforePause = 0;
    let storyActive = false;
    let pressState = null;
    let isFullscreenActive = false;

    // ── Helpers ──────────────────────────────────────────────────────────────

    const escapeHtml = (value) => String(value ?? '').replace(/[&<>"']/g, (ch) => ({
        '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    })[ch]);

    const fmtDate = (val) => {
        if (!val) return null;
        if (Array.isArray(val) && val.length >= 3) {
            const [y, mo, d] = val;
            return `${y}-${String(mo).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
        }
        return String(val).substring(0, 10);
    };

    const fmtDateRange = (start, end) => {
        const s = fmtDate(start);
        const e = fmtDate(end);
        if (!s && !e) return '';
        if (s === e || !e) return s || '';
        return `${s} → ${e}`;
    };

    const fmtDuration = (hours, minutes) => {
        const h = Number(hours) || 0;
        const m = Number(minutes) || 0;
        if (h === 0 && m === 0) return '0m';
        return h > 0 ? `${h}h ${m}m` : `${m}m`;
    };

    const minutesToHM = (totalMinutes) => ({
        hours: Math.floor(totalMinutes / 60),
        minutes: Math.round(totalMinutes % 60)
    });

    const fmtMinutes = (totalMinutes) => {
        const { hours, minutes } = minutesToHM(totalMinutes);
        return fmtDuration(hours, minutes);
    };

    // ── Period (year / month / week) helpers ────────────────────────────────

    const pad2 = (n) => String(n).padStart(2, '0');
    const toIsoDate = (date) => `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
    const parseIsoDate = (iso) => {
        const [y, m, d] = iso.split('-').map(Number);
        return new Date(y, m - 1, d);
    };
    const fmtShort = (date) => date.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
    const isLeapYear = (y) => (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0;

    const mostRecentMonday = (date) => {
        const d = new Date(date);
        const day = d.getDay(); // 0 = Sunday .. 6 = Saturday
        const diff = day === 0 ? -6 : 1 - day;
        d.setDate(d.getDate() + diff);
        return d;
    };

    const getPeriodMode = () => document.querySelector('input[name="periodMode"]:checked')?.value || 'year';

    const updatePeriodFieldVisibility = () => {
        const mode = getPeriodMode();
        Object.entries(periodFields).forEach(([key, el]) => {
            if (el) el.classList.toggle('hidden', key !== mode);
        });
    };

    // Builds the {startDate, endDate, label, noun, periodDays, includesToday} descriptor for
    // whichever period is currently selected in the form. Returns null if the value is incomplete.
    const getPeriodRange = (mode) => {
        const today = new Date();
        today.setHours(0, 0, 0, 0);

        if (mode === 'month') {
            const raw = periodMonthInput.value;
            if (!raw) return null;
            const [y, m] = raw.split('-').map(Number);
            if (!y || !m) return null;
            const start = new Date(y, m - 1, 1);
            const end = new Date(y, m, 0);
            return {
                startDate: toIsoDate(start),
                endDate: toIsoDate(end),
                label: start.toLocaleDateString('en-US', { month: 'long', year: 'numeric' }),
                noun: 'month',
                periodDays: end.getDate(),
                includesToday: today >= start && today <= end
            };
        }

        if (mode === 'week') {
            const raw = periodWeekInput.value;
            if (!raw) return null;
            const anchor = mostRecentMonday(parseIsoDate(raw));
            const end = new Date(anchor);
            end.setDate(end.getDate() + 6);
            return {
                startDate: toIsoDate(anchor),
                endDate: toIsoDate(end),
                label: `${fmtShort(anchor)} – ${fmtShort(end)}, ${end.getFullYear()}`,
                noun: 'week',
                periodDays: 7,
                includesToday: today >= anchor && today <= end
            };
        }

        // year
        const y = Number(periodYearInput.value) || today.getFullYear();
        const start = new Date(y, 0, 1);
        const end = new Date(y, 11, 31);
        return {
            startDate: toIsoDate(start),
            endDate: toIsoDate(end),
            label: String(y),
            noun: 'year',
            periodDays: isLeapYear(y) ? 366 : 365,
            includesToday: today >= start && today <= end
        };
    };

    // The immediately-preceding period of the same length/kind (previous year, previous
    // calendar month, or the 7 days before this week), used to power "vs last {noun}" trend
    // chips. Derived purely from the current period's startDate so it never depends on form state.
    const getPreviousPeriodRange = (period, mode) => {
        const start = parseIsoDate(period.startDate);

        if (mode === 'month') {
            const prevEnd = new Date(start);
            prevEnd.setDate(0); // "day 0" rolls back to the last day of the previous month
            const prevStart = new Date(prevEnd.getFullYear(), prevEnd.getMonth(), 1);
            return {
                startDate: toIsoDate(prevStart),
                endDate: toIsoDate(prevEnd),
                label: prevStart.toLocaleDateString('en-US', { month: 'long', year: 'numeric' })
            };
        }

        if (mode === 'week') {
            const prevStart = new Date(start);
            prevStart.setDate(prevStart.getDate() - 7);
            const prevEnd = new Date(prevStart);
            prevEnd.setDate(prevEnd.getDate() + 6);
            return {
                startDate: toIsoDate(prevStart),
                endDate: toIsoDate(prevEnd),
                label: `${fmtShort(prevStart)} – ${fmtShort(prevEnd)}, ${prevEnd.getFullYear()}`
            };
        }

        // year
        const prevYear = start.getFullYear() - 1;
        const prevStart = new Date(prevYear, 0, 1);
        const prevEnd = new Date(prevYear, 11, 31);
        return { startDate: toIsoDate(prevStart), endDate: toIsoDate(prevEnd), label: String(prevYear) };
    };

    const initPeriodDefaults = () => {
        const today = new Date();
        periodYearInput.value = String(today.getFullYear());
        periodMonthInput.value = `${today.getFullYear()}-${pad2(today.getMonth() + 1)}`;
        periodWeekInput.value = toIsoDate(mostRecentMonday(today));

        // ?year=YYYY (used by the year-end banner) preselects a full-year Wrapped.
        const requestedYear = Number(new URLSearchParams(window.location.search).get('year'));
        if (Number.isInteger(requestedYear) && requestedYear >= 2003 && requestedYear <= today.getFullYear()) {
            periodYearInput.value = String(requestedYear);
            const yearRadio = document.querySelector('input[name="periodMode"][value="year"]');
            if (yearRadio) yearRadio.checked = true;
        }
        updatePeriodFieldVisibility();
    };

    periodModeInputs.forEach((input) => input.addEventListener('change', updatePeriodFieldVisibility));

    // Aggregates raw /api/tracking/profile-date rows (one row per game per day) into the handful
    // of stats the slides need, scoped to whatever date range was requested.
    const aggregatePeriod = (rows) => {
        const minutesByDate = new Map();
        const minutesByGame = new Map();
        let totalMinutes = 0;

        rows.forEach((row) => {
            const dateStr = fmtDate(row.id?.date);
            const minutes = (Number(row.playtimeHours) || 0) * 60 + (Number(row.playtimeMinutes) || 0);
            if (!dateStr || minutes <= 0) return;
            minutesByDate.set(dateStr, (minutesByDate.get(dateStr) || 0) + minutes);
            const game = (row.gamename ?? row.name ?? '').trim();
            if (game) {
                minutesByGame.set(game, (minutesByGame.get(game) || 0) + minutes);
            }
            totalMinutes += minutes;
        });

        if (totalMinutes <= 0) return null;

        let topGameName = null;
        let topGameMinutes = 0;
        minutesByGame.forEach((minutes, name) => {
            if (minutes > topGameMinutes) { topGameMinutes = minutes; topGameName = name; }
        });

        let peakDate = null;
        let peakMinutes = 0;
        minutesByDate.forEach((minutes, date) => {
            if (minutes > peakMinutes) { peakMinutes = minutes; peakDate = date; }
        });

        const activeDates = Array.from(minutesByDate.keys()).sort();
        let longestDays = 0;
        let longestStart = null;
        let longestEnd = null;
        let runDays = 0;
        let runStart = null;
        let prevDate = null;
        activeDates.forEach((dateStr) => {
            const current = parseIsoDate(dateStr);
            if (prevDate && (current - prevDate) === 86400000) {
                runDays += 1;
            } else {
                runDays = 1;
                runStart = dateStr;
            }
            if (runDays > longestDays) {
                longestDays = runDays;
                longestStart = runStart;
                longestEnd = dateStr;
            }
            prevDate = current;
        });

        return {
            totalMinutes,
            topGame: topGameName ? { name: topGameName, minutes: topGameMinutes } : null,
            uniqueGames: minutesByGame.size,
            peakDay: peakDate ? { date: peakDate, minutes: peakMinutes } : null,
            longestStreak: longestDays ? { days: longestDays, start: longestStart, end: longestEnd } : null,
            activeDays: minutesByDate.size
        };
    };

    // mode: 'up' counts up from 0 (total playtime, showing up, dedication — numbers you earned
    // steadily over the period). 'random' flickers through random digits before landing on the
    // real value, like a slot-machine reveal (game rotation, peak day — the "which number did
    // you get" stats). Animated client-side by animateCounters() once the slide is in the DOM.
    const bigNumberBlock = (value, unit, mode) => {
        const target = Number(value);
        const animated = mode && Number.isFinite(target);
        return `
        <div class="wrapped-big-number"${animated ? ` data-count="${mode}" data-count-target="${target}"` : ''}>${animated ? '0' : escapeHtml(value)}</div>
        <div class="wrapped-eyebrow" style="margin-top:-18px;">${escapeHtml(unit)}</div>`;
    };

    // A small "vs last {noun}" pill comparing a numeric stat (minutes, a game count, a day count,
    // ...) against the same stat from the immediately-preceding period. `previous` is null when
    // there's no data for that prior period at all (e.g. the very first tracked month).
    const trendChip = (current, previous, noun) => {
        if (previous === null || previous === undefined) {
            return `<div class="wrapped-trend-chip"><span class="material-symbols-outlined">new_releases</span><span>First time tracking this ${escapeHtml(noun)}</span></div>`;
        }
        if (previous === 0) {
            if (current === 0) return '';
            return `<div class="wrapped-trend-chip wrapped-trend-up"><span class="material-symbols-outlined">trending_up</span><span>Up from zero last ${escapeHtml(noun)}</span></div>`;
        }
        const pct = Math.round(((current - previous) / previous) * 100);
        if (pct === 0) {
            return `<div class="wrapped-trend-chip"><span class="material-symbols-outlined">trending_flat</span><span>Same as last ${escapeHtml(noun)}</span></div>`;
        }
        const up = pct > 0;
        const icon = up ? 'trending_up' : 'trending_down';
        const cls = up ? 'wrapped-trend-up' : 'wrapped-trend-down';
        return `<div class="wrapped-trend-chip ${cls}"><span class="material-symbols-outlined">${icon}</span><span>${up ? '+' : ''}${pct}% vs last ${escapeHtml(noun)}</span></div>`;
    };

    const footerBrand = () => `
        <div class="wrapped-footer-brand">
            <span class="brand-name">steam-widget</span>
            <span class="brand-url">steam-widget.com</span>
        </div>`;

    // Ambient blob glow is rendered once per generated Wrapped (into the non-sliding
    // #wrappedAmbient layer) rather than per slide — it used to be redeclared inside each
    // slide and clipped at that slide's own edge, cutting off hard right at the transition seam.
    const renderAmbientBlobs = () => {
        ambient.innerHTML = `
            <div class="wrapped-blob" style="width:620px;height:620px;top:-220px;left:-180px;"></div>
            <div class="wrapped-blob" style="width:520px;height:520px;bottom:-180px;right:-160px;"></div>`;
    };

    const applyTheme = (themeId) => {
        const theme = themeColorsById[themeId] || themeColorsById.CARD || {
            backgroundStart: '#1f1d1b', backgroundEnd: '#322e28', accent: '#e07d26', text: '#e8e2d3', muted: '#a69c89'
        };
        // Set on the scaler (not slideContent) so the custom properties inherit down to both
        // slideContent and the scaler's own background — the sliver the slide-transition
        // reveals mid-slide then matches the slide's gradient instead of flashing black.
        scaler.style.setProperty('--w-bg-start', theme.backgroundStart);
        scaler.style.setProperty('--w-bg-end', theme.backgroundEnd);
        scaler.style.setProperty('--w-accent', theme.accent);
        scaler.style.setProperty('--w-text', theme.text);
        scaler.style.setProperty('--w-muted', theme.muted);
    };

    // ── Theme picker ─────────────────────────────────────────────────────────

    const loadThemes = async () => {
        try {
            const res = await fetch('/api/widget/themes');
            if (!res.ok) throw new Error(String(res.status));
            const themes = await res.json();
            if (!Array.isArray(themes) || !themes.length) return;
            themeColorsById = Object.fromEntries(themes.map((t) => [t.id, t]));
            themeSelect.innerHTML = themes.map((t) => `<option value="${escapeHtml(t.id)}">${escapeHtml(t.label)}</option>`).join('');
            // Default to the style matching the current site theme (card/dark/light ->
            // Card/Midnight/Light) rather than whichever option happens to land first.
            const siteTheme = document.documentElement.getAttribute('data-theme') || 'default';
            const mappedStyle = (window.SteamWidget?.getWidgetStyleForSiteTheme || (() => 'CARD'))(siteTheme);
            if (themes.some((t) => t.id === mappedStyle)) {
                themeSelect.value = mappedStyle;
            }
        } catch (e) {
            console.warn('Failed to load themes, using default.', e);
        }
    };

    // ── Slide builders ───────────────────────────────────────────────────────
    // All builders take the period descriptor from getPeriodRange() (start/end/label/noun) plus
    // the aggregated periodStats for that window, so the same slides work for a year, a month or
    // a week alike. `alltime` (from /api/tracking/insights/playtime, optional) only powers the
    // "% of all-time" context line.

    const buildCoverSlide = (profile, period) => {
        const name = profile?.name ? escapeHtml(profile.name) : 'Your';
        const avatar = profile?.avatarUrl
            ? `<img class="wrapped-avatar" src="${escapeHtml(profile.avatarUrl)}" crossorigin="anonymous" alt="">`
            : `<div class="wrapped-icon-badge"><span class="material-symbols-outlined">person</span></div>`;
        return `
            <div class="wrapped-slide-inner">
                ${avatar}
                <span class="wrapped-eyebrow">Steam Wrapped</span>
                <h2 class="wrapped-headline">${name}'s ${escapeHtml(period.noun)}<br>in gaming</h2>
                <p class="wrapped-caption">${escapeHtml(period.label)} — let's relive the hours, the streaks, and the game that owned it.</p>
            </div>
            ${footerBrand()}`;
    };

    const buildTrackingSinceSlide = (trackedSinceDate) => {
        const days = Math.max(0, Math.round((Date.now() - trackedSinceDate.getTime()) / 86400000));
        const dateLabel = trackedSinceDate.toLocaleDateString('en-US', { month: 'long', day: 'numeric', year: 'numeric' });
        return `
            <div class="wrapped-slide-inner">
                <span class="wrapped-icon-badge"><span class="material-symbols-outlined">calendar_month</span></span>
                <span class="wrapped-eyebrow">Tracking since</span>
                <h2 class="wrapped-headline" data-type-text="${escapeHtml(dateLabel)}"></h2>
                <p class="wrapped-caption">${days.toLocaleString()} day${days === 1 ? '' : 's'} of history — that's how far back this Wrapped can see.</p>
            </div>
            ${footerBrand()}`;
    };

    const buildTotalPlaytimeSlide = (periodStats, period, alltime, previousStats) => {
        const { hours, minutes } = minutesToHM(periodStats.totalMinutes);
        let subcaption = '';
        const alltimeMinutesTotal = alltime ? (Number(alltime.alltimeHours) || 0) * 60 + (Number(alltime.alltimeMinutes) || 0) : 0;
        if (alltimeMinutesTotal > periodStats.totalMinutes) {
            const pct = Math.max(1, Math.min(100, Math.round((periodStats.totalMinutes / alltimeMinutesTotal) * 100)));
            subcaption = `That's ${pct}% of your all-time ${fmtDuration(alltime.alltimeHours, alltime.alltimeMinutes)} on record.`;
        }
        return `
            <div class="wrapped-slide-inner">
                <span class="wrapped-icon-badge"><span class="material-symbols-outlined">timer</span></span>
                <span class="wrapped-eyebrow">Total playtime · ${escapeHtml(period.label)}</span>
                ${bigNumberBlock(hours, 'HOURS', 'up')}
                <p class="wrapped-caption">That's ${fmtDuration(hours, minutes)} across your library this ${escapeHtml(period.noun)}.</p>
                ${subcaption ? `<p class="wrapped-subcaption">${subcaption}</p>` : ''}
                ${trendChip(periodStats.totalMinutes, previousStats ? previousStats.totalMinutes : null, period.noun)}
            </div>
            ${footerBrand()}`;
    };

    const buildTopGameSlide = (periodStats, period) => {
        const duration = fmtMinutes(periodStats.topGame.minutes);
        return `
            <div class="wrapped-slide-inner">
                <span class="wrapped-icon-badge"><span class="material-symbols-outlined">emoji_events</span></span>
                <span class="wrapped-eyebrow">Most played game</span>
                <h2 class="wrapped-headline" data-type-text="${escapeHtml(periodStats.topGame.name)}"></h2>
                <p class="wrapped-caption">${duration} this ${escapeHtml(period.noun)} — your undisputed #1.</p>
            </div>
            ${footerBrand()}`;
    };

    const buildVarietySlide = (periodStats, period, previousStats) => {
        const count = periodStats.uniqueGames;
        return `
            <div class="wrapped-slide-inner">
                <span class="wrapped-icon-badge"><span class="material-symbols-outlined">sports_esports</span></span>
                <span class="wrapped-eyebrow">Game rotation</span>
                ${bigNumberBlock(count, count === 1 ? 'GAME' : 'GAMES', 'random')}
                <p class="wrapped-caption">different games kept you busy ${period.noun === 'week' ? 'this week' : `in ${escapeHtml(period.label)}`}.</p>
                ${trendChip(count, previousStats ? previousStats.uniqueGames : null, period.noun)}
            </div>
            ${footerBrand()}`;
    };

    const buildActiveDaysSlide = (periodStats, period, previousStats) => {
        const days = periodStats.activeDays;
        return `
            <div class="wrapped-slide-inner">
                <span class="wrapped-icon-badge"><span class="material-symbols-outlined">event_available</span></span>
                <span class="wrapped-eyebrow">Showing up</span>
                ${bigNumberBlock(days, days === 1 ? 'DAY ACTIVE' : 'DAYS ACTIVE', 'up')}
                <p class="wrapped-caption">out of ${period.periodDays} days in ${escapeHtml(period.label)} — that's ${Math.round((days / period.periodDays) * 100)}% of the ${escapeHtml(period.noun)}.</p>
                ${trendChip(days, previousStats ? previousStats.activeDays : null, period.noun)}
            </div>
            ${footerBrand()}`;
    };

    const buildStreakSlide = (periodStats, period, currentStreakDays) => {
        const { days, start, end } = periodStats.longestStreak;
        const range = fmtDateRange(start, end);
        const subcaption = period.includesToday && currentStreakDays > 0
            ? `You're currently on a ${currentStreakDays} day streak — keep it going.`
            : '';
        return `
            <div class="wrapped-slide-inner">
                <span class="wrapped-icon-badge"><span class="material-symbols-outlined">local_fire_department</span></span>
                <span class="wrapped-eyebrow">Dedication</span>
                ${bigNumberBlock(days, 'DAY STREAK', 'up')}
                <p class="wrapped-caption">Your longest run in ${escapeHtml(period.label)}${range ? ` · ${range}` : ''}.</p>
                ${subcaption ? `<p class="wrapped-subcaption">${subcaption}</p>` : ''}
            </div>
            ${footerBrand()}`;
    };

    const buildPeakDaySlide = (periodStats, period) => {
        const { hours, minutes } = minutesToHM(periodStats.peakDay.minutes);
        const value = hours > 0 ? hours : minutes;
        const unit = hours > 0 ? 'HOURS' : 'MINUTES';
        return `
            <div class="wrapped-slide-inner">
                <span class="wrapped-icon-badge"><span class="material-symbols-outlined">star</span></span>
                <span class="wrapped-eyebrow">Peak day</span>
                ${bigNumberBlock(value, unit, 'random')}
                <p class="wrapped-caption">played in a single day on ${periodStats.peakDay.date} — your most intense session of ${escapeHtml(period.label)}.</p>
            </div>
            ${footerBrand()}`;
    };

    const buildRecapSlide = (periodStats, period) => {
        const items = [];
        if (periodStats.topGame) {
            items.push({ icon: 'emoji_events', label: 'Top game', value: periodStats.topGame.name });
        }
        items.push({ icon: 'timer', label: 'Total playtime', value: fmtMinutes(periodStats.totalMinutes) });
        items.push({ icon: 'sports_esports', label: 'Games played', value: `${periodStats.uniqueGames}` });
        if (periodStats.longestStreak) {
            items.push({ icon: 'local_fire_department', label: 'Longest streak', value: `${periodStats.longestStreak.days} days` });
        }
        const grid = items.map((item) => `
            <div class="wrapped-recap-item">
                <span class="material-symbols-outlined">${item.icon}</span>
                <span class="recap-label">${escapeHtml(item.label)}</span>
                <span class="recap-value">${escapeHtml(item.value)}</span>
            </div>`).join('');
        return `
            <div class="wrapped-slide-inner" style="gap:28px;">
                <span class="wrapped-eyebrow">${escapeHtml(period.label)} Recap</span>
                <h2 class="wrapped-headline" style="font-size:72px;">That's a wrap!</h2>
                <div class="wrapped-recap-grid">${grid}</div>
            </div>
            ${footerBrand()}`;
    };

    // ── Data fetching ────────────────────────────────────────────────────────

    const fetchJsonOrNull = async (url) => {
        try {
            const res = await fetch(url);
            if (!res.ok) {
                await window.SteamWidgetAccount?.noticeIfRestricted(res);
                return null;
            }
            return await res.json();
        } catch (e) {
            return null;
        }
    };

    // Finds the first day tracking data exists for, across the whole profile (not just the
    // selected period). A month-level scan over the full history keeps the payload small; once
    // the earliest month is known, a single narrow day-level fetch pins down the exact date.
    const getEarliestTrackedDate = async (steamId) => {
        const months = await fetchJsonOrNull(`/api/tracking/profile-month?steamid=${encodeURIComponent(steamId)}`);
        if (!Array.isArray(months) || !months.length) return null;

        let minYear = null;
        let minMonth = null;
        months.forEach((m) => {
            const y = Number(m.id?.year);
            const mo = Number(m.id?.month);
            if (!Number.isFinite(y) || !Number.isFinite(mo)) return;
            if (minYear === null || y < minYear || (y === minYear && mo < minMonth)) {
                minYear = y;
                minMonth = mo;
            }
        });
        if (minYear === null) return null;

        const monthStart = `${minYear}-${pad2(minMonth)}-01`;
        const lastDay = new Date(minYear, minMonth, 0).getDate();
        const monthEnd = `${minYear}-${pad2(minMonth)}-${pad2(lastDay)}`;
        const dateParams = new URLSearchParams({ steamid: steamId, startDate: monthStart, endDate: monthEnd });
        const days = await fetchJsonOrNull(`/api/tracking/profile-date?${dateParams}`);
        const earliestIso = Array.isArray(days) && days.length
            ? days.map((d) => d.id?.date).filter(Boolean).sort()[0]
            : null;
        return parseIsoDate(earliestIso || monthStart);
    };

    const buildSlides = ({ periodStats, period, profile, alltime, currentStreakDays, previousStats, trackedSinceDate }) => {
        const built = [{ render: () => buildCoverSlide(profile, period) }];

        if (trackedSinceDate) {
            built.push({ render: () => buildTrackingSinceSlide(trackedSinceDate) });
        }
        built.push({ render: () => buildTotalPlaytimeSlide(periodStats, period, alltime, previousStats) });
        if (periodStats.topGame) {
            built.push({ render: () => buildTopGameSlide(periodStats, period) });
        }
        if (periodStats.uniqueGames > 0) {
            built.push({ render: () => buildVarietySlide(periodStats, period, previousStats) });
        }
        built.push({ render: () => buildActiveDaysSlide(periodStats, period, previousStats) });
        if (periodStats.longestStreak && periodStats.longestStreak.days > 1) {
            built.push({ render: () => buildStreakSlide(periodStats, period, currentStreakDays) });
        }
        if (periodStats.peakDay) {
            built.push({ render: () => buildPeakDaySlide(periodStats, period) });
        }
        built.push({ render: () => buildRecapSlide(periodStats, period) });
        return built;
    };

    // ── Story playback engine ────────────────────────────────────────────────

    const cancelTimer = () => {
        if (rafId) {
            cancelAnimationFrame(rafId);
            rafId = null;
        }
    };

    const setFillForIndex = (index, pct) => {
        const seg = progressRow.children[index];
        if (!seg) return;
        const fill = seg.querySelector('.wrapped-progress-fill');
        if (fill) fill.style.width = `${pct}%`;
    };

    const renderProgressBars = () => {
        progressRow.innerHTML = slides.map(() =>
            `<div class="wrapped-progress-seg"><div class="wrapped-progress-fill"></div></div>`
        ).join('');
    };

    const tick = () => {
        rafId = requestAnimationFrame(() => {
            const elapsed = elapsedBeforePause + (performance.now() - slideStart);
            const progress = Math.min(1, elapsed / SLIDE_DURATION_MS);
            setFillForIndex(currentIndex, progress * 100);
            if (progress >= 1) {
                goNext({ auto: true });
            } else {
                tick();
            }
        });
    };

    const startTimer = () => {
        cancelTimer();
        elapsedBeforePause = 0;
        slideStart = performance.now();
        tick();
    };

    const pauseTimer = () => {
        if (!rafId) return;
        cancelTimer();
        elapsedBeforePause += performance.now() - slideStart;
    };

    const resumeTimer = () => {
        if (!storyActive || rafId) return;
        slideStart = performance.now();
        tick();
    };

    // ── Big-number counters ──────────────────────────────────────────────────
    // Reads data-count/data-count-target left by bigNumberBlock() and animates the number
    // into place once its slide is in the DOM — a count-up for numbers you earned steadily
    // over the period, a slot-machine-style random flicker for the "which number did you get"
    // stats, both landing exactly on the real value either way.

    const prefersReducedMotion = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches;

    // The little "landed" pop that acknowledges the number has arrived. Driven by the Web
    // Animations API rather than a toggled CSS class: forcing a synchronous reflow (the usual
    // class-restart trick) on the same frame the text content changes made the gradient-clipped
    // number (background-clip: text) flash fully invisible for a frame on some renderers.
    // el.animate() sidesteps that entirely — no reflow, no class, just the transform.
    const popCounter = (el) => {
        if (prefersReducedMotion() || typeof el.animate !== 'function') return;
        el.animate(
            [
                { transform: 'scale(1)', offset: 0 },
                { transform: 'scale(1.18)', offset: 0.2 },
                { transform: 'scale(1)', offset: 1 }
            ],
            { duration: 420, easing: 'ease-out' }
        );
    };

    const animateCountUp = (el, target, duration = 1100) => {
        if (target <= 0 || prefersReducedMotion()) {
            el.textContent = String(target);
            return;
        }
        const easeOutCubic = (t) => 1 - (1 - t) ** 3;
        const start = performance.now();
        // The pop fires a touch before the count actually lands (not at progress 1) so the
        // two feel like one landing gesture instead of a number stopping, then a pop after.
        let popped = false;
        const step = (now) => {
            const progress = Math.min(1, (now - start) / duration);
            el.textContent = String(Math.round(easeOutCubic(progress) * target));
            if (!popped && progress >= 0.92) {
                popped = true;
                popCounter(el);
            }
            if (progress < 1) requestAnimationFrame(step);
        };
        requestAnimationFrame(step);
    };

    const animateRandomCounter = (el, target, duration = 900) => {
        if (target <= 0 || prefersReducedMotion()) {
            el.textContent = String(target);
            return;
        }
        const digits = String(target).length;
        const randomDigits = () => String(Math.floor(Math.random() * 10 ** digits)).padStart(digits, '0');
        const start = performance.now();
        // The pop fires a touch before the reel actually lands (not at progress 1) so the
        // two feel like one landing gesture instead of a number stopping, then a pop after.
        let popped = false;
        const tick = () => {
            const progress = Math.min(1, (performance.now() - start) / duration);
            if (progress >= 1) {
                el.textContent = String(target);
                if (!popped) popCounter(el);
                return;
            }
            el.textContent = randomDigits();
            if (!popped && progress >= 0.92) {
                popped = true;
                popCounter(el);
            }
            // The flicker itself slows down as it approaches landing, not just stops abruptly —
            // reads as a reel settling rather than a timer cutting off.
            setTimeout(() => requestAnimationFrame(tick), 40 + progress * 160);
        };
        requestAnimationFrame(tick);
    };

    const animateCounters = (container) => {
        container.querySelectorAll('[data-count]').forEach((el) => {
            const target = Number(el.dataset.countTarget);
            if (!Number.isFinite(target)) return;
            if (el.dataset.count === 'random') animateRandomCounter(el, target);
            else animateCountUp(el, target);
        });
    };

    // Types the most-played-game name out letter by letter with a blinking caret — the one
    // slide where the reveal is the name itself, not a number, so it earns its own gesture
    // rather than reusing the counter treatment.
    const animateTyping = (el) => {
        const text = el.dataset.typeText || '';
        if (!text) return;
        if (prefersReducedMotion()) {
            el.textContent = text;
            return;
        }
        el.textContent = '';
        const cursor = document.createElement('span');
        cursor.className = 'wrapped-type-cursor';
        el.appendChild(cursor);
        let i = 0;
        const typeNext = () => {
            if (i >= text.length) {
                setTimeout(() => cursor.classList.add('wrapped-type-cursor-done'), 420);
                return;
            }
            cursor.insertAdjacentText('beforebegin', text[i]);
            const typedChar = text[i];
            i += 1;
            // An uneven pace — a longer beat after a space or punctuation — reads as a hand
            // typing rather than a progress bar ticking at a fixed rate.
            const delay = /[\s:–-]/.test(typedChar) ? 130 : 32 + Math.random() * 42;
            setTimeout(typeNext, delay);
        };
        // Starts in step with the headline's own CSS entrance (the nth-child(3) wrappedPopIn
        // delay in wrapped.css) so the caret doesn't appear to type into thin air before the
        // element has faded/popped into view.
        setTimeout(typeNext, 260);
    };

    const animateTypedHeadlines = (container) => {
        container.querySelectorAll('[data-type-text]').forEach(animateTyping);
    };

    // direction: 'next' | 'prev' | null — picks which way the new slide arrives from,
    // so moving through the story reads as travel along a line rather than a plain swap.
    const SLIDE_ENTER_CLASSES = ['wrapped-enter-next', 'wrapped-enter-prev', 'wrapped-enter-initial'];

    const SLIDE_EXIT_CLASSES = ['wrapped-exit-next', 'wrapped-exit-prev'];

    // Freezes the slide that's leaving as a snapshot in the exit layer and slides it fully
    // off the opposite edge, in lockstep with the incoming slide, so the two read as one
    // continuous strip passing by rather than an instant cut.
    const animateSlideExit = (direction) => {
        slideContentExit.classList.remove(...SLIDE_EXIT_CLASSES, 'is-active');
        slideContentExit.innerHTML = slideContent.innerHTML;
        // Switching display:none -> flex and starting the animation must land in separate
        // style recalcs, or the browser never actually starts the animation (it computes a
        // name/duration but stays parked on frame 0 forever) — so reflow once after making
        // the layer visible, and only then add the class that kicks off the slide-out.
        slideContentExit.classList.add('is-active');
        void slideContentExit.offsetWidth;
        slideContentExit.classList.add(direction === 'next' ? 'wrapped-exit-next' : 'wrapped-exit-prev');
        slideContentExit.addEventListener('animationend', () => {
            slideContentExit.classList.remove(...SLIDE_EXIT_CLASSES, 'is-active');
            slideContentExit.innerHTML = '';
        }, { once: true });
    };

    const showSlide = (index, direction = null) => {
        currentIndex = Math.max(0, Math.min(slides.length - 1, index));
        if (direction) animateSlideExit(direction);
        // Remove any previous enter class and force a reflow before re-adding one, otherwise
        // re-triggering the same direction twice in a row (e.g. two "next" taps) would not
        // restart the CSS animation.
        slideContent.classList.remove(...SLIDE_ENTER_CLASSES);
        void slideContent.offsetWidth;
        slideContent.innerHTML = slides[currentIndex].render();
        animateCounters(slideContent);
        animateTypedHeadlines(slideContent);
        slideContent.classList.add(
            direction === 'next' ? 'wrapped-enter-next'
                : direction === 'prev' ? 'wrapped-enter-prev'
                    : 'wrapped-enter-initial'
        );
        slides.forEach((_, i) => setFillForIndex(i, i < currentIndex ? 100 : 0));
        startTimer();
    };

    const goNext = ({ auto = false } = {}) => {
        if (!storyActive) return;
        if (currentIndex >= slides.length - 1) {
            cancelTimer();
            setFillForIndex(currentIndex, 100);
            return;
        }
        showSlide(currentIndex + 1, 'next');
    };

    const goPrev = () => {
        if (!storyActive || currentIndex === 0) {
            if (storyActive) showSlide(0, 'prev');
            return;
        }
        showSlide(currentIndex - 1, 'prev');
    };

    const onZonePointerDown = (action) => (e) => {
        pressState = { action, time: performance.now(), x: e.clientX, y: e.clientY };
        pauseTimer();
    };

    const onWindowPointerUp = (e) => {
        if (!pressState) return;
        const held = performance.now() - pressState.time;
        const dx = (e.clientX ?? pressState.x) - pressState.x;
        const dy = (e.clientY ?? pressState.y) - pressState.y;
        const moved = Math.hypot(dx, dy) > 12;
        const action = pressState.action;
        pressState = null;
        if (held < 400 && !moved) {
            if (action === 'next') goNext(); else goPrev();
        } else {
            resumeTimer();
        }
    };

    const onWindowPointerCancel = () => {
        if (pressState) {
            pressState = null;
            resumeTimer();
        }
    };

    tapPrev.addEventListener('pointerdown', onZonePointerDown('prev'));
    tapNext.addEventListener('pointerdown', onZonePointerDown('next'));
    window.addEventListener('pointerup', onWindowPointerUp);
    window.addEventListener('pointercancel', onWindowPointerCancel);

    document.addEventListener('keydown', (e) => {
        // Browsers already send Escape to exitFullscreen handlers for native fullscreen;
        // this covers the CSS-only overlay path (e.g. requestFullscreen unsupported/blocked).
        if (e.key === 'Escape' && isFullscreenActive && !document.fullscreenElement) {
            exitFullscreen();
            return;
        }
        if (!storyActive) return;
        if (e.key === 'ArrowRight' || e.key === ' ') { e.preventDefault(); goNext(); }
        else if (e.key === 'ArrowLeft') { e.preventDefault(); goPrev(); }
    });

    restartBtn.addEventListener('click', () => {
        if (!storyActive) return;
        showSlide(0);
    });

    // ── Responsive stage scaling ─────────────────────────────────────────────

    const updateStageScale = () => {
        const outer = scaler.parentElement;
        const availableWidth = isFullscreenActive ? window.innerWidth : Math.min(outer.clientWidth - 16, 420);
        // Reserve room for the overlaid controls bar so it never covers the slide's own
        // footer brand / nav hint, which otherwise sit flush with the full-bleed stage edge.
        const availableHeight = isFullscreenActive
            ? window.innerHeight - (controlsBar.offsetHeight + 28)
            : Math.min(window.innerHeight * 0.72, 760);
        const scale = Math.max(0.1, Math.min(availableWidth / STAGE_WIDTH, availableHeight / STAGE_HEIGHT));
        stage.style.transform = `scale(${scale})`;
        scaler.style.width = `${STAGE_WIDTH * scale}px`;
        scaler.style.height = `${STAGE_HEIGHT * scale}px`;
    };

    window.addEventListener('resize', updateStageScale);

    // ── Fullscreen mode ──────────────────────────────────────────────────────
    // Driven by a CSS class (not just the Fullscreen API) so it also works on iOS Safari,
    // which never implements requestFullscreen on a plain element. Native fullscreen is
    // attempted as an enhancement where supported, and either path ends in the same state.

    const syncFullscreenIcon = () => {
        const icon = fullscreenBtn.querySelector('.material-symbols-outlined');
        icon.textContent = isFullscreenActive ? 'fullscreen_exit' : 'fullscreen';
        const label = isFullscreenActive ? 'Exit fullscreen' : 'Enter fullscreen';
        fullscreenBtn.setAttribute('aria-label', label);
        fullscreenBtn.title = label;
    };

    // iOS Safari famously ignores `overflow: hidden` on html/body as a scroll lock — the
    // background keeps rubber-banding underneath the fixed overlay. Pinning body itself at a
    // negative offset is the standard workaround, and it also makes exiting restore the exact
    // scroll position instead of jumping back to the top.
    let fullscreenScrollY = 0;

    const lockBodyScroll = () => {
        fullscreenScrollY = window.scrollY;
        document.body.style.position = 'fixed';
        document.body.style.top = `-${fullscreenScrollY}px`;
        document.body.style.left = '0';
        document.body.style.right = '0';
    };

    const unlockBodyScroll = () => {
        document.body.style.position = '';
        document.body.style.top = '';
        document.body.style.left = '';
        document.body.style.right = '';
        window.scrollTo(0, fullscreenScrollY);
    };

    // Tracks whether the native Fullscreen API actually took over (as opposed to merely
    // being attempted) — iOS Safari exposes Element.requestFullscreen on a plain element in
    // some versions, but then denies or immediately revokes it, which can still dispatch a
    // fullscreenchange event. Without this flag that event would make the listener below tear
    // the CSS-only fallback straight back down, a frame after it appeared — exactly the
    // "fullscreen flashes and reverts" bug this exists to prevent.
    let nativeFullscreenActive = false;

    const enterFullscreen = async () => {
        isFullscreenActive = true;
        wrappedSection.classList.add('wrapped-fullscreen');
        document.documentElement.classList.add('wrapped-fullscreen-lock');
        lockBodyScroll();
        syncFullscreenIcon();
        updateStageScale();
        const target = scaler.parentElement;
        try {
            if (target.requestFullscreen) {
                await target.requestFullscreen();
                nativeFullscreenActive = true;
            }
        } catch (e) {
            // Unsupported, blocked, or denied (common on iOS Safari for a non-<video>
            // element) — the CSS overlay above already delivers fullscreen regardless.
            nativeFullscreenActive = false;
        }
    };

    const exitFullscreen = async () => {
        isFullscreenActive = false;
        wrappedSection.classList.remove('wrapped-fullscreen');
        document.documentElement.classList.remove('wrapped-fullscreen-lock');
        unlockBodyScroll();
        syncFullscreenIcon();
        updateStageScale();
        if (nativeFullscreenActive && document.fullscreenElement) {
            try { await document.exitFullscreen(); } catch (e) { /* ignore */ }
        }
        nativeFullscreenActive = false;
    };

    fullscreenBtn.addEventListener('click', () => {
        if (isFullscreenActive) exitFullscreen(); else enterFullscreen();
    });

    // Keeps state in sync when the browser exits native fullscreen on its own (Esc, F11,
    // swipe) — but only when we were actually relying on it; see nativeFullscreenActive above.
    document.addEventListener('fullscreenchange', () => {
        if (nativeFullscreenActive && !document.fullscreenElement && isFullscreenActive) exitFullscreen();
    });

    // ── Export (download / share) ────────────────────────────────────────────

    const setMessage = (text, isError = false) => {
        wrappedMessage.textContent = text;
        wrappedMessage.className = `mt-4 text-sm ${isError ? 'text-[#ff516a]' : 'text-[#4cd7f6]'}`;
    };

    // Avatar/other <img> tags inside a freshly-rendered slide may still be mid-fetch; the exporter
    // snapshots whatever is loaded right now, so an export taken too early would show a blank
    // box instead of the image. Wait for every image in the slide to settle (load or fail) first.
    const waitForImages = async (container, timeoutMs = 4000) => {
        const imgs = Array.from(container.querySelectorAll('img'));
        await Promise.all(imgs.map((img) => {
            if (img.complete) return Promise.resolve();
            return new Promise((resolve) => {
                img.addEventListener('load', resolve, { once: true });
                img.addEventListener('error', resolve, { once: true });
                setTimeout(resolve, timeoutMs);
            });
        }));
    };

    const captureCurrentSlide = async () => {
        // modern-screenshot renders the slide through an SVG foreignObject, so the browser itself
        // paints it — gradient text, blurred blobs and font metrics match the on-screen preview.
        const domToCanvas = window.modernScreenshot?.domToCanvas;
        if (typeof domToCanvas !== 'function') {
            throw new Error('modern-screenshot not loaded yet');
        }
        const prevTransform = stage.style.transform;
        stage.style.transform = 'none';
        // The slide itself is transparent on the live page (the gradient backdrop lives on
        // the scaler so it stays continuous across slide transitions) — restore it directly
        // on the exported element so the downloaded/shared PNG still carries the theme.
        const prevBackground = slideContent.style.background;
        slideContent.style.background = getComputedStyle(scaler).backgroundImage;
        // A download/share tapped mid-animation shouldn't capture a half-counted or
        // still-flickering number — snap any big-number counter straight to its real value.
        slideContent.querySelectorAll('[data-count]').forEach((el) => {
            el.textContent = el.dataset.countTarget;
        });
        // Same idea for a still-typing headline — capture should show the finished name, not
        // a half-typed one with a mid-blink caret.
        slideContent.querySelectorAll('[data-type-text]').forEach((el) => {
            el.textContent = el.dataset.typeText;
        });
        await waitForImages(slideContent);
        // A plain timeout (not requestAnimationFrame) so this can't stall if the tab is
        // backgrounded/throttled right as the user taps download/share.
        await new Promise((resolve) => setTimeout(resolve, 50));
        try {
            return await domToCanvas(slideContent, {
                backgroundColor: null,
                width: STAGE_WIDTH,
                height: STAGE_HEIGHT,
                scale: 1
            });
        } finally {
            stage.style.transform = prevTransform;
            slideContent.style.background = prevBackground;
        }
    };

    const periodSlug = () => (currentPeriod?.label || 'wrapped').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '');

    downloadBtn.addEventListener('click', async () => {
        if (!storyActive) return;
        pauseTimer();
        try {
            const canvas = await captureCurrentSlide();
            const blob2 = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'));
            if (!blob2) throw new Error('Could not render image');
            const url = URL.createObjectURL(blob2);
            const a = document.createElement('a');
            a.href = url;
            a.download = `steam-wrapped-${periodSlug()}-slide-${currentIndex + 1}.png`;
            document.body.appendChild(a);
            a.click();
            a.remove();
            setTimeout(() => URL.revokeObjectURL(url), 2000);
        } catch (e) {
            console.error('Download failed:', e);
            setMessage('Could not generate the image. Try again — if it keeps failing, the profile avatar image may be blocking export.', true);
        } finally {
            resumeTimer();
        }
    });

    shareBtn.addEventListener('click', async () => {
        if (!storyActive) return;
        pauseTimer();
        try {
            const canvas = await captureCurrentSlide();
            const blob2 = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'));
            if (!blob2) throw new Error('Could not render image');
            const file = new File([blob2], `steam-wrapped-${periodSlug()}.png`, { type: 'image/png' });
            if (navigator.canShare && navigator.canShare({ files: [file] })) {
                await navigator.share({ files: [file], title: 'My Steam Wrapped' });
            } else {
                const url = URL.createObjectURL(blob2);
                const a = document.createElement('a');
                a.href = url;
                a.download = `steam-wrapped-${periodSlug()}-slide-${currentIndex + 1}.png`;
                document.body.appendChild(a);
                a.click();
                a.remove();
                setTimeout(() => URL.revokeObjectURL(url), 2000);
                setMessage('Your browser can\'t share files directly — the image was downloaded instead. Post it to your Instagram Story from your gallery.');
            }
        } catch (e) {
            if (e?.name !== 'AbortError') {
                console.error('Share failed:', e);
                setMessage('Could not share the image. Try downloading it instead.', true);
            }
        } finally {
            resumeTimer();
        }
    });

    // ── Main flow ────────────────────────────────────────────────────────────

    const generateWrapped = async (steamId) => {
        const mode = getPeriodMode();
        const period = getPeriodRange(mode);
        if (!period) {
            setMessage('Pick a valid period first.', true);
            wrappedMessage.classList.remove('hidden');
            return;
        }

        wrappedSection.classList.add('hidden');
        storyActive = false;
        cancelTimer();
        window.WrappedMusic?.stop();
        if (startScreen) startScreen.hidden = true;
        if (activateTrackingCard) activateTrackingCard.hidden = true;

        // Wrapped only works with play tracking on; if it isn't, offer to enable it instead.
        setMessage('Checking tracking status…');
        wrappedMessage.classList.remove('hidden');
        const trackingProfile = await fetchJsonOrNull(`/api/profile?steamId=${encodeURIComponent(steamId)}`);
        if (!trackingProfile) {
            setMessage('Could not check tracking status. Please try again.', true);
            return;
        }
        if (!trackingProfile.tracking) {
            wrappedMessage.classList.add('hidden');
            if (activateTrackingCard) activateTrackingCard.hidden = false;
            return;
        }

        setMessage(`Loading your ${period.noun} in gaming…`);
        currentPeriod = period;

        const previousRange = getPreviousPeriodRange(period, mode);
        const dateParams = new URLSearchParams({ steamid: steamId, startDate: period.startDate, endDate: period.endDate });
        const previousDateParams = new URLSearchParams({ steamid: steamId, startDate: previousRange.startDate, endDate: previousRange.endDate });
        const insightParams = new URLSearchParams({ steamid: steamId });
        const [rows, prevRows, playtimeInsights, activityInsights, profile, trackedSinceDate] = await Promise.all([
            fetchJsonOrNull(`/api/tracking/profile-date?${dateParams}`),
            fetchJsonOrNull(`/api/tracking/profile-date?${previousDateParams}`),
            fetchJsonOrNull(`/api/tracking/insights/playtime?${insightParams}`),
            fetchJsonOrNull(`/api/tracking/insights/activity?${insightParams}`),
            fetchJsonOrNull(`/api/profile/live?steamId=${encodeURIComponent(steamId)}`),
            getEarliestTrackedDate(steamId)
        ]);

        const periodStats = Array.isArray(rows) ? aggregatePeriod(rows) : null;

        if (!periodStats) {
            const hasAnyTrackingAtAll = playtimeInsights || activityInsights || (Array.isArray(rows) && rows.length > 0);
            if (!hasAnyTrackingAtAll) {
                setMessage('No tracking data yet for this profile. Enable Play Tracking and check back after a few days of play.', true);
            } else {
                setMessage(`No activity recorded for ${period.label}. Try a different period.`, true);
            }
            return;
        }

        // null = the fetch failed and the previous period is genuinely unknown (trend chips say
        // so). An array that aggregates to no activity is a known zero, not an unknown.
        const previousStats = Array.isArray(prevRows)
            ? (aggregatePeriod(prevRows) || { totalMinutes: 0, uniqueGames: 0, activeDays: 0, topGame: null, peakDay: null, longestStreak: null })
            : null;

        if (profile?.avatarUrl) {
            // Warm the browser cache so the cover slide's <img> paints immediately instead of
            // popping in, and so an early download/share doesn't race the network fetch.
            const preload = new Image();
            preload.crossOrigin = 'anonymous';
            preload.src = profile.avatarUrl;
        }

        slides = buildSlides({
            periodStats,
            period,
            profile,
            alltime: playtimeInsights,
            currentStreakDays: Number(activityInsights?.currentStreakDays) || 0,
            previousStats,
            trackedSinceDate
        });
        renderProgressBars();
        applyTheme(themeSelect.value);
        renderAmbientBlobs();
        wrappedMessage.classList.add('hidden');
        wrappedSection.classList.remove('hidden');
        updateStageScale();
        // Don't auto-play: show the start screen and wait for the user to tap Play. That tap is
        // also the user gesture browsers (iOS Safari especially) require before audio can start.
        storyActive = false;
        if (startTitle) startTitle.textContent = `Your Wrapped for ${period.label} is ready`;
        if (startAvatar) {
            if (profile?.avatarUrl) {
                startAvatar.src = profile.avatarUrl;
                startAvatar.hidden = false;
            } else {
                startAvatar.hidden = true;
            }
        }
        if (startScreen) startScreen.hidden = false;
        startBtn?.focus({ preventScroll: true });
    };

    const startStory = () => {
        if (!startScreen || startScreen.hidden) return;
        startScreen.hidden = true;
        storyActive = true;
        showSlide(0);
        window.WrappedMusic?.start();
    };

    startBtn?.addEventListener('click', startStory);

    // Background lo-fi music toggle (see wrapped-music.js). Lives in the controls bar, not the
    // stage, so it never ends up in the exported slide images.
    const musicBtn = document.getElementById('wrappedMusicBtn');
    const musicIcon = document.getElementById('wrappedMusicIcon');
    const musicLabel = document.getElementById('wrappedMusicLabel');
    const music = window.WrappedMusic;
    if (musicBtn && music) {
        const renderMusicBtn = () => {
            const muted = music.isMuted();
            musicIcon.textContent = muted ? 'music_off' : 'music_note';
            musicLabel.textContent = muted ? 'Music off' : 'Music on';
            musicBtn.setAttribute('aria-pressed', String(!muted));
        };
        music.onChange(renderMusicBtn);
        musicBtn.addEventListener('click', () => music.toggle());
        renderMusicBtn();
    } else if (musicBtn) {
        musicBtn.classList.add('hidden');
    }

    themeSelect.addEventListener('change', () => {
        applyTheme(themeSelect.value);
    });

    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        const rawSteamId = steamIdInput.value.trim();
        if (!rawSteamId) {
            setMessage('Steam ID required', true);
            wrappedMessage.classList.remove('hidden');
            return;
        }

        setMessage('Resolving profile…');
        wrappedMessage.classList.remove('hidden');

        let steamId;
        try {
            steamId = await resolveSteamIdInput(rawSteamId);
        } catch (error) {
            console.error(error);
            setMessage('Failed to resolve identifier.', true);
            return;
        }

        if (!steamId) {
            setMessage('Input did not resolve to a Steam64 ID.', true);
            return;
        }

        steamIdInput.value = steamId;
        persistSteamIdInQuery(steamId);
        syncNavLinks(steamId);

        try {
            await generateWrapped(steamId);
        } catch (error) {
            console.error(error);
            setMessage('Failed to generate Wrapped.', true);
        }
    });

    loadThemes();
    updateStageScale();
    initPeriodDefaults();

    const detected = bootstrapSteamId({
        input: steamIdInput,
        onDetected: () => form.dispatchEvent(new Event('submit'))
    });
    if (!detected) {
        syncNavLinks('');
    }
});
