const $ = id => document.getElementById(id);
let currentUser = null, tripDetail = null, currentTab = 'inspire', currentDay = 1, selectedStopIndex = 0;
let toastTimer;
let pendingVerificationEmail = null;
let selectedTripImage = null;
let verifiedCurrentPassword = null;
let chatPollInterval = null;
let notifInterval = null;
let friendInterval = null;
let tripPollInterval = null;
let lastAiResults = null;
let aiAvailable = null;

let createDestinationPicker, editDestinationPicker;
async function prepareDestinations() {
    await Destinations.init();
    createDestinationPicker = Destinations.setupCreate();
    editDestinationPicker = Destinations.setupEdit({onSelect(city) {
        renderImagePicker('editImagePicker', city?.photo?.url || '/images/custom-destination.svg');
    }});
}
function updateHeroCover() {
    const t = tripDetail.trip;
    $('heroSection').style.backgroundImage = 'url(' + JSON.stringify(t.imageUrl || '/images/custom-destination.svg') + ')';
    const credit = $('heroCredit');
    credit.classList.toggle('hidden', !t.coverSourceUrl);
    if (t.coverSourceUrl) { credit.href=t.coverSourceUrl; credit.textContent='Photo · ' + (t.coverCredit || 'View source'); credit.title=[t.coverCredit,t.coverLicense].filter(Boolean).join(' · '); }
}

function say(m) {
    const t = $('toast');
    t.textContent = m;
    t.classList.remove('hidden');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => t.classList.add('hidden'), 2500);
}

let csrfToken = null;
let csrfPromise = null;
async function getCsrfToken() {
    if (csrfToken) return csrfToken;
    if (!csrfPromise) {
        csrfPromise = fetch('/api/auth/csrf', { credentials: 'same-origin', cache: 'no-store' })
            .then(async response => {
                if (!response.ok) throw new Error('Unable to initialise session security. Reload TripDump.');
                const data = await response.json();
                if (!data.token) throw new Error('Session security token unavailable.');
                csrfToken = data.token;
                return csrfToken;
            })
            .finally(() => { csrfPromise = null; });
    }
    return csrfPromise;
}

async function api(url, opts = {}) {
    const method = (opts.method || 'GET').toUpperCase();
    const unsafe = !['GET', 'HEAD', 'OPTIONS'].includes(method);
    const headers = { 'Content-Type': 'application/json', ...(opts.headers || {}) };
    if (unsafe) headers['X-CSRF-Token'] = await getCsrfToken();
    const res = await fetch(url, { ...opts, credentials: 'same-origin', headers });
    // Login rotates the token to prevent an unauthenticated session's token being reused.
    const rotated = res.headers.get('X-CSRF-Token');
    if (rotated) csrfToken = rotated;
    if (res.ok && url === '/api/auth/logout') csrfToken = null;
    if (url.includes('/calendar') && res.ok) return res;
    const data = await res.json().catch(() => ({}));
    // A revoked/expired server session requires a fresh anti-CSRF token.
    if (res.status === 401 || (res.status === 403 && String(data.error || '').includes('Security token'))) {
        csrfToken = null;
    }
    if (!res.ok) throw new Error(data.error || 'Request failed');
    return data;
}

async function uploadWithCsrf(url, formData) {
    return fetch(url, { method: 'POST', body: formData, credentials: 'same-origin',
        headers: { 'X-CSRF-Token': await getCsrfToken() } });
}

function initials(name) {
    return (name || '').split(/\s+/).slice(0, 2).map(x => (x[0] || '')).join('').toUpperCase() || '??';
}

function isOwner() {
    if (!tripDetail || !currentUser) return false;
    return (tripDetail.members || []).some(m => m.userId === currentUser.id && m.role === 'OWNER');
}
function isViewer() {
    if (!tripDetail || !currentUser) return false;
    return (tripDetail.members || []).some(m => m.userId === currentUser.id && m.role === 'VIEWER');
}

function catClass(cat) {
    const c = (cat || '').toLowerCase();
    if (c === 'food') return 'cat-food';
    if (c === 'stay') return 'cat-stay';
    if (c === 'transport') return 'cat-transport';
    if (c === 'misc') return 'cat-misc';
    return 'cat-activity';
}

const CATEGORY_OPTIONS = [
    { value: 'ACTIVITY', label: 'Activity', class: 'cat-activity' },
    { value: 'FOOD', label: 'Food', class: 'cat-food' },
    { value: 'STAY', label: 'Stay', class: 'cat-stay' },
    { value: 'TRANSPORT', label: 'Transport', class: 'cat-transport' },
    { value: 'MISC', label: 'Misc', class: 'cat-misc' }
];

function getCatLabel(cat) {
    const c = (cat || '').toUpperCase();
    const opt = CATEGORY_OPTIONS.find(o => o.value === c);
    return opt ? opt.label : 'Activity';
}

function renderCustomCategoryDropdown(id, selectedValue, disabled = false) {
    const val = (selectedValue || 'ACTIVITY').toUpperCase();
    const current = CATEGORY_OPTIONS.find(o => o.value === val) || CATEGORY_OPTIONS[0];
    return `
      <div class="custom-select-wrap" id="${id}Wrap" style="margin:6px 0 10px">
        <input type="hidden" id="${id}" value="${current.value}">
        <button type="button" class="custom-select-trigger" id="${id}Trigger" ${disabled ? 'disabled' : ''}>
          <span class="custom-select-val">
            <span class="cat-pill ${current.class}">${current.label}</span>
          </span>
          <svg class="custom-select-chevron" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M6 9l6 6 6-6"/></svg>
        </button>
        <div class="custom-select-list hidden" id="${id}List">
          ${CATEGORY_OPTIONS.map(opt => `
            <button type="button" class="custom-select-item ${opt.value === current.value ? 'active' : ''}" data-value="${opt.value}">
              <span class="cat-pill ${opt.class}">${opt.label}</span>
            </button>
          `).join('')}
        </div>
      </div>
    `;
}

function setupCustomCategoryDropdown(id) {
    const wrap = $(id + 'Wrap');
    const trigger = $(id + 'Trigger');
    const list = $(id + 'List');
    const input = $(id);
    if (!wrap || !trigger || !list || !input) return;

    trigger.onclick = (e) => {
        e.stopPropagation();
        document.querySelectorAll('.custom-select-wrap.open').forEach(w => {
            if (w !== wrap) {
                w.classList.remove('open');
                w.querySelector('.custom-select-list')?.classList.add('hidden');
            }
        });
        const isOpen = wrap.classList.contains('open');
        if (isOpen) {
            wrap.classList.remove('open');
            list.classList.add('hidden');
        } else {
            wrap.classList.add('open');
            list.classList.remove('hidden');
        }
    };

    list.querySelectorAll('.custom-select-item').forEach(btn => {
        btn.onclick = (e) => {
            e.stopPropagation();
            const val = btn.dataset.value;
            input.value = val;
            const opt = CATEGORY_OPTIONS.find(o => o.value === val);
            if (opt) {
                const valContainer = trigger.querySelector('.custom-select-val');
                if (valContainer) {
                    valContainer.innerHTML = `<span class="cat-pill ${opt.class}">${opt.label}</span>`;
                }
            }
            list.querySelectorAll('.custom-select-item').forEach(b => {
                b.classList.toggle('active', b.dataset.value === val);
            });
            wrap.classList.remove('open');
            list.classList.add('hidden');
        };
    });
}

document.addEventListener('click', (e) => {
    if (!e.target.closest('.custom-select-wrap')) {
        document.querySelectorAll('.custom-select-wrap.open').forEach(w => {
            w.classList.remove('open');
            w.querySelector('.custom-select-list')?.classList.add('hidden');
        });
    }
});


// --- Leg helpers (multi-city trips) ---
function addLegRow(containerId, city, startDay, endDay) {
    const container = $(containerId);
    const row = document.createElement('div');
    row.className = 'leg-row';
    row.innerHTML = `
        <input class="leg-city" placeholder="City" value="${escapeHtml(city || '')}" style="flex:1;font-size:13px;margin:0">
        <input class="leg-start" type="number" min="1" placeholder="From day" value="${startDay || ''}" style="width:80px;font-size:13px;margin:0;text-align:center">
        <span style="color:var(--text-muted);font-size:12px;padding:0 2px">to</span>
        <input class="leg-end" type="number" min="1" placeholder="To day" value="${endDay || ''}" style="width:80px;font-size:13px;margin:0;text-align:center">
        <button type="button" class="leg-remove" style="background:none;border:none;color:var(--text-muted);cursor:pointer;font-size:18px;padding:4px 8px">&times;</button>
    `;
    row.querySelector('.leg-remove').onclick = () => row.remove();
    container.appendChild(row);
}

function getLegs(containerId) {
    const rows = $(containerId).querySelectorAll('.leg-row');
    const legs = [];
    rows.forEach(r => {
        const city = r.querySelector('.leg-city').value.trim();
        const startDay = parseInt(r.querySelector('.leg-start').value);
        const endDay = parseInt(r.querySelector('.leg-end').value);
        if (city && startDay && endDay) legs.push({ city, startDay, endDay });
    });
    return legs;
}

function getCityForDay(day) {
    const legs = tripDetail?.legs || [];
    for (const leg of legs) {
        if (day >= leg.startDay && day <= leg.endDay) return leg.city;
    }
    return tripDetail?.trip?.city || '';
}

// --- Confirm Dialog ---
function showConfirm({ icon, title, desc, extra, btnText, btnClass, onConfirm }) {
    $('confirmIcon').textContent = icon || '';
    $('confirmTitle').textContent = title || 'Are you sure?';
    $('confirmDesc').textContent = desc || '';
    $('confirmExtra').innerHTML = extra || '';
    $('confirmYes').textContent = btnText || 'Confirm';
    if (btnClass) {
        $('confirmYes').style.background = '';
        $('confirmYes').style.color = '';
        $('confirmYes').style.borderColor = '';
        $('confirmYes').className = 'btn ' + btnClass;
    } else {
        $('confirmYes').style.background = '';
        $('confirmYes').style.color = '';
        $('confirmYes').style.borderColor = '';
        $('confirmYes').className = 'btn btn-danger-soft';
    }
    $('confirmModal').classList.remove('hidden');
    $('confirmYes').onclick = () => { $('confirmModal').classList.add('hidden'); onConfirm(); };
    $('confirmNo').onclick = () => $('confirmModal').classList.add('hidden');
}

// --- Custom Select ---
function initCustomSelect(wrapId, triggerId, dropdownId, hiddenId) {
    const wrap = $(wrapId), trigger = $(triggerId), dropdown = $(dropdownId), hidden = $(hiddenId);
    if (!trigger) return;

    trigger.onclick = (e) => {
        e.stopPropagation();
        document.querySelectorAll('.select-dropdown').forEach(d => { if (d !== dropdown) d.classList.add('hidden'); });
        dropdown.classList.toggle('hidden');
    };

    dropdown.querySelectorAll('.select-option').forEach(opt => {
        opt.onclick = (e) => {
            e.stopPropagation();
            dropdown.querySelectorAll('.select-option').forEach(o => o.classList.remove('selected'));
            opt.classList.add('selected');
            trigger.textContent = opt.textContent;
            hidden.value = opt.dataset.value;
            dropdown.classList.add('hidden');
        };
    });
}

document.addEventListener('click', () => {
    document.querySelectorAll('.select-dropdown').forEach(d => d.classList.add('hidden'));
});

initCustomSelect('currencyWrap', 'currencyTrigger', 'currencyDropdown', 'currency');
initCustomSelect('editCurrencyWrap', 'editCurrencyTrigger', 'editCurrencyDropdown', 'editCurrency');

// --- Close modals on Esc or click outside ---
document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
        document.querySelectorAll('.modal-bg:not(.hidden)').forEach(m => m.classList.add('hidden'));
    }
});

document.querySelectorAll('.modal-bg').forEach(bg => {
    bg.addEventListener('click', (e) => {
        if (e.target === bg) bg.classList.add('hidden');
    });
});

// --- Auth ---
let signupMode = false;

function showVerifyScreen(email) {
    pendingVerificationEmail = email;
    $('verifyEmailDisplay').textContent = email;
    $('verifyCard').classList.remove('hidden');
    $('passwordAuthCard').classList.add('hidden');
    $('otpAuthCard').classList.add('hidden');
    $('resetPasswordCard').classList.add('hidden');
    $('verifyError').classList.add('hidden');
    $('verifyCode').value = '';
    $('verifyCode').focus();
}

function hideVerifyScreen() {
    $('verifyCard').classList.add('hidden');
    pendingVerificationEmail = null;
}

if ($('authToggle')) {
    $('authToggle').onclick = () => {
        signupMode = !signupMode;
        $('signupName').classList.toggle('hidden', !signupMode);
        $('authPasswordConfirm').classList.toggle('hidden', !signupMode);
        $('passwordHint').classList.toggle('hidden', !signupMode);
        $('authTitle').textContent = signupMode ? 'Create account' : 'Sign in';
        $('login').textContent = signupMode ? 'Create account' : 'Log in';
        $('authToggle').textContent = signupMode ? 'Already have an account? Sign in' : 'New here? Create an account';
        $('forgotPasswordBtn').classList.toggle('hidden', signupMode);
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
        if (signupMode) {
            const confirm = $('authPasswordConfirm').value;
            if (password !== confirm) {
                $('authError').textContent = 'Passwords do not match';
                $('authError').classList.remove('hidden');
                return;
            }
        }
        const btn = $('login');
        btn.classList.add('loading');
        btn.disabled = true;
        try {
            if (signupMode) {
                const result = await api('/api/auth/signup', { method: 'POST', body: JSON.stringify({ name, email, password }) });
                if (result.needsVerification) {
                    showVerifyScreen(result.email);
                    say('Check your email for the verification code');
                    btn.classList.remove('loading'); btn.disabled = false;
                    return;
                }
                currentUser = result;
            } else {
                currentUser = await api('/api/auth/login', { method: 'POST', body: JSON.stringify({ email, password }) });
            }
            enterApp();
        } catch (e) {
            if (e.message.includes('verify your email')) {
                showVerifyScreen(email);
                say('Please verify your email first');
                btn.classList.remove('loading'); btn.disabled = false;
                return;
            }
            $('authError').textContent = e.message;
            $('authError').classList.remove('hidden');
        }
        btn.classList.remove('loading'); btn.disabled = false;
    };
}

if ($('verifyBtn')) {
    $('verifyBtn').onclick = async () => {
        $('verifyError').classList.add('hidden');
        const code = $('verifyCode').value.trim();
        if (!code) {
            $('verifyError').textContent = 'Please enter the verification code';
            $('verifyError').classList.remove('hidden');
            return;
        }
        try {
            currentUser = await api('/api/auth/verify', { method: 'POST', body: JSON.stringify({ email: pendingVerificationEmail, token: code }) });
            say('Email verified!');
            enterApp();
        } catch (e) {
            $('verifyError').textContent = e.message;
            $('verifyError').classList.remove('hidden');
        }
    };
}

if ($('resendBtn')) {
    $('resendBtn').onclick = async () => {
        if (!pendingVerificationEmail) return;
        try {
            await api('/api/auth/resend-verification', { method: 'POST', body: JSON.stringify({ email: pendingVerificationEmail }) });
            say('New verification code sent — check your inbox');
        } catch (e) { say(e.message); }
    };
}

if ($('backToLogin')) {
    $('backToLogin').onclick = () => {
        hideVerifyScreen();
        $('passwordAuthCard').classList.remove('hidden');
        signupMode = false;
        $('signupName').classList.add('hidden');
        $('authPasswordConfirm').classList.add('hidden');
        $('passwordHint').classList.add('hidden');
        $('authTitle').textContent = 'Sign in';
        $('login').textContent = 'Log in';
        $('authToggle').textContent = 'New here? Create an account';
        $('forgotPasswordBtn').classList.remove('hidden');
    };
}

async function enterApp() {
    updateHeaderAvatar();
    $('auth').classList.add('hidden');
    $('app').classList.remove('hidden');
    hideVerifyScreen();
    await renderDashboard();
    injectNotifBell();
    pollNotifications();
    pollFriendBadge();
    if (notifInterval) clearInterval(notifInterval);
    notifInterval = setInterval(pollNotifications, 10000);
    if (friendInterval) clearInterval(friendInterval);
    friendInterval = setInterval(pollFriendBadge, 30000);
}

// --- Notification System ---
function injectNotifBell() {
    const wrap = document.querySelector('.profile-wrap');
    if (!wrap || document.getElementById('notifBell')) return;
    const notifWrap = document.createElement('div');
    notifWrap.className = 'notif-wrap';
    notifWrap.style.display = 'inline-block';
    notifWrap.innerHTML = `
      <button id="notifBell" class="notif-bell">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/></svg>
        <span id="notifBadge" class="notif-badge hidden">0</span>
      </button>
      <div id="notifPanel" class="notif-panel hidden"></div>`;
    wrap.parentNode.insertBefore(notifWrap, wrap);

    document.getElementById('notifBell').onclick = (e) => {
        e.stopPropagation();
        document.getElementById('notifPanel').classList.toggle('hidden');
    };
    document.addEventListener('click', (e) => {
        if (!e.target.closest('.notif-wrap')) {
            document.getElementById('notifPanel')?.classList.add('hidden');
        }
    });
}

let notifTab = 'invitations';

async function pollNotifications() {
    try {
        const [invitations, notifData] = await Promise.all([
            api('/api/trips/invitations/pending'),
            api('/api/notifications')
        ]);
        const badge = document.getElementById('notifBadge');
        const panel = document.getElementById('notifPanel');
        if (!badge || !panel) return;
        const totalUnread = invitations.length + (notifData.unreadCount || 0);
        if (totalUnread > 0) {
            badge.textContent = totalUnread;
            badge.classList.remove('hidden');
        } else {
            badge.classList.add('hidden');
        }
        renderNotifPanel(panel, invitations, notifData.notifications || []);
    } catch (e) {}
}

function notifTimeAgo(ts) {
    if (!ts) return '';
    const d = new Date(ts);
    const now = new Date();
    const mins = Math.floor((now - d) / 60000);
    if (mins < 1) return 'Just now';
    if (mins < 60) return mins + 'm ago';
    const hrs = Math.floor(mins / 60);
    if (hrs < 24) return hrs + 'h ago';
    return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
}

function notifTypeClass(type) {
    if (type === 'INVITATION') return 'notif-type-invite';
    if (type === 'CHAT_MENTION') return 'notif-type-chat';
    if (type === 'FRIEND_REQUEST') return 'notif-type-friend';
    return 'notif-type-itinerary';
}

function notifTypeLabel(type) {
    if (type === 'INVITATION') return 'Invite';
    if (type === 'CHAT_MENTION') return 'Mention';
    if (type === 'FRIEND_REQUEST') return 'Friend';
    return 'Update';
}

function renderNotifPanel(panel, invitations, notifications) {
    panel.innerHTML = `
      <div class="notif-tabs">
        <button class="notif-tab ${notifTab === 'invitations' ? 'active' : ''}" data-ntab="invitations">Invitations${invitations.length ? ` (${invitations.length})` : ''}</button>
        <button class="notif-tab ${notifTab === 'history' ? 'active' : ''}" data-ntab="history">All activity</button>
      </div>
      <div id="notifContent"></div>`;

    panel.querySelectorAll('.notif-tab').forEach(b => b.onclick = (e) => {
        e.stopPropagation();
        notifTab = b.dataset.ntab;
        renderNotifPanel(panel, invitations, notifications);
    });

    const content = panel.querySelector('#notifContent');
    if (notifTab === 'invitations') {
        content.innerHTML = invitations.length ?
            invitations.map(inv => `
                <div class="notif-item">
                    <div style="flex:1;min-width:0">
                        <b style="font-size:13px">${inv.tripName}</b>
                        <div class="muted" style="font-size:11px">Invited by ${inv.invitedBy} · ${notifTimeAgo(inv.createdAt)}</div>
                    </div>
                    <div class="notif-actions">
                        <button class="notif-accept" data-iid="${inv.id}" title="Accept">✓</button>
                        <button class="notif-decline" data-iid="${inv.id}" title="Decline">✕</button>
                    </div>
                </div>`).join('') :
            '<p class="muted" style="text-align:center;padding:20px 0;margin:0">No pending invitations</p>';
        content.querySelectorAll('.notif-accept').forEach(b => b.onclick = async (e) => {
            e.stopPropagation();
            try {
                await api('/api/trips/invitations/' + b.dataset.iid + '/accept', { method: 'POST' });
                say('Invitation accepted!');
                pollNotifications();
                if (!tripDetail) renderDashboard();
            } catch (err) { say(err.message); }
        });
        content.querySelectorAll('.notif-decline').forEach(b => b.onclick = async (e) => {
            e.stopPropagation();
            try {
                await api('/api/trips/invitations/' + b.dataset.iid + '/decline', { method: 'POST' });
                say('Invitation declined');
                pollNotifications();
            } catch (err) { say(err.message); }
        });
    } else {
        if (!notifications.length) {
            content.innerHTML = '<p class="muted" style="text-align:center;padding:20px 0;margin:0">No activity yet</p>';
            return;
        }
        const unreadExist = notifications.some(n => !n.read);
        content.innerHTML = `<div style="display:flex;gap:12px;margin-bottom:8px">${unreadExist ? '<button id="markAllRead" style="background:none;border:none;color:var(--primary);font-size:11px;font-weight:600;cursor:pointer;padding:0">Mark all read</button>' : ''}${notifications.length ? '<button id="clearAllNotifs" style="background:none;border:none;color:var(--danger);font-size:11px;font-weight:600;cursor:pointer;padding:0">Clear all</button>' : ''}</div>` +
            notifications.map(n => `
                <div class="notif-history-item ${n.read ? '' : 'unread'}" data-nid="${n.id}" data-type="${n.type}" ${n.notifTripId ? `data-trip-id="${n.notifTripId}"` : ''} style="cursor:${n.notifTripId || n.type === 'FRIEND_REQUEST' ? 'pointer' : 'default'}">
                    <div style="display:flex;justify-content:space-between;align-items:center;gap:8px">
                        <span class="notif-type ${notifTypeClass(n.type)}">${notifTypeLabel(n.type)}</span>
                        ${n.notifTripName ? `<span class="muted" style="font-size:11px">${n.notifTripName}</span>` : ''}
                    </div>
                    <div style="margin-top:4px">${escapeHtml(n.message)}</div>
                    <div class="notif-time">${notifTimeAgo(n.createdAt)}</div>
                </div>`).join('');
        if (content.querySelector('#markAllRead')) {
            content.querySelector('#markAllRead').onclick = async (e) => {
                e.stopPropagation();
                await api('/api/notifications/read-all', { method: 'POST' });
                pollNotifications();
            };
        }
        if (content.querySelector('#clearAllNotifs')) {
            content.querySelector('#clearAllNotifs').onclick = async (e) => {
                e.stopPropagation();
                await api('/api/notifications', { method: 'DELETE' });
                pollNotifications();
            };
        }
        content.querySelectorAll('.notif-history-item').forEach(el => el.onclick = async (e) => {
            e.stopPropagation();
            if (el.classList.contains('unread')) {
                await api('/api/notifications/' + el.dataset.nid + '/read', { method: 'POST' });
                el.classList.remove('unread');
                pollNotifications();
            }
            if (el.dataset.type === 'FRIEND_REQUEST') {
                document.getElementById('notifPanel')?.classList.add('hidden');
                showFriendsPage();
            } else if (el.dataset.tripId) {
                document.getElementById('notifPanel')?.classList.add('hidden');
                await openTrip(parseInt(el.dataset.tripId));
                showTab('chat');
            }
        });
    }
}

if ($('profile')) $('profile').onclick = () => $('menu').classList.toggle('hidden');
document.addEventListener('click', (e) => {
    if (!e.target.closest('.profile-wrap')) $('menu')?.classList.add('hidden');
});

if ($('logout')) {
    $('logout').onclick = async () => {
        stopChatPolling();
        stopTripPolling();
        if (notifInterval) { clearInterval(notifInterval); notifInterval = null; }
        await api('/api/auth/logout', { method: 'POST' });
        if (friendInterval) clearInterval(friendInterval);
        document.querySelectorAll('.modal-bg').forEach(m => m.classList.add('hidden'));
        document.querySelectorAll('dialog[open]').forEach(d => d.close());
        hideVerifyScreen();
        resetOtpEntry();
        currentUser = null; tripDetail = null;
        $('app').classList.add('hidden'); $('auth').classList.remove('hidden'); $('menu').classList.add('hidden');
        say('Logged out');
    };
}

// --- Account Settings ---
const AVATAR_COLORS = ['#ff6e4a','#e8574a','#9b59b6','#3498db','#1abc9c','#2ecc71','#f39c12','#e67e22','#95a5a6','#34495e'];

function updateAvatarPreview() {
    const el = $('avatarPreview');
    if (!el || !currentUser) return;
    const color = currentUser.avatarColor || '#ff6e4a';
    if (currentUser.profilePicture) {
        el.style.background = `url(${currentUser.profilePicture}) center/cover`;
        el.textContent = '';
    } else {
        el.style.background = color;
        el.textContent = initials(currentUser.name);
    }
    if ($('removeAvatar')) $('removeAvatar').classList.toggle('hidden', !currentUser.profilePicture);
}

function updateHeaderAvatar() {
    const p = $('profile');
    if (!p || !currentUser) return;
    if (currentUser.profilePicture) {
        p.style.background = `url(${currentUser.profilePicture}) center/cover`;
        p.textContent = '';
    } else {
        p.style.background = currentUser.avatarColor || '';
        p.textContent = initials(currentUser.name);
    }
}

function renderColorPicker() {
    const container = $('colorOptions');
    if (!container) return;
    container.innerHTML = AVATAR_COLORS.map(c => {
        const sel = (currentUser.avatarColor || '#ff6e4a') === c ? ' selected' : '';
        return `<div class="color-swatch${sel}" data-color="${c}" style="background:${c}"></div>`;
    }).join('');
    container.querySelectorAll('.color-swatch').forEach(s => {
        s.onclick = async () => {
            container.querySelectorAll('.color-swatch').forEach(x => x.classList.remove('selected'));
            s.classList.add('selected');
            try {
                currentUser = await api('/api/auth/account', { method: 'PUT', body: JSON.stringify({ avatarColor: s.dataset.color, profilePicture: '' }) });
                updateAvatarPreview();
                updateHeaderAvatar();
                say('Avatar colour updated');
            } catch (e) { say(e.message); }
        };
    });
}

function populateAccountModal() {
    $('accountName').value = currentUser.name;
    $('accountEmail').value = currentUser.email;
    if ($('accountCurrency')) {
        const cur = currentUser.defaultCurrency || 'AUD';
        $('accountCurrency').value = cur;
        const curOpt = document.querySelector('#acctCurrencyDropdown .select-option[data-value="' + cur + '"]');
        if (curOpt && $('acctCurrencyTrigger')) {
            $('acctCurrencyTrigger').textContent = curOpt.textContent;
            document.querySelectorAll('#acctCurrencyDropdown .select-option').forEach(o => o.classList.toggle('selected', o.dataset.value === cur));
        }
    }
    if ($('accountBudget')) $('accountBudget').value = currentUser.defaultBudget || '';
    if ($('accountTimezone')) {
        const tz = currentUser.timezone || '';
        $('accountTimezone').value = tz;
        const tzOpt = document.querySelector('#acctTimezoneDropdown .select-option[data-value="' + tz + '"]');
        if (tzOpt && $('acctTimezoneTrigger')) {
            $('acctTimezoneTrigger').textContent = tzOpt.textContent;
            document.querySelectorAll('#acctTimezoneDropdown .select-option').forEach(o => o.classList.toggle('selected', o.dataset.value === tz));
        }
    }
    updateAvatarPreview();
    renderColorPicker();
    if ($('memberSince') && currentUser.createdAt) {
        const d = new Date(currentUser.createdAt);
        $('memberSince').textContent = 'Member since ' + d.toLocaleDateString('en-US', { month: 'long', year: 'numeric' });
    }
    loadAiProviderStatus();
}

async function loadAiProviderStatus() {
    try {
        const status = await api('/api/trips/ai/status');
        document.querySelectorAll('#aiToggle .ai-toggle-btn').forEach(b => {
            b.classList.toggle('active', b.dataset.provider === status.provider);
        });
        if ($('aiProviderDesc')) {
            const name = status.provider === 'openai' ? (status.model || 'GPT-6 Sol') : status.provider === 'groq' ? 'Groq' : 'Gemini';
            $('aiProviderDesc').textContent = 'Currently using ' + name + '.';
        }
        if ($('aiOpenai')) $('aiOpenai').disabled = !status.openaiAvailable;
        if ($('aiGemini')) $('aiGemini').disabled = !status.geminiAvailable;
        if ($('aiGroq')) $('aiGroq').disabled = !status.groqAvailable;
        if ($('aiGemini') && !status.geminiAvailable) $('aiGemini').style.opacity = '0.4';
        if ($('aiGroq') && !status.groqAvailable) $('aiGroq').style.opacity = '0.4';
    } catch (e) { /* ignore */ }
}

if ($('accountBtn')) {
    $('accountBtn').onclick = () => {
        populateAccountModal();
        $('accountModal').classList.remove('hidden'); $('menu').classList.add('hidden');
    };
}
if ($('accountClose')) $('accountClose').onclick = () => $('accountModal').classList.add('hidden');

if ($('avatarWrap')) {
    $('avatarWrap').onclick = () => {
        $('avatarColorPicker').classList.toggle('hidden');
    };
}

if ($('avatarUpload')) {
    $('avatarUpload').onchange = async (e) => {
        const file = e.target.files[0];
        if (!file) return;
        const formData = new FormData();
        formData.append('file', file);
        try {
            const res = await uploadWithCsrf('/api/upload', formData);
            const data = await res.json();
            if (!res.ok) throw new Error(data.error || 'Upload failed');
            currentUser = await api('/api/auth/account', { method: 'PUT', body: JSON.stringify({ profilePicture: data.url }) });
            updateAvatarPreview();
            updateHeaderAvatar();
            say('Profile picture updated');
        } catch (err) { say(err.message); }
        e.target.value = '';
    };
}

if ($('removeAvatar')) {
    $('removeAvatar').onclick = async () => {
        try {
            currentUser = await api('/api/auth/account', { method: 'PUT', body: JSON.stringify({ profilePicture: '' }) });
            updateAvatarPreview();
            updateHeaderAvatar();
            say('Profile picture removed');
        } catch (e) { say(e.message); }
    };
}

async function saveAccountData() {
    const name = $('accountName').value.trim();
    const email = $('accountEmail').value.trim();
    if (!name || !email) return;
    if (name === currentUser.name && email === currentUser.email) return;
    try {
        currentUser = await api('/api/auth/account', { method: 'PUT', body: JSON.stringify({ name, email }) });
        updateHeaderAvatar();
        updateAvatarPreview();
        say('Account updated');
    } catch (e) { say(e.message); }
}
if ($('accountName')) $('accountName').onchange = saveAccountData;
if ($('accountEmail')) $('accountEmail').onchange = saveAccountData;

function setupSettingsDropdown(triggerId, dropdownId, hiddenId, field, labelMap) {
    const trigger = $(triggerId), dropdown = $(dropdownId), hidden = $(hiddenId);
    if (!trigger || !dropdown) return;
    trigger.onclick = (e) => { e.stopPropagation(); dropdown.classList.toggle('hidden'); };
    dropdown.querySelectorAll('.select-option').forEach(opt => {
        opt.onclick = async () => {
            const val = opt.dataset.value;
            hidden.value = val;
            trigger.textContent = opt.textContent;
            dropdown.querySelectorAll('.select-option').forEach(o => o.classList.remove('selected'));
            opt.classList.add('selected');
            dropdown.classList.add('hidden');
            try {
                currentUser = await api('/api/auth/account', { method: 'PUT', body: JSON.stringify({ [field]: val }) });
                say(labelMap + ' updated');
            } catch (e) { say(e.message); }
        };
    });
}
setupSettingsDropdown('acctCurrencyTrigger', 'acctCurrencyDropdown', 'accountCurrency', 'defaultCurrency', 'Default currency');
setupSettingsDropdown('acctTimezoneTrigger', 'acctTimezoneDropdown', 'accountTimezone', 'timezone', 'Timezone');

document.addEventListener('click', (e) => {
    ['acctCurrencyDropdown', 'acctTimezoneDropdown'].forEach(id => {
        const dd = $(id);
        if (dd && !e.target.closest('.custom-select')) dd.classList.add('hidden');
    });
});

if ($('accountBudget')) {
    $('accountBudget').onchange = async () => {
        try {
            currentUser = await api('/api/auth/account', { method: 'PUT', body: JSON.stringify({ defaultBudget: parseInt($('accountBudget').value) || 0 }) });
            say('Default budget updated');
        } catch (e) { say(e.message); }
    };
}

document.querySelectorAll('#aiToggle .ai-toggle-btn').forEach(btn => {
    btn.onclick = async () => {
        if (btn.disabled) return;
        try {
            const res = await api('/api/trips/ai/provider', { method: 'PUT', body: JSON.stringify({ provider: btn.dataset.provider }) });
            document.querySelectorAll('#aiToggle .ai-toggle-btn').forEach(b => b.classList.toggle('active', b.dataset.provider === res.provider));
            const name = res.provider === 'openai' ? (res.model || 'GPT-6 Sol') : res.provider === 'groq' ? 'Groq' : 'Gemini';
            if ($('aiProviderDesc')) $('aiProviderDesc').textContent = 'Currently using ' + name + '.';
            say('Switched to ' + name);
        } catch (e) { say(e.message); }
    };
});

// --- Dark Mode ---
function applyTheme(theme) {
    if (theme === 'dark') {
        document.documentElement.setAttribute('data-theme', 'dark');
    } else {
        document.documentElement.removeAttribute('data-theme');
    }
    document.querySelectorAll('#themeToggle .ai-toggle-btn').forEach(b => b.classList.toggle('active', b.dataset.theme === theme));
    try { localStorage.setItem('theme', theme); } catch(e) {}
}
(function() {
    let saved = 'light';
    try { saved = localStorage.getItem('theme') || 'light'; } catch(e) {}
    applyTheme(saved);
})();
document.querySelectorAll('#themeToggle .ai-toggle-btn').forEach(btn => {
    btn.onclick = () => applyTheme(btn.dataset.theme);
});

// --- Change Password Flow ---
if ($('changePwBtn')) {
    $('changePwBtn').onclick = () => {
        $('pwStep1Input').value = '';
        $('pwStep1Error').classList.add('hidden');
        $('pwStep1Modal').classList.remove('hidden');
    };
}
if ($('pwStep1Cancel')) $('pwStep1Cancel').onclick = () => $('pwStep1Modal').classList.add('hidden');
if ($('pwStep1Next')) {
    $('pwStep1Next').onclick = async () => {
        const currentPw = $('pwStep1Input').value;
        if (!currentPw) {
            $('pwStep1Error').textContent = 'Please enter your current password';
            $('pwStep1Error').classList.remove('hidden');
            return;
        }
        const btn = $('pwStep1Next');
        btn.classList.add('loading'); btn.disabled = true;
        try {
            await api('/api/auth/login', { method: 'POST', body: JSON.stringify({ email: currentUser.email, password: currentPw }) });
            verifiedCurrentPassword = currentPw;
            $('pwStep1Modal').classList.add('hidden');
            $('pwStep2New').value = '';
            $('pwStep2Confirm').value = '';
            $('pwStep2Error').classList.add('hidden');
            $('pwStep2Modal').classList.remove('hidden');
        } catch (e) {
            $('pwStep1Error').textContent = 'Incorrect password';
            $('pwStep1Error').classList.remove('hidden');
        }
        btn.classList.remove('loading'); btn.disabled = false;
    };
}
if ($('pwStep2Cancel')) $('pwStep2Cancel').onclick = () => { $('pwStep2Modal').classList.add('hidden'); verifiedCurrentPassword = null; };
if ($('pwStep2Save')) {
    $('pwStep2Save').onclick = async () => {
        const newPw = $('pwStep2New').value;
        const confirmPw = $('pwStep2Confirm').value;
        if (!newPw) { $('pwStep2Error').textContent = 'Enter a new password'; $('pwStep2Error').classList.remove('hidden'); return; }
        if (newPw !== confirmPw) { $('pwStep2Error').textContent = 'Passwords do not match'; $('pwStep2Error').classList.remove('hidden'); return; }
        if (newPw.length < 8) { $('pwStep2Error').textContent = 'Password must be at least 8 characters'; $('pwStep2Error').classList.remove('hidden'); return; }
        const btn = $('pwStep2Save');
        btn.classList.add('loading'); btn.disabled = true;
        try {
            await api('/api/auth/account', { method: 'PUT', body: JSON.stringify({ name: currentUser.name, email: currentUser.email, currentPassword: verifiedCurrentPassword, password: newPw }) });
            $('pwStep2Modal').classList.add('hidden');
            verifiedCurrentPassword = null;
            say('Password updated');
        } catch (e) {
            $('pwStep2Error').textContent = e.message;
            $('pwStep2Error').classList.remove('hidden');
        }
        btn.classList.remove('loading'); btn.disabled = false;
    };
}

if ($('deleteAccount')) {
    $('deleteAccount').onclick = () => {
        showConfirm({
            icon: '',
            title: 'Delete your account?',
            desc: 'This will permanently remove your account, all your trips, memberships, and associated data. This action cannot be undone.',
            extra: `<div style="text-align:left;margin-top:16px"><label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Type <b>DELETE</b> to confirm</label><input id="confirmDeleteAccount" placeholder="DELETE" style="width:100%;font-size:14px"></div>`,
            btnText: 'Delete account permanently',
            onConfirm: async () => {
                const typed = document.getElementById('confirmDeleteAccount')?.value;
                if (typed !== 'DELETE') {
                    say('Please type DELETE to confirm');
                    return;
                }
                try {
                    await api('/api/auth/account', { method: 'DELETE' });
                    currentUser = null; tripDetail = null;
                    $('accountModal').classList.add('hidden');
                    resetOtpEntry();
                    $('app').classList.add('hidden'); $('auth').classList.remove('hidden');
                    say('Account deleted');
                } catch (e) { say(e.message); }
            }
        });
    };
}

// --- Brand Home ---
if ($('brandHome')) {
    $('brandHome').onclick = async () => {
        stopChatPolling();
        stopTripPolling();
        $('tripView').classList.add('hidden');
        $('friendsView').classList.add('hidden');
        $('dashboard').classList.remove('hidden');
        tripDetail = null;
        await renderDashboard();
    };
}

// --- Dashboard ---
function statusClass(status) {
    const s = (status || '').toLowerCase();
    if (s === 'new') return 'status-new';
    if (s === 'planning') return 'status-planning';
    if (s === 'booked') return 'status-booked';
    return 'status-ideas';
}

async function renderDashboard() {
    hideCalendarOverview();
    setWorkspaceNav('navTrips', 'My trips');
    dashboardTrips = await api('/api/trips');
    updateDashboardStats();
    renderTripCards();
}

let dashboardTrips = [];
function renderTripCards() {
    const query = ($('tripSearch')?.value || '').trim().toLowerCase();
    const trips = dashboardTrips.filter(t => [t.city, t.title, t.country, t.status].join(' ').toLowerCase().includes(query));
    if ($('tripCount')) $('tripCount').textContent = trips.length + (trips.length === 1 ? ' trip' : ' trips');
    const grid = $('tripGrid');
    grid.innerHTML = '';
    trips.forEach(t => {
        const el = document.createElement('article');
        el.className = 'trip';
        el.innerHTML = `
      <div class="photo">
        <img src="${escapeHtml(t.imageUrl || '')}" alt="${escapeHtml(t.city)}" onerror="this.style.display='none'">
        <h3>${escapeHtml(t.city)}</h3>
      </div>
      <div class="body">
        <div class="row">
          <b>${escapeHtml(t.title)}</b>
          <span class="status-badge ${statusClass(t.status)}">${escapeHtml(t.status)}</span>
        </div>
        <p class="muted">${escapeHtml(t.dates || 'Dates to be decided')} · ${escapeHtml(t.budget || 'Budget to be decided')}</p>
      </div>`;
        el.tabIndex = 0; el.setAttribute('role', 'button'); el.setAttribute('aria-label', 'Open ' + t.title);
        el.onclick = () => openTrip(t.id).catch(e => say(e.message));
        el.onkeydown = e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); el.click(); } };
        grid.appendChild(el);
    });
    if (query && !trips.length) grid.innerHTML = '<div class="panel"><h3>No matching trips</h3><p class="muted">Try another destination or clear your search.</p></div>';
    const add = document.createElement('button');
    add.className = 'new';
    add.innerHTML = '<div><b style="font-size:40px">+</b><br><strong>Start somewhere new</strong><p class="muted">Destination, dates, people.</p></div>';
    add.onclick = showModal;
    grid.appendChild(add);
}

// --- Trip Detail ---
function stopTripPolling() {
    if (tripPollInterval) { clearInterval(tripPollInterval); tripPollInterval = null; }
}

async function openTrip(id) {
    hideCalendarOverview();
    setWorkspaceNav('navTrips', 'Trip workspace');
    tripDetail = await api('/api/trips/' + id);
    try { const st = await api('/api/trips/ai/status'); aiAvailable = st.available; } catch(e) { aiAvailable = false; }
    $('dashboard').classList.add('hidden'); $('friendsView').classList.add('hidden'); $('tripView').classList.remove('hidden');
    if ($('workspaceBreadcrumb')) $('workspaceBreadcrumb').textContent = 'Your trips / ' + tripDetail.trip.city;
    $('heroTitle').textContent = tripDetail.trip.title;
    $('heroMeta').textContent = `${tripDetail.trip.dates} · ${tripDetail.trip.groupSize || tripDetail.memberCount} travellers · ${tripDetail.memberCount} joined · ${tripDetail.trip.budget}`;
    $('editTripBtn').classList.toggle('hidden', !isOwner());

    updateHeroCover();

    currentDay = 1; selectedStopIndex = 0;
    showTab('discover');

    stopTripPolling();
    tripPollInterval = setInterval(async () => {
        if (!tripDetail) return stopTripPolling();
        try {
            const prev = JSON.stringify(tripDetail);
            await refreshTrip();
            if (JSON.stringify(tripDetail) !== prev) {
                $('heroTitle').textContent = tripDetail.trip.title;
                $('heroMeta').textContent = `${tripDetail.trip.dates} · ${tripDetail.trip.groupSize || tripDetail.memberCount} travellers · ${tripDetail.memberCount} joined · ${tripDetail.trip.budget}`;
                showTab(currentTab);
            }
        } catch(e) {}
    }, 8000);
}

async function refreshTrip() {
    tripDetail = await api('/api/trips/' + tripDetail.trip.id);
}

if ($('back')) {
    $('back').onclick = async () => {
        stopChatPolling();
        stopTripPolling();
        $('tripView').classList.add('hidden'); $('dashboard').classList.remove('hidden');
        tripDetail = null; await renderDashboard();
    };
}

document.querySelectorAll('[data-tab]').forEach(b => b.onclick = () => showTab(b.dataset.tab));

function showTab(tab) {
    currentTab = tab;
    if (tab !== 'chat') stopChatPolling();
    document.querySelectorAll('[data-tab]').forEach(b => b.classList.toggle('active', b.dataset.tab === tab));
    const c = $('content');
    if (tab === 'discover') TripExperience.render(c, tripDetail, { api, notify:say, isViewer:isViewer(), onChanged:async()=>{await refreshTrip(); return tripDetail;}, onNavigate:showTab });
    else if (tab === 'inspire') renderInspire(c);
    else if (tab === 'itinerary') renderItinerary(c);
    else if (tab === 'calendar') TripCalendar.render(c, tripDetail, { readOnly: isViewer(), api, refresh: async () => { await refreshTrip(); return tripDetail; }, notify: say, editTripDates: isOwner() ? () => $('editTripBtn').click() : null });
    else if (tab === 'map') renderMap(c);
    else if (tab === 'chat') renderChat(c);
    else if (tab === 'friends') renderFriends(c);
    else renderBudget(c);
}

// --- Inspirations ---
let aiRejectedNames = [];

function fmtTime12(t) {
    if (!t) return '';
    const [h,m] = t.split(':').map(Number);
    const ap = h >= 12 ? 'PM' : 'AM';
    const hr = h === 0 ? 12 : h > 12 ? h - 12 : h;
    return `${hr}:${String(m).padStart(2,'0')} ${ap}`;
}

function showAiResults(stops) {
    const area = document.getElementById('aiResults');
    if (!area) return;
    if (!stops || stops.length === 0) {
        area.innerHTML = '<p class="muted" style="text-align:center;padding:10px 0">No events extracted. Try adding more detail.</p>';
        return;
    }
    const confBadge = (c) => {
        if (c === 'HIGH') return '<span class="conf-badge conf-high">HIGH</span>';
        if (c === 'MEDIUM') return '<span class="conf-badge conf-medium">MEDIUM</span>';
        return '<span class="conf-badge conf-low">NEEDS REVIEW</span>';
    };
    const catLabel = (cat) => {
        if (cat === 'FOOD') return 'Food';
        if (cat === 'STAY') return 'Stay';
        if (cat === 'TRANSPORT') return 'Transport';
        if (cat === 'MISC') return 'Misc';
        return 'Activity';
    };
    const costHtml = (s) => {
        if (s.estimatedCostPerPerson != null && s.estimatedCostPerPerson > 0) {
            const sym = s.currency === 'AUD' ? 'A$' : s.currency === 'EUR' ? '€' : s.currency === 'GBP' ? '£' : s.currency === 'JPY' ? '¥' : '$';
            return `<span style="color:#1976d2;font-weight:600;font-size:11px">${sym}${Math.round(s.estimatedCostPerPerson)}/pp</span>`;
        }
        if (s.estimatedCostPerPerson === 0) return '<span style="color:#2e7d32;font-weight:600;font-size:11px">Free</span>';
        return '';
    };
    const totalCost = stops.filter(s => !s._removed).reduce((sum, s) => sum + (s.estimatedCostPerPerson || 0), 0);
    const activeStops = stops.filter(s => !s._removed);
    const currency = stops[0]?.currency || 'USD';
    const sym = currency === 'AUD' ? 'A$' : currency === 'EUR' ? '€' : currency === 'GBP' ? '£' : currency === 'JPY' ? '¥' : '$';

    const locationWarn = (s) => {
        if (!s.locationWarning) return '';
        return `<div class="location-warning">
            <div style="display:flex;align-items:center;gap:6px;margin-bottom:4px">
                <span style="font-size:14px">&#9888;</span>
                <b style="font-size:11px;color:#b45309">Not in your current city</b>
                ${s.travelOptions ? `<span style="font-size:10px;color:var(--text-muted);margin-left:auto">${s.travelOptions}</span>` : ''}
            </div>
            <span style="font-size:11px;color:#92400e">${s.locationWarning}</span>
        </div>`;
    };

    area.innerHTML = `<p class="muted" style="font-size:12px;font-weight:600;margin-bottom:8px">GENERATED ${activeStops.length} EVENT${activeStops.length !== 1 ? 'S' : ''}${totalCost > 0 ? ` · Est. ${sym}${Math.round(totalCost)}/pp total` : ''}</p>` +
        stops.map((s, i) => {
            if (s._removed) return `<div data-ai-idx="${i}" style="background:var(--card);border:1.5px dashed var(--border);border-radius:12px;padding:12px 14px;opacity:0.4;text-align:center">
                <span class="muted" style="font-size:12px">Removed</span>
                <button class="ai-undo-btn btn" style="font-size:11px;padding:2px 10px;margin-left:8px" data-idx="${i}">Undo</button>
            </div>`;
            return `<div data-ai-idx="${i}" style="background:var(--card);border:1.5px solid ${s.locationWarning ? '#fbbf24' : 'var(--border)'};border-radius:12px;padding:12px 14px">
            <div style="display:flex;align-items:center;gap:10px">
                <span class="${catClass(s.category)}" style="font-size:11px;padding:4px 8px;border-radius:8px;font-weight:700">${catLabel(s.category)}</span>
                <div style="flex:1;min-width:0">
                    <div style="font-weight:600;font-size:13px">${escapeHtml(s.name)}${s.suggestedCity ? ` <span class="muted" style="font-size:11px;font-weight:400">(${escapeHtml(s.suggestedCity)})</span>` : ''}${s.dayNumber ? ` <span class="muted" style="font-size:10px;font-weight:400">Day ${s.dayNumber}</span>` : ''}</div>
                    <div class="muted" style="font-size:11px;margin-top:2px">${fmtTime12(s.time)}${s.duration ? ' · ' + s.duration + 'min' : ''}${costHtml(s) ? ' · ' + costHtml(s) : ''}</div>
                </div>
                ${confBadge(s.confidence)}
            </div>
            ${locationWarn(s)}
            <div style="display:flex;gap:6px;margin-top:8px;flex-wrap:wrap">
                <button class="ai-remove-btn btn" style="font-size:11px;padding:4px 10px;color:var(--danger)" data-idx="${i}">Remove</button>
                <button class="ai-replace-btn btn" style="font-size:11px;padding:4px 10px" data-idx="${i}">New suggestion</button>
                <input class="ai-hint-input" data-idx="${i}" placeholder="Optional: what instead?" style="flex:1;font-size:11px;padding:4px 10px;border:1.5px solid var(--border);border-radius:8px;min-width:100px;display:none">
            </div>
        </div>`;
        }).join('') +
        '<p class="muted" style="font-size:11px;text-align:center;margin-top:8px">Review suggestions above, then click "View in Itinerary" to add them.</p>';

    area.querySelectorAll('.ai-remove-btn').forEach(btn => {
        btn.onclick = () => {
            const idx = parseInt(btn.dataset.idx);
            stops[idx]._removed = true;
            aiRejectedNames.push(stops[idx].name);
            showAiResults(stops);
        };
    });

    area.querySelectorAll('.ai-undo-btn').forEach(btn => {
        btn.onclick = () => {
            const idx = parseInt(btn.dataset.idx);
            stops[idx]._removed = false;
            aiRejectedNames = aiRejectedNames.filter(n => n !== stops[idx].name);
            showAiResults(stops);
        };
    });

    area.querySelectorAll('.ai-replace-btn').forEach(btn => {
        btn.onclick = async () => {
            const idx = parseInt(btn.dataset.idx);
            const hintInput = area.querySelector(`.ai-hint-input[data-idx="${idx}"]`);
            if (hintInput && hintInput.style.display === 'none') {
                hintInput.style.display = '';
                hintInput.focus();
                btn.textContent = 'Go';
                return;
            }
            const stop = stops[idx];
            const hint = hintInput ? hintInput.value.trim() : '';
            aiRejectedNames.push(stop.name);
            btn.classList.add('loading'); btn.disabled = true; btn.textContent = 'Thinking...';
            try {
                const replaced = await api('/api/trips/' + tripDetail.trip.id + '/itinerary/suggest-replacement', {
                    method: 'POST',
                    body: JSON.stringify({
                        name: stop.name, note: stop.note || '', category: stop.category || 'ACTIVITY',
                        time: stop.time || null, hint: hint || null,
                        previouslyRejected: aiRejectedNames.join(', ')
                    })
                });
                stops[idx] = { ...stop, ...replaced, _removed: false };
                say('Replaced with: ' + (replaced.name || 'new suggestion'));
            } catch(e) { say(e.message); }
            btn.classList.remove('loading'); btn.disabled = false; btn.textContent = 'New suggestion';
            if (hintInput) { hintInput.style.display = 'none'; hintInput.value = ''; }
            showAiResults(stops);
        };
    });
}

async function handleSmartAdd(tripId, type, content, metadata, btn, c) {
    if (btn) { btn.classList.add('loading'); btn.disabled = true; }
    try {
        await api('/api/trips/' + tripId + '/inspirations', {
            method: 'POST',
            body: JSON.stringify({ type, content, metadata })
        });
        await refreshTrip();
        lastAiResults = null;
        say('Inspiration added');
        renderInspire(c);
    } catch (e) { say(e.message); }
    if (btn) { btn.classList.remove('loading'); btn.disabled = false; }
}

function renderInspire(c) {
    const insps = tripDetail.inspirations || [];
    const feedHtml = insps.length ? insps.map(i => {
        const label = i.type === 'VIDEO' ? 'Video' : i.type === 'VOICE' ? 'Voice' : i.type === 'PDF' ? 'PDF' : i.type === 'IMAGE' ? 'Image' : i.type === 'LINK' ? 'Link' : 'Text';
        let contentHtml = '';
        if (i.type === 'IMAGE' && i.content.startsWith('/uploads/')) {
            contentHtml = `<img src="${i.content}" style="max-width:120px;max-height:80px;border-radius:8px;vertical-align:middle">`;
            if (i.metadata && i.metadata !== 'uploaded image') contentHtml += ` <span>${escapeHtml(i.metadata)}</span>`;
        } else if (i.type === 'VOICE' && i.content.startsWith('/uploads/')) {
            contentHtml = `<div class="audio-player"><audio controls src="${i.content}"></audio></div>`;
            if (i.metadata) contentHtml += ` <span class="muted">${escapeHtml(i.metadata)}</span>`;
        } else if (i.type === 'LINK') {
            let displayUrl = i.content;
            try { displayUrl = new URL(i.content).hostname + new URL(i.content).pathname.replace(/\/$/, ''); } catch(e) {}
            if (displayUrl.length > 50) displayUrl = displayUrl.substring(0, 47) + '...';
            contentHtml = `<a href="${i.content}" target="_blank" rel="noopener" style="color:var(--primary);text-decoration:underline" title="${escapeHtml(i.content)}">${escapeHtml(displayUrl)}</a>`;
            if (i.metadata) {
                const firstLine = i.metadata.split('\n')[0].trim();
                if (firstLine && !firstLine.startsWith('Title:') && !firstLine.startsWith('Description:') && !firstLine.startsWith('Content:'))
                    contentHtml += ` <span class="muted" style="margin-left:4px">${escapeHtml(firstLine)}</span>`;
            }
        } else {
            const text = i.content || '';
            const MAX_LEN = 120;
            if (text.length > MAX_LEN) {
                const uid = 'insp-' + i.id;
                contentHtml = `<span id="${uid}-short">${escapeHtml(text.substring(0, MAX_LEN))}... <a href="#" class="expand-insp" data-uid="${uid}" style="color:var(--primary);font-size:12px">show more</a></span><span id="${uid}-full" class="hidden">${escapeHtml(text)} <a href="#" class="collapse-insp" data-uid="${uid}" style="color:var(--primary);font-size:12px">show less</a></span>`;
            } else {
                contentHtml = escapeHtml(text);
            }
        }
        return `<div class="asset" style="display:flex;align-items:center;justify-content:space-between;overflow:hidden">
          <div style="min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:normal;word-break:break-word"><span class="muted" style="font-size:11px;font-weight:700;margin-right:8px">${label}</span>${contentHtml}</div>
          <button class="delete-btn del-insp" data-id="${i.id}" title="Remove">&times;</button>
        </div>`;
    }).join('') : '<p class="muted" style="text-align:center;padding:20px 0">No inspirations yet. Add your first idea above.</p>';

    c.innerHTML = `
    <div class="two">
      <div class="panel">
        ${!isViewer() ? `
        <h3>Add an inspiration</h3>
        <p class="muted">Text, video, voice, document, image or link.</p>
        <div class="formats">
          <button class="active" id="textTab">Text</button>
          <button id="videoTab">Video</button>
          <button id="voiceTab">Voice</button>
          <button id="docTab">PDF</button>
          <button id="imageTab">Image</button>
          <button id="linkTab">Link</button>
        </div>
        <div id="inspInput">
          <textarea id="idea" placeholder="I want cinematic streets, a rooftop view and late-night food."></textarea>
          <button id="addIdea" class="btn primary wide" style="margin-top:16px">Add to trip</button>
        </div>
        ` : '<h3>Inspirations</h3><p class="muted">You have view-only access to this trip.</p>'}
        <div style="margin-top:24px">
          <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:12px">
            <b style="font-size:14px">${insps.length} inspiration${insps.length !== 1 ? 's' : ''}</b>
            ${(tripDetail.usedInspirationCount || 0) > 0 ? `<button id="historyBtn" class="btn small" style="font-size:12px;padding:4px 12px">History (${tripDetail.usedInspirationCount})</button>` : ''}
          </div>
          <div id="feed">${feedHtml}</div>
        </div>
      </div>
      ${!isViewer() ? `
      <div class="panel ai-panel">
        ${aiAvailable ? `
        <h3>AI Suggestions</h3>
        <p class="muted">Add your ideas first, then click Generate Itinerary to have AI create activities from all your inspirations at once.</p>
        <div id="aiResultsArea" style="margin:20px 0">
          <div id="aiResults" style="display:flex;flex-direction:column;gap:10px"></div>
        </div>
        <button id="generateAi" class="btn primary wide" ${insps.filter(i => ['PENDING','FAILED'].includes(i.processingStatus)).length === 0 ? 'disabled' : ''}>Generate Itinerary${insps.filter(i => ['PENDING','FAILED'].includes(i.processingStatus)).length > 0 ? ' (' + insps.filter(i => ['PENDING','FAILED'].includes(i.processingStatus)).length + ' new)' : ''}</button>
        <button id="viewItinerary" class="btn wide hidden" style="margin-top:8px">View in Itinerary</button>
        <p class="muted" style="font-size:11px;text-align:center;margin-top:8px">Add 2-3 ideas, then generate. Use "Fill day" on each day for AI extras.</p>
        ` : `
        <h3>Manual Mode</h3>
        <p class="muted">AI is unavailable (no API key configured). Inspirations are saved and you can manually create itinerary events in the Itinerary tab.</p>
        <div id="aiResults" style="display:flex;flex-direction:column;gap:10px;margin:20px 0"></div>
        <button id="viewItinerary" class="btn primary wide" ${insps.length === 0 ? 'disabled' : ''}>View Itinerary</button>
        `}
      </div>
      ` : ''}
    </div>`;

    const hasProcessed = insps.some(i => i.processingStatus === 'COMPLETE');
    if (lastAiResults && lastAiResults.length > 0) {
        showAiResults(lastAiResults);
    } else if (lastAiResults !== null && lastAiResults !== undefined && lastAiResults.length === 0) {
        const area = document.getElementById('aiResults');
        if (area) area.innerHTML = '<p class="muted" style="text-align:center;padding:10px 0">AI couldn\'t extract specific events — try adding more detail to your inspirations.</p>';
    } else {
        const area = document.getElementById('aiResults');
        const pendingCount = insps.filter(i => ['PENDING','FAILED'].includes(i.processingStatus)).length;
        if (area) {
            if (pendingCount > 0) {
                area.innerHTML = `<p class="muted" style="text-align:center;padding:20px 0">${pendingCount} new idea${pendingCount !== 1 ? 's' : ''} ready — click Generate Itinerary when you're done adding</p>`;
            } else if (insps.length > 0) {
                area.innerHTML = `<p class="muted" style="text-align:center;padding:20px 0">All inspirations processed. Add more ideas or view your itinerary.</p>`;
            } else {
                area.innerHTML = '<p class="muted" style="text-align:center;padding:20px 0">Add ideas to get started</p>';
            }
        }
    }
    const viewBtn = document.getElementById('viewItinerary');
    if (viewBtn && (hasProcessed || (lastAiResults && lastAiResults.length > 0))) {
        viewBtn.classList.remove('hidden');
    }

    let activeFormat = 'text';
    function setFormat(fmt) {
        activeFormat = fmt;
        document.querySelectorAll('.formats button').forEach(b => b.classList.remove('active'));
    }

    function showTextInput() {
        setFormat('text');
        $('textTab').classList.add('active');
        $('inspInput').innerHTML = `
          <textarea id="idea" placeholder="I want cinematic streets, a rooftop view and late-night food."></textarea>
          <button id="addIdea" class="btn primary wide" style="margin-top:16px">Add to trip</button>`;
        $('addIdea').onclick = async () => {
            const text = $('idea').value.trim(); if (!text) return;
            await handleSmartAdd(tripDetail.trip.id, 'TEXT', text, 'added by you', $('addIdea'), c);
        };
    }

    function showImageInput() {
        setFormat('image');
        $('imageTab').classList.add('active');
        $('inspInput').innerHTML = `
          <div style="border:2px dashed var(--border);padding:30px;border-radius:20px;text-align:center">
            <b>Choose an image</b>
            <p class="muted">Upload a photo for inspiration.</p>
            <input id="imageFile" type="file" accept="image/*" style="margin-top:12px">
          </div>
          <div style="margin-top:12px;padding:10px 14px;background:var(--surface);border:1px solid var(--border);border-radius:10px">
            <label style="font-size:12px;font-weight:600;color:var(--text)">Add context (optional)</label>
            <p class="muted" style="font-size:11px;margin:2px 0 6px">GPT-6 Sol can read your image. Add any preferences or details you want it to consider.</p>
            <input id="imageCaption" placeholder="e.g. Sydney Harbour Bridge at sunset" style="width:100%">
          </div>
          <button id="addImage" class="btn primary wide" style="margin-top:12px" disabled>Add image to trip</button>`;
        let uploadedUrl = null;
        $('imageFile').onchange = async (e) => {
            const file = e.target.files[0]; if (!file) return;
            const formData = new FormData();
            formData.append('file', file);
            formData.append('tripId', String(tripDetail.trip.id));
            try {
                const res = await uploadWithCsrf('/api/upload', formData);
                const data = await res.json();
                if (!res.ok) throw new Error(data.error || 'Upload failed');
                uploadedUrl = data.url;
                $('addImage').disabled = false;
                say('Image uploaded');
            } catch (err) { say(err.message); }
        };
        $('addImage').onclick = async () => {
            if (!uploadedUrl) return;
            const desc = ($('imageCaption').value || '').trim();
            await handleSmartAdd(tripDetail.trip.id, 'IMAGE', uploadedUrl, desc, $('addImage'), c);
        };
    }

    function showLinkInput() {
        setFormat('link');
        $('linkTab').classList.add('active');
        $('inspInput').innerHTML = `
          <input id="linkUrl" type="url" placeholder="https://example.com/amazing-place" style="margin-bottom:8px">
          <input id="linkNote" placeholder="Why this link? (optional)">
          <div id="linkPreview" class="hidden" style="margin-top:8px;padding:10px 14px;background:var(--surface);border:1px solid var(--border);border-radius:10px;font-size:12px;color:var(--text-muted);max-height:120px;overflow-y:auto"></div>
          <button id="addLink" class="btn primary wide" style="margin-top:12px">Add link to trip</button>`;
        let scrapedMeta = '';
        $('linkUrl').onblur = async () => {
            const url = $('linkUrl').value.trim();
            if (!url) return;
            try {
                new URL(url);
            } catch { return; }
            const preview = $('linkPreview');
            preview.textContent = 'Fetching page info...';
            preview.classList.remove('hidden');
            try {
                const data = await api('/api/trips/scrape-link', { method: 'POST', body: JSON.stringify({ url }) });
                const parts = [];
                if (data.title) parts.push('Title: ' + data.title);
                if (data.description) parts.push('Description: ' + data.description);
                if (data.text) parts.push('Content: ' + data.text.substring(0, 500));
                scrapedMeta = parts.join('\n');
                if (parts.length) {
                    preview.textContent = (data.title || 'No title') + (data.description ? ' — ' + data.description : '');
                } else {
                    preview.textContent = data.error || 'Could not fetch page info (AI will use the URL only)';
                }
            } catch {
                preview.textContent = 'Could not fetch page info (AI will use the URL only)';
            }
        };
        $('addLink').onclick = async () => {
            const url = $('linkUrl').value.trim();
            if (!url) return say('Enter a URL');
            const note = $('linkNote').value || '';
            const metadata = scrapedMeta ? (note ? note + '\n' + scrapedMeta : scrapedMeta) : note;
            await handleSmartAdd(tripDetail.trip.id, 'LINK', url, metadata, $('addLink'), c);
        };
    }

    function showVoiceInput() {
        setFormat('voice');
        $('voiceTab').classList.add('active');
        $('inspInput').innerHTML = `
          <div style="border:2px dashed var(--border);padding:30px;border-radius:20px;text-align:center">
            <button id="recordBtn" class="btn primary" style="padding:16px 36px;border-radius:50px">Record Voice Note</button>
            <div id="recordStatus" class="muted" style="margin-top:16px">Tap to start recording</div>
          </div>
          <div id="transcriptBox" class="hidden" style="margin-top:12px;padding:12px 16px;background:var(--surface);border:1px solid var(--border);border-radius:12px">
            <label style="font-size:11px;font-weight:600;text-transform:uppercase;letter-spacing:.5px;color:var(--text-muted)">Transcript</label>
            <div id="liveTranscript" class="muted hidden" style="font-size:12px;margin-top:4px;font-style:italic"></div>
            <textarea id="transcriptEdit" rows="3" style="width:100%;margin-top:6px;padding:8px 10px;border:1px solid var(--border);border-radius:8px;font:inherit;resize:vertical;background:var(--bg);color:var(--text)"></textarea>
            <p class="muted" style="font-size:11px;margin-top:4px">Edit if the transcription isn't quite right.</p>
          </div>
          <button id="addVoice" class="btn primary wide hidden" style="margin-top:12px">Add voice note to trip</button>`;
        let mediaRecorder = null;
        let chunks = [];
        let uploadedUrl = null;
        let transcript = '';
        let interimText = '';
        let recognition = null;
        let recognitionEnded = false;

        const SpeechRecognition = window.SpeechRecognition || window.webkitSpeechRecognition;

        function showTranscriptResult() {
            if (transcript.trim()) {
                $('transcriptEdit').value = transcript.trim();
                if ($('liveTranscript')) $('liveTranscript').classList.add('hidden');
            } else {
                $('transcriptEdit').value = '';
                $('transcriptEdit').placeholder = 'Type what you said here';
            }
            $('transcriptBox').classList.remove('hidden');
            $('addVoice').classList.remove('hidden');
        }

        $('recordBtn').onclick = async () => {
            if (mediaRecorder && mediaRecorder.state === 'recording') {
                mediaRecorder.stop();
                if (recognition) try { recognition.stop(); } catch(_){}
                $('recordBtn').textContent = 'Record Voice Note';
                $('recordBtn').style.background = '';
                $('recordStatus').innerHTML = '<span class="muted">Processing...</span>';
                return;
            }
            try {
                const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
                chunks = [];
                transcript = '';
                interimText = '';
                recognitionEnded = false;
                mediaRecorder = new MediaRecorder(stream);
                mediaRecorder.ondataavailable = e => { if (e.data.size > 0) chunks.push(e.data); };

                let uploadDone = false;
                let recognitionDone = false;

                function checkBothDone() {
                    if (uploadDone && recognitionDone) showTranscriptResult();
                }

                mediaRecorder.onstop = async () => {
                    stream.getTracks().forEach(t => t.stop());
                    const blob = new Blob(chunks, { type: 'audio/webm' });
                    const formData = new FormData();
                    formData.append('file', blob, 'voice-note.webm');
                    formData.append('tripId', String(tripDetail.trip.id));
                    try {
                        const res = await uploadWithCsrf('/api/upload', formData);
                        const data = await res.json();
                        if (!res.ok) throw new Error(data.error || 'Upload failed');
                        uploadedUrl = data.url;
                        $('recordStatus').innerHTML = `<div class="audio-player"><audio controls src="${uploadedUrl}"></audio></div>`;
                        uploadDone = true;
                        if (recognitionDone) checkBothDone();
                        else setTimeout(() => { if (!recognitionDone) { recognitionDone = true; checkBothDone(); } }, 2000);
                        say('Voice note recorded');
                    } catch (err) { say(err.message); $('recordStatus').textContent = 'Upload failed. Try again.'; }
                };

                if (SpeechRecognition) {
                    recognition = new SpeechRecognition();
                    recognition.continuous = true;
                    recognition.interimResults = true;
                    recognition.lang = 'en-US';
                    recognition.onresult = e => {
                        let final = '', interim = '';
                        for (let i = 0; i < e.results.length; i++) {
                            if (e.results[i].isFinal) final += e.results[i][0].transcript + ' ';
                            else interim += e.results[i][0].transcript;
                        }
                        if (final) transcript = final;
                        interimText = interim;
                        if ($('liveTranscript') && (transcript || interimText)) {
                            $('liveTranscript').textContent = (transcript + interimText).trim() || '';
                            $('liveTranscript').classList.remove('hidden');
                            $('transcriptBox').classList.remove('hidden');
                        }
                    };
                    recognition.onend = () => {
                        recognitionDone = true;
                        if (uploadDone) checkBothDone();
                    };
                    recognition.onerror = (e) => {
                        console.warn('SpeechRecognition error:', e.error);
                        if (e.error === 'not-allowed') {
                            $('recordStatus').textContent = 'Microphone access blocked for speech recognition.';
                        }
                        recognitionDone = true;
                        if (uploadDone) checkBothDone();
                    };
                    recognition.start();
                } else {
                    recognitionDone = true;
                }

                mediaRecorder.start();
                $('recordBtn').textContent = 'Stop Recording';
                $('recordBtn').style.background = '#d85b47';
                $('recordStatus').innerHTML = '<div class="recording-indicator"><span class="recording-dot"></span> Recording...</div>';
                if (SpeechRecognition) {
                    $('transcriptBox').classList.remove('hidden');
                    if ($('liveTranscript')) { $('liveTranscript').textContent = 'Listening...'; $('liveTranscript').classList.remove('hidden'); }
                }
            } catch (e) {
                say('Microphone access denied');
                $('recordStatus').textContent = 'Please allow microphone access and try again.';
            }
        };
        $('addVoice').onclick = async () => {
            if (!uploadedUrl) return;
            const finalTranscript = $('transcriptEdit') ? $('transcriptEdit').value.trim() : '';
            await handleSmartAdd(tripDetail.trip.id, 'VOICE', uploadedUrl, finalTranscript || 'voice note', $('addVoice'), c);
        };
    }

    function showVideoInput() {
        setFormat('video');
        $('videoTab').classList.add('active');
        $('inspInput').innerHTML = `
          <div style="border:2px dashed var(--border);padding:30px;border-radius:20px;text-align:center">
            <b>Video inspiration</b>
            <p class="muted">Saw a travel video or TikTok? Describe what was in it and we'll plan it for you.</p>
          </div>
          <div style="margin-top:12px;padding:10px 14px;background:var(--surface);border:1px solid var(--border);border-radius:10px">
            <label style="font-size:12px;font-weight:600;color:var(--text)">Describe the video <span style="color:var(--danger)">*</span></label>
            <p class="muted" style="font-size:11px;margin:2px 0 6px">The AI can't watch videos — tell it what places, food or activities you saw.</p>
            <textarea id="videoDesc" rows="3" placeholder="e.g. A TikTok showing hidden rooftop bars in Tokyo with city views and cocktails" style="width:100%"></textarea>
          </div>
          <input id="videoLink" placeholder="Video link (optional)" style="margin-top:8px">
          <button id="addVideo" class="btn primary wide" style="margin-top:12px">Add video idea to trip</button>`;
        $('addVideo').onclick = async () => {
            const desc = ($('videoDesc').value || '').trim();
            if (!desc) return say('Please describe what was in the video');
            const link = ($('videoLink').value || '').trim();
            const content = link ? link : desc;
            const metadata = link ? desc : 'video inspiration';
            await handleSmartAdd(tripDetail.trip.id, link ? 'LINK' : 'TEXT', content, metadata, $('addVideo'), c);
        };
    }

    function showDocInput() {
        setFormat('doc');
        $('docTab').classList.add('active');
        $('inspInput').innerHTML = `
          <div style="border:2px dashed var(--border);padding:30px;border-radius:20px;text-align:center">
            <b>Upload a document</b>
            <p class="muted">PDF or text files. Text will be extracted automatically.</p>
            <input id="docFile" type="file" accept=".pdf,.txt" style="margin-top:12px">
          </div>
          <div id="docResult"></div>`;
        $('docFile').onchange = async e => {
            const f = e.target.files[0]; if (!f) return;
            $('docResult').innerHTML = `<div class="asset" style="margin-top:16px"><b>${escapeHtml(f.name)}</b><span class="muted" style="margin-left:8px">Extracting text...</span></div>`;
            let extractedText = '';
            try {
                if (f.name.toLowerCase().endsWith('.pdf') && typeof pdfjsLib !== 'undefined') {
                    const arrayBuffer = await f.arrayBuffer();
                    const pdf = await pdfjsLib.getDocument({ data: arrayBuffer }).promise;
                    const pages = [];
                    for (let p = 1; p <= Math.min(pdf.numPages, 20); p++) {
                        const page = await pdf.getPage(p);
                        const tc = await page.getTextContent();
                        pages.push(tc.items.map(item => item.str).join(' '));
                    }
                    extractedText = pages.join('\n\n').trim();
                } else {
                    extractedText = await f.text();
                }
            } catch (err) {
                console.error('Text extraction failed:', err);
            }
            const preview = extractedText ? extractedText.substring(0, 200) + (extractedText.length > 200 ? '...' : '') : '(could not extract text)';
            $('docResult').innerHTML = `
              <div class="asset" style="margin-top:16px"><b>${escapeHtml(f.name)}</b></div>
              <div style="margin-top:8px;padding:10px 14px;background:var(--surface);border:1px solid var(--border);border-radius:10px;font-size:12px;color:var(--text-muted);max-height:120px;overflow-y:auto">${escapeHtml(preview)}</div>
              <button id="addDoc" class="btn primary wide" style="margin-top:8px"${extractedText ? '' : ' disabled'}>Add document to trip</button>
              ${extractedText ? '' : '<p class="muted" style="font-size:11px;text-align:center;margin-top:4px">Could not extract text from this file.</p>'}`;
            if (extractedText && $('addDoc')) {
                const truncated = extractedText.length > 2000 ? extractedText.substring(0, 2000) : extractedText;
                $('addDoc').onclick = async () => {
                    await handleSmartAdd(tripDetail.trip.id, 'PDF', truncated, f.name, $('addDoc'), c);
                };
            }
        };
    }

    // Wire up format tabs
    $('textTab').onclick = showTextInput;
    $('videoTab').onclick = showVideoInput;
    $('voiceTab').onclick = showVoiceInput;
    $('docTab').onclick = showDocInput;
    $('imageTab').onclick = showImageInput;
    $('linkTab').onclick = showLinkInput;

    // Initial text add handler
    if ($('addIdea')) {
        $('addIdea').onclick = async () => {
            const text = $('idea').value.trim(); if (!text) return;
            await handleSmartAdd(tripDetail.trip.id, 'TEXT', text, 'added by you', $('addIdea'), c);
        };
    }

    document.querySelectorAll('.expand-insp').forEach(a => a.onclick = (e) => {
        e.preventDefault();
        const uid = a.dataset.uid;
        document.getElementById(uid + '-short').classList.add('hidden');
        document.getElementById(uid + '-full').classList.remove('hidden');
    });
    document.querySelectorAll('.collapse-insp').forEach(a => a.onclick = (e) => {
        e.preventDefault();
        const uid = a.dataset.uid;
        document.getElementById(uid + '-full').classList.add('hidden');
        document.getElementById(uid + '-short').classList.remove('hidden');
    });

    document.querySelectorAll('.del-insp').forEach(b => b.onclick = async (e) => {
        e.stopPropagation();
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/inspirations/' + b.dataset.id, { method: 'DELETE' });
            await refreshTrip(); renderInspire(c); say('Inspiration removed');
        } catch (e) { say(e.message); }
    });

    if ($('generateAi')) {
        $('generateAi').onclick = async () => {
            const btn = $('generateAi');
            btn.classList.add('loading'); btn.disabled = true; btn.textContent = 'Generating...';
            const area = document.getElementById('aiResults');
            if (area) area.innerHTML = '<div style="text-align:center;padding:20px"><div class="loading" style="display:inline-block;width:24px;height:24px;border:3px solid var(--border);border-top-color:var(--primary);border-radius:50%;animation:spin .6s linear infinite"></div><p class="muted" style="margin-top:10px;font-size:13px">AI is analyzing all your inspirations...</p></div>';
            try {
                const result = await api('/api/trips/' + tripDetail.trip.id + '/inspirations/process-all', { method: 'POST' });
                await refreshTrip();
                if (result.aiError) {
                    lastAiResults = [];
                    say(result.aiError);
                } else if (result.generatedStops && result.generatedStops.length > 0) {
                    lastAiResults = result.generatedStops;
                    aiRejectedNames = [];
                    say(`Generated ${result.generatedStops.length} event${result.generatedStops.length !== 1 ? 's' : ''} from your inspirations`);
                } else {
                    lastAiResults = [];
                    say('No events could be extracted — try adding more detail');
                }
                renderInspire(c);
            } catch (e) {
                say(e.message);
                lastAiResults = null;
                renderInspire(c);
            }
        };
    }

    if ($('viewItinerary')) {
        $('viewItinerary').onclick = async () => {
            const btn = $('viewItinerary');
            btn.classList.add('loading'); btn.disabled = true;
            try {
                const stopsToAdd = (lastAiResults || []).filter(s => !s._removed);
                if (stopsToAdd.length > 0) {
                    await api('/api/trips/' + tripDetail.trip.id + '/itinerary/add-batch', {
                        method: 'POST',
                        body: JSON.stringify(stopsToAdd.map(s => ({
                            name: s.name, category: s.category, time: s.time,
                            duration: s.duration, note: s.note, dayNumber: s.dayNumber,
                            estimatedCostPerPerson: s.estimatedCostPerPerson,
                            latitude: s.latitude, longitude: s.longitude,
                            sourceInspirationId: s.sourceInspirationId
                        })))
                    });
                }
                await api('/api/trips/' + tripDetail.trip.id + '/itinerary/generate', { method: 'POST' });
                await refreshTrip();
                lastAiResults = null;
                showTab('itinerary');
            } catch (e) { say(e.message); btn.classList.remove('loading'); btn.disabled = false; }
        };
    }

    if ($('historyBtn')) {
        $('historyBtn').onclick = async () => {
            try {
                const history = await api('/api/trips/' + tripDetail.trip.id + '/inspirations/history');
                showInspirationHistory(history, c);
            } catch (e) { say(e.message); }
        };
    }
}

function showInspirationHistory(items, container) {
    const listHtml = items.length ? items.map((i, idx) => {
        const label = i.type === 'VIDEO' ? 'Video' : i.type === 'VOICE' ? 'Voice' : i.type === 'PDF' ? 'PDF' : i.type === 'IMAGE' ? 'Image' : i.type === 'LINK' ? 'Link' : 'Text';
        let contentHtml = '';
        if (i.type === 'IMAGE' && i.content.startsWith('/uploads/')) {
            contentHtml = `<img src="${i.content}" style="max-width:100px;max-height:60px;border-radius:8px;vertical-align:middle">`;
            if (i.metadata && i.metadata !== 'uploaded image') contentHtml += ` <span>${escapeHtml(i.metadata)}</span>`;
        } else if (i.type === 'LINK') {
            let displayUrl = i.content;
            try { displayUrl = new URL(i.content).hostname + new URL(i.content).pathname.replace(/\/$/, ''); } catch(e) {}
            if (displayUrl.length > 50) displayUrl = displayUrl.substring(0, 47) + '...';
            contentHtml = `<a href="${i.content}" target="_blank" rel="noopener" style="color:var(--primary);text-decoration:underline" title="${escapeHtml(i.content)}">${escapeHtml(displayUrl)}</a>`;
        } else {
            const text = i.content || '';
            const MAX_LEN = 120;
            if (text.length > MAX_LEN) {
                const uid = 'hist-' + idx;
                contentHtml = `<span id="${uid}-short">${escapeHtml(text.substring(0, MAX_LEN))}... <a href="#" class="expand-hist" data-uid="${uid}" style="color:var(--primary);font-size:12px">show more</a></span><span id="${uid}-full" class="hidden">${escapeHtml(text)} <a href="#" class="collapse-hist" data-uid="${uid}" style="color:var(--primary);font-size:12px">show less</a></span>`;
            } else {
                contentHtml = escapeHtml(text);
            }
        }
        const date = i.createdAt ? new Date(i.createdAt).toLocaleDateString('en-AU', { day:'numeric', month:'short', hour:'2-digit', minute:'2-digit' }) : '';
        return `<div class="asset" style="opacity:0.8;overflow:hidden">
          <div style="display:flex;align-items:center;gap:8px;min-width:0;overflow:hidden">
            <span class="muted" style="font-size:11px;font-weight:700;flex-shrink:0">${label}</span>
            <span style="overflow:hidden;text-overflow:ellipsis;white-space:normal;word-break:break-word">${contentHtml}</span>
          </div>
          <span class="muted" style="font-size:11px">${date}</span>
        </div>`;
    }).join('') : '<p class="muted" style="text-align:center;padding:20px 0">No past inspirations.</p>';

    container.innerHTML = `
    <div class="panel" style="max-width:700px;margin:0 auto">
      <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:16px">
        <h3 style="margin:0">Inspiration History</h3>
        <div style="display:flex;gap:8px">
          ${items.length ? '<button id="clearHistory" class="btn small" style="background:var(--danger);color:#fff">Clear History</button>' : ''}
          <button id="backFromHistory" class="btn small">Back</button>
        </div>
      </div>
      <p class="muted" style="margin-bottom:16px">These inspirations were used to generate your itinerary and have been archived.</p>
      ${listHtml}
    </div>`;

    $('backFromHistory').onclick = () => renderInspire(container);
    if ($('clearHistory')) {
        $('clearHistory').onclick = () => {
            showConfirm({
                icon: '',
                title: 'Clear inspiration history?',
                desc: 'This will permanently delete all archived inspirations for this trip. This cannot be undone.',
                btnText: 'Clear History',
                onConfirm: async () => {
                    try {
                        await api('/api/trips/inspirations/clear-history', {
                            method: 'POST',
                            body: JSON.stringify({ tripId: String(tripDetail.trip.id) })
                        });
                        await refreshTrip();
                        say('History cleared');
                        renderInspire(container);
                    } catch (e) { say(e.message); }
                }
            });
        };
    }
    document.querySelectorAll('.expand-hist').forEach(a => a.onclick = (e) => {
        e.preventDefault();
        const uid = a.dataset.uid;
        document.getElementById(uid + '-short').classList.add('hidden');
        document.getElementById(uid + '-full').classList.remove('hidden');
    });
    document.querySelectorAll('.collapse-hist').forEach(a => a.onclick = (e) => {
        e.preventDefault();
        const uid = a.dataset.uid;
        document.getElementById(uid + '-full').classList.add('hidden');
        document.getElementById(uid + '-short').classList.remove('hidden');
    });
}

// --- Itinerary ---
function getTripDayCount() {
    const t = tripDetail.trip;
    if (t.rawStartDate && t.rawEndDate) {
        const start = new Date(t.rawStartDate + 'T00:00:00');
        const end = new Date(t.rawEndDate + 'T00:00:00');
        const diff = Math.round((end - start) / (1000*60*60*24)) + 1;
        return Math.max(diff, 1);
    }
    const allStops = tripDetail.itinerary || [];
    const maxDay = allStops.reduce((m, s) => Math.max(m, s.dayNumber), 0);
    return Math.max(maxDay, 1);
}

function detectConflicts(stops) {
    // Manual display order is independent of time; compare chronologically for overlap warnings.
    const chronological = [...stops].filter(s => s.time).sort((a, b) => a.time.localeCompare(b.time));
    const conflicts = [];
    for (let i = 1; i < chronological.length; i++) {
        const prev = chronological[i-1];
        const curr = chronological[i];
        if (prev.endTime && curr.time && curr.time < prev.endTime) {
            conflicts.push({ a: prev, b: curr });
        }
    }
    return conflicts;
}

// Quick-action previews live in memory only. Nothing changes until the user applies them.
let itineraryQuickPreview = null;

function renderItinerary(c) {
    const allStops = tripDetail.itinerary || [];
    const dayCount = getTripDayCount();
    const stops = allStops.filter(s => {
        if (!s.duration || s.duration <= 0) return s.dayNumber === currentDay;
        const startDay = s.dayNumber;
        let startMins = 0;
        if (s.time) {
            const parts = s.time.split(':');
            startMins = (parseInt(parts[0]) * 60) + parseInt(parts[1]);
        }
        const totalStartMins = ((startDay - 1) * 24 * 60) + startMins;
        const totalEndMins = totalStartMins + s.duration;
        const currentDayStartMins = (currentDay - 1) * 24 * 60;
        const currentDayEndMins = currentDay * 24 * 60;
        return totalStartMins < currentDayEndMins && totalEndMins > currentDayStartMins;
    });

    // Persisted manual ordering takes priority; time is still shown and conflicts are flagged.
    stops.sort((a, b) => (a.orderIndex ?? 0) - (b.orderIndex ?? 0)
        || a.dayNumber - b.dayNumber || a.id - b.id);

    const sel = stops[selectedStopIndex] || stops[0];

    const catColors = { FOOD: '#e65100', STAY: '#1565c0', TRANSPORT: '#7b1fa2', ACTIVITY: '#2e7d32', MISC: '#c62828' };
    const catNames = { FOOD: 'Food', STAY: 'Stay', TRANSPORT: 'Transport', ACTIVITY: 'Activity', MISC: 'Misc' };
    function catDot(cat) { return catColors[(cat||'ACTIVITY').toUpperCase()] || '#2e7d32'; }
    function catName(cat) { return catNames[(cat||'ACTIVITY').toUpperCase()] || 'Activity'; }
    function statusHtml(st) {
        const s = (st||'PROPOSED').toUpperCase();
        if (s === 'CONFIRMED') return '<span style="color:#2e7d32;font-weight:700;font-size:11px;text-transform:uppercase;letter-spacing:0.3px">Confirmed</span>';
        if (s === 'DISCARDED') return '<span style="color:#999;font-weight:700;font-size:11px;text-transform:uppercase;letter-spacing:0.3px">Discarded</span>';
        return '<span style="color:#ff9800;font-weight:700;font-size:11px;text-transform:uppercase;letter-spacing:0.3px">Proposed</span>';
    }
    function sourceBadge(source) {
        if (source === 'AI') return '<span class="source-badge source-ai">AI fill</span>';
        return '<span class="source-badge source-user">Your pick</span>';
    }
    function fmtTime(t) {
        if (!t) return '';
        const [h,m] = t.split(':').map(Number);
        const ap = h >= 12 ? 'PM' : 'AM';
        const hr = h === 0 ? 12 : h > 12 ? h - 12 : h;
        return `${hr}:${String(m).padStart(2,'0')} ${ap}`;
    }
    function catBadge(cat) {
        const col = catDot(cat);
        return `<span style="display:inline-flex;align-items:center;gap:5px;font-size:11px;font-weight:600;color:${col};background:${col}12;padding:3px 8px;border-radius:6px"><span style="width:6px;height:6px;border-radius:50%;background:${col}"></span>${catName(cat)}</span>`;
    }
    function fmtDuration(dur) {
        if (!dur) return '';
        if (dur < 60) return dur + ' min';
        const h = Math.floor(dur / 60);
        const m = dur % 60;
        return h + 'h' + (m ? ' ' + m + 'm' : '');
    }
    function costBadge(cost) {
        if (cost === 0) return '<span class="cost-badge free">Free</span>';
        if (cost != null) return `<span class="cost-badge">$${Number(cost).toFixed(0)}/pp</span>`;
        return '<span class="cost-badge tba">TBA</span>';
    }
    function timePicker(pfx, val) {
        return `<div class="time-picker-wrap">
            <svg class="time-picker-icon" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="10"/><path d="M12 6v6l4 2"/></svg>
            <input type="text" id="${pfx}TimeInput" class="time-flatpickr" placeholder="Select time" value="${val || ''}" style="margin:0">
        </div>`;
    }
    function readTime(pfx) {
        return document.getElementById(pfx + 'TimeInput')?.value || '12:00';
    }

    // Day selector: dropdown for 5+ days, pills otherwise
    let daySelectorHtml;
    if (dayCount >= 5) {
        daySelectorHtml = `
          <div class="day-dropdown-wrap">
            <button class="day-dropdown-trigger" id="dayDropTrigger">${currentDay === 0 ? 'Backlog' : `Day ${currentDay} of ${dayCount}`}</button>
            <div class="day-dropdown-list hidden" id="dayDropList">
              ${Array.from({length: dayCount}, (_, i) => i+1).map(d => {
                  const dayStops = allStops.filter(s => {
                      if (!s.duration || s.duration <= 0) return s.dayNumber === d;
                      const startDay = s.dayNumber;
                      let startMins = 0;
                      if (s.time) {
                          const parts = s.time.split(':');
                          startMins = (parseInt(parts[0]) * 60) + parseInt(parts[1]);
                      }
                      const totalStartMins = ((startDay - 1) * 24 * 60) + startMins;
                      const totalEndMins = totalStartMins + s.duration;
                      const currentDayStartMins = (d - 1) * 24 * 60;
                      const currentDayEndMins = d * 24 * 60;
                      return totalStartMins < currentDayEndMins && totalEndMins > currentDayStartMins;
                  });
                  const dayCity = getCityForDay(d);
                  const cityTag = dayCity !== tripDetail.trip.city ? ` · ${dayCity}` : '';
                  const label = dayStops.length ? `Day ${d}${cityTag} · ${dayStops.length} activities` : `Day ${d}${cityTag} · No activities`;
                  return `<button class="${d === currentDay ? 'active' : ''}" data-day="${d}">${label}</button>`;
              }).join('')}
              <button class="${currentDay === 0 ? 'active' : ''}" data-day="0">Backlog</button>
            </div>
          </div>`;
    } else {
        daySelectorHtml = `<div class="day-selector">
          ${Array.from({length: dayCount}, (_, i) => i+1).map(d =>
              `<button class="day-pill ${d === currentDay ? 'active' : ''}" data-day="${d}">Day ${d}</button>`
          ).join('')}
          <button class="day-pill ${currentDay === 0 ? 'active' : ''}" data-day="0">Backlog</button>
        </div>`;
    }

    // Detect conflicts
    const conflicts = detectConflicts(stops);
    let conflictHtml = '';
    if (conflicts.length > 0) {
        conflictHtml = conflicts.map(cf =>
            `<div class="conflict-warn">⚠ Time conflict: "${cf.a.name}" and "${cf.b.name}" overlap. Consider adjusting times.</div>`
        ).join('');
    }

    c.innerHTML = `
    <div class="two">
      <div class="panel">
        ${daySelectorHtml}
        <div id="weatherStrip"></div>
        <div style="display:flex;justify-content:space-between;align-items:center;margin-bottom:4px">
          <h3 style="margin:0">Day ${currentDay} in ${getCityForDay(currentDay)}</h3>
          <div style="display:flex;gap:8px;align-items:center">
            <button class="btn" id="travelTipsBtn" style="font-size:12px;padding:8px 14px">Travel tips</button>
            <button class="btn export-cal-btn" data-day="${currentDay}" style="font-size:12px;padding:8px 14px">Export day</button>
          </div>
        </div>
        <p class="muted" style="margin-bottom:16px;font-size:13px">Vote to confirm activities. Owner decides the final plan.</p>

        ${conflictHtml}

        <div class="timeline">
          ${stops.length ? stops.map((x, i) => `
            <div class="stop pickStop ${i === selectedStopIndex ? 'active' : ''} ${x.status === 'DISCARDED' ? 'discarded' : ''}" data-index="${i}" data-stop-id="${x.id}" style="${x.source === 'AI' && x.status !== 'CONFIRMED' ? 'border-left:3px dashed #7b1fa2;opacity:0.85' : x.source === 'MANUAL' ? 'border-left:3px solid #1565c0' : x.status === 'CONFIRMED' ? 'border-left:3px solid #2e7d32' : ''}">
              <div style="display:flex;justify-content:space-between;align-items:flex-start">
                <div style="flex:1">
                  <div style="display:flex;gap:8px;align-items:center;margin-bottom:6px;flex-wrap:wrap">
                    <span style="font-size:13px;font-weight:700;color:var(--text-muted);min-width:65px">${fmtTime(x.time)}${x.endTime ? ' – ' + fmtTime(x.endTime) : ''}</span>
                    ${catBadge(x.category)}
                    ${sourceBadge(x.source)}
                    ${statusHtml(x.status)}
                    ${x.duration ? `<span class="duration-badge">${fmtDuration(x.duration)}</span>` : ''}
                    ${costBadge(x.estimatedCostPerPerson)}
                  </div>
                  <b style="font-size:15px;display:block;margin-bottom:2px">${x.name}</b>
                  ${x.aiReason || x.note ? `<div class="muted" style="font-size:12px">${escapeHtml(x.aiReason || x.note)}</div>` : ''}
                  ${x.sourceInspirationId ? `<div class="muted" style="font-size:11px;margin-top:4px">From inspiration #${Number(x.sourceInspirationId)}</div>` : ''}
                </div>
                <button class="vote-chip ${x.votedByCurrentUser ? 'voted' : ''}" data-id="${x.id}">
                  <svg width="14" height="14" viewBox="0 0 24 24" fill="${x.votedByCurrentUser ? 'currentColor' : 'none'}" stroke="currentColor" stroke-width="2"><path d="M14 9V5a3 3 0 0 0-3-3l-4 9v11h11.28a2 2 0 0 0 2-1.7l1.38-9a2 2 0 0 0-2-2.3H14z"/><path d="M7 22H4a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2h3"/></svg>
                  ${x.voteCount || 0}
                </button>
              </div>
            </div>`).join('') : `<div style="text-align:center;padding:40px 0">
            <p class="muted" style="margin:0">No stops planned for Day ${currentDay}.</p>
            <p class="muted" style="font-size:12px;margin-top:4px">Add inspirations in the Inspire tab, propose an activity below, or use "Fill day" to let AI suggest ideas.</p>
          </div>`}
        </div>

        ${currentDay > 0 && !isViewer() ? `
        <div class="fill-day-section" style="margin-top:20px;padding:16px;border:1.5px dashed var(--border);border-radius:14px;background:var(--bg)">
          <div style="display:flex;gap:8px;align-items:center;margin-bottom:8px">
            <b style="font-size:13px">Fill rest of day</b>
            <span class="muted" style="font-size:11px">AI will suggest activities around your confirmed stops</span>
          </div>
          <div style="display:flex;gap:8px">
            <input id="fillDayHint" placeholder="Optional: e.g. relaxing, adventure, food tour..." style="flex:1;margin:0;font-size:13px;padding:10px 14px;border-radius:10px;border:1.5px solid var(--border)">
            <button id="fillDayBtn" class="btn primary" style="font-size:13px;padding:10px 20px;white-space:nowrap">Fill day</button>
          </div>
        </div>` : ''}

        ${currentDay > 0 && !isViewer() ? `
        <section style="margin-top:16px;padding:16px;border:1px solid var(--border);border-radius:14px">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:10px;flex-wrap:wrap;margin-bottom:10px">
            <b style="font-size:14px">Refine this day</b>
            <span class="muted" style="font-size:12px">Confirmed and voted activities stay unchanged.</span>
          </div>
          <div style="display:flex;gap:8px;flex-wrap:wrap">
            <button class="btn day-quick-action" data-action="cheaper" style="font-size:12px">Make cheaper</button>
            <button class="btn day-quick-action" data-action="walking" style="font-size:12px">Less walking</button>
            <button class="btn day-quick-action" data-action="surprise" style="font-size:12px">Surprise us</button>
          </div>
          ${itineraryQuickPreview && itineraryQuickPreview.tripId === tripDetail.trip.id
                && itineraryQuickPreview.dayNumber === currentDay ? `
            <div id="quickActionPreview" style="margin-top:14px;border-top:1px solid var(--border);padding-top:14px">
              <b style="font-size:13px">Review suggested changes</b>
              <div style="display:flex;flex-direction:column;gap:10px;margin-top:10px">
                ${itineraryQuickPreview.changes.map(change => `
                  <label style="display:flex;gap:10px;align-items:flex-start;padding:12px;border:1px solid var(--border);border-radius:10px;cursor:pointer">
                    <input type="checkbox" class="quick-change-choice" value="${Number(change.after.stopId)}" checked style="width:auto;margin:4px 0 0">
                    <span style="flex:1;min-width:0">
                      <span class="muted" style="display:block;font-size:12px">Before: ${escapeHtml(change.before.name || '')} · ${escapeHtml(change.before.time || 'TBD')}</span>
                      <b style="display:block;font-size:13px;margin-top:5px">${escapeHtml(change.after.name)}</b>
                      <span style="display:block;font-size:12px">${escapeHtml(change.after.time)} · ${escapeHtml(change.after.category)} · ${Number(change.after.estimatedCostPerPerson).toFixed(2)} per person (estimate)</span>
                      <span class="muted" style="display:block;font-size:12px;margin-top:3px">${escapeHtml(change.after.note)}</span>
                    </span>
                  </label>
                `).join('')}
              </div>
              <div style="display:flex;gap:8px;margin-top:12px;flex-wrap:wrap">
                <button class="btn primary" id="applyQuickAction" style="font-size:12px">Apply selected changes</button>
                <button class="btn" id="discardQuickAction" style="font-size:12px">Discard preview</button>
              </div>
            </div>` : ''}
        </section>` : ''}

        <div style="margin-top:20px;text-align:center">
          <button class="btn export-cal-full" style="font-size:12px;padding:8px 14px">Export full trip calendar</button>
        </div>
      </div>

      <div>
        ${sel ? `
        <div class="collapse-section" style="margin-bottom:12px">
          <button class="collapse-header open" id="editToggle">
            <div style="display:flex;align-items:center;gap:10px">
              <h3 style="margin:0;font-size:16px">Edit Stop</h3>
              ${catBadge(sel.category)}
              ${sourceBadge(sel.source)}
              ${statusHtml(sel.status)}
            </div>
            <svg class="collapse-chevron" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M6 9l6 6 6-6"/></svg>
          </button>
          <div class="collapse-body" id="editBody">
            <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Time</label>
            ${timePicker('et', sel.time)}
            <label class="muted" style="font-size:12px;font-weight:600;display:block;margin:12px 0 4px">Activity name</label>
            <input id="editName" value="${sel.name}" style="margin:0;font-size:13px">
            <div style="display:flex;gap:12px;margin-top:12px">
              <div style="flex:1">
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Notes</label>
                <textarea id="editNote" style="min-height:60px;margin:0;font-size:13px">${sel.note || ''}</textarea>
              </div>
              <div>
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Category</label>
                ${renderCustomCategoryDropdown('editCat', sel.category, isViewer())}
              </div>
            </div>
            <div style="display:flex;gap:12px;margin-top:12px">
              <div>
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Duration (minutes)</label>
                <input id="editDuration" type="number" min="5" step="5" value="${sel.duration || ''}" placeholder="e.g. 60" style="margin:0;font-size:13px;width:120px" ${isViewer() ? 'disabled' : ''}>
              </div>
              <div>
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Day</label>
                <select id="editDay" style="padding:10px;border-radius:10px;border:1.5px solid var(--border);width:120px;font-size:13px;margin:0" ${isViewer() ? 'disabled' : ''}>
                  ${Array.from({length: dayCount}, (_, i) => i+1).map(d =>
                      `<option value="${d}" ${d === sel.dayNumber ? 'selected' : ''}>Day ${d}</option>`
                  ).join('')}
                  <option value="0" ${sel.dayNumber === 0 ? 'selected' : ''}>Backlog</option>
                </select>
              </div>
              <div>
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Cost/person</label>
                <input id="editCost" type="number" min="0" step="1" value="${sel.estimatedCostPerPerson != null ? sel.estimatedCostPerPerson : ''}" placeholder="Optional" style="margin:0;font-size:13px;width:120px" ${isViewer() ? 'disabled' : ''}>
              </div>
            </div>
            ${!isViewer() ? `
            <div style="display:flex;gap:8px;margin-top:16px;flex-wrap:wrap">
              <button id="saveEdit" class="btn primary" style="flex:1;padding:10px 16px;font-size:13px">Save changes</button>
              ${isOwner() ? (sel.status !== 'CONFIRMED' ? `<button id="confirmItem" class="btn btn-confirm" style="padding:10px 16px;font-size:13px">Confirm</button>` : `<button id="unconfirmItem" class="btn btn-unconfirm" style="padding:10px 16px;font-size:13px">Unconfirm</button>`) : ''}
              <button id="deleteItem" class="btn" style="color:var(--danger);padding:10px 16px;font-size:13px">Delete</button>
            </div>
            ${sel.dayNumber === currentDay ? `
            <div style="display:flex;gap:8px;margin-top:8px">
              <button id="moveStopUp" class="btn" ${stops.filter(s => s.dayNumber === currentDay).findIndex(s => s.id === sel.id) <= 0 ? 'disabled' : ''} style="font-size:12px;flex:1">↑ Move up</button>
              <button id="moveStopDown" class="btn" ${stops.filter(s => s.dayNumber === currentDay).findIndex(s => s.id === sel.id) >= stops.filter(s => s.dayNumber === currentDay).length - 1 ? 'disabled' : ''} style="font-size:12px;flex:1">↓ Move down</button>
            </div>` : ''}
            ` : ''}
          </div>
        </div>` : ''}

        ${!isViewer() ? `
        <div class="collapse-section">
          <button class="collapse-header" id="proposeToggle">
            <h3 style="margin:0;font-size:16px">Propose an Activity</h3>
            <svg class="collapse-chevron" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M6 9l6 6 6-6"/></svg>
          </button>
          <div class="collapse-body hidden" id="proposeBody">
            <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Time</label>
            ${timePicker('pt', '12:00')}
            <label class="muted" style="font-size:12px;font-weight:600;display:block;margin:12px 0 4px">Activity name</label>
            <input id="propName" placeholder="e.g. Visit the night market" style="margin:0;font-size:13px">
            <div style="display:flex;gap:12px;margin-top:12px">
              <div style="flex:1">
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Why? (optional)</label>
                <input id="propNote" placeholder="Looks amazing from reviews" style="margin:6px 0 10px;font-size:13px">
              </div>
              <div>
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Category</label>
                ${renderCustomCategoryDropdown('propCat', 'ACTIVITY', false)}
              </div>
            </div>
            <div style="display:flex;gap:12px;margin-top:12px">
              <div style="flex:1">
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Duration (minutes)</label>
                <input id="propDuration" type="number" min="5" step="5" placeholder="e.g. 60" style="margin:0;font-size:13px">
              </div>
              <div>
                <label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Cost/person</label>
                <input id="propCost" type="number" min="0" step="1" placeholder="Optional" style="margin:0;font-size:13px;width:120px">
              </div>
            </div>
            <button id="proposeBtn" class="btn primary wide" style="font-size:13px;margin-top:12px">Propose activity</button>
          </div>
        </div>` : ''}
      </div>
    </div>`;

    // Collapse toggles
    if ($('editToggle')) $('editToggle').onclick = () => {
        $('editToggle').classList.toggle('open');
        $('editBody').classList.toggle('hidden');
    };
    if ($('proposeToggle')) $('proposeToggle').onclick = () => {
        $('proposeToggle').classList.toggle('open');
        $('proposeBody').classList.toggle('hidden');
    };

    setupCustomCategoryDropdown('editCat');
    setupCustomCategoryDropdown('propCat');

    // Day pills
    document.querySelectorAll('.day-pill').forEach(b => b.onclick = () => {
        currentDay = Number(b.dataset.day); selectedStopIndex = 0; renderItinerary(c);
    });

    // Day dropdown
    if ($('dayDropTrigger')) {
        $('dayDropTrigger').onclick = (e) => {
            e.stopPropagation();
            $('dayDropList').classList.toggle('hidden');
        };
        document.querySelectorAll('#dayDropList button').forEach(b => b.onclick = () => {
            currentDay = Number(b.dataset.day); selectedStopIndex = 0; renderItinerary(c);
        });
        document.addEventListener('click', function dayDropClose(e) {
            if (!e.target.closest('.day-dropdown-wrap')) {
                const list = $('dayDropList');
                if (list) list.classList.add('hidden');
            }
        });
    }

    // Select stop
    document.querySelectorAll('.pickStop').forEach(b => b.onclick = () => {
        selectedStopIndex = Number(b.dataset.index); renderItinerary(c);
    });
    // Vote
    document.querySelectorAll('.vote-chip').forEach(b => b.onclick = async (e) => {
        e.stopPropagation();
        try {
            await api('/api/trips/itinerary/' + b.dataset.id + '/vote', { method: 'POST' });
            await refreshTrip(); renderItinerary(c);
        } catch (e) { say(e.message); }
    });
    // Manual move up/down, persisted on the server. Only reorders stops starting on this day.
    for (const [buttonId, direction] of [['moveStopUp', 'up'], ['moveStopDown', 'down']]) {
        const button = $(buttonId);
        if (!button || !sel) continue;
        button.onclick = async () => {
            try {
                button.disabled = true;
                await api('/api/trips/' + tripDetail.trip.id + '/itinerary/' + sel.id + '/move', {
                    method: 'POST', body: JSON.stringify({direction})
                });
                await refreshTrip();
                selectedStopIndex = Math.max(0, stops.findIndex(stop => stop.id === sel.id)
                    + (direction === 'up' ? -1 : 1));
                renderItinerary(c);
                say('Order updated');
            } catch (e) { button.disabled = false; say(e.message); }
        };
    }
    // Save edit
    if (sel && $('saveEdit')) {
        $('saveEdit').onclick = async () => {
            try {
                const editCostVal = $('editCost').value;
                await api('/api/trips/itinerary/' + sel.id, { method: 'PUT', body: JSON.stringify({
                    time: readTime('et'),
                    name: $('editName').value,
                    note: $('editNote').value,
                    category: $('editCat').value,
                    dayNumber: parseInt($('editDay').value),
                    duration: $('editDuration').value ? parseInt($('editDuration').value) : null,
                    estimatedCostPerPerson: editCostVal ? parseFloat(editCostVal) : null
                }) });
                await refreshTrip(); renderItinerary(c); say('Stop updated');
            } catch (e) { say(e.message); }
        };
    }
    if ($('confirmItem')) $('confirmItem').onclick = async () => {
        try {
            await api('/api/trips/itinerary/' + sel.id + '/status', { method: 'PUT', body: JSON.stringify({ status: 'CONFIRMED' }) });
            await refreshTrip(); renderItinerary(c); say('Activity confirmed');
        } catch (e) { say(e.message); }
    };
    if ($('unconfirmItem')) $('unconfirmItem').onclick = async () => {
        try {
            await api('/api/trips/itinerary/' + sel.id + '/status', { method: 'PUT', body: JSON.stringify({ status: 'PROPOSED' }) });
            await refreshTrip(); renderItinerary(c); say('Activity unconfirmed');
        } catch (e) { say(e.message); }
    };
    if ($('deleteItem')) $('deleteItem').onclick = () => {
        showConfirm({
            icon: '',
            title: 'Delete this activity?',
            desc: `"${sel.name}" will be permanently removed from the itinerary.`,
            btnText: 'Delete',
            onConfirm: async () => {
                try {
                    await api('/api/trips/itinerary/' + sel.id, { method: 'DELETE' });
                    await refreshTrip(); selectedStopIndex = 0; renderItinerary(c); say('Activity deleted');
                } catch (e) { say(e.message); }
            }
        });
    };
    if ($('proposeBtn')) $('proposeBtn').onclick = async () => {
        const name = $('propName').value;
        if (!name) return say('Enter an activity name');
        const dur = $('propDuration').value;
        const propCostVal = $('propCost').value;
        const btn = $('proposeBtn');
        btn.disabled = true; btn.textContent = 'Locating...';
        try {
            const city = tripDetail.trip.city || '';
            const coords = await geocodeStop(name, city);
            btn.textContent = 'Saving...';
            const body = {
                dayNumber: String(currentDay),
                time: readTime('pt'),
                name,
                note: $('propNote').value,
                category: $('propCat').value,
                duration: dur ? parseInt(dur) : null,
                estimatedCostPerPerson: propCostVal ? propCostVal : null
            };
            if (coords) { body.latitude = coords.lat; body.longitude = coords.lng; }
            await api('/api/trips/' + tripDetail.trip.id + '/itinerary/propose', { method: 'POST', body: JSON.stringify(body) });
            await refreshTrip(); renderItinerary(c); say('Activity proposed');
        } catch (e) { say(e.message); }
        finally { btn.disabled = false; btn.textContent = 'Propose activity'; }
    };
    // Fill day
    if ($('fillDayBtn')) {
        $('fillDayBtn').onclick = async () => {
            const btn = $('fillDayBtn');
            const hint = $('fillDayHint').value.trim();
            btn.classList.add('loading'); btn.disabled = true; btn.textContent = 'Filling...';
            try {
                await api('/api/trips/' + tripDetail.trip.id + '/itinerary/fill-day', {
                    method: 'POST',
                    body: JSON.stringify({ dayNumber: String(currentDay), hint: hint || null })
                });
                await refreshTrip(); renderItinerary(c); say('Day filled with suggestions');
            } catch (e) { say(e.message); }
            btn.classList.remove('loading'); btn.disabled = false; btn.textContent = 'Fill day';
        };
    }

    // Preview AI refinements; only the follow-up Apply request changes persistent data.
    document.querySelectorAll('.day-quick-action').forEach(button => button.onclick = async () => {
        const action = button.dataset.action;
        button.disabled = true;
        const originalLabel = button.textContent;
        button.textContent = 'Suggesting...';
        try {
            itineraryQuickPreview = await api('/api/trips/' + tripDetail.trip.id + '/itinerary/quick-actions/preview', {
                method: 'POST', body: JSON.stringify({dayNumber: currentDay, action})
            });
            renderItinerary(c);
        } catch (e) { say(e.message); button.disabled = false; button.textContent = originalLabel; }
    });
    if ($('discardQuickAction')) $('discardQuickAction').onclick = () => {
        itineraryQuickPreview = null;
        renderItinerary(c);
    };
    if ($('applyQuickAction')) $('applyQuickAction').onclick = async () => {
        const selectedStopIds = Array.from(document.querySelectorAll('.quick-change-choice:checked'))
            .map(input => Number(input.value));
        if (!selectedStopIds.length) return say('Select at least one suggested change');
        const button = $('applyQuickAction');
        button.disabled = true; button.textContent = 'Applying...';
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/itinerary/quick-actions/apply', {
                method: 'POST', body: JSON.stringify({previewId: itineraryQuickPreview.previewId, selectedStopIds})
            });
            itineraryQuickPreview = null;
            await refreshTrip();
            renderItinerary(c);
            say('Selected activities updated');
        } catch (e) {
            // A stale or consumed preview must not be submitted again.
            itineraryQuickPreview = null;
            renderItinerary(c);
            say(e.message);
        }
    };

    // Calendar exports
    document.querySelectorAll('.export-cal-btn').forEach(b => b.onclick = (e) => {
        e.preventDefault();
        window.open('/api/trips/' + tripDetail.trip.id + '/calendar?day=' + b.dataset.day, '_blank');
    });
    document.querySelectorAll('.export-cal-full').forEach(b => b.onclick = (e) => {
        e.preventDefault();
        window.open('/api/trips/' + tripDetail.trip.id + '/calendar', '_blank');
    });

    if (typeof flatpickr !== 'undefined') {
        flatpickr('.time-flatpickr', { enableTime: true, noCalendar: true, dateFormat: "H:i", time_24hr: false });
    }

    // Load weather
    loadWeather();

    // Travel tips button
    if ($('travelTipsBtn')) {
        $('travelTipsBtn').onclick = () => showTravelTips(c);
    }
}

// Weather forecast
let weatherCache = {};
async function loadWeather() {
    const strip = document.getElementById('weatherStrip');
    if (!strip || !tripDetail) return;
    const tid = tripDetail.trip.id;
    if (weatherCache[tid]) { renderWeatherStrip(strip, weatherCache[tid]); return; }
    try {
        const data = await api('/api/trips/' + tid + '/weather');
        if (data.available) { weatherCache[tid] = data; renderWeatherStrip(strip, data); }
        else { strip.innerHTML = ''; }
    } catch (e) {}
}

function weatherIcon(code) {
    if (code <= 1) return '☀️';
    if (code <= 3) return '⛅';
    if (code <= 48) return '🌫️';
    if (code <= 55) return '🌦️';
    if (code <= 65) return '🌧️';
    if (code <= 67) return '🌨️';
    if (code <= 75) return '❄️';
    if (code <= 77) return '🌨️';
    if (code <= 82) return '🌧️';
    if (code <= 86) return '❄️';
    if (code <= 99) return '⛈️';
    return '🌤️';
}

function weatherDescFromCode(code) {
    if (code <= 1) return 'Clear skies';
    if (code <= 3) return 'Partly cloudy';
    if (code <= 48) return 'Foggy';
    if (code <= 55) return 'Light drizzle';
    if (code <= 65) return 'Rainy';
    if (code <= 67) return 'Freezing rain';
    if (code <= 77) return 'Snow';
    if (code <= 82) return 'Rain showers';
    if (code <= 86) return 'Snow showers';
    if (code <= 99) return 'Thunderstorm';
    return 'Fair';
}

function renderWeatherStrip(strip, data) {
    const daily = data.daily;
    if (!daily || !daily.time) { strip.innerHTML = ''; return; }
    const tripStart = data.tripStartDate;
    if (!tripStart) { strip.innerHTML = ''; return; }

    function dayNumForDate(dateStr) {
        const start = new Date(tripStart + 'T00:00:00');
        const d = new Date(dateStr + 'T00:00:00');
        return Math.round((d - start) / (1000*60*60*24)) + 1;
    }

    const forecastMap = {};
    daily.time.forEach((date, i) => {
        forecastMap[dayNumForDate(date)] = {
            date, hi: Math.round(daily.temperature_2m_max[i]), lo: Math.round(daily.temperature_2m_min[i]),
            rain: daily.precipitation_probability_max?.[i] || 0, wc: daily.weathercode?.[i] || 0
        };
    });

    const today = new Date(); today.setHours(0,0,0,0);
    const startD = new Date(tripStart + 'T00:00:00');
    const todayDayNum = Math.round((today - startD) / (1000*60*60*24)) + 1;
    const dayCount = getTripDayCount();

    const cur = forecastMap[currentDay];

    let html = '';
    if (cur) {
        const dayDate = new Date(new Date(tripStart + 'T00:00:00').getTime() + (currentDay - 1) * 86400000);
        const isPastDay = dayDate < today;
        const detailText = isPastDay ? weatherDescFromCode(cur.wc) : `${weatherDescFromCode(cur.wc)} · ${cur.rain}% rain`;
        html += `<div class="weather-current">
          <div class="wx-current-icon">${weatherIcon(cur.wc)}</div>
          <div class="wx-current-info">
            <div class="wx-current-temp">${cur.hi}° <span style="color:var(--text-muted);font-weight:400;font-size:14px">/ ${cur.lo}°</span></div>
            <div class="wx-current-desc">${detailText}</div>
          </div>
        </div>`;
    } else {
        const dayDate = new Date(new Date(tripStart + 'T00:00:00').getTime() + (currentDay - 1) * 86400000);
        const isPast = dayDate < today;
        const msg = isPast ? `No weather recorded for Day ${currentDay}` : `Forecast not yet available for Day ${currentDay} — too far ahead`;
        html += `<div class="weather-current weather-na"><span style="color:var(--text-muted);font-size:12px">${msg}</span></div>`;
    }

    strip.innerHTML = html;
}

// Travel tips
let travelTipsCache = {};
async function showTravelTips(c) {
    const tid = tripDetail.trip.id;
    const city = tripDetail.trip.city;
    c.innerHTML = `<div style="text-align:center;padding:60px 0"><div class="spinner"></div><p class="muted" style="margin-top:12px">Getting travel tips for ${city}...</p></div>`;
    try {
        let tips;
        if (travelTipsCache[tid]) {
            tips = travelTipsCache[tid];
        } else {
            const res = await api('/api/trips/' + tid + '/travel-tips', { method: 'POST' });
            tips = JSON.parse(res.tips);
            travelTipsCache[tid] = tips;
        }
        const titles = { visa: 'Visa & Entry', currency: 'Currency & Payment', tipping: 'Tipping', safety: 'Safety', phrases: 'Key Phrases', transport: 'Getting Around', weather: 'Climate & Packing', culture: 'Culture & Etiquette' };
        c.innerHTML = `
            <div style="margin-bottom:16px;display:flex;justify-content:space-between;align-items:center">
                <div><h3 style="margin:0">What to know before visiting ${city}</h3><p class="muted" style="margin:4px 0 0;font-size:13px">AI-generated travel tips</p></div>
                <button class="btn" id="backToItinerary" style="font-size:12px;padding:8px 14px">Back to itinerary</button>
            </div>
            <div class="tips-grid">${Object.entries(tips).map(([key, val]) => `
                <div class="tip-card">
                    <h4>${titles[key] || key}</h4>
                    <p>${val}</p>
                </div>`).join('')}
            </div>`;
        $('backToItinerary').onclick = () => renderItinerary(c);
    } catch (e) {
        c.innerHTML = `<div style="text-align:center;padding:60px 0"><p style="color:var(--danger)">${e.message || 'Failed to load travel tips'}</p><button class="btn" id="backToItinerary2" style="margin-top:12px">Back to itinerary</button></div>`;
        document.getElementById('backToItinerary2').onclick = () => renderItinerary(c);
    }
}

// --- Map ---
let mapInstance = null;
const geocodeCache = {};

function extractPlaceQueries(name) {
    const queries = [];
    let n = name;
    n = n.replace(/^(visit|explore|walk through|walk along|walk to|stroll down|stroll through|head to|go to|check out|try|enjoy|discover|experience|tour|see|grab|have|get|take a?|stop at|stop by|drop by|swing by|wander|browse|shop at|dine at|eat at|lunch at|dinner at|breakfast at|drinks at|late night|early morning)\s+/i, '');
    n = n.replace(/^(the|a|an)\s+/i, '');
    if (n !== name) queries.push(n.trim());
    const atIn = name.match(/\b(?:at|in|near|on)\s+(.+)/i);
    if (atIn) {
        let loc = atIn[1].replace(/^\s*(the|a|an)\s+/i, '').replace(/\(.*?\)/g, '').trim();
        if (loc && loc !== name) queries.push(loc);
    }
    const paren = name.match(/\(([^)]+)\)/);
    if (paren) queries.push(paren[1].trim());
    const ampersand = name.split(/\s*[&]\s*/);
    if (ampersand.length > 1) queries.push(ampersand[0].replace(/^(the|a|an)\s+/i, '').trim());
    const toSplit = name.match(/^(.+?)\s+to\s+(.+?)(?:\s+(?:walk|trail|hike|coastal|path))/i);
    if (toSplit) queries.push(toSplit[1].trim());
    n = name.replace(/\b(dining|drinks?|food|walk|ride|tour|climb|visit|trip|cruise|shopping|snorkeling|surfing|hiking|kayaking)\b/gi, '').replace(/\s{2,}/g, ' ').replace(/^(the|a|an)\s+/i, '').trim();
    if (n && n !== name && !queries.includes(n)) queries.push(n);
    if (!queries.includes(name)) queries.push(name);
    return [...new Set(queries)];
}

async function geocodeStop(name, city) {
    const key = `${name}|${city}`;
    if (geocodeCache[key]) return geocodeCache[key];
    const queries = extractPlaceQueries(name);
    for (let i = 0; i < queries.length; i++) {
        const q = queries[i];
        try {
            if (i > 0) await new Promise(r => setTimeout(r, 1100));
            const encoded = encodeURIComponent(`${q}, ${city}`);
            const res = await fetch(`https://nominatim.openstreetmap.org/search?format=json&limit=1&q=${encoded}`, {
                headers: { 'Accept': 'application/json' }
            });
            if (!res.ok) continue;
            const data = await res.json();
            if (data.length > 0) {
                const importance = parseFloat(data[0].importance || 0);
                if (importance < 0.3) continue; // skip low-confidence matches
                const result = { lat: parseFloat(data[0].lat), lng: parseFloat(data[0].lon) };
                geocodeCache[key] = result;
                return result;
            }
        } catch (e) { console.warn('Geocode failed for', q, e); }
    }
    return null;
}

function renderMap(c) {
    if (!tripDetail) return;
    const stops = tripDetail.itinerary || [];
    const dayCount = getTripDayCount();
    const city = tripDetail.trip.city || '';

    let mapDaySelectorHtml;
    if (dayCount >= 5) {
        mapDaySelectorHtml = `
          <div class="day-dropdown-wrap" style="margin-bottom:16px">
            <button class="day-dropdown-trigger" id="mapDayDropTrigger">Day 1 of ${dayCount}</button>
            <div class="day-dropdown-list hidden" id="mapDayDropList">
              ${Array.from({length: dayCount}, (_, i) => i + 1).map(d => {
                  const dayStops = stops.filter(s => s.dayNumber === d);
                  const label = dayStops.length ? `Day ${d} · ${dayStops.length} activities` : `Day ${d} · No activities`;
                  return `<button class="${d === 1 ? 'active' : ''}" data-day="${d}">${label}</button>`;
              }).join('')}
              <button data-day="all">All Days</button>
            </div>
          </div>`;
    } else {
        mapDaySelectorHtml = `
          <div style="display:flex;flex-wrap:wrap;gap:8px;margin-bottom:16px">
            ${Array.from({length: dayCount}, (_, i) => i + 1).map(d =>
                `<button class="map-day-btn btn ${d === 1 ? 'primary' : ''}" data-day="${d}" style="padding:8px 20px;font-size:13px;border-radius:10px">Day ${d}</button>`
            ).join('')}
            <button class="map-day-btn btn" data-day="all" style="padding:8px 20px;font-size:13px;border-radius:10px">All Days</button>
          </div>`;
    }

    c.innerHTML = `
      ${mapDaySelectorHtml}
      <div id="mapContainer" style="height:500px;border-radius:16px;overflow:hidden;border:1.5px solid var(--border);margin-bottom:16px"></div>
      <div id="mapLegend" style="display:flex;flex-wrap:wrap;gap:16px;margin-bottom:16px;font-size:12px">
        <span style="display:inline-flex;align-items:center;gap:5px"><span style="width:10px;height:10px;border-radius:50%;background:#2e7d32"></span>Activity</span>
        <span style="display:inline-flex;align-items:center;gap:5px"><span style="width:10px;height:10px;border-radius:50%;background:#e65100"></span>Food</span>
        <span style="display:inline-flex;align-items:center;gap:5px"><span style="width:10px;height:10px;border-radius:50%;background:#1565c0"></span>Stay</span>
        <span style="display:inline-flex;align-items:center;gap:5px"><span style="width:10px;height:10px;border-radius:50%;background:#7b1fa2"></span>Transport</span>
        <span style="display:inline-flex;align-items:center;gap:5px"><span style="width:10px;height:10px;border-radius:50%;background:#c62828"></span>Misc</span>
      </div>
      <div id="mapStopList"></div>
    `;

    if (mapInstance) { mapInstance.remove(); mapInstance = null; }
    mapInstance = L.map('mapContainer', { scrollWheelZoom: false }).setView([0, 0], 2);
    L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
        attribution: '&copy; OpenStreetMap contributors',
        maxZoom: 19
    }).addTo(mapInstance);

    let activeDay = 1;

    async function showDay(day) {
        activeDay = day;
        if ($('mapDayDropTrigger')) {
            $('mapDayDropTrigger').textContent = day === 'all' ? 'All Days' : `Day ${day} of ${dayCount}`;
            document.querySelectorAll('#mapDayDropList button').forEach(b => {
                b.classList.toggle('active', b.dataset.day === String(day));
            });
        } else {
            document.querySelectorAll('.map-day-btn').forEach(b => {
                const d = b.dataset.day;
                b.classList.toggle('primary', d === String(day) || d === day);
            });
        }

        mapInstance.eachLayer(l => { if (l instanceof L.Marker || l instanceof L.Polyline) mapInstance.removeLayer(l); });

        const dayStops = day === 'all'
            ? stops.filter(s => s.dayNumber > 0)
            : stops.filter(s => s.dayNumber === day);

        const sorted = [...dayStops].sort((a, b) => {
            if (a.dayNumber !== b.dayNumber) return a.dayNumber - b.dayNumber;
            return (a.time || '').localeCompare(b.time || '');
        });

        const needsGeocode = sorted.filter(s => (s.latitude == null || s.longitude == null) && !geocodeCache[`${s.name}|${city}`]);
        const listEl = document.getElementById('mapStopList');
        if (needsGeocode.length > 0 && listEl) {
            listEl.innerHTML = `<div style="text-align:center;padding:24px;color:var(--text-muted);font-size:13px">Locating ${needsGeocode.length} place${needsGeocode.length > 1 ? 's' : ''} on the map...</div>`;
        }
        for (let i = 0; i < needsGeocode.length; i++) {
            const s = needsGeocode[i];
            if (i > 0) await new Promise(r => setTimeout(r, 1100));
            await geocodeStop(s.name, city);
        }

        const catColors = { FOOD: '#e65100', STAY: '#1565c0', TRANSPORT: '#7b1fa2', ACTIVITY: '#2e7d32', MISC: '#c62828' };
        const points = [];
        let listHtml = '<div style="display:flex;flex-direction:column;gap:8px">';

        for (let i = 0; i < sorted.length; i++) {
            const s = sorted[i];
            let lat = s.latitude, lng = s.longitude;

            if (lat == null || lng == null) {
                const cached = geocodeCache[`${s.name}|${city}`];
                if (cached) { lat = cached.lat; lng = cached.lng; }
            }

            const color = catColors[(s.category || 'ACTIVITY').toUpperCase()] || '#2e7d32';
            const num = i + 1;
            const statusTag = s.status === 'CONFIRMED'
                ? '<span style="color:#2e7d32;font-weight:700;font-size:10px;margin-left:6px">CONFIRMED</span>'
                : '<span style="color:#e65100;font-weight:600;font-size:10px;margin-left:6px">PROPOSED</span>';
            const dayTag = day === 'all' ? `<span style="color:var(--text-muted);font-size:10px;margin-left:6px">Day ${s.dayNumber}</span>` : '';

            if (lat != null && lng != null) {
                const icon = L.divIcon({
                    className: '',
                    html: `<div style="width:28px;height:28px;border-radius:50%;background:${color};color:#fff;display:flex;align-items:center;justify-content:center;font-size:12px;font-weight:700;border:2.5px solid #fff;box-shadow:0 2px 6px rgba(0,0,0,0.3)">${num}</div>`,
                    iconSize: [28, 28],
                    iconAnchor: [14, 14]
                });
                const marker = L.marker([lat, lng], { icon }).addTo(mapInstance);
                marker.bindPopup(`<b>${num}. ${escapeHtml(s.name)}</b><br>${escapeHtml(s.time || 'TBD')}${s.duration ? ' · ' + s.duration + 'min' : ''}<br><i>${escapeHtml(s.note || '')}</i>`);
                points.push([lat, lng]);
            }

            listHtml += `
                <div style="display:flex;align-items:center;gap:12px;padding:10px 14px;background:var(--card);border-radius:10px;border:1.5px solid var(--border)">
                    <div style="min-width:28px;height:28px;border-radius:50%;background:${color};color:#fff;display:flex;align-items:center;justify-content:center;font-size:12px;font-weight:700">${num}</div>
                    <div style="flex:1;min-width:0">
                        <div style="font-weight:600;font-size:13px">${s.name}${statusTag}${dayTag}</div>
                        <div style="color:var(--text-muted);font-size:11px">${s.time || 'TBD'}${s.duration ? ' · ' + s.duration + 'min' : ''}${s.estimatedCostPerPerson != null ? ' · $' + Number(s.estimatedCostPerPerson).toFixed(0) + '/pp' : ''}</div>
                    </div>
                </div>`;
        }
        listHtml += '</div>';
        if (listEl) listEl.innerHTML = listHtml;

        if (points.length > 1) {
            L.polyline(points, { color: '#e65100', weight: 2.5, opacity: 0.6, dashArray: '8 6' }).addTo(mapInstance);
            mapInstance.fitBounds(L.latLngBounds(points).pad(0.15));
        } else if (points.length === 1) {
            mapInstance.setView(points[0], 14);
        }
    }

    if ($('mapDayDropTrigger')) {
        $('mapDayDropTrigger').onclick = (e) => {
            e.stopPropagation();
            $('mapDayDropList').classList.toggle('hidden');
        };
        document.querySelectorAll('#mapDayDropList button').forEach(b => b.onclick = () => {
            const day = b.dataset.day === 'all' ? 'all' : parseInt(b.dataset.day);
            $('mapDayDropTrigger').textContent = day === 'all' ? 'All Days' : `Day ${day} of ${dayCount}`;
            document.querySelectorAll('#mapDayDropList button').forEach(x => x.classList.remove('active'));
            b.classList.add('active');
            $('mapDayDropList').classList.add('hidden');
            showDay(day);
        });
        document.addEventListener('click', function mapDropClose(e) {
            if (!e.target.closest('.day-dropdown-wrap')) {
                const list = $('mapDayDropList');
                if (list) list.classList.add('hidden');
            }
        });
    } else {
        document.querySelectorAll('.map-day-btn').forEach(b => {
            b.onclick = () => showDay(b.dataset.day === 'all' ? 'all' : parseInt(b.dataset.day));
        });
    }

    showDay(1).catch(e => console.error('showDay error:', e));
}

// --- Chat ---
function stopChatPolling() {
    if (chatPollInterval) { clearInterval(chatPollInterval); chatPollInterval = null; }
}

async function renderChat(c) {
    let messages = [];
    try {
        messages = await api('/api/trips/' + tripDetail.trip.id + '/chat');
    } catch (e) { messages = []; }

    function fmtChatTime(ts) {
        if (!ts) return '';
        const d = new Date(ts);
        const now = new Date();
        const timeStr = d.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' });
        if (d.toDateString() === now.toDateString()) return timeStr;
        return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' }) + ' ' + timeStr;
    }

    function renderMessages(msgs) {
        if (!msgs.length) {
            return `<div class="chat-empty">
              <div>
                <b>No messages yet</b>
                <p class="muted" style="margin-top:4px">Start the conversation with your trip crew.</p>
              </div>
            </div>`;
        }
        return msgs.map(m => {
            const mine = m.senderId === currentUser.id;
            const avatar = m.senderProfilePicture
                ? `<img src="${m.senderProfilePicture}" class="chat-avatar" style="object-fit:cover">`
                : `<div class="chat-avatar" ${m.senderAvatarColor ? `style="background:${m.senderAvatarColor}"` : ''}>${initials(m.senderName)}</div>`;
            return `<div class="chat-msg ${mine ? 'mine' : ''}">
              ${avatar}
              <div>
                ${!mine ? `<div class="chat-sender">${escapeHtml(m.senderName)}</div>` : ''}
                <div class="chat-bubble">${highlightMentions(escapeHtml(m.content))}</div>
                <div class="chat-time">${fmtChatTime(m.createdAt)}</div>
              </div>
            </div>`;
        }).join('');
    }

    function highlightMentions(text) {
        return text.replace(/@(\w[\w ]*?)(?=\s|$|[,;.!?])/g, '<span class="chat-mention">@$1</span>');
    }

    c.innerHTML = `
    <div class="chat-container">
      <div style="padding:16px 20px;border-bottom:1px solid var(--border);display:flex;justify-content:space-between;align-items:center">
        <div>
          <b style="font-size:16px">${tripDetail.trip.city} group chat</b>
          <span class="muted" style="margin-left:8px">${tripDetail.memberCount} members</span>
        </div>
      </div>
      <div class="chat-messages" id="chatMessages">${renderMessages(messages)}</div>
      <div class="chat-input-row" style="position:relative">
        <div id="mentionDropdown" class="mention-dropdown hidden"></div>
        <input id="chatInput" placeholder="Type a message... Use @ to mention" autocomplete="off">
        <button id="chatSend">&#10148;</button>
      </div>
    </div>`;

    const msgContainer = $('chatMessages');
    msgContainer.scrollTop = msgContainer.scrollHeight;

    async function sendMessage() {
        const content = $('chatInput').value.trim();
        if (!content) return;
        $('chatInput').value = '';
        try {
            const msg = await api('/api/trips/' + tripDetail.trip.id + '/chat', { method: 'POST', body: JSON.stringify({ content }) });
            appendMessage(msg);
        } catch (e) { say(e.message); }
    }

    function appendMessage(m) {
        const existing = msgContainer.querySelector(`[data-msg-id="${m.id}"]`);
        if (existing) return;
        const emptyEl = msgContainer.querySelector('.chat-empty');
        if (emptyEl) emptyEl.remove();
        const mine = m.senderId === currentUser.id;
        const div = document.createElement('div');
        div.className = `chat-msg ${mine ? 'mine' : ''}`;
        div.dataset.msgId = m.id;
        const avatar = m.senderProfilePicture
            ? `<img src="${m.senderProfilePicture}" class="chat-avatar" style="object-fit:cover">`
            : `<div class="chat-avatar" ${m.senderAvatarColor ? `style="background:${m.senderAvatarColor}"` : ''}>${initials(m.senderName)}</div>`;
        div.innerHTML = `
          ${avatar}
          <div>
            ${!mine ? `<div class="chat-sender">${escapeHtml(m.senderName)}</div>` : ''}
            <div class="chat-bubble">${highlightMentions(escapeHtml(m.content))}</div>
            <div class="chat-time">${fmtChatTime(m.createdAt)}</div>
          </div>`;
        msgContainer.appendChild(div);
        msgContainer.scrollTop = msgContainer.scrollHeight;
    }

    $('chatSend').onclick = sendMessage;

    // @mention autocomplete
    const chatInput = $('chatInput');
    const mentionDrop = $('mentionDropdown');
    const members = (tripDetail.members || []).filter(m => m.userId !== currentUser.id);
    let mentionActive = false;
    let mentionQuery = '';
    let mentionStart = -1;
    let mentionEnd = -1;
    let mentionIdx = 0;

    chatInput.addEventListener('input', () => {
        const val = chatInput.value;
        const cursor = chatInput.selectionStart;
        const before = val.substring(0, cursor);
        const atMatch = before.match(/@(\w*)$/);
        if (atMatch) {
            mentionActive = true;
            mentionStart = cursor - atMatch[0].length;
            mentionEnd = cursor;
            mentionQuery = atMatch[1].toLowerCase();
            const filtered = members.filter(m => m.name.toLowerCase().includes(mentionQuery));
            if (filtered.length) {
                mentionIdx = Math.min(mentionIdx, filtered.length - 1);
                mentionDrop.classList.remove('hidden');
                mentionDrop.innerHTML = filtered.map((m, i) =>
                    `<div class="mention-option ${i === mentionIdx ? 'active' : ''}" data-name="${m.name}">${m.name}</div>`
                ).join('');
                mentionDrop.querySelectorAll('.mention-option').forEach(opt => {
                    opt.onmousedown = (e) => {
                        e.preventDefault();
                        insertMention(opt.dataset.name);
                    };
                });
            } else {
                mentionDrop.classList.add('hidden');
            }
        } else {
            mentionActive = false;
            mentionDrop.classList.add('hidden');
        }
    });

    chatInput.addEventListener('keydown', (e) => {
        if (mentionActive && !mentionDrop.classList.contains('hidden')) {
            const options = mentionDrop.querySelectorAll('.mention-option');
            if (e.key === 'ArrowDown') { e.preventDefault(); mentionIdx = Math.min(mentionIdx + 1, options.length - 1); updateMentionHighlight(options); }
            else if (e.key === 'ArrowUp') { e.preventDefault(); mentionIdx = Math.max(mentionIdx - 1, 0); updateMentionHighlight(options); }
            else if (e.key === 'Enter' || e.key === 'Tab') {
                e.preventDefault();
                if (options[mentionIdx]) insertMention(options[mentionIdx].dataset.name);
                return;
            } else if (e.key === 'Escape') { mentionDrop.classList.add('hidden'); mentionActive = false; }
        } else if (e.key === 'Enter') {
            sendMessage();
        }
    });

    function updateMentionHighlight(options) {
        options.forEach((o, i) => o.classList.toggle('active', i === mentionIdx));
    }

    function insertMention(name) {
        const val = chatInput.value;
        const after = val.substring(mentionEnd);
        chatInput.value = val.substring(0, mentionStart) + '@' + name + ' ' + after;
        const newPos = mentionStart + name.length + 2;
        chatInput.setSelectionRange(newPos, newPos);
        mentionDrop.classList.add('hidden');
        mentionActive = false;
        mentionIdx = 0;
        chatInput.focus();
    }

    stopChatPolling();
    let lastMsgId = messages.length ? messages[messages.length - 1].id : 0;
    chatPollInterval = setInterval(async () => {
        if (currentTab !== 'chat' || !tripDetail) { stopChatPolling(); return; }
        try {
            const all = await api('/api/trips/' + tripDetail.trip.id + '/chat');
            const newMsgs = all.filter(m => m.id > lastMsgId);
            newMsgs.forEach(m => appendMessage(m));
            if (all.length) lastMsgId = all[all.length - 1].id;
        } catch (e) {}
    }, 3000);
}

function escapeHtml(str) {
    const div = document.createElement('div');
    div.textContent = str;
    return div.innerHTML;
}

// --- Friends ---
function renderFriends(c) {
    const members = tripDetail.members || [];
    const invitations = (tripDetail.invitations || []).filter(i => i.status === 'PENDING');
    const owner = isOwner();
    const myMember = members.find(m => m.userId === currentUser.id);

    c.innerHTML = `
    <div class="two">
      <div class="panel">
        <h3>Trip crew</h3>
        <p class="muted">${members.length} member${members.length !== 1 ? 's' : ''} on this trip.</p>
        <div style="margin-top:20px">
          ${members.map(m => `
            <div class="asset" style="display:flex;align-items:center;gap:12px;justify-content:space-between">
              <div style="display:flex;align-items:center;gap:12px">
                <div class="profile" style="width:32px;height:32px;display:grid;place-items:center;font-size:12px">${initials(m.name)}</div>
                <div><b>${m.name}</b>${m.userId === currentUser.id ? ' (you)' : ''}<br><span class="muted" style="font-size:12px">${m.role}</span></div>
              </div>
              <div style="display:flex;gap:8px;align-items:center">
                ${owner && m.role !== 'OWNER' ? `
                  <div class="role-pill-wrap">
                    <button class="role-pill-btn role-pill-trigger" data-uid="${m.userId}">
                      ${m.role === 'EDITOR' ? 'Editor' : 'Viewer'}
                      <svg width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><path d="M6 9l6 6 6-6"/></svg>
                    </button>
                    <div class="role-pill-list hidden" data-uid="${m.userId}">
                      <button data-role="EDITOR" class="${m.role === 'EDITOR' ? 'active' : ''}">
                        <div style="font-weight:600">Editor</div>
                        <div class="muted" style="font-size:11px;margin-top:2px">Can edit itinerary and add expenses</div>
                      </button>
                      <button data-role="VIEWER" class="${m.role === 'VIEWER' ? 'active' : ''}">
                        <div style="font-weight:600">Viewer</div>
                        <div class="muted" style="font-size:11px;margin-top:2px">Can view and vote only, cannot make changes</div>
                      </button>
                    </div>
                  </div>
                  <button class="remove-btn" data-uid="${m.userId}" style="border:0;background:transparent;color:var(--danger);cursor:pointer;font-size:16px" title="Remove">&times;</button>
                  <button class="transfer-btn" data-uid="${m.userId}" style="border:0;background:transparent;color:#1976d2;cursor:pointer;font-size:11px;font-weight:700" title="Transfer ownership">Transfer</button>
                ` : ''}
              </div>
            </div>`).join('')}
        </div>
        ${!owner && myMember && myMember.role !== 'OWNER' ? `<button id="leaveTrip" class="btn wide" style="margin-top:20px;color:var(--danger)">Leave this trip</button>` : ''}
        ${invitations.length ? `
          <h4 style="margin-top:30px">Pending invitations</h4>
          ${invitations.map(i => `
            <div class="asset" style="display:flex;justify-content:space-between;align-items:center">
              <span class="muted">${i.email} · ${i.status}</span>
              ${owner ? `<button class="revoke-btn" data-iid="${i.id}" style="border:0;background:transparent;color:var(--danger);cursor:pointer">&times;</button>` : ''}
            </div>`).join('')}
        ` : ''}
      </div>
      ${owner ? `
      <div class="panel">
        <h3>Invite a friend</h3>
        <p class="muted">Invite by email, including someone who hasn't joined TripDump yet.</p>
        <div class="friend-search-wrap" style="margin-top:20px">
          <input id="inviteEmail" type="email" placeholder="friend@example.com" autocomplete="email" required>
          <div id="inviteFriendResults" class="friend-search-results hidden"></div>
        </div>
        <label for="inviteRole" class="field-label">Invitation access</label>
        <select id="inviteRole"><option value="EDITOR">Editor</option><option value="VIEWER">Viewer</option></select>
        <button id="invite" class="btn primary wide">Create invitation</button>
      </div>
      ` : ''}
    </div>`;

    if ($('invite')) $('invite').onclick = async () => {
        const emailInput = $('inviteEmail');
        if (!emailInput.reportValidity() || !emailInput.value.trim()) return say('Enter a valid email address');
        const email = emailInput.value.trim();
        try {
            const result = await api('/api/trips/' + tripDetail.trip.id + '/invite', { method: 'POST', body: JSON.stringify({ email, role: $('inviteRole').value }) });
            await refreshTrip(); renderFriends(c);
            if (result.warning) {
                say(result.warning);
            } else {
                say('Invitation created. The recipient can accept after joining TripDump.');
            }
        } catch (e) { say(e.message); }
    };
    // Invite friend search autofill
    const invInput = $('inviteEmail');
    const invResults = $('inviteFriendResults');
    let invTimeout = null;
    if (invInput && invResults) {
        invInput.oninput = () => {
            clearTimeout(invTimeout);
            const q = invInput.value.trim();
            if (q.length < 2) { invResults.classList.add('hidden'); return; }
            invTimeout = setTimeout(async () => {
                try {
                    const data = await api('/api/friends');
                    const friends = (data.friends || []).filter(f =>
                        f.name.toLowerCase().includes(q.toLowerCase()) || f.email.toLowerCase().includes(q.toLowerCase())
                    );
                    if (!friends.length) { invResults.classList.add('hidden'); return; }
                    invResults.innerHTML = friends.map(f =>
                        `<div class="friend-search-item invite-pick" data-email="${f.email}">
                          <div style="display:flex;align-items:center;gap:10px">
                            ${friendAvatar(f, 32)}
                            <div><div style="font-weight:600">${f.name}</div><div style="font-size:11px;color:var(--text-muted)">${f.email}</div></div>
                          </div>
                        </div>`
                    ).join('');
                    invResults.classList.remove('hidden');
                    invResults.querySelectorAll('.invite-pick').forEach(item => {
                        item.onclick = () => {
                            invInput.value = item.dataset.email;
                            invResults.classList.add('hidden');
                        };
                    });
                } catch(e) { invResults.classList.add('hidden'); }
            }, 200);
        };
        document.addEventListener('click', function closeInvResults(e) {
            if (!e.target.closest('.friend-search-wrap')) invResults.classList.add('hidden');
        });
    }
    // Role pill dropdowns
    document.querySelectorAll('.role-pill-trigger').forEach(btn => {
        btn.onclick = (e) => {
            e.stopPropagation();
            const list = document.querySelector(`.role-pill-list[data-uid="${btn.dataset.uid}"]`);
            document.querySelectorAll('.role-pill-list').forEach(l => { if (l !== list) l.classList.add('hidden'); });
            list.classList.toggle('hidden');
            btn.classList.toggle('open');
        };
    });
    document.querySelectorAll('.role-pill-list button').forEach(btn => {
        btn.onclick = async (e) => {
            e.stopPropagation();
            const uid = btn.closest('.role-pill-list').dataset.uid;
            const role = btn.dataset.role;
            try {
                await api('/api/trips/' + tripDetail.trip.id + '/members/' + uid + '/role', { method: 'PUT', body: JSON.stringify({ role }) });
                await refreshTrip(); renderFriends(c); say('Role updated');
            } catch (e2) { say(e2.message); }
        };
    });
    document.addEventListener('click', function rolePillClose() {
        document.querySelectorAll('.role-pill-list').forEach(l => l.classList.add('hidden'));
        document.querySelectorAll('.role-pill-trigger').forEach(b => b.classList.remove('open'));
    });
    document.querySelectorAll('.remove-btn').forEach(b => b.onclick = () => {
        showConfirm({
            icon: '',
            title: 'Remove this member?',
            desc: 'They will lose access to this trip.',
            btnText: 'Remove',
            onConfirm: async () => {
                try {
                    await api('/api/trips/' + tripDetail.trip.id + '/members/' + b.dataset.uid, { method: 'DELETE' });
                    await refreshTrip(); renderFriends(c); say('Member removed');
                } catch (e) { say(e.message); }
            }
        });
    });
    document.querySelectorAll('.transfer-btn').forEach(b => b.onclick = () => {
        showConfirm({
            icon: '',
            title: 'Transfer ownership?',
            desc: 'This member will become the trip owner. You will become an editor.',
            btnText: 'Transfer',
            btnClass: 'primary',
            onConfirm: async () => {
                try {
                    await api('/api/trips/' + tripDetail.trip.id + '/transfer-ownership', { method: 'POST', body: JSON.stringify({ newOwnerId: Number(b.dataset.uid) }) });
                    await refreshTrip(); renderFriends(c); say('Ownership transferred');
                } catch (e) { say(e.message); }
            }
        });
    });
    if ($('leaveTrip')) $('leaveTrip').onclick = () => {
        showConfirm({
            icon: '',
            title: 'Leave this trip?',
            desc: 'You will lose access to this trip and its data.',
            btnText: 'Leave trip',
            onConfirm: async () => {
                try {
                    await api('/api/trips/' + tripDetail.trip.id + '/leave', { method: 'POST' });
                    $('tripView').classList.add('hidden'); $('dashboard').classList.remove('hidden');
                    tripDetail = null; await renderDashboard(); say('You left the trip');
                } catch (e) { say(e.message); }
            }
        });
    };
    document.querySelectorAll('.revoke-btn').forEach(b => b.onclick = async () => {
        try {
            await api('/api/trips/invitations/' + b.dataset.iid, { method: 'DELETE' });
            await refreshTrip(); renderFriends(c); say('Invitation revoked');
        } catch (e) { say(e.message); }
    });
}

// --- Budget ---
async function renderBudget(c) {
    let expenseData;
    try {
        expenseData = await api('/api/trips/' + tripDetail.trip.id + '/expenses');
    } catch (e) {
        expenseData = { total: 0, categoryTotals: {}, balances: [], expenses: [] };
    }
    const ledgerCurrency=expenseData.currency || 'AUD';
    const money=value=>new Intl.NumberFormat('en-AU',{style:'currency',currency:ledgerCurrency,currencyDisplay:'code'}).format(Number(value||0));
    const members = tripDetail.members || [];
    const total = Number(expenseData.total || 0);
    const catTotals = expenseData.categoryTotals || {};
    const balances = expenseData.balances || [];
    const expenses = expenseData.expenses || [];
    const owedCleared = tripDetail.trip.owedCleared;

    c.innerHTML = `
    <div class="two">
      <div class="panel">
        <h3>Group expenses</h3>
        <h2 style="font-size:48px;margin:10px 0">${money(total)}</h2>
        <p class="muted">${ledgerCurrency} ledger · Shared expenses across ${members.length} members. Payments are excluded from spending totals.</p>

        <div style="margin-top:24px">
          ${Object.entries(catTotals).map(([cat, amt]) => `
            <div class="asset" style="display:flex;justify-content:space-between;align-items:center">
              <span><b>${cat}</b></span>
              <b>${money(amt)}</b>
            </div>`).join('') || '<p class="muted">No expenses yet.</p>'}
        </div>

        ${expenses.length ? `
        <div style="margin-top:24px">
          <h4>Recent expenses</h4>
          ${expenses.slice(0, 8).map(e => `
            <div class="asset" style="display:flex;justify-content:space-between;align-items:center;font-size:12px">
              <div>
                <b>${escapeHtml(e.category)}</b>${e.description ? ' · ' + escapeHtml(e.description) : ''}
                <br><span class="muted">Paid by ${e.paidBy ? e.paidBy.name : 'unknown'}</span>
              </div>
              <div style="display:flex;align-items:center;gap:8px">
                <b>${money(e.amount)}</b>
                <button ${isViewer()?'hidden':''} class="del-expense" data-id="${e.id}" style="border:0;background:transparent;color:var(--danger);cursor:pointer">&times;</button>
              </div>
            </div>`).join('')}
        </div>` : ''}

        ${!isViewer() ? `
        <div style="margin-top:24px; padding-top:20px; border-top:1px solid var(--border)">
          <b style="font-size:14px">Add expense</b>
          <div style="margin-top:12px; display:flex; flex-direction:column; gap:8px">
            <div style="display:flex; gap:8px">
              <select id="expCat" style="padding:10px; border-radius:10px; border:1.5px solid var(--border); width:auto; margin:0">
                <option>Food</option><option>Stay</option><option>Activities</option><option>Transport</option><option>Other</option>
              </select>
              <input id="expAmt" type="number" placeholder="Amount" style="margin:0; flex:1">
            </div>
            <div style="display:flex; gap:8px">
              <select id="expPayer" style="padding:10px; border-radius:10px; border:1.5px solid var(--border); flex:1; margin:0">
                ${members.map(m => `<option value="${m.userId}" ${m.userId === currentUser.id ? 'selected' : ''}>${m.name}</option>`).join('')}
              </select>
              <input id="expDesc" placeholder="Description (optional)" style="margin:0; flex:1">
            </div>
            <label class="muted" for="expSplitMode" style="font-size:12px;font-weight:600;display:block;margin:8px 0 4px">Split method</label>
            <select id="expSplitMode" style="padding:10px;border:1.5px solid var(--border);border-radius:10px;width:100%;margin:0">
              <option value="equal">Equal split</option>
              <option value="custom">Custom amounts</option>
            </select>
            <label class="muted" id="splitAmongLabel" style="font-size:12px;font-weight:600;display:block;margin:8px 0 4px">Split among</label>
            <div class="split-selector" id="splitSelector">
              <button class="split-chip active" data-uid="all">Everyone</button>
              ${members.map(m => `<button class="split-chip active" data-uid="${m.userId}">${m.name.split(' ')[0]}</button>`).join('')}
            </div>
            <div id="customSplitInputs" style="display:none;flex-direction:column;gap:7px;margin-top:8px">
              <span class="muted" style="font-size:12px">Enter each person's exact share (${escapeHtml(ledgerCurrency)}); leave 0 to exclude.</span>
              ${members.map(m => `<label style="display:flex;align-items:center;gap:8px;font-size:13px;justify-content:space-between"><span>${escapeHtml(m.name)}</span><input class="custom-share-amount" type="number" min="0" step="${ledgerCurrency === 'JPY' ? '1' : '0.01'}" value="0" data-uid="${m.userId}" style="margin:0;width:140px" aria-label="Share for ${escapeHtml(m.name)}"></label>`).join('')}
              <span id="customSplitTotal" class="muted" style="font-size:12px"></span>
            </div>
            <button id="addExpense" class="btn primary wide">Add expense</button>
          </div>
        </div>
        ` : ''}
      </div>

      <div class="panel">
        <h3>Who owes what?</h3>
        <p class="muted">Net balance after shared expenses and repayments.</p>
        <div style="margin-top:24px">
          ${owedCleared ? '<div class="asset" style="text-align:center;padding:20px"><b style="color:#2e7d32">Balances hidden</b><br><span class="muted" style="font-size:12px">Ledger entries and net balances are unchanged.</span></div>' :
          (balances.length > 0 ? balances.map(b => {
              const net = Number(b.net || 0);
              const color = net > 0 ? '#2e7d32' : net < 0 ? 'var(--danger)' : 'var(--text-muted)';
              const label = net > 0 ? 'is owed ' + money(net) : net < 0 ? 'owes ' + money(Math.abs(net)) : 'settled up';
              const netDisplay = net > 0 ? '+' + money(net) : net < 0 ? '-' + money(Math.abs(net)) : money(0);
              return `
              <div class="asset" style="display:flex;justify-content:space-between;align-items:center">
                <div>
                  <b>${b.name}</b> <span class="muted" style="font-size:12px;margin-left:4px">${label}</span>

                </div>
                <span style="color:${color};font-weight:700;font-size:18px">${netDisplay}</span>
              </div>`;
          }).join('') : '<p class="muted">Add expenses to see balances.</p>')}
        </div>
        <div style="display:${isViewer()?'none':'flex'};gap:12px;margin-top:24px">
          <button id="clearOwed" class="btn wide" style="background:var(--bg-hover);color:var(--text);border:1.5px solid var(--border)">${owedCleared ? 'Show balances' : 'Hide balances'}</button>
          <button id="openSettleModal" class="btn primary wide">Record a Payment</button>
        </div>
      </div>
    </div>`;

    // Custom split uses the same form without modifying Tom's existing equal-split controls.
    const updateCustomSplitTotal = () => {
        const values = [...document.querySelectorAll('#customSplitInputs .custom-share-amount')];
        const total = values.reduce((sum, el) => sum + (Number(el.value) || 0), 0);
        const output = $('customSplitTotal');
        if (output) output.textContent = `Allocated: ${money(total)} of ${money(Number($('expAmt')?.value) || 0)}`;
    };
    if ($('expSplitMode')) $('expSplitMode').onchange = () => {
        const custom = $('expSplitMode').value === 'custom';
        $('splitSelector').style.display = custom ? 'none' : '';
        $('splitAmongLabel').style.display = custom ? 'none' : '';
        $('customSplitInputs').style.display = custom ? 'flex' : 'none';
        updateCustomSplitTotal();
    };
    document.querySelectorAll('#customSplitInputs .custom-share-amount').forEach(input => input.oninput = updateCustomSplitTotal);
    if ($('expAmt')) $('expAmt').addEventListener('input', updateCustomSplitTotal);

    // Split selector chip logic
    const splitSelector = $('splitSelector');
    if (splitSelector) {
        const allChip = splitSelector.querySelector('[data-uid="all"]');
        const memberChips = splitSelector.querySelectorAll('.split-chip[data-uid]:not([data-uid="all"])');

        if (allChip) {
            allChip.onclick = () => {
                const shouldActivate = !allChip.classList.contains('active');
                allChip.classList.toggle('active', shouldActivate);
                memberChips.forEach(mc => mc.classList.toggle('active', shouldActivate));
            };
        }
        memberChips.forEach(mc => mc.onclick = () => {
            mc.classList.toggle('active');
            if (allChip) allChip.classList.toggle('active', Array.from(memberChips).every(c => c.classList.contains('active')));
        });
    }

    if ($('addExpense')) $('addExpense').onclick = async () => {
        const amt = $('expAmt').value;
        if (!amt || Number(amt) <= 0) return say('Enter an amount');

        const splitChips = document.querySelectorAll('#splitSelector .split-chip[data-uid]:not([data-uid="all"])');
        const allChip = document.querySelector('#splitSelector .split-chip[data-uid="all"]');
        let splitAmong = null;
        if (allChip && !allChip.classList.contains('active')) {
            const selected = [...splitChips].filter(ch => ch.classList.contains('active')).map(ch => parseInt(ch.dataset.uid));
            if (!selected.length) return say('Select at least one member to split this expense.');
            splitAmong = selected;
        }

        const body = {
            paidById: $('expPayer').value,
            amount: amt,
            category: $('expCat').value,
            description: $('expDesc').value,
            currency: ledgerCurrency
        };
        if ($('expSplitMode')?.value === 'custom') {
            const entries = [...document.querySelectorAll('#customSplitInputs .custom-share-amount')];
            if (entries.some(el => el.value === '' || !Number.isFinite(Number(el.value)) || Number(el.value) < 0))
                return say('Enter valid custom share amounts.');
            const scale = ledgerCurrency === 'JPY' ? 1 : 100;
            const inMinorUnits = value => Math.round(Number(value) * scale);
            const validScale = value => Math.abs(Number(value) * scale - inMinorUnits(value)) < 1e-7;
            if (!validScale(amt) || entries.some(el => !validScale(el.value)))
                return say('Share amounts must use the correct currency precision.');
            const allocated = entries.reduce((total, el) => total + inMinorUnits(el.value), 0);
            if (allocated !== inMinorUnits(amt)) return say('Custom shares must add up to the expense total.');
            body.customShares = entries.filter(el => Number(el.value) > 0).map(el => ({
                userId: Number(el.dataset.uid), amount: el.value
            }));
        } else if (splitAmong) {
            body.splitAmong = splitAmong;
        }

        try {
            await api('/api/trips/' + tripDetail.trip.id + '/expenses', {
                method: 'POST',
                body: JSON.stringify(body)
            });
            await refreshTrip(); renderBudget(c); say('Expense added');
        } catch (e) { say(e.message); }
    };

    function initSettleDd(trigId, listId, hiddenId, members, defaultId) {
        const trig = $(trigId), list = $(listId), hidden = $(hiddenId);
        const def = members.find(m => m.userId === defaultId) || members[0];
        if (def) { trig.textContent = def.name; hidden.value = def.userId; }
        list.innerHTML = members.map(m => `<button type="button" data-uid="${m.userId}" class="${m.userId === (def ? def.userId : '') ? 'active' : ''}">${m.name}</button>`).join('');
        trig.onclick = (e) => { e.stopPropagation(); list.classList.toggle('hidden'); };
        list.querySelectorAll('button').forEach(b => b.onclick = (e) => {
            e.stopPropagation();
            trig.textContent = b.textContent; hidden.value = b.dataset.uid;
            list.querySelectorAll('button').forEach(x => x.classList.remove('active'));
            b.classList.add('active');
            list.classList.add('hidden');
        });
    }
    if ($('openSettleModal')) $('openSettleModal').onclick = () => {
        initSettleDd('settlePayerTrigger', 'settlePayerList', 'settlePayer', members, currentUser.id);
        initSettleDd('settleRecipientTrigger', 'settleRecipientList', 'settleRecipient', members, null);
        $('settleAmount').value = '';
        $('settleModal').classList.remove('hidden');
    };
    document.addEventListener('click', (e) => {
        if (!e.target.closest('.settle-dd')) {
            document.querySelectorAll('.settle-dd-list').forEach(l => l.classList.add('hidden'));
        }
    });

    if ($('settleSubmitBtn')) $('settleSubmitBtn').onclick = async () => {
        const payer = $('settlePayer').value;
        const recipient = $('settleRecipient').value;
        const amount = $('settleAmount').value;
        
        if (!payer || !recipient || !amount || amount <= 0) return say('Please enter a valid amount');
        if (payer === recipient) return say('Payer and recipient cannot be the same');
        
        try {
            $('settleSubmitBtn').disabled = true;
            await api('/api/trips/' + tripDetail.trip.id + '/expenses', { method: 'POST', body: JSON.stringify({
                amount: amount, currency: ledgerCurrency, paidById: payer, category: 'SETTLEMENT', description: 'Settled up', splitAmong: [parseInt(recipient)]
            }) });
            $('settleModal').classList.add('hidden');
            await refreshTrip(); renderBudget(c); say('Payment recorded successfully');
        } catch (e) { say(e.message); }
        $('settleSubmitBtn').disabled = false;
    };
    document.querySelectorAll('.del-expense').forEach(b => b.onclick = async () => {
        try {
            await api('/api/trips/expenses/' + b.dataset.id, { method: 'DELETE' });
            await refreshTrip(); renderBudget(c); say('Expense removed');
        } catch (e) { say(e.message); }
    });
    if ($('clearOwed')) $('clearOwed').onclick = async () => {
        try {
            await api('/api/trips/' + tripDetail.trip.id + '/toggle-owed', { method: 'POST' });
            await refreshTrip(); renderBudget(c);
            say(tripDetail.trip.owedCleared ? 'Balances hidden (ledger unchanged)' : 'Balances shown');
        } catch (e) { say(e.message); }
    };
}

// --- Create Trip ---
async function showModal() {
    if (currentUser) {
        const sym = {AUD:'A$',USD:'$',EUR:'€',GBP:'£',JPY:'¥',NZD:'NZ$',CAD:'C$',SGD:'S$',THB:'฿',IDR:'Rp'}[currentUser.defaultCurrency] || 'A$';
        if ($('currency')) $('currency').value = sym;
        if ($('currencyTrigger')) $('currencyTrigger').textContent = sym + ' ' + (currentUser.defaultCurrency || 'AUD');
        if ($('budget') && currentUser.defaultBudget) $('budget').value = currentUser.defaultBudget;
    }
    $('modal').classList.remove('hidden');
    try { await prepareDestinations(); createDestinationPicker.refresh(); } catch(e) { say('Destination library is unavailable. You can still enter a custom city.'); }
}
if ($('newTrip')) $('newTrip').onclick = showModal;
if ($('topNew')) $('topNew').onclick = showModal;
if ($('cancel')) $('cancel').onclick = () => $('modal').classList.add('hidden');

function formatDateRange(start, end) {
    if (!start && !end) return 'Dates TBD';
    const opts = { day: 'numeric', month: 'long' };
    const s = start ? new Date(start + 'T00:00:00') : null;
    const e = end ? new Date(end + 'T00:00:00') : null;
    if (s && e) {
        if (s.getMonth() === e.getMonth()) return `${s.getDate()}-${e.getDate()} ${s.toLocaleDateString('en-US', { month: 'long' })}`;
        return `${s.toLocaleDateString('en-US', opts)} - ${e.toLocaleDateString('en-US', opts)}`;
    }
    return (s || e).toLocaleDateString('en-US', opts);
}

if ($('addCreateLeg')) $('addCreateLeg').onclick = () => addLegRow('createLegs');

if ($('create')) {
    $('create').onclick = async () => {
        const dest = $('dest').value.trim();
        if (!dest) return say('Primary city is required');
        if (!validTripDates($('startDate').value, $('endDate').value)) return;
        if (Number($('budget').value)<0) return say('Budget must be zero or greater.');
        const dates = formatDateRange($('startDate').value, $('endDate').value);
        const budgetVal = $('budget').value;
        const budgetStr = budgetVal ? `${$('currency').value}${Number(budgetVal).toLocaleString()} pp` : 'Budget TBD';
        const legs = getLegs('createLegs');
        const country = $('country').value.trim() || null;
        const btn = $('create');
        btn.classList.add('loading'); btn.disabled = true;
        try {
            const body = { destination: dest, dates, budget: budgetStr, people: Number($('people').value) || 1, startDate: $('startDate').value, endDate: $('endDate').value };
            const selectedCity=createDestinationPicker?.selected();
            if (selectedCity) body.destinationId=selectedCity.id;
            if (country) body.country = country;
            if (legs.length > 0) body.legs = legs;
            const created = await api('/api/trips', { method: 'POST', body: JSON.stringify(body) });
            $('modal').classList.add('hidden');
            await openTrip(created.id);
            say((dest.split(',')[0] || 'Trip') + ' created');
            $('dest').value = ''; $('country').value = ''; $('startDate').value = ''; $('endDate').value = ''; $('budget').value = ''; $('people').value = '4';
            $('currency').value = 'A$';
            $('currencyTrigger').textContent = 'A$ AUD';
            $('createLegs').innerHTML = '';
            ['startDate','endDate'].forEach(id=>$(id)._flatpickr?.clear());
            createDestinationPicker?.reset();
        } catch (e) { say(e.message); }
        btn.classList.remove('loading'); btn.disabled = false;
    };
}

// --- Edit Trip ---
function parseBudget(budgetStr) {
    if (!budgetStr) return { currency: '$', amount: '' };
    const match = budgetStr.match(/^([^\d]*?)\s*([\d,]+)/);
    if (!match) return { currency: '$', amount: '' };
    return { currency: match[1].trim() || '$', amount: match[2].replace(/,/g, '') };
}

function setCurrencySelect(triggerId, dropdownId, hiddenId, value) {
    const trigger = $(triggerId), dropdown = $(dropdownId), hidden = $(hiddenId);
    if (!trigger || !dropdown || !hidden) return;
    hidden.value = value;
    dropdown.querySelectorAll('.select-option').forEach(opt => {
        const isMatch = opt.dataset.value === value;
        opt.classList.toggle('selected', isMatch);
        if (isMatch) trigger.textContent = opt.textContent;
    });
}

function renderImagePicker(containerId, currentUrl) {
    const container = $(containerId);
    if (!container) return;
    selectedTripImage = currentUrl || '/images/custom-destination.svg';
    const city=Destinations.findCity($('editDest').value, $('editCountry').value);
    const photos=city ? [{name:city.name,photo:city.photo},...(city.attractions||[]).map(a=>({name:a.name,photo:a.photo}))].filter(x=>x.photo?.url) : [];
    if (!photos.some(x=>x.photo.url===selectedTripImage)) photos.unshift({name:'Current cover',photo:{url:selectedTripImage}});
    container.innerHTML=photos.map(({name,photo})=>`<button type="button" class="image-picker-item${photo.url===selectedTripImage?' selected':''}" data-url="${escapeHtml(photo.url)}" aria-label="Use ${escapeHtml(name)} photo" title="${escapeHtml([name,photo.credit,photo.license].filter(Boolean).join(' · '))}"><img src="${escapeHtml(photo.url)}" alt="${escapeHtml(name)}" loading="lazy"><span>${escapeHtml(name)}</span></button>`).join('');
    container.querySelectorAll('.image-picker-item').forEach(item => {
        item.onclick = () => {
            container.querySelectorAll('.image-picker-item').forEach(i => i.classList.remove('selected'));
            item.classList.add('selected'); selectedTripImage=item.dataset.url;
        };
    });
}
function validTripDates(start,end) {
    if (!!start !== !!end) { say('Choose both a start and an end date, or leave both empty.'); return false; }
    if (start && (end<start || (Date.parse(end)-Date.parse(start))/86400000>365)) { say('Choose an end date on or after the start, within one year.'); return false; }
    return true;
}

if ($('addEditLeg')) $('addEditLeg').onclick = () => addLegRow('editLegs');

if ($('editTripBtn')) {
    $('editTripBtn').onclick = async () => {
        if (!tripDetail) return;
        const t = tripDetail.trip;
        $('editDest').value = t.city || '';
        $('editCountry').value = t.country || '';

        const startVal = t.rawStartDate || '';
        const endVal = t.rawEndDate || '';
        const startEl = $('editStartDate');
        const endEl = $('editEndDate');

        if (startEl._flatpickr) {
            startEl._flatpickr.setDate(startVal, true);
        } else {
            startEl.value = startVal;
        }
        if (endEl._flatpickr) {
            endEl._flatpickr.setDate(endVal, true);
        } else {
            endEl.value = endVal;
        }

        $('editLegs').innerHTML = '';
        (tripDetail.legs || []).forEach(leg => addLegRow('editLegs', leg.city, leg.startDay, leg.endDay));

        const parsed = parseBudget(t.budget);
        setCurrencySelect('editCurrencyTrigger', 'editCurrencyDropdown', 'editCurrency', parsed.currency);
        $('editBudget').value = parsed.amount;
        try { await prepareDestinations(); editDestinationPicker.refresh(); } catch(e) {}
        renderImagePicker('editImagePicker', t.imageUrl);
        $('editTripModal').classList.remove('hidden');
    };
}
if ($('editTripCancel')) $('editTripCancel').onclick = () => $('editTripModal').classList.add('hidden');

// Image upload for trip cover
if ($('editImageUpload')) {
    $('editImageUpload').onchange = async (e) => {
        const file = e.target.files[0];
        if (!file) return;
        const formData = new FormData();
        formData.append('file', file);
        formData.append('tripId', String(tripDetail.trip.id));
        try {
            const res = await uploadWithCsrf('/api/upload', formData);
            const data = await res.json();
            if (!res.ok) throw new Error(data.error || 'Upload failed');
            selectedTripImage = data.url;
            const container = $('editImagePicker');
            container.querySelectorAll('.image-picker-item').forEach(i => i.classList.remove('selected'));
            const newItem = document.createElement('div');
            newItem.className = 'image-picker-item selected';
            newItem.dataset.url = data.url;
            newItem.innerHTML = `<img src="${data.url}" alt="Custom photo">`;
            newItem.onclick = () => {
                container.querySelectorAll('.image-picker-item').forEach(i => i.classList.remove('selected'));
                newItem.classList.add('selected');
                selectedTripImage = data.url;
            };
            container.prepend(newItem);
            say('Image uploaded');
        } catch (err) { say(err.message); }
        e.target.value = '';
    };
}

if ($('editTripSave')) {
    $('editTripSave').onclick = async () => {
        if (!tripDetail) return;
        const startEl = $('editStartDate');
        const endEl = $('editEndDate');
        const startVal = startEl.value;
        const endVal = endEl.value;
        if (!validTripDates(startVal,endVal)) return;
        const dates = formatDateRange(startVal, endVal);
        const budgetVal = $('editBudget').value;
        const budgetStr = budgetVal ? `${$('editCurrency').value}${Number(budgetVal).toLocaleString()} pp` : null;
        const body = {};
        if ($('editDest').value) body.city = $('editDest').value;
        body.title = ($('editDest').value || tripDetail.trip.city) + ', your way.';
        body.dates = dates; body.startDate = startVal; body.endDate = endVal;
        if (budgetStr) body.budget = budgetStr;
        if (selectedTripImage) body.imageUrl = selectedTripImage;
        body.country = $('editCountry').value.trim() || null;
        body.legs = getLegs('editLegs');
        const btn = $('editTripSave');
        btn.classList.add('loading'); btn.disabled = true;
        try {
            await api('/api/trips/' + tripDetail.trip.id, { method: 'PUT', body: JSON.stringify(body) });
            await refreshTrip();
            $('heroTitle').textContent = tripDetail.trip.title;
            $('heroMeta').textContent = `${tripDetail.trip.dates} · ${tripDetail.trip.groupSize || tripDetail.memberCount} travellers · ${tripDetail.memberCount} joined · ${tripDetail.trip.budget}`;
            updateHeroCover(); showTab(currentTab);
            $('editTripModal').classList.add('hidden');
            say('Trip updated');
        } catch (e) { say(e.message); }
        btn.classList.remove('loading'); btn.disabled = false;
    };
}

if ($('deleteTrip')) {
    $('deleteTrip').onclick = () => {
        if (!tripDetail) return;
        const tripName = tripDetail.trip.city;
        showConfirm({
            icon: '',
            title: 'Delete this trip?',
            desc: `This will permanently delete "${tripName}" and all its data including the itinerary, inspirations, budget, and member access. This action cannot be undone.`,
            extra: `<div style="text-align:left;margin-top:16px"><label class="muted" style="font-size:12px;font-weight:600;display:block;margin-bottom:4px">Type <b>${tripName}</b> to confirm</label><input id="confirmTripName" placeholder="${tripName}" style="width:100%;font-size:14px"></div>`,
            btnText: 'Delete trip permanently',
            onConfirm: async () => {
                const typed = document.getElementById('confirmTripName')?.value;
                if (typed !== tripName) {
                    say('Trip name does not match');
                    return;
                }
                try {
                    await api('/api/trips/' + tripDetail.trip.id, { method: 'DELETE' });
                    $('editTripModal').classList.add('hidden');
                    $('tripView').classList.add('hidden'); $('dashboard').classList.remove('hidden');
                    tripDetail = null;
                    await renderDashboard();
                    say('Trip deleted');
                } catch (e) { say(e.message); }
            }
        });
    };
}

// --- Session restore ---
(async () => {
    try {
        currentUser = await api('/api/auth/me');
        enterApp();
    } catch (e) { /* not logged in */ }
})();

// --- Friends Page ---
let friendsData = null;

function showFriendsPage() {
    hideCalendarOverview();
    setWorkspaceNav('navFriends', 'Travel friends');
    if (tripDetail) { stopChatPolling(); stopTripPolling(); }
    $('dashboard').classList.add('hidden');
    $('tripView').classList.add('hidden');
    $('friendsView').classList.remove('hidden');
    loadFriendsPage();
}

function hideFriendsPage() {
    $('friendsView').classList.add('hidden');
    $('dashboard').classList.remove('hidden');
    tripDetail = null;
    renderDashboard();
}

if ($('topFriends')) $('topFriends').onclick = showFriendsPage;
if ($('backFromFriends')) $('backFromFriends').onclick = hideFriendsPage;

function friendInitials(name) {
    if (!name) return '?';
    return name.split(' ').map(w => w[0]).join('').toUpperCase().slice(0, 2);
}

function friendAvatar(item, size) {
    size = size || 36;
    const pic = item.profilePicture && item.profilePicture !== 'null' ? item.profilePicture : null;
    const color = item.avatarColor && item.avatarColor !== 'null' ? item.avatarColor : '#7c8db0';
    if (pic) {
        return `<div class="profile" style="width:${size}px;height:${size}px;background-image:url('${pic}');background-size:cover;background-position:center;border-radius:50%"></div>`;
    }
    return `<div class="profile" style="width:${size}px;height:${size}px;display:grid;place-items:center;font-size:${Math.round(size*0.36)}px;background:${color}">${friendInitials(item.name)}</div>`;
}

async function loadFriendsPage() {
    const c = $('friendsContent');
    c.innerHTML = '<p class="muted" style="text-align:center;padding:40px">Loading...</p>';
    try {
        friendsData = await api('/api/friends');
    } catch (e) {
        c.innerHTML = '<p class="muted" style="text-align:center;padding:40px">Failed to load friends</p>';
        return;
    }
    renderFriendsPage(c);
}

function renderFriendsPage(c) {
    const friends = friendsData.friends || [];
    const pendingReceived = friendsData.pendingReceived || [];
    const pendingSent = friendsData.pendingSent || [];

    c.innerHTML = `
    <div class="friends-layout">
      <div>
        <div class="panel">
          <h3>Add a friend</h3>
          <p class="muted">Enter their email address to send a friend request.</p>
          <input id="friendAddEmail" placeholder="friend@example.com" style="margin-top:16px" autocomplete="off">
          <button id="friendSendRequest" class="btn primary wide">Send friend request</button>
        </div>

        ${pendingReceived.length ? `
        <div class="panel" style="margin-top:20px">
          <div class="friends-section-title">Incoming requests (${pendingReceived.length})</div>
          ${pendingReceived.map(f => `
            <div class="friend-card">
              <div class="friend-info">
                ${friendAvatar({name: f.senderName, profilePicture: f.senderProfilePicture, avatarColor: f.senderAvatarColor})}
                <div>
                  <div class="friend-name">${f.senderName}</div>
                  <div class="friend-email">${f.senderEmail}</div>
                </div>
              </div>
              <div class="friend-actions">
                <button class="friend-accept" data-fid="${f.id}" data-action="accept">Accept</button>
                <button class="friend-decline" data-fid="${f.id}" data-action="decline">Decline</button>
              </div>
            </div>`).join('')}
        </div>` : ''}

        ${pendingSent.length ? `
        <div class="panel" style="margin-top:20px">
          <div class="friends-section-title">Sent requests (${pendingSent.length})</div>
          ${pendingSent.map(f => `
            <div class="friend-card">
              <div class="friend-info">
                ${friendAvatar({name: f.receiverName, profilePicture: f.receiverProfilePicture, avatarColor: f.receiverAvatarColor})}
                <div>
                  <div class="friend-name">${f.receiverName}</div>
                  <div class="friend-email">${f.receiverEmail}</div>
                </div>
              </div>
              <div class="friend-actions">
                <button class="friend-cancel" data-fid="${f.id}" data-action="cancel">Cancel</button>
              </div>
            </div>`).join('')}
        </div>` : ''}
      </div>

      <div>
        <div class="panel">
          <div class="friends-section-title">Your friends (${friends.length})</div>
          ${friends.length ? friends.map(f => `
            <div class="friend-card">
              <div class="friend-info">
                ${friendAvatar(f)}
                <div>
                  <div class="friend-name">${f.name}</div>
                  <div class="friend-email">${f.email}</div>
                </div>
              </div>
              <div class="friend-actions">
                <button class="friend-remove" data-fid="${f.friendshipId}" data-action="remove">Remove</button>
              </div>
            </div>`).join('') : `
            <div class="friends-empty">
              <p>No friends yet. Send a request to get started.</p>
            </div>`}
        </div>
      </div>
    </div>`;

    // Wire up send friend request button
    if ($('friendSendRequest')) $('friendSendRequest').onclick = async () => {
        const email = $('friendAddEmail').value.trim();
        if (!email) return say('Enter an email first');
        try {
            const res = await api('/api/friends/request', { method: 'POST', body: JSON.stringify({ email }) });
            say(res.message);
            $('friendAddEmail').value = '';
            loadFriendsPage();
        } catch (err) { say(err.message); }
    };

    // Wire up accept/decline/cancel/remove buttons
    c.querySelectorAll('[data-action="accept"]').forEach(btn => {
        btn.onclick = async () => {
            try {
                await api('/api/friends/' + btn.dataset.fid + '/accept', { method: 'POST' });
                say('Friend request accepted!');
                loadFriendsPage();
                pollFriendBadge();
            } catch (e) { say(e.message); }
        };
    });
    c.querySelectorAll('[data-action="decline"]').forEach(btn => {
        btn.onclick = async () => {
            try {
                await api('/api/friends/' + btn.dataset.fid + '/decline', { method: 'POST' });
                say('Request declined');
                loadFriendsPage();
                pollFriendBadge();
            } catch (e) { say(e.message); }
        };
    });
    c.querySelectorAll('[data-action="cancel"]').forEach(btn => {
        btn.onclick = async () => {
            try {
                await api('/api/friends/' + btn.dataset.fid + '/cancel', { method: 'POST' });
                say('Request cancelled');
                loadFriendsPage();
            } catch (e) { say(e.message); }
        };
    });
    c.querySelectorAll('[data-action="remove"]').forEach(btn => {
        btn.onclick = () => {
            showConfirm({
                icon: '',
                title: 'Remove this friend?',
                desc: 'You can always add them back later.',
                btnText: 'Remove',
                onConfirm: async () => {
                    try {
                        await api('/api/friends/' + btn.dataset.fid, { method: 'DELETE' });
                        say('Friend removed');
                        loadFriendsPage();
                    } catch (e) { say(e.message); }
                }
            });
        };
    });
}

async function pollFriendBadge() {
    try {
        const data = await api('/api/friends');
        const badge = $('friendBadge');
        if (!badge) return;
        const count = (data.pendingReceived || []).length;
        if (count > 0) {
            badge.textContent = count;
            badge.classList.remove('hidden');
        } else {
            badge.classList.add('hidden');
        }
    } catch(e) {}
}

// --- Initialize Flatpickr with custom month/year picker ---
if (typeof flatpickr !== 'undefined') {
    const MONTH_NAMES = ['January','February','March','April','May','June','July','August','September','October','November','December'];

    function initCustomDatePicker(selector) {
        if (!document.querySelector(selector)) return;
        const fp = flatpickr(selector, {
            altInput: true,
            altFormat: "F j, Y",
            dateFormat: "Y-m-d",
            onReady(_, __, inst) { patchMonthHeader(inst); trimOverflowRow(inst); },
            onMonthChange(_, __, inst) { patchMonthHeader(inst); trimOverflowRow(inst); },
            onYearChange(_, __, inst) { patchMonthHeader(inst); trimOverflowRow(inst); }
        });
    }

    // Hide the 6th row when it's entirely next/prev month days (clean rectangle)
    function trimOverflowRow(inst) {
        const container = inst.calendarContainer;
        if (!container) return;
        const allDays = container.querySelectorAll('.dayContainer .flatpickr-day');
        // Reset all cells first (in case month changed from 6-row to 5-row or vice versa)
        allDays.forEach(d => d.style.display = '');
        if (allDays.length <= 35) return;
        const row6 = Array.from(allDays).slice(35);
        const allOverflow = row6.every(d =>
            d.classList.contains('nextMonthDay') || d.classList.contains('prevMonthDay')
        );
        if (allOverflow) row6.forEach(d => d.style.display = 'none');
    }

    function patchMonthHeader(inst) {
        const cal = inst.calendarContainer;
        if (!cal) return;
        const curMonth = cal.querySelector('.flatpickr-current-month');
        if (!curMonth) return;

        // If already patched, just update labels and return
        const existingHeader = curMonth.querySelector('.fp-custom-header');
        if (existingHeader) {
            existingHeader.querySelector('.fp-month-btn').textContent = MONTH_NAMES[inst.currentMonth];
            existingHeader.querySelector('.fp-year-btn').textContent = inst.currentYear;
            return;
        }

        const nativeSelect = curMonth.querySelector('select.flatpickr-monthDropdown-months');
        const yearWrapper = curMonth.querySelector('.numInputWrapper');
        if (nativeSelect) nativeSelect.style.display = 'none';
        if (yearWrapper) yearWrapper.style.display = 'none';

        const header = document.createElement('div');
        header.className = 'fp-custom-header';
        const monthBtn = document.createElement('button');
        monthBtn.type = 'button';
        monthBtn.className = 'fp-month-btn';
        const yearBtn = document.createElement('button');
        yearBtn.type = 'button';
        yearBtn.className = 'fp-year-btn';

        function updateLabels() {
            monthBtn.textContent = MONTH_NAMES[inst.currentMonth];
            yearBtn.textContent = inst.currentYear;
        }
        updateLabels();

        header.append(monthBtn, yearBtn);
        curMonth.prepend(header);

        monthBtn.onclick = (e) => {
            e.stopPropagation();
            closeAnyPicker(cal);
            const grid = document.createElement('div');
            grid.className = 'fp-month-grid';
            MONTH_NAMES.forEach((m, i) => {
                const btn = document.createElement('button');
                btn.type = 'button';
                btn.textContent = m.substring(0, 3);
                btn.className = 'fp-grid-item' + (i === inst.currentMonth ? ' active' : '');
                btn.onclick = (ev) => {
                    ev.stopPropagation();
                    inst.changeMonth(i - inst.currentMonth);
                    grid.remove();
                };
                grid.append(btn);
            });
            cal.querySelector('.flatpickr-innerContainer').before(grid);
        };

        yearBtn.onclick = (e) => {
            e.stopPropagation();
            closeAnyPicker(cal);
            const wrapper = document.createElement('div');
            wrapper.className = 'fp-year-grid';

            // Typeable year input
            const input = document.createElement('input');
            input.type = 'number';
            input.className = 'fp-year-input';
            input.value = inst.currentYear;
            input.placeholder = 'Type year…';
            input.onclick = (ev) => ev.stopPropagation();
            input.onkeydown = (ev) => {
                if (ev.key === 'Enter') {
                    ev.stopPropagation();
                    const yr = parseInt(input.value, 10);
                    if (!isNaN(yr) && yr > 0) {
                        inst.changeYear(yr);
                        wrapper.remove();
                    }
                }
            };
            wrapper.append(input);

            // Year grid buttons
            const grid = document.createElement('div');
            grid.className = 'fp-year-grid-buttons';
            const baseYear = inst.currentYear;
            for (let y = baseYear - 2; y <= baseYear + 6; y++) {
                const btn = document.createElement('button');
                btn.type = 'button';
                btn.textContent = y;
                btn.className = 'fp-grid-item' + (y === inst.currentYear ? ' active' : '');
                btn.onclick = (ev) => {
                    ev.stopPropagation();
                    inst.changeYear(y);
                    wrapper.remove();
                };
                grid.append(btn);
            }
            wrapper.append(grid);
            cal.querySelector('.flatpickr-innerContainer').before(wrapper);
            input.focus();
            input.select();
        };
    }

    function closeAnyPicker(cal) {
        cal.querySelectorAll('.fp-month-grid, .fp-year-grid').forEach(g => g.remove());
    }

    ['#startDate', '#endDate', '#editStartDate', '#editEndDate'].forEach(initCustomDatePicker);
}


// --- Workspace navigation and dashboard ---
function setWorkspaceNav(active, breadcrumb) {
    window.scrollTo({top:0, behavior:'instant'});
    ['navTrips', 'navExplore', 'navCalendar', 'navFriends'].forEach(id => $(id)?.classList.toggle('active', id === active));
    if ($('workspaceBreadcrumb')) $('workspaceBreadcrumb').textContent = breadcrumb;
    if ($('todayLabel')) $('todayLabel').textContent = new Date().toLocaleDateString('en-AU', {weekday:'short', day:'numeric', month:'short'});
}
function hideCalendarOverview() { $('calendarOverview')?.classList.add('hidden'); $('exploreView')?.classList.add('hidden'); }
function updateDashboardStats() {
    const today = new Date(); today.setHours(0,0,0,0);
    if ($('dashboardGreeting')) $('dashboardGreeting').textContent = 'Welcome back, ' + (currentUser?.name || 'traveller').split(' ')[0];
    if ($('statTrips')) $('statTrips').textContent = dashboardTrips.length;
    if ($('statUpcoming')) $('statUpcoming').textContent = dashboardTrips.filter(t => t.rawEndDate && new Date(t.rawEndDate + 'T23:59:59') >= today).length;
    if ($('statDays')) $('statDays').textContent = dashboardTrips.reduce((sum,t) => {
        if (!t.rawStartDate || !t.rawEndDate) return sum;
        return sum + Math.max(0, Math.round((Date.parse(t.rawEndDate) - Date.parse(t.rawStartDate)) / 86400000) + 1);
    },0);
}
if ($('tripSearch')) $('tripSearch').oninput = renderTripCards;
if ($('navTrips')) $('navTrips').onclick = () => $('brandHome').click();
if ($('navFriends')) $('navFriends').onclick = showFriendsPage;
if ($('navSettings')) $('navSettings').onclick = () => $('accountBtn').click();
if ($('navCalendar')) $('navCalendar').onclick = showCalendarOverview;
if ($('navExplore')) $('navExplore').onclick = showTravelAtlas;
async function showTravelAtlas() {
    stopChatPolling(); stopTripPolling(); tripDetail=null; hideCalendarOverview();
    ['dashboard','tripView','friendsView'].forEach(id=>$(id).classList.add('hidden'));
    $('exploreView').classList.remove('hidden'); setWorkspaceNav('navExplore','Travel Atlas');
    await Destinations.render($('exploreView'), {onPlan:async(city)=>{await showModal(); createDestinationPicker?.select(city);}});
}

async function showCalendarOverview() {
    stopChatPolling(); stopTripPolling(); tripDetail = null;
    ['dashboard','tripView','friendsView','exploreView'].forEach(id => $(id).classList.add('hidden'));
    setWorkspaceNav('navCalendar', 'Calendar');
    let main = $('calendarOverview');
    if (!main) { main = document.createElement('main'); main.id = 'calendarOverview'; main.style.cssText='padding:36px 40px;max-width:1600px;margin:auto;width:100%'; $('app').appendChild(main); }
    main.classList.remove('hidden');
    main.innerHTML = '<p class="muted" role="status">Loading your calendar…</p>';
    try {
        const trips = await api('/api/trips');
        main.innerHTML = '<div class="heading"><div><h2>Your calendar</h2></div><div><label for="calendarTripSelect" class="muted">Choose a trip</label><select id="calendarTripSelect" style="min-width:200px;max-width:320px"></select></div></div><div id="calendarOverviewContent"></div>';
        if (!trips.length) {
            $('calendarOverviewContent').innerHTML='<div class="panel"><h3>No trips yet</h3><p class="muted">Create a trip with travel dates, then add activities to your calendar.</p><button id="calendarCreateTrip" class="btn primary">Create your first trip</button></div>';
            $('calendarCreateTrip').onclick=showModal; $('calendarTripSelect').disabled=true; return;
        }
        trips.forEach(t => { const option=document.createElement('option'); option.value=t.id; option.textContent=t.title; $('calendarTripSelect').appendChild(option); });
        let sequence=0;
        const load = async () => {
            const request=++sequence, id=$('calendarTripSelect').value;
            $('calendarOverviewContent').innerHTML='<p class="muted" role="status">Loading activities…</p>';
            try {
                const detail=await api('/api/trips/'+id);
                if (request!==sequence) return;
                TripCalendar.render($('calendarOverviewContent'), detail, {
                    readOnly:detail.members.some(m=>m.userId===currentUser.id && m.role==='VIEWER'), api, notify:say,
                    refresh:()=>api('/api/trips/'+id),
                    editTripDates:detail.members.some(m=>m.userId===currentUser.id && m.role==='OWNER') ? async()=>{ await openTrip(id); $('editTripBtn').click(); } : null
                });
            } catch(e) { $('calendarOverviewContent').textContent=e.message; }
        };
        $('calendarTripSelect').onchange=load; await load();
    } catch(e) { main.textContent=e.message; }
}

// --- Passwordless email sign-in ---
let otpAddress = '', otpCooldownUntil = 0, otpCooldownTimer;
function showOtpError(message) {
    if (!$('otpError')) return;
    $('otpError').textContent=message; $('otpError').classList.toggle('hidden', !message);
}
function resetOtpEntry() {
    otpAddress=''; clearInterval(otpCooldownTimer);
    $('otpAuthCard')?.classList.remove('hidden'); $('passwordAuthCard')?.classList.add('hidden');
    $('verifyCard')?.classList.add('hidden'); $('resetPasswordCard')?.classList.add('hidden');
    signupMode = false;
    $('signupName')?.classList.add('hidden');
    $('authPasswordConfirm')?.classList.add('hidden');
    $('passwordHint')?.classList.add('hidden');
    if ($('forgotPasswordBtn')) $('forgotPasswordBtn').classList.remove('hidden');
    if ($('authTitle')) $('authTitle').textContent = 'Sign in';
    if ($('authToggle')) $('authToggle').textContent = 'New here? Create an account';
    if ($('login')) $('login').textContent = 'Log in';
    if ($('authPassword')) $('authPassword').value = '';
    if ($('authEmail')) $('authEmail').value = '';
    if ($('otpEmail')) $('otpEmail').value = '';
    if ($('otpName')) $('otpName').value = '';
    if ($('resetCode')) $('resetCode').value = '';
    if ($('resetNewPassword')) $('resetNewPassword').value = '';
    if ($('resetConfirmPassword')) $('resetConfirmPassword').value = '';
    $('otpEntry')?.classList.remove('hidden');
    $('otpVerifyEntry')?.classList.add('hidden');
    if ($('otpCode')) $('otpCode').value=''; showOtpError('');
}
function updateOtpCooldown() {
    const remaining=Math.max(0,Math.ceil((otpCooldownUntil-Date.now())/1000));
    if ($('otpResendBtn')) { $('otpResendBtn').disabled=remaining>0; $('otpResendBtn').textContent=remaining ? 'Resend code in '+remaining+'s' : 'Resend code'; }
    if (!remaining) clearInterval(otpCooldownTimer);
}
async function requestLoginCode(resend=false) {
    const input=$('otpEmail');
    if (!resend && !input.reportValidity()) return;
    const address=resend?otpAddress:input.value.trim().toLowerCase();
    const btn=resend?$('otpResendBtn'):$('otpRequestBtn');
    btn.disabled=true; btn.classList.add('loading'); showOtpError('');
    try {
        await api('/api/auth/code/request',{method:'POST',body:JSON.stringify({email:address})});
        otpAddress=address; $('otpEmailDisplay').textContent=address;
        $('otpEntry').classList.add('hidden'); $('otpVerifyEntry').classList.remove('hidden');
        $('otpCode').value=''; $('otpCode').focus();
        otpCooldownUntil=Date.now()+60000; clearInterval(otpCooldownTimer);
        otpCooldownTimer=setInterval(updateOtpCooldown,1000); updateOtpCooldown();
    } catch(e) { showOtpError(e.message); }
    finally { btn.classList.remove('loading'); btn.disabled=false; updateOtpCooldown(); }
}
// Password recovery: separate challenge from sign-in. Resetting a password does not create a session.
let resetAddress = '';
function resetPasswordError(message) {
    $('resetError').textContent = message;
    $('resetError').classList.toggle('hidden', !message);
}
function showPasswordSignIn() {
    $('resetPasswordCard').classList.add('hidden');
    $('passwordAuthCard').classList.remove('hidden');
    $('otpAuthCard').classList.add('hidden');
    $('verifyCard').classList.add('hidden');
}
if ($('forgotPasswordBtn')) $('forgotPasswordBtn').onclick = () => {
    $('passwordAuthCard').classList.add('hidden');
    $('otpAuthCard').classList.add('hidden');
    $('resetPasswordCard').classList.remove('hidden');
    $('resetRequestStep').classList.remove('hidden');
    $('resetConfirmStep').classList.add('hidden');
    $('resetTitle').textContent = 'Reset password';
    $('resetEmail').value = $('authEmail').value.trim();
    resetPasswordError('');
    $('resetEmail').focus();
};
if ($('resetBackBtn')) $('resetBackBtn').onclick = showPasswordSignIn;
async function requestPasswordResetCode() {
    const address = $('resetEmail').value.trim().toLowerCase();
    if (!$('resetEmail').reportValidity()) return;
    const btn = $('resetRequestBtn');
    btn.disabled = true; resetPasswordError('');
    try {
        await api('/api/auth/password/reset/request', { method: 'POST', body: JSON.stringify({ email: address }) });
        resetAddress = address;
        $('resetRequestStep').classList.add('hidden');
        $('resetConfirmStep').classList.remove('hidden');
        $('resetTitle').textContent = 'Check your inbox';
        $('resetCode').value = '';
        $('resetCode').focus();
    } catch (e) { resetPasswordError(e.message); }
    finally { btn.disabled = false; }
}
if ($('resetRequestBtn')) $('resetRequestBtn').onclick = requestPasswordResetCode;
if ($('resetResendBtn')) $('resetResendBtn').onclick = async () => {
    const btn = $('resetResendBtn'); btn.disabled = true; resetPasswordError('');
    try {
        await api('/api/auth/password/reset/request', { method: 'POST', body: JSON.stringify({ email: resetAddress }) });
        say('If the account exists, another code has been sent.');
    } catch(e) { resetPasswordError(e.message); }
    finally { btn.disabled = false; }
};
if ($('resetConfirmBtn')) $('resetConfirmBtn').onclick = async () => {
    const code = $('resetCode').value.trim();
    const password = $('resetNewPassword').value;
    if (!/^[0-9]{6}$/.test(code)) { resetPasswordError('Enter the six-digit code.'); return; }
    if (password !== $('resetConfirmPassword').value) { resetPasswordError('Passwords do not match.'); return; }
    if (password.length < 8 || !/[A-Z]/.test(password) || !/[a-z]/.test(password) || !/[0-9]/.test(password)) {
        resetPasswordError('Use at least 8 characters, including uppercase, lowercase, and a number.'); return;
    }
    const btn = $('resetConfirmBtn'); btn.disabled = true; resetPasswordError('');
    try {
        await api('/api/auth/password/reset/confirm', { method: 'POST', body: JSON.stringify({ email: resetAddress, code, password }) });
        $('authEmail').value = resetAddress;
        $('authPassword').value = '';
        $('resetNewPassword').value = '';
        $('resetConfirmPassword').value = '';
        showPasswordSignIn();
        say('Password updated. Sign in with your new password.');
        $('authPassword').focus();
    } catch (e) { resetPasswordError(e.message); }
    finally { btn.disabled = false; }
};
if ($('resetEmail')) $('resetEmail').addEventListener('keydown', e => {
    if (e.key === 'Enter') { e.preventDefault(); requestPasswordResetCode(); }
});
if ($('resetCode')) $('resetCode').addEventListener('keydown', e => {
    if (e.key === 'Enter') { e.preventDefault(); $('resetConfirmBtn').click(); }
});
if ($('authPasswordToggle')) $('authPasswordToggle').onclick=()=>{ $('otpAuthCard').classList.add('hidden'); $('passwordAuthCard').classList.remove('hidden'); $('authEmail').focus(); };
if ($('authOtpToggle')) $('authOtpToggle').onclick=resetOtpEntry;
if ($('otpBackBtn')) $('otpBackBtn').onclick=resetOtpEntry;
if ($('otpRequestBtn')) $('otpRequestBtn').onclick=()=>requestLoginCode();
if ($('otpResendBtn')) $('otpResendBtn').onclick=()=>requestLoginCode(true);
if ($('otpVerifyBtn')) $('otpVerifyBtn').onclick=async()=>{
    const code=$('otpCode').value.trim();
    if (!/^[0-9]{6}$/.test(code)) { showOtpError('Enter the 6-digit code from your email.'); return; }
    const btn=$('otpVerifyBtn'); btn.disabled=true; btn.classList.add('loading'); showOtpError('');
    try {
        const name = $('otpName')?.value.trim() || '';
        currentUser = await api('/api/auth/code/verify', {method:'POST', body:JSON.stringify({email:otpAddress,code,name})});
        await enterApp();
    }
    catch(e) { showOtpError(e.message); }
    finally { btn.disabled=false; btn.classList.remove('loading'); }
};
if ($('otpEmail')) $('otpEmail').addEventListener('keydown',e=>{if(e.key==='Enter') {$('otpRequestBtn').click(); e.preventDefault();}});
if ($('otpCode')) $('otpCode').addEventListener('keydown',e=>{if(e.key==='Enter') {$('otpVerifyBtn').click(); e.preventDefault();}});
if ($('authPassword')) $('authPassword').addEventListener('keydown',e=>{if(e.key==='Enter') {$('login').click(); e.preventDefault();}});
if ($('demoAccountBtn')) $('demoAccountBtn').onclick=()=>{ $('authEmail').value='abdul@example.com'; $('authPassword').value='Demo1234'; $('login').focus(); };
