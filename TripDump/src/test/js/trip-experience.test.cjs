const assert = require('node:assert/strict');
const test = require('node:test');
const { parseTime, dateNumber, duration, tripDays, computePulse, previewPlan, allowedDays, alreadyAdded, tripCities } = require('../../main/resources/static/trip-experience.js');
const trip = { city:'Sydney', country:'Australia', rawStartDate:'2026-10-24', rawEndDate:'2026-10-26' };

test('missing and invalid times are unknown rather than silently becoming 09:00', () => {
    for (const value of [null, '', '25:00', '19:70', '0:30 PM', '09:00:99']) assert.equal(parseTime(value), null);
    assert.equal(parseTime('12:30 AM'), 30); assert.equal(parseTime('1:15 pm'), 795); assert.equal(parseTime('23:30'), 1410);
    assert.equal(duration({time:'23:30',endTime:'01:30'}), 120); assert.equal(duration({time:'09:00'}), null);
});

test('exact date range rejects invalid dates and remains stable across DST', () => {
    assert.equal(dateNumber('2026-02-29'), null); assert.notEqual(dateNumber('2028-02-29'), null);
    assert.equal(tripDays({rawStartDate:'2026-10-03',rawEndDate:'2026-10-05'}), 3);
    assert.equal(tripDays({rawStartDate:'2026-10-06',rawEndDate:'2026-10-05'}), 0);
});

test('pulse detects overnight and same-day overlaps but excludes hotels and discarded stops', () => {
    const itinerary = [
        {id:1,name:'Late dinner',dayNumber:1,time:'23:00',duration:120,category:'FOOD'},
        {id:2,name:'Flight',dayNumber:2,time:'00:30',duration:90,category:'TRANSPORT'},
        {id:3,name:'Hotel',dayNumber:1,time:'15:00',duration:1440,category:'STAY'},
        {id:4,name:'Rejected',dayNumber:2,time:'00:30',duration:90,status:'DISCARDED'}
    ];
    const pulse = computePulse({trip,itinerary});
    assert.equal(pulse.conflicts.length,1); assert.deepEqual(pulse.conflicts[0].map(stop=>stop.id),[1,2]);
    assert.equal(pulse.plannedDays,2); assert.equal(pulse.active.length,3);
});

test('adjacent events do not clash, missing times are flagged, unpriced is not free', () => {
    const pulse = computePulse({trip,itinerary:[
        {id:1,dayNumber:1,time:'09:00',duration:60,estimatedCostPerPerson:0,status:'CONFIRMED'},
        {id:2,dayNumber:1,time:'10:00',duration:60,estimatedCostPerPerson:25},
        {id:3,dayNumber:2,name:'Museum',duration:60},
        {id:4,dayNumber:0,name:'A future idea'},
        {id:5,dayNumber:7,name:'Outside dates'}
    ]});
    assert.equal(pulse.conflicts.length,0); assert.equal(pulse.missingTimes,1); assert.equal(pulse.unscheduled,2);
    assert.equal(pulse.knownCost,25); assert.equal(pulse.pricedCount,2); assert.equal(pulse.unpricedCount,3); assert.equal(pulse.unconfirmed,4);
});

test('a busy day is detected without treating a hotel stay as 24 hours sightseeing', () => {
    const pulse = computePulse({trip,itinerary:[{dayNumber:1,time:'09:00',duration:540},{dayNumber:2,time:'00:00',duration:1440,category:'STAY'}]});
    assert.deepEqual(pulse.busyDays,[[1,540]]);
    const overnight = computePulse({trip,itinerary:[{dayNumber:1,time:'23:00',duration:600,category:'TRANSPORT'}]});
    assert.deepEqual(overnight.busyDays,[[2,540]]);
});

test('day preview keeps chosen order, includes explicit buffers and prevents midnight overflow', () => {
    const places=[{id:'opera',duration:90},{id:'bridge',duration:60}];
    assert.deepEqual(previewPlan(places,'09:00').rows.map(row=>[row.start,row.end]),[[540,630],[660,720]]);
    assert.equal(previewPlan(places,'22:00').overflow,true); assert.equal(previewPlan(places,'invalid').invalid,true);
});

test('city aliases and itinerary legs constrain discovery and valid planning days', () => {
    const sydney={id:'sydney',name:'Sydney',aliases:['悉尼'],country:'Australia',countryCode:'AU'};
    const melbourne={id:'melbourne',name:'Melbourne',country:'Australia',countryCode:'AU'};
    const detail={trip:{...trip,city:'悉尼'},legs:[{city:'Melbourne',startDay:2,endDay:3}]};
    assert.deepEqual(allowedDays(detail,sydney),[1]); assert.deepEqual(allowedDays(detail,melbourne),[2,3]);
    assert.equal(tripCities(detail,{cities:[sydney,melbourne],countries:[]}).length,2);
});

test('same landmark already in plan is disabled but a discarded suggestion can be chosen again', () => {
    const city={id:'sydney'}, attraction={id:'opera',name:'Sydney Opera House'};
    assert.equal(alreadyAdded({itinerary:[{destinationAttractionId:'sydney:opera'}]},city,attraction),true);
    assert.equal(alreadyAdded({itinerary:[{name:'Sydney Opera House',status:'DISCARDED'}]},city,attraction),false);
});
