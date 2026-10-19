/* The calendar is a view of persisted itinerary stops. No separate event store is used. */
(function () {
    'use strict';
    const CATEGORIES = [
        ['ACTIVITY', 'Activities'], ['FOOD', 'Food & drink'], ['STAY', 'Stays'],
        ['TRANSPORT', 'Transport'], ['MISC', 'Other']
    ];
    const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
    const state = { tripId: null, month: null, selected: null, view: 'month', category: 'ALL', detail: null, options: {}, container: null };
    const escape = value => String(value ?? '').replace(/[&<>"']/g, char => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[char]));
    const pad = value => String(value).padStart(2, '0');
    const dateKey = date => `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
    const addDays = (date, days) => new Date(date.getFullYear(), date.getMonth(), date.getDate() + days, 12);
    const daysBetween = (a, b) => Math.round((Date.UTC(b.getFullYear(), b.getMonth(), b.getDate()) - Date.UTC(a.getFullYear(), a.getMonth(), a.getDate())) / 86400000);
    const firstOfMonth = date => new Date(date.getFullYear(), date.getMonth(), 1, 12);
    const dateLabel = (date, options = { weekday: 'long', month: 'long', day: 'numeric' }) => date.toLocaleDateString('en-AU', options);
    const category = stop => CATEGORIES.some(([key]) => key === stop.category) ? stop.category : 'ACTIVITY';
    const categoryLabel = key => (CATEGORIES.find(([value]) => value === key) || CATEGORIES[0])[1];
    const icon = (name, size = 18) => `<svg width="${size}" height="${size}" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${({ calendar: '<rect x="3" y="5" width="18" height="16" rx="3"/><path d="M16 3v4M8 3v4M3 11h18"/>', left: '<path d="m14 6-6 6 6 6"/>', right: '<path d="m10 6 6 6-6 6"/>', plus: '<path d="M12 5v14M5 12h14"/>', download: '<path d="M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5"/>', pin: '<path d="M20 10c0 6-8 12-8 12S4 16 4 10a8 8 0 1 1 16 0Z"/><circle cx="12" cy="10" r="2.5"/>', close: '<path d="m6 6 12 12M18 6 6 18"/>', clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>' })[name] || ''}</svg>`;

    function parseDate(value) {
        const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value || '');
        if (!match) return null;
        const date = new Date(+match[1], +match[2] - 1, +match[3], 12);
        return date.getFullYear() === +match[1] && date.getMonth() === +match[2] - 1 && date.getDate() === +match[3] ? date : null;
    }

    function legacyStart(value) {
        const months = ['january', 'february', 'march', 'april', 'may', 'june', 'july', 'august', 'september', 'october', 'november', 'december'];
        const dayFirst = /^(\d{1,2})(?:\s*[-–—]\s*\d{1,2})?\s+([a-z]+)(?:,?\s+(\d{4}))?/i.exec(value || '');
        const monthFirst = /^([a-z]+)\s+(\d{1,2})(?:\s*[-–—]\s*\d{1,2})?(?:,?\s+(\d{4}))?/i.exec(value || '');
        if (!dayFirst && !monthFirst) return null;
        const day = dayFirst ? dayFirst[1] : monthFirst[2];
        const monthName = dayFirst ? dayFirst[2] : monthFirst[1];
        const year = (dayFirst || monthFirst)[3] || new Date().getFullYear();
        const month = months.findIndex(name => name === monthName.toLowerCase() || name.slice(0, 3) === monthName.toLowerCase());
        return month < 0 ? null : parseDate(`${year}-${pad(month + 1)}-${pad(day)}`);
    }

    function tripRange(detail) {
        const trip = detail.trip;
        const start = parseDate(trip.rawStartDate) || legacyStart(trip.dates);
        if (!start) return { start: null, end: null, inferred: false };
        let end = parseDate(trip.rawEndDate);
        if (!end) {
            const range = /^(\d{1,2})\s*[-–—]\s*(\d{1,2})\s+[a-z]+/i.exec(trip.dates || '');
            const lastDay = Math.max(1, ...(detail.itinerary || []).map(stop => Number(stop.dayNumber) || 0));
            end = addDays(start, range && +range[2] >= +range[1] ? Math.max(+range[2] - +range[1], lastDay - 1) : lastDay - 1);
        }
        return { start, end: end < start ? start : end, inferred: !parseDate(trip.rawStartDate) };
    }

    function timeMinutes(time) {
        const match = /^(\d{1,2}):(\d{2})(?::(\d{2}))?\s*(am|pm)?$/i.exec((time || '').trim());
        if (!match || +match[2] > 59 || (match[3] && +match[3] > 59)) return 9 * 60;
        let hour = +match[1];
        if (match[4]) {
            if (hour < 1 || hour > 12) return 9 * 60;
            hour = hour % 12 + (match[4].toLowerCase() === 'pm' ? 12 : 0);
        }
        return hour < 24 ? hour * 60 + +match[2] : 9 * 60;
    }

    function timeLabel(minutes) {
        const withinDay = ((minutes % 1440) + 1440) % 1440;
        return `${pad(Math.floor(withinDay / 60))}:${pad(withinDay % 60)}`;
    }

    function durationMinutes(stop) {
        if (Number(stop.duration) > 0) return Number(stop.duration);
        if (stop.endTime) {
            const duration = timeMinutes(stop.endTime) - timeMinutes(stop.time);
            if (duration !== 0) return duration > 0 ? duration : duration + 1440;
        }
        return 60;
    }

    function eventsForDate(detail, date, selectedCategory = 'ALL') {
        const range = tripRange(detail);
        if (!range.start) return [];
        const dayStart = daysBetween(range.start, date) * 1440;
        return (detail.itinerary || []).filter(stop => {
            if (stop.dayNumber < 1 || stop.status === 'DISCARDED') return false;
            if (selectedCategory !== 'ALL' && category(stop) !== selectedCategory) return false;
            const start = (stop.dayNumber - 1) * 1440 + timeMinutes(stop.time);
            return start < dayStart + 1440 && start + durationMinutes(stop) > dayStart;
        }).sort((a, b) => (a.dayNumber - b.dayNumber) * 1440 + timeMinutes(a.time) - timeMinutes(b.time) || (a.orderIndex || 0) - (b.orderIndex || 0));
    }

    function eventsOn(date, range = tripRange(state.detail), filtered = true) {
        return eventsForDate(state.detail, date, filtered ? state.category : 'ALL');
    }

    function isTripDay(date, range) {
        return !!range.start && date >= range.start && date <= range.end;
    }

    function eventTimes(stop, date, range) {
        const startDay = addDays(range.start, stop.dayNumber - 1);
        const start = timeMinutes(stop.time);
        const end = start + durationMinutes(stop);
        const offset = daysBetween(startDay, date);
        if (offset > 0) return end > (offset + 1) * 1440 ? 'Continues all day' : `Until ${timeLabel(end)}`;
        return `${timeLabel(start)} – ${timeLabel(end)}${end >= 1440 ? ` (+${Math.floor(end / 1440)}d)` : ''}`;
    }

    function eventCard(stop, date, range, compact = false) {
        const key = category(stop).toLowerCase();
        if (compact) return `<button type="button" class="cal-event-chip cal-${key}" data-cal-action="event" data-id="${stop.id}" title="${escape(eventTimes(stop, date, range) + ' · ' + stop.name)}"><span>${timeLabel(timeMinutes(stop.time))}</span><b>${escape(stop.name)}</b></button>`;
        return `<button type="button" class="cal-event-card cal-${key}" data-cal-action="event" data-id="${stop.id}">
            <span class="cal-event-time">${icon('clock', 14)} ${escape(eventTimes(stop, date, range))}<span class="cal-event-status ${stop.status === 'CONFIRMED' ? 'is-confirmed' : ''}">${stop.status === 'CONFIRMED' ? 'Confirmed' : 'Proposed'}</span></span>
            <strong>${escape(stop.name || 'Untitled activity')}</strong>
            ${stop.location ? `<span class="cal-event-location">${icon('pin', 13)} ${escape(stop.location)}</span>` : ''}
            ${stop.note ? `<span class="cal-event-note">${escape(stop.note)}</span>` : ''}
            <span class="cal-event-bottom"><span class="cal-category-tag">${categoryLabel(category(stop))}</span><span>${state.options.readOnly ? 'View details' : 'Edit activity'} ↗</span></span>
        </button>`;
    }

    function renderMonth(range) {
        const month = state.month;
        const first = addDays(month, -((month.getDay() + 6) % 7));
        const last = new Date(month.getFullYear(), month.getMonth() + 1, 0, 12);
        const count = Math.ceil((daysBetween(first, last) + 1) / 7) * 7;
        const today = dateKey(new Date());
        return `<div class="cal-weekdays" aria-hidden="true">${WEEKDAYS.map(day => `<span>${day}</span>`).join('')}</div>
            <div class="cal-month-grid" aria-label="${escape(dateLabel(month, { month: 'long', year: 'numeric' }))}">
            ${Array.from({ length: count }, (_, index) => {
                const date = addDays(first, index), key = dateKey(date), events = eventsOn(date, range);
                const inTrip = isTripDay(date, range), selected = key === state.selected;
                return `<div class="cal-day ${date.getMonth() !== month.getMonth() ? 'is-outside' : ''} ${inTrip ? 'is-trip-day' : ''} ${selected ? 'is-selected' : ''}">
                    <button type="button" class="cal-day-select ${key === today ? 'is-today' : ''}" data-cal-action="day" data-date="${key}" aria-label="${escape(dateLabel(date) + ', ' + events.length + ' activities')}" aria-pressed="${selected}"><span>${date.getDate()}</span>${inTrip ? `<small>D${daysBetween(range.start, date) + 1}</small>` : ''}</button>
                    <div class="cal-cell-events">${events.slice(0, 2).map(stop => eventCard(stop, date, range, true)).join('')}${events.length > 2 ? `<button type="button" class="cal-more" data-cal-action="day" data-date="${key}">+${events.length - 2} more</button>` : ''}</div>
                    ${events.length ? `<span class="cal-mobile-dots" aria-hidden="true">${events.slice(0, 3).map(stop => `<i class="cal-${category(stop).toLowerCase()}"></i>`).join('')}</span>` : ''}
                </div>`;
            }).join('')}</div>`;
    }

    function renderAgenda(range) {
        const end = new Date(state.month.getFullYear(), state.month.getMonth() + 1, 0, 12);
        const rows = [];
        for (let date = state.month; date <= end; date = addDays(date, 1)) {
            const events = eventsOn(date, range);
            if (!events.length) continue;
            rows.push(`<section class="cal-agenda-day"><button type="button" class="cal-agenda-date" data-cal-action="day" data-date="${dateKey(date)}"><small>${dateLabel(date, { weekday: 'short' })}</small><strong>${date.getDate()}</strong><span>${isTripDay(date, range) ? `Day ${daysBetween(range.start, date) + 1}` : ''}</span></button><div>${events.map(stop => eventCard(stop, date, range)).join('')}</div></section>`);
        }
        return `<div class="cal-agenda">${rows.join('') || `<div class="cal-empty">${icon('calendar', 36)}<h3>No activities this month</h3><p>${state.category === 'ALL' ? 'Your scheduled trip activities will appear here.' : 'Try another category to see more of your trip.'}</p><button class="cal-button" data-cal-action="trip-start">Go to trip dates</button></div>`}</div>`;
    }

    function renderDay(range) {
        const date = parseDate(state.selected), events = eventsOn(date, range), allEvents = eventsOn(date, range, false);
        const inTrip = isTripDay(date, range);
        return `<aside class="cal-day-panel" aria-label="Selected day activities"><div class="cal-day-heading"><span class="cal-eyebrow">${inTrip ? `DAY ${daysBetween(range.start, date) + 1} OF YOUR TRIP` : 'YOUR SCHEDULE'}</span><h3>${dateLabel(date, { weekday: 'long' })}</h3><p>${dateLabel(date, { month: 'long', day: 'numeric', year: 'numeric' })}</p></div>
            <div class="cal-day-summary"><span>${events.length} ${events.length === 1 ? 'activity' : 'activities'}</span><span>${allEvents.filter(stop => stop.status === 'CONFIRMED').length} confirmed</span></div>
            <div class="cal-day-events">${events.map(stop => eventCard(stop, date, range)).join('') || `<div class="cal-empty cal-day-empty">${icon('calendar', 30)}<h4>${state.category !== 'ALL' && allEvents.length ? 'No matching activities' : inTrip ? 'A little room to explore' : 'Outside your trip dates'}</h4><p>${state.category !== 'ALL' && allEvents.length ? 'Choose another category to see this day’s plans.' : inTrip ? 'Add an activity and make this day your own.' : 'Select a highlighted date to plan your trip.'}</p></div>`}</div>
            ${!state.options.readOnly && inTrip ? `<button type="button" class="cal-button cal-primary cal-add-day" data-cal-action="add">${icon('plus', 16)} Add an activity</button>` : ''}
            ${state.options.readOnly ? '<p class="cal-readonly">You have view-only access to this trip.</p>' : ''}
        </aside>`;
    }

    function render(container, detail, options = {}) {
        if (!container || !detail?.trip) return;
        const changedTrip = state.tripId !== detail.trip.id;
        state.container = container;
        state.detail = detail;
        state.options = options;
        const range = tripRange(detail);
        if (changedTrip) {
            state.tripId = detail.trip.id;
            const today = parseDate(dateKey(new Date()));
            const selected = isTripDay(today, range) ? today : range.start || today;
            state.month = firstOfMonth(selected);
            state.selected = dateKey(selected);
            state.category = 'ALL';
        }
        // Background trip refreshes must not throw away an unfinished edit.
        if (!changedTrip && container.querySelector('.cal-dialog[open]')) return;
        const scheduled = (detail.itinerary || []).filter(stop => stop.dayNumber > 0 && stop.status !== 'DISCARDED');
        const backlog = (detail.itinerary || []).filter(stop => stop.dayNumber === 0 && stop.status !== 'DISCARDED').length;
        container.innerHTML = `<section class="trip-calendar">
            <div class="cal-page-heading"><div><span class="cal-eyebrow">MAKE TIME FOR WHAT MATTERS</span><h2>Your trip, at a glance.</h2><p>${scheduled.length} planned ${scheduled.length === 1 ? 'activity' : 'activities'}${backlog ? ` · ${backlog} unscheduled` : ''}${range.start ? ` · ${dateLabel(range.start, { day: 'numeric', month: 'short' })} – ${dateLabel(range.end, { day: 'numeric', month: 'short', year: 'numeric' })}` : ''}</p></div><button type="button" class="cal-button" data-cal-action="export" ${!range.start || !scheduled.length ? 'disabled' : ''}>${icon('download', 16)} Export .ics</button></div>
            ${!range.start ? `<div class="cal-no-dates">${icon('calendar', 48)}<h3>Give your trip a date</h3><p>Add your travel dates to see your itinerary on the calendar.</p>${!options.readOnly && options.editTripDates ? '<button class="cal-button cal-primary" data-cal-action="edit-dates">Set trip dates</button>' : '<p>The trip owner can add travel dates in trip settings.</p>'}</div>` : `
            ${range.inferred ? `<div class="cal-date-notice">Dates use the trip summary${!(/\b\d{4}\b/.test(detail.trip.dates || '')) ? ` and ${range.start.getFullYear()}` : ''}. ${!options.readOnly && options.editTripDates ? '<button type="button" data-cal-action="edit-dates">Set exact travel dates</button>' : 'Ask the owner to confirm the travel dates.'}</div>` : ''}
            <div class="cal-layout"><div class="cal-main"><div class="cal-toolbar"><div class="cal-month-nav"><button type="button" class="cal-icon-button" data-cal-action="prev" aria-label="Previous month">${icon('left')}</button><h3 aria-live="polite">${dateLabel(state.month, { month: 'long', year: 'numeric' })}</h3><button type="button" class="cal-icon-button" data-cal-action="next" aria-label="Next month">${icon('right')}</button><button type="button" class="cal-today" data-cal-action="today">Today</button></div><div class="cal-view-toggle" aria-label="Calendar view"><button type="button" data-cal-action="view" data-view="month" class="${state.view === 'month' ? 'active' : ''}" aria-pressed="${state.view === 'month'}">Month</button><button type="button" data-cal-action="view" data-view="agenda" class="${state.view === 'agenda' ? 'active' : ''}" aria-pressed="${state.view === 'agenda'}">Agenda</button></div></div>
            <div class="cal-filters" aria-label="Filter activities by category">${[['ALL', 'All activities'], ...CATEGORIES].map(([key, label]) => `<button type="button" class="cal-filter ${state.category === key ? 'active' : ''}" data-cal-action="filter" data-category="${key}" aria-pressed="${state.category === key}">${key !== 'ALL' ? `<i class="cal-${key.toLowerCase()}"></i>` : ''}${label}</button>`).join('')}</div>
            ${state.view === 'month' ? renderMonth(range) : renderAgenda(range)}<div class="cal-footer"><span><i></i> Your travel dates</span><button type="button" data-cal-action="trip-start">Back to trip dates ↗</button><span>Times are local to the destination</span></div></div>${renderDay(range)}</div>`}
        </section>`;
        container.querySelector('.trip-calendar').addEventListener('click', handleClick);
    }

    function redraw() { render(state.container, state.detail, state.options); }
    function notify(message) { if (state.options.notify) state.options.notify(message); }

    async function exportCalendar(button) {
        button.disabled = true;
        try {
            const response = await fetch(`/api/trips/${state.tripId}/calendar`, { credentials: 'same-origin' });
            if (!response.ok) {
                const error = await response.json().catch(() => ({}));
                throw new Error(error.error || 'Could not export calendar. Please try again.');
            }
            const url = URL.createObjectURL(await response.blob());
            const link = document.createElement('a');
            link.href = url;
            link.download = `${(state.detail.trip.title || 'trip').replace(/[^a-z0-9 -]/gi, '').trim() || 'trip'}.ics`;
            document.body.appendChild(link); link.click(); link.remove();
            setTimeout(() => URL.revokeObjectURL(url), 1000);
            notify('Calendar exported. Import it into Apple, Google, or Outlook Calendar.');
        } catch (error) { notify(error.message); }
        finally { button.disabled = false; }
    }

    function handleClick(event) {
        const button = event.target.closest('[data-cal-action]');
        if (!button) return;
        const action = button.dataset.calAction;
        if (action === 'prev' || action === 'next') state.month = new Date(state.month.getFullYear(), state.month.getMonth() + (action === 'next' ? 1 : -1), 1, 12);
        else if (action === 'today' || action === 'trip-start') {
            const date = action === 'today' ? parseDate(dateKey(new Date())) : tripRange(state.detail).start;
            state.month = firstOfMonth(date); state.selected = dateKey(date);
        } else if (action === 'day') {
            state.selected = button.dataset.date;
            state.month = firstOfMonth(parseDate(state.selected));
        } else if (action === 'view') state.view = button.dataset.view;
        else if (action === 'filter') state.category = button.dataset.category;
        else if (action === 'export') return exportCalendar(button);
        else if (action === 'edit-dates') return state.options.editTripDates?.();
        else if (action === 'add') return openEditor();
        else if (action === 'event') return openEditor((state.detail.itinerary || []).find(stop => String(stop.id) === button.dataset.id));
        redraw();
    }

    function openEditor(stop = null) {
        if (!stop && state.options.readOnly) return;
        const range = tripRange(state.detail), readOnly = !!state.options.readOnly;
        const date = stop ? addDays(range.start, stop.dayNumber - 1) : parseDate(state.selected);
        const dialog = document.createElement('dialog');
        dialog.className = 'cal-dialog';
        dialog.setAttribute('aria-labelledby', 'calDialogTitle');
        dialog.innerHTML = `<form class="cal-editor"><div class="cal-dialog-heading"><div><span class="cal-eyebrow">${escape(state.detail.trip.city || 'YOUR TRIP')}</span><h3 id="calDialogTitle">${stop ? readOnly ? 'Activity details' : 'Edit activity' : 'A new adventure'}</h3></div><button type="button" class="cal-icon-button cal-close" aria-label="Close activity">${icon('close')}</button></div>
            <fieldset ${readOnly ? 'disabled' : ''}>
            <label>Activity name<input name="name" required maxlength="255" placeholder="e.g. Explore the old town" value="${escape(stop?.name || '')}"></label>
            <div class="cal-form-row"><label>Date<input name="date" type="date" required min="${dateKey(range.start)}" max="${dateKey(range.end)}" value="${dateKey(date)}"></label><label>Start time<input name="time" type="time" required value="${timeLabel(timeMinutes(stop?.time))}"></label></div>
            <div class="cal-form-row"><label>Category<select name="category">${CATEGORIES.map(([key, label]) => `<option value="${key}" ${key === category(stop || {}) ? 'selected' : ''}>${label}</option>`).join('')}</select></label><label>Duration (minutes)<input name="duration" type="number" min="5" max="43200" step="1" required value="${stop ? durationMinutes(stop) : 60}"></label></div>
            <label>Notes<textarea name="note" rows="3" maxlength="255" placeholder="Reservation details, meeting point, or anything worth remembering">${escape(stop?.note || '')}</textarea></label>
            <div class="cal-form-row"><label>Cost per person<input name="cost" type="number" min="0" max="10000000" step="0.01" placeholder="Optional" value="${escape(stop?.estimatedCostPerPerson ?? '')}"></label>${stop ? `<label>Status<select name="status"><option value="PROPOSED" ${stop.status !== 'CONFIRMED' ? 'selected' : ''}>Proposed</option><option value="CONFIRMED" ${stop.status === 'CONFIRMED' ? 'selected' : ''}>Confirmed</option></select></label>` : '<div class="cal-form-help">New activities are proposed to your group. You can confirm them after saving.</div>'}</div>
            </fieldset><p class="cal-form-error" role="alert" hidden></p><div class="cal-dialog-actions">${stop && !readOnly ? '<button type="button" class="cal-delete">Delete activity</button>' : '<span></span>'}<div><button type="button" class="cal-button cal-close">${readOnly ? 'Close' : 'Cancel'}</button>${!readOnly ? `<button type="submit" class="cal-button cal-primary">${stop ? 'Save changes' : 'Add activity'}</button>` : ''}</div></div></form>`;
        state.container.querySelector('.trip-calendar').appendChild(dialog);
        const close = () => { if (!busy) dialog.close(); };
        dialog.querySelectorAll('.cal-close').forEach(button => button.onclick = close);
        dialog.addEventListener('close', () => { dialog.remove(); redraw(); });
        dialog.addEventListener('click', event => { if (event.target === dialog) close(); });
        const form = dialog.querySelector('form');
        const showError = message => { const error = dialog.querySelector('.cal-form-error'); error.textContent = message; error.hidden = false; };
        let busy = false;
        const setBusy = value => {
            busy = value;
            dialog.querySelector('fieldset').disabled = value || readOnly;
            dialog.querySelectorAll('button').forEach(button => button.disabled = value);
        };
        dialog.addEventListener('cancel', event => { if (busy) event.preventDefault(); });
        const refresh = async () => {
            if (state.options.refresh) state.detail = await state.options.refresh();
            else state.detail = await state.options.api(`/api/trips/${state.tripId}`);
        };
        form.addEventListener('submit', async event => {
            event.preventDefault();
            if (busy || readOnly || !form.reportValidity()) return;
            const values = new FormData(form), chosen = parseDate(values.get('date'));
            if (!chosen || !isTripDay(chosen, range)) return showError('Choose a date within your trip. Update the trip dates first to extend your stay.');
            const name = values.get('name').trim();
            if (!name) return showError('Enter an activity name.');
            const body = { name, dayNumber: daysBetween(range.start, chosen) + 1, time: values.get('time'), duration: Number(values.get('duration')), category: values.get('category'), note: values.get('note').trim(), estimatedCostPerPerson: values.get('cost') === '' ? null : Number(values.get('cost')) };
            setBusy(true);
            try {
                if (stop) {
                    body.clearEstimatedCostPerPerson = values.get('cost') === '';
                    await state.options.api(`/api/trips/itinerary/${stop.id}`, { method: 'PUT', body: JSON.stringify(body) });
                    const status = values.get('status');
                    if (status !== stop.status) await state.options.api(`/api/trips/itinerary/${stop.id}/status`, { method: 'PUT', body: JSON.stringify({ status }) });
                } else {
                    // This endpoint accepts Map<String,String>; send the established wire format.
                    const payload = Object.fromEntries(Object.entries(body).map(([key, value]) => [key, value == null ? null : String(value)]));
                    await state.options.api(`/api/trips/${state.tripId}/itinerary/propose`, { method: 'POST', body: JSON.stringify(payload) });
                }
                await refresh();
                state.selected = dateKey(chosen); state.month = firstOfMonth(chosen);
                notify(stop ? 'Activity updated' : 'Activity added to your calendar');
                dialog.close();
            } catch (error) { showError(error.message || 'Could not save this activity.'); }
            finally { setBusy(false); }
        });
        const deleteButton = dialog.querySelector('.cal-delete');
        if (deleteButton) deleteButton.onclick = async () => {
            if (busy || !window.confirm(`Delete “${stop.name}” from your trip?`)) return;
            setBusy(true);
            try {
                await state.options.api(`/api/trips/itinerary/${stop.id}`, { method: 'DELETE' });
                await refresh(); notify('Activity deleted'); dialog.close();
            } catch (error) { showError(error.message || 'Could not delete this activity.'); }
            finally { setBusy(false); }
        };
        dialog.showModal();
        if (!readOnly) dialog.querySelector('[name="name"]').focus();
    }

    window.TripCalendar = { render };
    // Expose deterministic date helpers only in Node for regression tests; browsers get the UI API above.
    if (typeof module !== 'undefined' && module.exports) module.exports = { parseDate, dateKey, addDays, daysBetween, legacyStart, tripRange, timeMinutes, durationMinutes, eventsForDate };
})();
