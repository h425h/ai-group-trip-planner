/* Destination discovery and planning insights use the same saved itinerary as the calendar. */
(function () {
    'use strict';
    const escape = value => String(value ?? '').replace(/[&<>"']/g, char => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[char]));
    const normalize = value => String(value || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().toLowerCase();
    const pad = number => String(number).padStart(2, '0');
    const timeLabel = minute => `${pad(Math.floor(minute / 60))}:${pad(minute % 60)}`;
    const safeImage = value => typeof value === 'string' && (/^https:\/\//i.test(value) || /^\/(?!\/)/.test(value)) ? value : '/images/custom-destination.svg';
    const safeLink = value => /^https:\/\//i.test(value || '') ? value : '';
    const state = { host: null, container: null, detail: null, options: {}, catalog: null, tripId: null, cityId: null, category: 'ALL', error: '', version: 0 };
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
        return `<section class="xp-pulse" aria-label="Trip Pulse"><div class="xp-pulse-head"><div><h2>Trip Pulse <span class="xp-live">Live</span></h2></div><button type="button" class="xp-button" data-xp="brief">Travel brief ↗</button></div>
            <div class="xp-metrics"><div><strong>${pulse.active.length}</strong><span>Places in your plan</span></div><div><strong>${pulse.plannedDays}<small> / ${pulse.totalDays || '—'}</small></strong><span>Days with activities</span></div><div><strong>${pulse.unconfirmed}</strong><span>Awaiting your decision</span></div><div class="${pulse.conflicts.length ? 'xp-needs-attention' : ''}"><strong>${pulse.conflicts.length}</strong><span>Time overlaps</span></div></div>
            ${pulse.totalDays ? `<div class="xp-progress" role="progressbar" aria-label="Days with activities" aria-valuenow="${pulse.plannedDays}" aria-valuemin="0" aria-valuemax="${pulse.totalDays}"><i style="width:${Math.min(100, pulse.plannedDays / pulse.totalDays * 100)}%"></i></div>` : ''}
            ${issues.length ? `<ul class="xp-insights">${issues.join('')}</ul>` : `<p class="xp-positive">${pulse.active.length ? 'No time overlaps detected among scheduled activities.' : 'No activities added yet.'}</p>`}
        </section>`;
    }

    function draw() {
        const { container, detail } = state;
        if (!container || !container.isConnected) return;
        const cities = state.catalog ? tripCities(detail, state.catalog) : [];
        const city = cities.find(item => item.id === state.cityId) || cities[0];
        if (city) state.cityId = city.id;
        let body = '';
        if (!state.catalog) body = `<div class="xp-empty"><h3>${state.error ? 'Destination library unavailable' : 'Loading destinations…'}</h3><p>${escape(state.error || 'Loading the curated library.')}</p>${state.error ? '<button class="xp-button" data-xp="retry">Try again</button>' : ''}</div>`;
        else if (!city) body = `<div class="xp-empty"><h3>Start planning your trip</h3><p>No curated recommendations for this destination yet. Add an inspiration or propose an activity in Itinerary.</p><button class="xp-button xp-primary" data-xp="inspire">Add your inspiration →</button></div>`;
        else {
            const attractions = city.attractions || [];
            const categories = [...new Set(attractions.map(attraction => attraction.category || 'ACTIVITY'))];
            const labels = { ACTIVITY: 'Sights & experiences', FOOD: 'Food & drink', STAY: 'Stays', TRANSPORT: 'Transport', MISC: 'Other' };
            const shown = attractions.filter(attraction => state.category === 'ALL' || (attraction.category || 'ACTIVITY') === state.category);
            body = `<section class="xp-discover"><div class="xp-section-heading"><div><h2>Explore ${escape(city.name)}</h2></div>${cities.length > 1 ? `<label class="xp-destination-select">Destination<select data-xp-input="city" aria-label="Discovery destination">${cities.map(item => `<option value="${escape(item.id)}" ${item.id === city.id ? 'selected' : ''}>${escape(item.name)}</option>`).join('')}</select></label>` : ''}</div>
                <div class="xp-destination-story"><img src="${escape(safeImage(city.photo?.url))}" alt="${escape(city.photo?.caption || city.name)}" loading="lazy"><div><span class="xp-eyebrow">${escape(city.country)} · ${attractions.length} CURATED PLACES</span><h3>${escape(city.name)}</h3><p>${escape(city.description)}</p>${photoCredit(city.photo)}</div></div>
                <div class="xp-discovery-toolbar"><div class="xp-filter-list">${categories.length > 1 ? `<button class="xp-chip ${state.category === 'ALL' ? 'is-active' : ''}" data-xp="filter" data-category="ALL">All places</button>${categories.map(category => `<button class="xp-chip ${state.category === category ? 'is-active' : ''}" data-xp="filter" data-category="${escape(category)}">${escape(labels[category] || category)}</button>`).join('')}` : `<span>${attractions.length} curated places</span>`}</div></div>
                <div class="xp-attractions">${shown.map(attraction => {
                    const added = alreadyAdded(detail, city, attraction);
                    return `<article class="xp-place ${added ? 'is-added' : ''}"><div class="xp-place-image"><img src="${escape(safeImage(attraction.photo?.url))}" alt="${escape(attraction.photo?.caption || attraction.name)}" loading="lazy">${photoCredit(attraction.photo)}<span class="xp-duration">${attraction.duration || 60} min suggested</span></div><div class="xp-place-body"><span class="xp-place-category">${escape(labels[attraction.category] || 'Sights & experiences')}</span><h3>${escape(attraction.name)}</h3><p>${escape(attraction.description)}</p><div class="xp-place-footer">${Number.isFinite(attraction.latitude) && Number.isFinite(attraction.longitude) ? `<a href="https://www.google.com/maps/search/?api=1&query=${encodeURIComponent(attraction.name + ', ' + city.name)}" target="_blank" rel="noopener noreferrer">See on map ↗</a>` : '<span></span>'}${added ? '<span class="xp-in-itinerary">Already in itinerary</span>' : ''}</div></div></article>`;
                }).join('')}</div>
                </section>`;
        }
        container.innerHTML = `<div class="trip-experience">${renderPulse(detail)}${body}</div>`;
        container.querySelectorAll('img').forEach(image => { image.onerror = () => { image.onerror = null; image.src = '/images/custom-destination.svg'; image.alt += ' · photo unavailable'; }; });
        container.querySelectorAll('[data-xp]').forEach(button => button.addEventListener('click', () => action(button.dataset.xp, button.dataset)));
        container.querySelectorAll('[data-xp-input]').forEach(input => input.addEventListener('change', () => {
            if (input.dataset.xpInput === 'city') { state.cityId = input.value; state.category = 'ALL'; }
            state.error = ''; draw();
        }));
    }

    function action(name, data = {}) {
        if (['calendar', 'itinerary', 'inspire'].includes(name)) return state.options.onNavigate?.(name);
        if (name === 'brief') return showBrief(state.detail);
        if (name === 'retry') { catalogPromise = null; state.error = ''; return render(state.host, state.detail, state.options); }
        if (name === 'filter') { state.category = data.category; draw(); }
    }

    async function render(container, detail, options = {}) {
        const version = ++state.version;
        if (state.tripId !== detail.trip.id) {
            state.tripId = detail.trip.id; state.cityId = null; state.category = 'ALL'; state.error = '';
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
        dialog.innerHTML = `<div class="xp-brief-controls"><span>Your travel brief</span><div><button class="xp-button" data-brief="print">Print / save PDF</button><button class="xp-button" data-brief="close" aria-label="Close travel brief">Close ×</button></div></div><article class="xp-brief-paper"><header><h1 id="xp-brief-title">${escape(trip.title)}</h1><p>${escape(trip.city)}${trip.country ? ', ' + escape(trip.country) : ''} · ${escape(trip.dates || '')}</p></header><div class="xp-brief-facts"><span><strong>${trip.groupSize || 1}</strong> travellers planned</span><span><strong>${pulse.active.length}</strong> activities</span><span><strong>${escape(trip.budget || 'Not set')}</strong> budget per person</span></div>${pulse.conflicts.length || pulse.unscheduled || pulse.missingTimes ? `<div class="xp-brief-notice">To review: ${[pulse.conflicts.length ? pulse.conflicts.length + ' time overlaps' : '', pulse.unscheduled ? pulse.unscheduled + ' unscheduled activities' : '', pulse.missingTimes ? pulse.missingTimes + ' missing start times' : ''].filter(Boolean).join(' · ')}.</div>` : ''}${days.length ? days.map(day => `<section class="xp-brief-day"><h2>${day > 0 ? `Day ${day}` : 'Still to schedule'}</h2>${active.filter(stop => stop.dayNumber === day).map(stop => `<div class="xp-brief-stop"><time>${parseTime(stop.time) !== null ? escape(stop.time) : 'Time TBD'}</time><div><h3>${escape(stop.name)} <span>${stop.status === 'CONFIRMED' ? 'Confirmed' : 'Proposed'}</span></h3>${stop.location ? `<p>${escape(stop.location)}</p>` : ''}<small>${duration(stop) !== null ? duration(stop) + ' min' : 'Duration TBD'}${stop.estimatedCostPerPerson != null ? ' · recorded estimate: ' + escape(stop.estimatedCostPerPerson) + ' / person' : ''}</small>${stop.note ? `<p class="xp-brief-note">${escape(stop.note)}</p>` : ''}</div></div>`).join('')}</section>`).join('') : '<p class="xp-brief-empty">Your itinerary has no activities yet.</p>'}<footer>Private trip brief · Generated ${escape(new Date().toLocaleDateString('en-AU'))}<br>Plans and estimates only. Verify opening hours, bookings and transport before departure.</footer></article>`;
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
