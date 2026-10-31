const assert = require('node:assert/strict');
const test = require('node:test');
global.window = {};
const { parseDate, dateKey, addDays, daysBetween, legacyStart, tripRange, timeMinutes, durationMinutes, eventsForDate } = require('../../main/resources/static/calendar.js');

test('date parsing rejects impossible dates and preserves leap days', () => {
    assert.equal(parseDate('2026-02-29'), null);
    assert.equal(parseDate('2026-13-01'), null);
    assert.equal(parseDate('2026-01-32'), null);
    assert.equal(dateKey(parseDate('2028-02-29')), '2028-02-29');
});

test('calendar arithmetic is stable over daylight saving changes and year boundaries', () => {
    const date = parseDate('2026-10-03');
    assert.equal(daysBetween(date, addDays(date, 2)), 2);
    assert.equal(dateKey(addDays(parseDate('2026-12-31'), 1)), '2027-01-01');
});

test('legacy dates respect explicit years and otherwise use the current calendar year', () => {
    assert.equal(dateKey(legacyStart('6-11 July 2027')), '2027-07-06');
    assert.equal(dateKey(legacyStart('6–11 Jul')), `${new Date().getFullYear()}-07-06`);
    assert.equal(dateKey(legacyStart('July 6-11, 2027')), '2027-07-06');
    assert.equal(legacyStart('Dates TBD'), null);
    assert.equal(legacyStart('31 February'), null);
});

test('the trip range uses stored exact dates rather than the number of events', () => {
    const range = tripRange({ trip: { rawStartDate:'2026-10-16', rawEndDate:'2026-10-19' }, itinerary: [] });
    assert.equal(dateKey(range.start), '2026-10-16');
    assert.equal(dateKey(range.end), '2026-10-19');
    assert.equal(range.inferred, false);
    const legacy = tripRange({ trip: { dates:'6-11 July 2027' }, itinerary: [{ dayNumber: 2 }] });
    assert.equal(dateKey(legacy.end), '2027-07-11');
    assert.equal(legacy.inferred, true);
});

test('time calculation safely handles invalid AI times and overnight events', () => {
    assert.equal(timeMinutes('25:90'), 540);
    assert.equal(timeMinutes('23:45'), 1425);
    assert.equal(timeMinutes('11:45 PM'), 1425);
    assert.equal(timeMinutes('12:00 AM'), 0);
    assert.equal(timeMinutes('24:00'), 540);
    assert.equal(durationMinutes({ time:'23:30', endTime:'01:15' }), 105);
    assert.equal(durationMinutes({ duration:2880, time:'09:00' }), 2880);
    assert.equal(durationMinutes({ duration:0 }), 60);
});


test('overnight activities appear on both dates, but never after an exact midnight end', () => {
    const detail = { trip:{ rawStartDate:'2026-10-03', rawEndDate:'2026-10-05' }, itinerary:[
        { id:1, dayNumber:1, time:'23:00', duration:120, category:'TRANSPORT' },
        { id:2, dayNumber:1, time:'20:00', duration:240, category:'FOOD' },
        { id:3, dayNumber:0, time:'12:00', category:'FOOD' },
        { id:4, dayNumber:2, time:'12:00', status:'DISCARDED', category:'FOOD' }
    ] };
    assert.deepEqual(eventsForDate(detail, parseDate('2026-10-03')).map(s => s.id), [2, 1]);
    assert.deepEqual(eventsForDate(detail, parseDate('2026-10-04')).map(s => s.id), [1]);
    assert.deepEqual(eventsForDate(detail, parseDate('2026-10-04'), 'FOOD'), []);
    assert.deepEqual(eventsForDate(detail, parseDate('2026-10-05')), []);
});
