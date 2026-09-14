const $ = id => document.getElementById(id);
let currentUser = null, tripDetail = null, currentTab = 'inspire', currentDay = 1, selectedStopIndex = 0;
let toastTimer;

function say(m) {
    const t = $('toast');
    t.textContent = m;
    t.classList.remove('hidden');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => t.classList.add('hidden'), 2500);
}

async function api(url, opts = {}) {
    const res = await fetch(url, {
        ...opts,
        headers: { 'Content-Type': 'application/json', ...(opts.headers || {}) }
    });
    if (url.includes('/calendar')) return res;
    const data = await res.json();
    if (!res.ok) throw new Error(data.error || 'Request failed');
    return data;
}

function initials(name) {
    return (name || '').split(/\s+/).slice(0, 2).map(x => (x[0] || '')).join('').toUpperCase() || '??';
}

function isOwner() {
    if (!tripDetail || !currentUser) return false;
    return (tripDetail.members || []).some(m => m.userId === currentUser.id && m.role === 'OWNER');
}

// --- Auth ---
let signupMode = false;
if ($('authToggle')) {
    $('authToggle').onclick = () => {
        signupMode = !signupMode;
        $('signupName').classList.toggle('hidden', !signupMode);
        $('authMode').textContent = signupMode ? 'START PLANNING' : 'WELCOME BACK';
        $('authTitle').textContent = signupMode ? 'Create your account' : 'Ready to roam?';
        $('login').textContent = signupMode ? 'Create account' : 'Log in';
        $('authToggle').textContent = signupMode ? 'Already have an account? Log in' : 'New here? Create an account';
        $('authError').classList.add('hidden');
    };
}

if ($('login')) {
    $('login').onclick = async () => {
        $('authError').classList.add('hidden');
        const email = $('authEmail').value;
        const password = $('authPassword').value;
        const name = $('signupName').value;
        if (!email || !password || (signupMode && !name)) {
            $('authError').textContent = 'Please fill in all fields';
            $('authError').classList.remove('hidden');
            return;
        }
        try {
            if (signupMode) {
                currentUser = await api('/api/auth/signup', { method: 'POST', body: JSON.stringify({ name, email, password }) });
            } else {
                currentUser = await api('/api/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) });
            }
            enterApp();
        } catch (e) {
            $('authError').textContent = e.message;
            $('authError').classList.remove('hidden');
        }
    };
}

async function enterApp() {
    $('profile').textContent = initials(currentUser.name);
    $('auth').classList.add('hidden');
    $('app').classList.remove('hidden');
    await renderDashboard();
}

if ($('profile')) $('profile').onclick = () => $('menu').classList.toggle('hidden');
if ($('logout')) {
    $('logout').onclick = async () => {
        await api('/api/auth/logout', { method: 'POST' });
        currentUser = null; tripDetail = null;
        $('app').classList.add('hidden'); $('auth').classList.remove('hidden'); $('menu').classList.add('hidden');
        say('Logged out');
    };
}

if ($('accountBtn')) {
    $('accountBtn').onclick = () => {
        $('accountName').value = currentUser.name;
        $('accountEmail').value = currentUser.email;
        $('accountModal').classList.remove('hidden'); $('menu').classList.add('hidden');
    };
}
if ($('accountCancel')) $('accountCancel').onclick = () => $('accountModal').classList.add('hidden');
if ($('accountSave')) {
    $('accountSave').onclick = async () => {
        try {
            currentUser = await api('/api/auth/account', { method: 'PUT', body: JSON.stringify({ name: $('accountName').value, email: $('accountEmail').value }) });
            $('profile').textContent = initials(currentUser.name);
            $('accountModal').classList.add('hidden');
            say('Account updated');
        } catch (e) { say(e.message) }
    };
}

// --- Dashboard ---
async function renderDashboard() {
    const trips = await api('/api/trips');
    const grid = $('tripGrid');
    grid.innerHTML = '';
    trips.forEach(t => {
        const el = document.createElement('article');
        el.className = 'trip';
        el.innerHTML = `
      <div class="photo">
        <img src="${t.imageUrl || ''}" alt="${t.city}" onerror="this.style.display='none'">
        <h3>${t.city}</h3>
      </div>
      <div class="body">
        <div class="row">
          <b>${t.title}</b>
          <button class="btn open">Open →</button>
        </div>
        <p class="muted">${t.dates} · ${t.budget} · ${t.status}</p>
      </div>`;
        el.querySelector('.open').onclick = () => openTrip(t.id);
        grid.appendChild(el);
    });
    const add = document.createElement('button');
    add.className = 'new';
    add.innerHTML = '<div><b style="font-size:40px">+</b><br><strong>Start somewhere new</strong><p class="muted">Destination, dates, people.</p></div>';
    add.onclick = showModal;
    grid.appendChild(add);
}

// --- Trip Detail ---
async function openTrip(id) {
    tripDetail = await api('/api/trips/' + id);
    $('dashboard').classList.add('hidden'); $('tripView').classList.remove('hidden');
    $('heroTitle').textContent = tripDetail.trip.title;
    $('heroMeta').textContent = `${tripDetail.trip.dates} · ${tripDetail.memberCount} travellers · ${tripDetail.trip.budget}`;
    currentDay = 1; selectedStopIndex = 0;
    showTab('inspire');
}

async function refreshTrip() {
    tripDetail = await api('/api/trips/' + tripDetail.trip.id);
}

if ($('back')) {
    $('back').onclick = async () => {
        $('tripView').classList.add('hidden'); $('dashboard').classList.remove('hidden');
        tripDetail = null; await renderDashboard();
    };
}

document.querySelectorAll('[data-tab]').forEach(b => b.onclick = () => showTab(b.dataset.tab));

function showTab(tab) {
    currentTab = tab;
    document.querySelectorAll('[data-tab]').forEach(b => b.classList.toggle('active', b.dataset.tab === tab));
    const c = $('content');
    if (tab === 'inspire') renderInspire(c);
    else if (tab === 'itinerary') renderItinerary(c);
    else if (tab === 'friends') renderFriends(c);
    else renderBudget(c);
}

// --- Inspirations ---
function renderInspire(c) {
    const insps = tripDetail.inspirations || [];
    const feedHtml = insps.map(i => {
        const icon = i.type === 'VIDEO' ? '▶' : i.type === 'VOICE' ? '🎙' : i.type === 'PDF' ? 'PDF' : '✎';
        return `<div class="asset"><b>${icon}</b> ${i.content} <span class="muted" style="float:right">${i.metadata || ''}</span></div>`;
    }).join('');

    c.innerHTML = `
    <div class="two">
      <div class="panel">
        <h3>+ Add an inspiration</h3>
        <p class="muted">Text, video, voice, document, image or link.</p>
        <div class="formats">
          <button class="active">✎ Text</button>
          <button id="videoTab">▶ Video</button>
          <button id="voiceTab">🎙 Voice</button>
          <button id="docTab">PDF</button>
          <button>▧ Image</button>
          <button>↗ Link</button>
        </div>
        <textarea id="idea" placeholder="I want cinematic streets, a rooftop view and late-night food."></textarea>
        <button id="addIdea" class="btn primary wide" style="margin-top:16px">Add to trip</button>
        <div id="feed" style="margin-top:24px">${feedHtml}</div>
      </div>
      <div class="panel" style="background: linear-gradient(180deg, #fff, #fff9f5);">
        <h3>Roamly understands the group</h3>
        <p class="muted">Everything you add is analyzed to build your perfect itinerary.</p>
        <div style="margin:40px 0;text-align:center">
           <div style="font-size:40px;margin-bottom:10px">✦</div>
           <p>Ready to see your plan?</p>
        </div>
        <button id="generate" class="btn primary wide">Generate Itinerary</button>
      </div>
    </div>`;

    $('addIdea').onclick = async () => {
        const text = $('idea').value.trim(); if (!text) return;
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/inspirations', { method: 'POST', body: JSON.stringify({ type: 'TEXT', content: text, metadata: 'added by you' }) });
            await refreshTrip(); renderInspire(c); say('Idea added');
        } catch (e) { say(e.message) }
    };
    $('videoTab').onclick = () => showUpload(c, 'Video', 'video/*');
    $('docTab').onclick = () => showUpload(c, 'Document', '.pdf,.txt,.doc,.docx');
    $('voiceTab').onclick = () => showVoice(c);
    $('generate').onclick = async () => {
        const btn = $('generate');
        btn.disabled = true; btn.textContent = 'Analysing findings...';
        say('Roamly is cross-referencing your multimodal inputs...');
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/itinerary/generate', { method: 'POST' });
            await refreshTrip();
            btn.textContent = 'Success! Building itinerary...';
            setTimeout(() => { showTab('itinerary'); btn.disabled = false; btn.textContent = 'Generate Itinerary'; }, 1200);
        } catch (e) { say(e.message); btn.disabled = false; btn.textContent = 'Generate Itinerary'; }
    };
}

function showUpload(c, kind, accept) {
    c.innerHTML = `
    <div class="panel">
      <button class="btn" id="return" style="margin-bottom:20px">← Back</button>
      <h3>Upload ${kind}</h3>
      <div class="drop" style="border: 2px dashed var(--border); padding: 40px; border-radius: 20px; text-align:center">
        <b>Choose a ${kind.toLowerCase()} file</b>
        <p class="muted">Roamly will extract locations, vibes, and preferences.</p>
        <input id="file" type="file" accept="${accept}" style="margin-top:20px">
      </div>
      <div id="result"></div>
    </div>`;
    $('return').onclick = () => renderInspire(c);
    $('file').onchange = async e => {
        const f = e.target.files[0]; if (!f) return;
        $('result').innerHTML = `<div class="asset" style="margin-top:20px"><b>${f.name}</b> · analysed · places and preferences extracted</div><button id="add" class="btn primary wide">Add findings to trip</button>`;
        $('add').onclick = async () => {
            try {
                await api('/api/trips/' + tripDetail.trip.id + '/inspirations', { method: 'POST', body: JSON.stringify({ type: kind === 'Video' ? 'VIDEO' : 'PDF', content: f.name, metadata: 'extracted findings' }) });
                await refreshTrip(); renderInspire(c); say(kind + ' added');
            } catch (e) { say(e.message) }
        };
    };
}

function showVoice(c) {
    c.innerHTML = `
    <div class="panel">
      <button class="btn" id="return" style="margin-bottom:20px">← Back</button>
      <h3>Voice note</h3>
      <div class="drop" style="border: 2px dashed var(--border); padding: 40px; border-radius: 20px; text-align:center">
        <button id="record" class="btn primary" style="padding: 20px 40px; border-radius: 50px">● Record Voice Note</button>
        <div id="voiceResult" class="muted" style="margin-top:20px">Tap record to simulate a voice note.</div>
      </div>
    </div>`;
    $('return').onclick = () => renderInspire(c);
    $('record').onclick = () => {
        $('record').textContent = '■ Recording...'; $('record').style.background = '#d85b47';
        setTimeout(() => {
            $('voiceResult').innerHTML = `<div class="asset" style="text-align:left"><b>Transcript:</b> "Somewhere with a sunset and view, but nothing too expensive."<br><small class="muted">sunset · views · budget-aware</small></div><button id="addVoice" class="btn primary wide">Add voice note to trip</button>`;
            $('record').textContent = '● Record'; $('record').style.background = '';
            $('addVoice').onclick = async () => {
                try {
                    await api('/api/trips/' + tripDetail.trip.id + '/inspirations', { method: 'POST', body: JSON.stringify({ type: 'VOICE', content: 'Voice note from group', metadata: '3 preferences extracted' }) });
                    await refreshTrip(); renderInspire(c); say('Voice note added');
                } catch (e) { say(e.message) }
            };
        }, 1500);
    };
}

// --- Itinerary with Voting, Propose, Confirm/Discard, Delete, Calendar Export ---
function renderItinerary(c) {
    const stops = (tripDetail.itinerary || []).filter(s => s.dayNumber === currentDay);
    const allDays = [...new Set((tripDetail.itinerary || []).map(s => s.dayNumber))].sort((a, b) => a - b);
    if (allDays.length === 0) allDays.push(1);
    const sel = stops[selectedStopIndex] || stops[0];
    const catIcons = { FOOD: '🍜', STAY: '🏨', ACTIVITY: '🎟', TRANSPORT: '✈️' };
    const statusColors = { PROPOSED: '#ff9800', CONFIRMED: '#2e7d32', DISCARDED: '#999' };

    c.innerHTML = `
    <div class="two">
      <div class="panel">
        <div style="display:flex;gap:8px;flex-wrap:wrap;margin-bottom:20px">
          ${allDays.map(d => `<button class="btn daybtn ${d === currentDay ? 'primary' : ''}" data-day="${d}">Day ${d}</button>`).join('')}
        </div>
        <div style="display:flex;justify-content:space-between;align-items:center">
          <h3>Day ${currentDay} in ${tripDetail.trip.city}</h3>
          <a href="/api/trips/${tripDetail.trip.id}/calendar?day=${currentDay}" class="btn" style="font-size:12px;text-decoration:none" target="_blank">📅 Export .ics</a>
        </div>
        <p class="muted">Editable AI-generated plan. Vote to confirm activities.</p>

        <div style="display:flex;gap:8px;margin:16px 0">
          <button id="cheapBtn" class="btn">↓ Cheaper</button>
          <button id="walkBtn" class="btn">⌁ Less walk</button>
          <button id="surpriseBtn" class="btn">✦ Surprise</button>
        </div>

        ${sel ? `
        <div class="asset" style="margin-top:20px; background: #faf9f7; border: 1px solid var(--border)">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:10px">
            <b>Edit stop</b>
            <span class="muted" style="font-size:11px">${sel.source || 'AI'} · ${sel.status || 'PROPOSED'}</span>
          </div>
          <input id="editTime" value="${sel.time}" style="width:100px">
          <input id="editName" value="${sel.name}" style="width:calc(100% - 110px); margin-left:6px">
          <textarea id="editNote" style="min-height:60px; margin-top:8px">${sel.note || ''}</textarea>
          <div style="display:flex;gap:8px;margin-top:8px">
            <button id="saveEdit" class="btn primary" style="flex:1">Save</button>
            ${sel.status !== 'CONFIRMED' ? `<button id="confirmItem" class="btn" style="background:#e8f5e9;border-color:#2e7d32;color:#2e7d32">✓ Confirm</button>` : ''}
            ${sel.status !== 'DISCARDED' ? `<button id="discardItem" class="btn" style="color:#999">✗ Discard</button>` : ''}
            <button id="deleteItem" class="btn" style="color:#d85b47">🗑</button>
          </div>
        </div>` : '<p class="muted" style="margin-top:30px">No stops yet. Generate an itinerary from the Inspirations tab.</p>'}

        <div style="margin-top:24px; padding-top:16px; border-top: 1px solid var(--border)">
          <b>Propose an activity</b>
          <div style="display:flex;gap:8px;margin-top:10px;flex-wrap:wrap">
            <input id="propTime" placeholder="Time" style="width:80px;margin:0">
            <input id="propName" placeholder="Activity name" style="flex:1;margin:0">
            <select id="propCat" style="padding:10px;border-radius:10px;border:1.5px solid var(--border)">
              <option value="ACTIVITY">Activity</option><option value="FOOD">Food</option><option value="STAY">Stay</option><option value="TRANSPORT">Transport</option>
            </select>
          </div>
          <input id="propNote" placeholder="Why? (optional)" style="margin-top:6px">
          <button id="proposeBtn" class="btn primary wide" style="margin-top:8px">Propose activity</button>
        </div>

        <div style="margin-top:16px;text-align:center">
          <a href="/api/trips/${tripDetail.trip.id}/calendar" class="btn" style="text-decoration:none;display:inline-block">📅 Export full trip calendar</a>
        </div>
      </div>

      <div class="panel">
        <h3>Live group itinerary</h3>
        <p class="muted" style="margin-bottom:16px">Heart activities to vote. Owner confirms winners.</p>
        <div class="timeline">
          ${stops.length ? stops.map((x, i) => `
            <div class="stop pickStop ${i === selectedStopIndex ? 'active' : ''} ${x.status === 'DISCARDED' ? 'discarded' : ''}" data-index="${i}">
              <div style="display:flex;justify-content:space-between;align-items:center">
                <div>
                  <span style="font-size:11px;color:${statusColors[x.status] || '#999'};font-weight:700">${x.status || 'PROPOSED'}</span>
                  <span class="muted" style="margin-left:6px">${catIcons[x.category] || '🎟'} ${x.category || 'ACTIVITY'}</span>
                </div>
                <button class="vote-btn" data-id="${x.id}" style="border:0;background:transparent;font-size:18px;cursor:pointer">${x.votedByCurrentUser ? '❤️' : '🤍'} <span style="font-size:13px">${x.voteCount || 0}</span></button>
              </div>
              <div style="display:flex;justify-content:space-between;margin-top:4px">
                <b>${x.time} · ${x.name}</b>
              </div>
              <div class="muted" style="font-size:12px;margin-top:2px">${x.aiReason || x.note || ''}</div>
              ${x.source === 'MANUAL' ? '<span class="muted" style="font-size:10px">👤 Proposed by member</span>' : ''}
            </div>`).join('') : '<p class="muted">Nothing planned for this day.</p>'}
        </div>
      </div>
    </div>`;

    // Day buttons
    document.querySelectorAll('.daybtn').forEach(b => b.onclick = () => {
        currentDay = Number(b.dataset.day); selectedStopIndex = 0; renderItinerary(c);
    });
    // Select stop
    document.querySelectorAll('.pickStop').forEach(b => b.onclick = () => {
        selectedStopIndex = Number(b.dataset.index); renderItinerary(c);
    });
    // Vote buttons
    document.querySelectorAll('.vote-btn').forEach(b => b.onclick = async (e) => {
        e.stopPropagation();
        try {
            await api('/api/trips/itinerary/' + b.dataset.id + '/vote', { method: 'POST' });
            await refreshTrip(); renderItinerary(c);
        } catch (e) { say(e.message) }
    });
    // Save edit
    if (sel && $('saveEdit')) {
        $('saveEdit').onclick = async () => {
            try {
                await api('/api/trips/itinerary/' + sel.id, { method: 'PUT', body: JSON.stringify({ time: $('editTime').value, name: $('editName').value, note: $('editNote').value }) });
                await refreshTrip(); renderItinerary(c); say('Stop updated');
            } catch (e) { say(e.message) }
        };
    }
    // Confirm / Discard / Delete
    if ($('confirmItem')) $('confirmItem').onclick = async () => {
        try {
            await api('/api/trips/itinerary/' + sel.id + '/status', { method: 'PUT', body: JSON.stringify({ status: 'CONFIRMED' }) });
            await refreshTrip(); renderItinerary(c); say('Activity confirmed');
        } catch (e) { say(e.message) }
    };
    if ($('discardItem')) $('discardItem').onclick = async () => {
        try {
            await api('/api/trips/itinerary/' + sel.id + '/status', { method: 'PUT', body: JSON.stringify({ status: 'DISCARDED' }) });
            await refreshTrip(); renderItinerary(c); say('Activity discarded');
        } catch (e) { say(e.message) }
    };
    if ($('deleteItem')) $('deleteItem').onclick = async () => {
        try {
            await api('/api/trips/itinerary/' + sel.id, { method: 'DELETE' });
            await refreshTrip(); selectedStopIndex = 0; renderItinerary(c); say('Activity deleted');
        } catch (e) { say(e.message) }
    };
    // Propose activity
    if ($('proposeBtn')) $('proposeBtn').onclick = async () => {
        const time = $('propTime').value; const name = $('propName').value;
        if (!name) return say('Enter an activity name');
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/itinerary/propose', { method: 'POST', body: JSON.stringify({ dayNumber: String(currentDay), time: time || '12:00', name, note: $('propNote').value, category: $('propCat').value }) });
            await refreshTrip(); renderItinerary(c); say('Activity proposed');
        } catch (e) { say(e.message) }
    };
    // Quick edits
    const quickEdit = async (index, fields) => {
        const stop = stops[index]; if (!stop) return;
        try {
            await api('/api/trips/itinerary/' + stop.id, { method: 'PUT', body: JSON.stringify(fields) });
            await refreshTrip(); selectedStopIndex = index; renderItinerary(c);
        } catch (e) { say(e.message) }
    };
    if ($('cheapBtn')) $('cheapBtn').onclick = () => { quickEdit(2, { name: 'Free sunset riverside walk', note: 'Swapped to keep the day under budget' }); say('Saved money') };
    if ($('walkBtn')) $('walkBtn').onclick = () => { quickEdit(1, { name: 'Nearby neighbourhood cafe crawl', note: 'Regrouped into one walkable area' }); say('Less walking') };
    if ($('surpriseBtn')) $('surpriseBtn').onclick = () => { quickEdit(3, { name: 'Tiny jazz bar wildcard', note: 'Spontaneous pick near the final stop' }); say('Wildcard added') };
}

// --- Friends with Membership Management ---
function renderFriends(c) {
    const members = tripDetail.members || [];
    const invitations = tripDetail.invitations || [];
    const owner = isOwner();
    const myMember = members.find(m => m.userId === currentUser.id);

    c.innerHTML = `
    <div class="two">
      <div class="panel">
        <h3>Trip crew</h3>
        <p class="muted">Everyone who has access to this trip.</p>
        <div style="margin-top:20px">
          ${members.map(m => `
            <div class="asset" style="display:flex;align-items:center;gap:12px;justify-content:space-between">
              <div style="display:flex;align-items:center;gap:12px">
                <div class="profile" style="width:32px;height:32px;display:grid;place-items:center;font-size:12px">${initials(m.name)}</div>
                <div><b>${m.name}</b>${m.userId === currentUser.id ? ' (you)' : ''}<br><span class="muted" style="font-size:12px">${m.role}</span></div>
              </div>
              <div style="display:flex;gap:6px;align-items:center">
                ${owner && m.role !== 'OWNER' ? `
                  <select class="role-select" data-uid="${m.userId}" style="padding:6px;border-radius:8px;border:1px solid var(--border);font-size:12px">
                    <option value="EDITOR" ${m.role === 'EDITOR' ? 'selected' : ''}>Editor</option>
                    <option value="VIEWER" ${m.role === 'VIEWER' ? 'selected' : ''}>Viewer</option>
                  </select>
                  <button class="remove-btn" data-uid="${m.userId}" style="border:0;background:transparent;color:#d85b47;cursor:pointer;font-size:16px" title="Remove">&times;</button>
                ` : ''}
                ${owner && m.role !== 'OWNER' ? `<button class="transfer-btn" data-uid="${m.userId}" style="border:0;background:transparent;color:#1976d2;cursor:pointer;font-size:11px" title="Transfer ownership">👑</button>` : ''}
              </div>
            </div>`).join('')}
        </div>
        ${!owner && myMember && myMember.role !== 'OWNER' ? `<button id="leaveTrip" class="btn wide" style="margin-top:20px;color:#d85b47">Leave this trip</button>` : ''}
        ${invitations.length ? `
          <h4 style="margin-top:30px">Pending invitations</h4>
          ${invitations.map(i => `
            <div class="asset" style="display:flex;justify-content:space-between;align-items:center">
              <span class="muted">${i.email} · ${i.status}</span>
              ${owner ? `<button class="revoke-btn" data-iid="${i.id}" style="border:0;background:transparent;color:#d85b47;cursor:pointer">&times;</button>` : ''}
            </div>`).join('')}
        ` : ''}
      </div>
      <div class="panel">
        <h3>Invite a friend</h3>
        <p class="muted">They'll get an email to join the trip.</p>
        <input id="inviteEmail" placeholder="friend@example.com" style="margin-top:20px">
        <button id="invite" class="btn primary wide">Send invitation</button>
      </div>
    </div>`;

    // Invite
    $('invite').onclick = async () => {
        const email = $('inviteEmail').value.trim();
        if (!email) return say('Enter an email first');
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/invite', { method: 'POST', body: JSON.stringify({ email }) });
            await refreshTrip(); renderFriends(c); say('Invitation sent');
        } catch (e) { say(e.message) }
    };
    // Role change
    document.querySelectorAll('.role-select').forEach(sel => sel.onchange = async () => {
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/members/' + sel.dataset.uid + '/role', { method: 'PUT', body: JSON.stringify({ role: sel.value }) });
            await refreshTrip(); renderFriends(c); say('Role updated');
        } catch (e) { say(e.message) }
    });
    // Remove member
    document.querySelectorAll('.remove-btn').forEach(b => b.onclick = async () => {
        if (!confirm('Remove this member?')) return;
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/members/' + b.dataset.uid, { method: 'DELETE' });
            await refreshTrip(); renderFriends(c); say('Member removed');
        } catch (e) { say(e.message) }
    });
    // Transfer ownership
    document.querySelectorAll('.transfer-btn').forEach(b => b.onclick = async () => {
        if (!confirm('Transfer trip ownership to this member? You will become an editor.')) return;
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/transfer-ownership', { method: 'POST', body: JSON.stringify({ newOwnerId: Number(b.dataset.uid) }) });
            await refreshTrip(); renderFriends(c); say('Ownership transferred');
        } catch (e) { say(e.message) }
    });
    // Leave trip
    if ($('leaveTrip')) $('leaveTrip').onclick = async () => {
        if (!confirm('Leave this trip?')) return;
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/leave', { method: 'POST' });
            $('tripView').classList.add('hidden'); $('dashboard').classList.remove('hidden');
            tripDetail = null; await renderDashboard(); say('You left the trip');
        } catch (e) { say(e.message) }
    };
    // Revoke invitation
    document.querySelectorAll('.revoke-btn').forEach(b => b.onclick = async () => {
        try {
            await api('/api/trips/invitations/' + b.dataset.iid, { method: 'DELETE' });
            await refreshTrip(); renderFriends(c); say('Invitation revoked');
        } catch (e) { say(e.message) }
    });
}

// --- Budget with Proper Expense Tracking ---
async function renderBudget(c) {
    let expenseData;
    try {
        expenseData = await api('/api/trips/' + tripDetail.trip.id + '/expenses');
    } catch (e) {
        expenseData = { total: 0, categoryTotals: {}, balances: [], expenses: [] };
    }
    const members = tripDetail.members || [];
    const catIcons = { 'Stay': '🏨', 'Food': '🍜', 'Activities': '🎟', 'Transport': '✈️', 'Other': '💰' };
    const total = Number(expenseData.total || 0);
    const catTotals = expenseData.categoryTotals || {};
    const balances = expenseData.balances || [];
    const expenses = expenseData.expenses || [];

    c.innerHTML = `
    <div class="two">
      <div class="panel">
        <h3>Group expenses</h3>
        <h2 style="font-size:48px;margin:10px 0">$${total.toLocaleString()}</h2>
        <p class="muted">Total shared expenses across ${members.length} members</p>

        <div style="margin-top:24px">
          ${Object.entries(catTotals).map(([cat, amt]) => `
            <div class="asset" style="display:flex;justify-content:space-between;align-items:center">
              <span>${catIcons[cat] || '💰'} <b>${cat}</b></span>
              <b>$${Number(amt).toLocaleString()}</b>
            </div>`).join('') || '<p class="muted">No expenses yet.</p>'}
        </div>

        ${expenses.length ? `
        <div style="margin-top:24px">
          <h4>Recent expenses</h4>
          ${expenses.slice(0, 8).map(e => `
            <div class="asset" style="display:flex;justify-content:space-between;align-items:center;font-size:12px">
              <div>
                <b>${e.category}</b>${e.description ? ' · ' + e.description : ''}
                <br><span class="muted">Paid by ${e.paidBy ? e.paidBy.name : 'unknown'}</span>
              </div>
              <div style="display:flex;align-items:center;gap:8px">
                <b>$${Number(e.amount).toLocaleString()}</b>
                <button class="del-expense" data-id="${e.id}" style="border:0;background:transparent;color:#d85b47;cursor:pointer">&times;</button>
              </div>
            </div>`).join('')}
        </div>` : ''}

        <div style="margin-top:24px; padding-top:20px; border-top:1px solid var(--border)">
          <b>Add expense</b>
          <div style="margin-top:12px; display:flex; flex-direction:column; gap:8px">
            <div style="display:flex; gap:8px">
              <select id="expCat" style="padding:10px; border-radius:10px; border:1.5px solid var(--border)">
                <option>Food</option><option>Stay</option><option>Activities</option><option>Transport</option><option>Other</option>
              </select>
              <input id="expAmt" type="number" placeholder="Amount" style="margin:0; flex:1">
            </div>
            <div style="display:flex; gap:8px">
              <select id="expPayer" style="padding:10px; border-radius:10px; border:1.5px solid var(--border); flex:1">
                ${members.map(m => `<option value="${m.userId}" ${m.userId === currentUser.id ? 'selected' : ''}>${m.name}</option>`).join('')}
              </select>
              <input id="expDesc" placeholder="Description (optional)" style="margin:0; flex:1">
            </div>
            <button id="addExpense" class="btn primary wide">Add expense</button>
          </div>
        </div>
      </div>

      <div class="panel">
        <h3>Who owes what?</h3>
        <p class="muted">Net balance per member (paid minus share).</p>
        <div style="margin-top:24px">
          ${balances.map(b => {
              const net = Number(b.net || 0);
              const color = net > 0 ? '#2e7d32' : net < 0 ? '#d85b47' : 'var(--text-muted)';
              const label = net > 0 ? '+$' + net.toFixed(2) : net < 0 ? '-$' + Math.abs(net).toFixed(2) : '$0.00';
              return `
              <div class="asset" style="display:flex;justify-content:space-between;align-items:center">
                <div>
                  <b>${b.name}</b>
                  <br><span class="muted" style="font-size:11px">Paid $${Number(b.paid).toFixed(2)} · Owes $${Number(b.owes).toFixed(2)}</span>
                </div>
                <span style="color:${color};font-weight:700;font-size:18px">${label}</span>
              </div>`;
          }).join('') || '<p class="muted">Add expenses to see balances.</p>'}
        </div>
        <button id="clearOwed" class="btn primary wide" style="margin-top:24px">${tripDetail.trip.owedCleared ? 'Restore balances' : 'Settle all balances'}</button>
      </div>
    </div>`;

    // Add expense
    if ($('addExpense')) $('addExpense').onclick = async () => {
        const amt = $('expAmt').value;
        if (!amt || Number(amt) <= 0) return say('Enter an amount');
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/expenses', {
                method: 'POST',
                body: JSON.stringify({ paidById: $('expPayer').value, amount: amt, category: $('expCat').value, description: $('expDesc').value, currency: 'USD' })
            });
            await refreshTrip(); renderBudget(c); say('Expense added');
        } catch (e) { say(e.message) }
    };
    // Delete expense
    document.querySelectorAll('.del-expense').forEach(b => b.onclick = async () => {
        try {
            await api('/api/trips/expenses/' + b.dataset.id, { method: 'DELETE' });
            await refreshTrip(); renderBudget(c); say('Expense removed');
        } catch (e) { say(e.message) }
    });
    // Toggle settle
    if ($('clearOwed')) $('clearOwed').onclick = async () => {
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/toggle-owed', { method: 'POST' });
            await refreshTrip(); renderBudget(c);
            say(tripDetail.trip.owedCleared ? 'All balances settled' : 'Balances restored');
        } catch (e) { say(e.message) }
    };
}

// --- Create Trip ---
function showModal() { $('modal').classList.remove('hidden') }
if ($('newTrip')) $('newTrip').onclick = showModal;
if ($('topNew')) $('topNew').onclick = showModal;
if ($('cancel')) $('cancel').onclick = () => $('modal').classList.add('hidden');

if ($('create')) {
    $('create').onclick = async () => {
        const dest = $('dest').value;
        if (!dest) return say('Destination is required');
        try {
            await api('/api/trips', { method: 'POST', body: JSON.stringify({ destination: dest, dates: $('dates').value, budget: $('budget').value, people: Number($('people').value) || 1 }) });
            $('modal').classList.add('hidden');
            await renderDashboard();
            say((dest.split(',')[0] || 'Trip') + ' created');
            $('dest').value = ''; $('dates').value = ''; $('budget').value = ''; $('people').value = '4';
        } catch (e) { say(e.message) }
    };
}

// --- Session restore ---
(async () => {
    try {
        currentUser = await api('/api/auth/me');
        enterApp();
    } catch (e) { /* not logged in */ }
})();
