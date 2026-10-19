/* Destination discovery and planning insights use the same saved itinerary as the calendar. */
(function () {
    'use strict';
    const escape = value => String(value ?? '').replace(/[&<>"']/g, char => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[char]));
    const normalize = value => String(value || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().toLowerCase();
    const pad = number => String(number).padStart(2, '0');
    const timeLabel = minute => `${pad(Math.floor(minute / 60))}:${pad(minute % 60)}`;
    const safeImage = value => typeof value === 'string' && (/^https:\/\//i.test(value) || /^\/(?!\/)/.test(value)) ? value : '/images/custom-destination.svg';
    const safeLink = value => /^https:\/\//i.test(value || '') ? value : '';
    const state = { host: null, container: null, detail: null, options: {}, catalog: null, tripId: null, cityId: null, selected: new Set(), day: 1, start: '09:00', category: 'ALL', loading: false, error: '', success: '', version: 0 };
    let catalogPromise;

    function parseTime(value) {
        const match = /^(\d{1,2}):(\d{2})(?::(\d{2}))?\s*(am|pm)?$/i.exec(String(value || '').trim());
        if (!match || +match[2] > 59 || (match[3] && +match[3] > 59)) return null;
        let hour = +match[1];
        if (match[4]) {
            if (hour < 1 || hour > 12) return null;
            hour = hour % 12 + (match[4].toLowerCase() === 'pm' ? 12 : 0);
        }
        return hour < 24 ? hour * 60 + +match[2] : null;
    }

    function dateNumber(value) {
        const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value || '');
        if (!match) return null;
        const date = new Date(Date.UTC(+match[1], +match[2] - 1, +match[3]));
        return date.getUTCFullYear() === +match[1] && date.getUTCMonth() === +match[2] - 1 && date.getUTCDate() === +match[3] ? date.getTime() / 86400000 : null;
    }

    function tripDays(trip) {
        const start = dateNumber(trip.rawStartDate), end = dateNumber(trip.rawEndDate);
        return start !== null && end !== null && end >= start && end - start < 366 ? end - start + 1 : 0;
    }

    function duration(stop) {
        const known = Number(stop.duration);
        if (Number.isFinite(known) && known > 0) return known;
        const start = parseTime(stop.time), end = parseTime(stop.endTime);
        return start !== null && end !== null && end !== start ? (end - start + 1440) % 1440 : null;
    }

    function computePulse(detail) {
        const totalDays = tripDays(detail.trip), active = (detail.itinerary || []).filter(stop => stop.status !== 'DISCARDED');
        const scheduled = active.filter(stop => Number.isInteger(stop.dayNumber) && stop.dayNumber > 0 && (!totalDays || stop.dayNumber <= totalDays));
        const intervals = scheduled.map(stop => ({ stop, start: parseTime(stop.time), duration: duration(stop) }))
            .filter(item => item.start !== null && item.duration !== null)
            .map(item => ({ ...item, start: (item.stop.dayNumber - 1) * 1440 + item.start, end: (item.stop.dayNumber - 1) * 1440 + item.start + item.duration }))
            .sort((a, b) => a.start - b.start);
        const conflicts = [];
        for (let i = 0; i < intervals.length; i++) {
            for (let j = i + 1; j < intervals.length && intervals[j].start < intervals[i].end; j++) {
                // A hotel stay can span the day while sightseeing takes place.
                if (intervals[i].stop.category !== 'STAY' && intervals[j].stop.category !== 'STAY') conflicts.push([intervals[i].stop, intervals[j].stop]);
            }
        }
        const dayMinutes = new Map();
        for (const stop of scheduled) {
            if (stop.category === 'STAY' || duration(stop) === null) continue;
            let remaining = duration(stop), day = stop.dayNumber, start = parseTime(stop.time) ?? 0;
            while (remaining > 0) {
                const minutes = Math.min(remaining, 1440 - start);
                dayMinutes.set(day, (dayMinutes.get(day) || 0) + minutes);
                remaining -= minutes; day++; start = 0;
            }
        }
        const knownCosts = active.filter(stop => stop.estimatedCostPerPerson !== null && stop.estimatedCostPerPerson !== undefined && Number.isFinite(Number(stop.estimatedCostPerPerson)) && Number(stop.estimatedCostPerPerson) >= 0);
        return {
            active, scheduled, totalDays, plannedDays: new Set(scheduled.map(stop => stop.dayNumber)).size,
            unscheduled: active.length - scheduled.length,
            unconfirmed: active.filter(stop => stop.status !== 'CONFIRMED').length,
            missingTimes: scheduled.filter(stop => parseTime(stop.time) === null).length,
            missingDurations: scheduled.filter(stop => duration(stop) === null).length,
            conflicts, busyDays: [...dayMinutes].filter(([, minutes]) => minutes > 480),
            knownCost: knownCosts.reduce((sum, stop) => sum + Number(stop.estimatedCostPerPerson), 0),
            pricedCount: knownCosts.length, unpricedCount: active.length - knownCosts.length
        };
    }

    function matchesCity(city, value) { return [city.id, city.name, ...(city.aliases || [])].some(name => normalize(name) === normalize(value)); }
    function tripCities(detail, catalog) {
        return (catalog.cities || []).filter(city => {
            const primary = matchesCity(city, detail.trip.city) && (!detail.trip.country || [city.country, city.countryCode, ...((catalog.countries || []).find(c => c.code === city.countryCode)?.aliases || [])].some(country => normalize(country) === normalize(detail.trip.country)));
            return primary || (detail.legs || []).some(leg => matchesCity(city, leg.city));
        });
    }

    function allowedDays(detail, city) {
        return Array.from({ length: tripDays(detail.trip) }, (_, i) => i + 1).filter(day => {
            const legs = detail.legs || [];
            const matchingLeg = legs.some(leg => matchesCity(city, leg.city) && day >= leg.startDay && day <= leg.endDay);
            const anotherLeg = legs.some(leg => !matchesCity(city, leg.city) && day >= leg.startDay && day <= leg.endDay);
            return matchingLeg || matchesCity(city, detail.trip.city) && !anotherLeg;
        });
    }

    function alreadyAdded(detail, city, attraction) {
        return (detail.itinerary || []).some(stop => stop.status !== 'DISCARDED' &&
            (stop.destinationAttractionId === `${city.id}:${attraction.id}` || normalize(stop.name) === normalize(attraction.name)));
    }

    function previewPlan(attractions, startTime) {
        let minute = parseTime(startTime);
        if (minute === null) return { rows: [], overflow: false, invalid: true, visitMinutes: 0 };
        const rows = attractions.map(attraction => {
            const visitMinutes = Number(attraction.duration) || 60;
            const row = { attraction, start: minute, end: minute + visitMinutes };
            minute = row.end + 30;
            return row;
        });
        return { rows, overflow: rows.some(row => row.end >= 1440), invalid: false, visitMinutes: attractions.reduce((sum, attraction) => sum + (Number(attraction.duration) || 60), 0) };
    }

    function dayLabel(day) {
        const start = dateNumber(state.detail.trip.rawStartDate);
        return `Day ${day}${start !== null ? ' · ' + new Date((start + day - 1) * 86400000).toLocaleDateString('en-AU', { day: 'numeric', month: 'short', timeZone: 'UTC' }) : ''}`;
    }

    function photoCredit(photo) {
        if (!photo) return '';
        return safeLink(photo.sourceUrl) ? `<a href="${escape(photo.sourceUrl)}" target="_blank" rel="noopener noreferrer" class="xp-photo-credit" title="${escape(photo.credit + ' · ' + photo.license)}">Photo & credit ↗</a>` : '';
    }

    function renderPulse(detail) {
        const pulse = computePulse(detail);
        const issues = [];
        if (!pulse.totalDays) issues.push('<li>Set exact trip dates to place activities on your calendar.</li>');
        if (pulse.unscheduled) issues.push(`<li>${pulse.unscheduled} ${pulse.unscheduled === 1 ? 'idea needs' : 'ideas need'} a day. <button data-xp="itinerary">Open itinerary →</button></li>`);
        if (pulse.missingTimes || pulse.missingDurations) issues.push(`<li>${pulse.missingTimes ? `${pulse.missingTimes} without a start time` : ''}${pulse.missingTimes && pulse.missingDurations ? ' · ' : ''}${pulse.missingDurations ? `${pulse.missingDurations} without a duration` : ''}. <button data-xp="calendar">Set times →</button></li>`);
        pulse.conflicts.slice(0, 3).forEach(([a, b]) => issues.push(`<li class="xp-conflict">${escape(a.name)} overlaps ${escape(b.name)}. <button data-xp="calendar">Resolve in calendar →</button></li>`));
        pulse.busyDays.slice(0, 2).forEach(([day, minutes]) => issues.push(`<li>Day ${day} has ${(minutes / 60).toFixed(1)} hours planned. Leave room for travel and breaks.</li>`));
        const knownBudget = /^(.*?)\s*(\d[\d,]*(?:\.\d+)?)/.exec(detail.trip.budget || '');
        const currency = knownBudget ? knownBudget[1].trim() || '$' : '';
        return `<section class="xp-pulse" aria-label="Trip Pulse"><div class="xp-pulse-head"><div><span class="xp-eyebrow">YOUR PLAN, AT A GLANCE</span><h2>Trip Pulse <span class="xp-live">Live</span></h2><p>Useful signals from your saved itinerary.</p></div><button type="button" class="xp-button" data-xp="brief">Travel brief ↗</button></div>
            <div class="xp-metrics"><div><strong>${pulse.active.length}</strong><span>Places in your plan</span></div><div><strong>${pulse.plannedDays}<small> / ${pulse.totalDays || '—'}</small></strong><span>Days with activities</span></div><div><strong>${pulse.unconfirmed}</strong><span>Awaiting your decision</span></div><div class="${pulse.conflicts.length ? 'xp-needs-attention' : ''}"><strong>${pulse.conflicts.length}</strong><span>Time overlaps</span></div></div>
            ${pulse.totalDays ? `<div class="xp-progress" role="progressbar" aria-label="Days with activities" aria-valuenow="${pulse.plannedDays}" aria-valuemin="0" aria-valuemax="${pulse.totalDays}"><i style="width:${Math.min(100, pulse.plannedDays / pulse.totalDays * 100)}%"></i></div>` : ''}
            ${issues.length ? `<ul class="xp-insights">${issues.join('')}</ul>` : `<p class="xp-positive">${pulse.active.length ? 'No overlaps among activities with known times. Your day has room to take shape.' : 'A blank canvas. Pick a few places below and watch your trip take shape.'}</p>`}
            ${pulse.active.length ? `<div class="xp-cost-note"><span>${pulse.pricedCount ? `${escape(currency)}${pulse.knownCost.toLocaleString('en-AU', { maximumFractionDigits: 2 })} in recorded estimates per person` : 'No cost estimates recorded yet'}</span><span>${pulse.unpricedCount ? `${pulse.unpricedCount} ${pulse.unpricedCount === 1 ? 'place still needs' : 'places still need'} a cost estimate` : 'Estimates only · actual prices may differ'}</span></div>` : ''}
        </section>`;
    }

    function draw() {
        const { container, detail } = state;
        if (!container || !container.isConnected) return;
        const cities = state.catalog ? tripCities(detail, state.catalog) : [];
        const city = cities.find(item => item.id === state.cityId) || cities[0];
        if (city) state.cityId = city.id;
        const days = city ? allowedDays(detail, city) : [];
        if (!days.includes(state.day)) state.day = days[0] || 1;
        let body = '';
        if (!state.catalog) body = `<div class="xp-empty"><h3>${state.error ? 'Destination library unavailable' : 'Finding your next favourite place…'}</h3><p>${escape(state.error || 'Loading our collection of cities and landmarks.')}</p>${state.error ? '<button class="xp-button" data-xp="retry">Try again</button>' : ''}</div>`;
        else if (!city) body = `<div class="xp-empty"><span class="xp-eyebrow">YOUR OWN PATH</span><h3>A trip as original as you are.</h3><p>This custom destination is ready for your ideas. Add a place, save a link or ask the AI planner to turn inspiration into an itinerary.</p><button class="xp-button xp-primary" data-xp="inspire">Add your inspiration →</button></div>`;
        else {
            const attractions = city.attractions || [];
            const selected = [...state.selected].map(id => attractions.find(attraction => attraction.id === id)).filter(Boolean).filter(attraction => !alreadyAdded(detail, city, attraction));
            const preview = previewPlan(selected, state.start);
            const categories = [...new Set(attractions.map(attraction => attraction.category || 'ACTIVITY'))];
            const labels = { ACTIVITY: 'Sights & experiences', FOOD: 'Food & drink', STAY: 'Stays', TRANSPORT: 'Transport', MISC: 'Other' };
            const shown = attractions.filter(attraction => state.category === 'ALL' || (attraction.category || 'ACTIVITY') === state.category);
            body = `<section class="xp-discover"><div class="xp-section-heading"><div><span class="xp-eyebrow">FROM WISH LIST TO REAL PLAN</span><h2>A little ${escape(city.name)} magic.</h2><p>Choose places you love. Preview your day. Make it yours.</p></div>${cities.length > 1 ? `<label class="xp-destination-select">Destination<select data-xp-input="city" aria-label="Discovery destination">${cities.map(item => `<option value="${escape(item.id)}" ${item.id === city.id ? 'selected' : ''}>${escape(item.name)}</option>`).join('')}</select></label>` : ''}</div>
                <div class="xp-destination-story"><img src="${escape(safeImage(city.photo?.url))}" alt="${escape(city.photo?.caption || city.name)}" loading="lazy"><div><span class="xp-eyebrow">${escape(city.country)} · ${attractions.length} CURATED PLACES</span><h3>${escape(city.name)}, beyond the checklist.</h3><p>${escape(city.description)}</p>${photoCredit(city.photo)}</div></div>
                <div class="xp-discovery-toolbar"><div class="xp-filter-list">${categories.length > 1 ? `<button class="xp-chip ${state.category === 'ALL' ? 'is-active' : ''}" data-xp="filter" data-category="ALL">All places</button>${categories.map(category => `<button class="xp-chip ${state.category === category ? 'is-active' : ''}" data-xp="filter" data-category="${escape(category)}">${escape(labels[category] || category)}</button>`).join('')}` : `<span>${attractions.length} places worth making time for</span>`}</div>${!state.options.isViewer ? '<button class="xp-chip xp-highlight" data-xp="highlights">✦ Pick a relaxed day</button>' : ''}</div>
                <div class="xp-planning-layout"><div class="xp-attractions">${shown.map(attraction => {
                    const added = alreadyAdded(detail, city, attraction), checked = state.selected.has(attraction.id) && !added;
                    return `<article class="xp-place ${checked ? 'is-selected' : ''} ${added ? 'is-added' : ''}"><div class="xp-place-image"><img src="${escape(safeImage(attraction.photo?.url))}" alt="${escape(attraction.photo?.caption || attraction.name)}" loading="lazy">${photoCredit(attraction.photo)}<span class="xp-duration">${attraction.duration || 60} min suggested</span></div><div class="xp-place-body"><span class="xp-place-category">${escape(labels[attraction.category] || 'Sights & experiences')}</span><h3>${escape(attraction.name)}</h3><p>${escape(attraction.description)}</p><div class="xp-place-footer">${Number.isFinite(attraction.latitude) && Number.isFinite(attraction.longitude) ? `<a href="https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(attraction.name + ', ' + city.name)}" target="_blank" rel="noopener noreferrer">See on map ↗</a>` : '<span></span>'}<button type="button" class="xp-select-place ${checked ? 'is-selected' : ''}" data-xp="select" data-place="${escape(attraction.id)}" aria-pressed="${checked}" ${added || state.options.isViewer ? 'disabled' : ''}>${added ? '✓ In your trip' : checked ? '✓ Selected' : '+ Add to day'}</button></div></div></article>`;
                }).join('')}</div>
                <aside class="xp-day-builder" aria-label="Day plan preview"><span class="xp-eyebrow">YOUR DAY, YOUR WAY</span><h3>${selected.length ? `${selected.length} places, one great day.` : 'Start with a little curiosity.'}</h3><p>Choose your favourites to build a day you can actually see.</p>
                    <div class="xp-builder-fields"><label>Trip day<select data-xp-input="day" ${!days.length || state.options.isViewer ? 'disabled' : ''}>${days.map(day => `<option value="${day}" ${day === state.day ? 'selected' : ''}>${escape(dayLabel(day))}</option>`).join('') || '<option>Set trip dates first</option>'}</select></label><label>Start time<input type="time" data-xp-input="start" value="${escape(state.start)}" ${state.options.isViewer ? 'disabled' : ''}></label></div>
                    ${selected.length ? `<ol class="xp-preview">${preview.rows.map(row => `<li><span>${timeLabel(row.start)}</span><div><strong>${escape(row.attraction.name)}</strong><small>${row.attraction.duration} min · until ${timeLabel(row.end)}</small></div></li>`).join('')}</ol><p class="xp-buffer">${(preview.visitMinutes / 60).toFixed(1)} hours of visits · 30-minute gaps between places. Gaps are planning buffers, not travel-time estimates.</p>` : '<div class="xp-preview-empty">Your chosen places will appear here, with suggested times and room between stops.</div>'}
                    ${preview.overflow ? '<p class="xp-error" role="alert">This day runs past midnight. Choose fewer places or an earlier start.</p>' : ''}
                    ${state.error ? `<p class="xp-error" role="alert">${escape(state.error)}</p>` : ''}
                    ${state.success ? `<p class="xp-success" role="status">${escape(state.success)} <button data-xp="calendar">See your calendar →</button></p>` : ''}
                    ${state.options.isViewer ? '<p class="xp-buffer">You have view-only access. A trip editor can add these places.</p>' : `<button type="button" class="xp-button xp-primary xp-add-reviewed" data-xp="save" ${!selected.length || !days.length || preview.overflow || preview.invalid || state.loading ? 'disabled' : ''}>${state.loading ? 'Adding to your trip…' : `Add ${selected.length || ''} reviewed ${selected.length === 1 ? 'place' : 'places'} →`}</button><p class="xp-fine-print">Saved as proposed activities. Adjust times and confirm them in your itinerary. Check opening hours and tickets.</p>${selected.length ? '<button class="xp-clear" data-xp="clear">Clear selection</button>' : ''}`}
                </aside></div></section>`;
        }
        container.innerHTML = `<div class="trip-experience">${renderPulse(detail)}${body}</div>`;
        container.querySelectorAll('img').forEach(image => { image.onerror = () => { image.onerror = null; image.src = '/images/custom-destination.svg'; image.alt += ' · photo unavailable'; }; });
        container.querySelectorAll('[data-xp]').forEach(button => button.addEventListener('click', () => action(button.dataset.xp, button.dataset)));
        container.querySelectorAll('[data-xp-input]').forEach(input => input.addEventListener('change', () => {
            if (input.dataset.xpInput === 'city') { state.cityId = input.value; state.selected.clear(); state.category = 'ALL'; state.success = ''; }
            else if (input.dataset.xpInput === 'day') state.day = Number(input.value);
            else state.start = input.value;
            state.error = ''; draw();
        }));
    }

    async function request(url, options) {
        if (state.options.api) return state.options.api(url, options);
        const response = await fetch(url, { ...options, headers: { 'Content-Type': 'application/json', ...options?.headers } });
        const body = await response.json();
        if (!response.ok) throw new Error(body.error || 'Could not complete this request.');
        return body;
    }

    async function action(name, data = {}) {
        if (['calendar', 'itinerary', 'inspire'].includes(name)) return state.options.onNavigate?.(name);
        if (name === 'brief') return showBrief(state.detail);
        if (name === 'retry') { catalogPromise = null; state.error = ''; return render(state.host, state.detail, state.options); }
        const city = state.catalog?.cities.find(item => item.id === state.cityId);
        if (!city || state.loading) return;
        if (name === 'filter') state.category = data.category;
        if (name === 'select' && !state.options.isViewer) { state.selected.has(data.place) ? state.selected.delete(data.place) : state.selected.add(data.place); state.success = ''; state.error = ''; }
        if (name === 'clear') { state.selected.clear(); state.error = ''; }
        if (name === 'highlights' && !state.options.isViewer) {
            state.selected.clear(); let minutes = 0;
            for (const attraction of city.attractions || []) {
                if (alreadyAdded(state.detail, city, attraction)) continue;
                if (state.selected.size < 3 && minutes + (attraction.duration || 60) <= 300) { state.selected.add(attraction.id); minutes += attraction.duration || 60; }
            }
            state.start = '09:00'; state.success = ''; state.error = '';
        }
        if (name === 'save' && !state.options.isViewer) {
            state.loading = true; state.error = ''; state.success = ''; draw();
            const tripId = state.detail.trip.id, options = state.options, day = state.day;
            try {
                const result = await request(`/api/trips/${tripId}/starter-pack`, { method: 'POST', body: JSON.stringify({ cityId: city.id, attractionIds: [...state.selected], dayNumber: state.day, startTime: state.start }) });
                if (state.tripId !== tripId || !state.container?.isConnected) return;
                state.selected.clear();
                const refreshed = await (options.onChanged || options.refresh)?.();
                if (state.tripId !== tripId || !state.container?.isConnected) return;
                if (refreshed?.trip) state.detail = refreshed;
                else state.detail = await request(`/api/trips/${tripId}`);
                if (state.tripId !== tripId) return;
                state.success = `${result.added} ${result.added === 1 ? 'place added' : 'places added'} to Day ${day}.${result.skipped ? ` ${result.skipped} already in your trip.` : ''}`;
                options.notify?.(state.success);
            } catch (error) { if (state.tripId === tripId) state.error = error.message || 'Could not add these places. Your selection is kept so you can retry.'; }
            finally { if (state.tripId === tripId) state.loading = false; }
        }
        draw();
    }

    async function render(container, detail, options = {}) {
        const version = ++state.version;
        if (state.tripId !== detail.trip.id) {
            state.tripId = detail.trip.id; state.cityId = null; state.selected = new Set(); state.day = 1; state.start = '09:00'; state.category = 'ALL'; state.error = ''; state.success = ''; state.loading = false;
        }
        // Own a mount that becomes disconnected when the user changes tabs. A delayed response
        // must never overwrite the next tab, even though the parent #content is still connected.
        state.host = container; state.container = document.createElement('div'); container.replaceChildren(state.container);
        state.detail = detail; state.options = options; draw();
        try {
            if (!catalogPromise) catalogPromise = fetch('/data/destinations.json').then(response => { if (!response.ok) throw new Error('Please retry in a moment.'); return response.json(); });
            const catalog = await catalogPromise;
            if (state.version !== version) return;
            state.catalog = catalog; draw();
        } catch (error) { if (state.version === version) { state.error = error.message; draw(); } }
    }

    function showBrief(detail) {
        document.getElementById('trip-experience-brief')?.remove();
        const pulse = computePulse(detail), trip = detail.trip;
        const active = [...pulse.active].sort((a, b) => a.dayNumber - b.dayNumber || (parseTime(a.time) ?? 1440) - (parseTime(b.time) ?? 1440));
        const days = [...new Set(active.map(stop => stop.dayNumber))];
        const dialog = document.createElement('dialog');
        dialog.id = 'trip-experience-brief'; dialog.className = 'xp-brief-dialog';
        dialog.setAttribute('aria-labelledby', 'xp-brief-title');
        dialog.innerHTML = `<div class="xp-brief-controls"><span>Your travel brief</span><div><button class="xp-button" data-brief="print">Print / save PDF</button><button class="xp-button" data-brief="close" aria-label="Close travel brief">Close ×</button></div></div><article class="xp-brief-paper"><header><span class="xp-eyebrow">TRIPDUMP · YOUR TRIP, TOGETHER</span><h1 id="xp-brief-title">${escape(trip.title)}</h1><p>${escape(trip.city)}${trip.country ? ', ' + escape(trip.country) : ''} · ${escape(trip.dates || '')}</p></header><div class="xp-brief-facts"><span><strong>${trip.groupSize || 1}</strong> travellers planned</span><span><strong>${pulse.active.length}</strong> activities</span><span><strong>${escape(trip.budget || 'Not set')}</strong> budget per person</span></div>${pulse.conflicts.length || pulse.unscheduled || pulse.missingTimes ? `<div class="xp-brief-notice">To review: ${[pulse.conflicts.length ? pulse.conflicts.length + ' time overlaps' : '', pulse.unscheduled ? pulse.unscheduled + ' unscheduled activities' : '', pulse.missingTimes ? pulse.missingTimes + ' missing start times' : ''].filter(Boolean).join(' · ')}.</div>` : ''}${days.length ? days.map(day => `<section class="xp-brief-day"><h2>${day > 0 ? `Day ${day}` : 'Still to schedule'}</h2>${active.filter(stop => stop.dayNumber === day).map(stop => `<div class="xp-brief-stop"><time>${parseTime(stop.time) !== null ? escape(stop.time) : 'Time TBD'}</time><div><h3>${escape(stop.name)} <span>${stop.status === 'CONFIRMED' ? 'Confirmed' : 'Proposed'}</span></h3>${stop.location ? `<p>${escape(stop.location)}</p>` : ''}<small>${duration(stop) !== null ? duration(stop) + ' min' : 'Duration TBD'}${stop.estimatedCostPerPerson != null ? ' · recorded estimate: ' + escape(stop.estimatedCostPerPerson) + ' / person' : ''}</small>${stop.note ? `<p class="xp-brief-note">${escape(stop.note)}</p>` : ''}</div></div>`).join('')}</section>`).join('') : '<p class="xp-brief-empty">Your itinerary is waiting for its first place. Choose a few favourites in Discover.</p>'}<footer>Private trip brief · Generated ${escape(new Date().toLocaleDateString('en-AU'))}<br>Plans and estimates only. Verify opening hours, bookings and transport before departure.</footer></article>`;
        document.body.appendChild(dialog);
        dialog.querySelector('[data-brief="close"]').onclick = () => dialog.close();
        dialog.querySelector('[data-brief="print"]').onclick = () => window.print();
        dialog.addEventListener('click', event => { if (event.target === dialog) dialog.close(); });
        dialog.addEventListener('close', () => { document.body.classList.remove('xp-print-brief'); dialog.remove(); });
        document.body.classList.add('xp-print-brief'); dialog.showModal();
    }

    if (typeof window !== 'undefined') window.TripExperience = { render, computePulse, showBrief };
    if (typeof module !== 'undefined' && module.exports) module.exports = { parseTime, dateNumber, duration, tripDays, computePulse, previewPlan, tripCities, allowedDays, alreadyAdded };
})();
