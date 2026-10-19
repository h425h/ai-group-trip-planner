/* Curated destination discovery. Text inputs stay editable for places outside the atlas. */
(function (global) {
  'use strict';
  let data = { version: 1, countries: [], cities: [] };
  let loading;
  const controllers = new Map();
  const norm = value => String(value || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim();
  const terms = value => Array.isArray(value) ? value : (value ? [value] : []);
  const escape = value => String(value || '').replace(/[&<>"']/g, char => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[char]));
  const safeUrl = value => /^(https?:\/\/|\/(?!\/))/.test(value || '') ? value : '';
  const flag = code => /^[A-Z]{2}$/.test(code || '') ? [...code].map(c => String.fromCodePoint(127397 + c.charCodeAt())).join('') : '◎';
  const names = item => [item.name, ...terms(item.aliases)];
  const countryFor = value => data.countries.find(country => norm(country.code) === norm(value) || names(country).some(name => norm(name) === norm(value))) || null;
  const cityCountryMatches = (city, country) => !country || norm(city.countryCode) === norm(country.code || country) || norm(city.country) === norm(country.name || country);
  function searchCountries(query = '') {
    const q = norm(query);
    return data.countries.filter(country => !q || [country.code, ...names(country)].some(name => norm(name).includes(q)));
  }
  function searchCities(query = '', country = '', region = '') {
    const q = norm(query);
    const selectedCountry = countryFor(country) || country;
    return data.cities.filter(city => {
      if (!cityCountryMatches(city, selectedCountry) || (region && city.region !== region)) return false;
      const countryData = countryFor(city.countryCode);
      const searchable = [...names(city), city.country, city.countryCode, city.region, ...terms(countryData?.aliases), ...(city.attractions || []).flatMap(names)];
      return !q || searchable.some(value => norm(value).includes(q));
    }).sort((a, b) => {
      const score = city => names(city).some(name => norm(name) === q) ? 2 : names(city).some(name => norm(name).startsWith(q)) ? 1 : 0;
      return score(b) - score(a);
    });
  }
  function findCity(value, country = '') {
    if (!norm(value)) return null;
    const target = countryFor(country) || country;
    return data.cities.find(city => cityCountryMatches(city, target) && (city.id === value || names(city).some(name => norm(name) === norm(value)))) || null;
  }
  function getCity(id) { return data.cities.find(city => city.id === id) || null; }
  function getCover(value, country = '') { return findCity(value, country)?.photo || null; }
  async function init() {
    if (loading) return loading;
    loading = fetch('/data/destinations.json', { credentials: 'same-origin' }).then(response => {
      if (!response.ok) throw new Error('Destination library could not be loaded.');
      return response.json();
    }).then(result => {
      if (!Array.isArray(result.countries) || !Array.isArray(result.cities)) throw new Error('Invalid destination library.');
      data = result;
      controllers.forEach(controller => controller.refresh());
      setupStops();
      return data;
    }).catch(error => { loading = null; throw error; });
    return loading;
  }
  function photoMarkup(photo, name, className = '', eager = false) {
    const url = safeUrl(photo?.url);
    return `<div class="destination-photo ${className}">${url ? `<img src="${escape(url)}" alt="${escape(photo.caption || name)}" loading="${eager ? 'eager' : 'lazy'}" decoding="async">` : ''}<span class="destination-photo-empty${url ? ' hidden' : ''}">◎<span>${url ? 'Photo unavailable' : 'Your next discovery'}</span></span></div>`;
  }
  function creditMarkup(photo) {
    const url = safeUrl(photo?.sourceUrl);
    if (!url) return '';
    return `<a class="destination-credit" href="${escape(url)}" target="_blank" rel="noopener noreferrer" title="${escape([photo.credit, photo.license].filter(Boolean).join(' · '))}">Photo: ${escape(photo.credit || 'View source')} ↗</a>`;
  }
  function handleImages(container) {
    container.querySelectorAll('.destination-photo img').forEach(img => {
      const fail = () => { img.hidden = true; img.nextElementSibling?.classList.remove('hidden'); };
      img.addEventListener('error', fail, { once: true });
      if (img.complete && img.naturalWidth === 0) fail();
    });
  }
  function announce(input, city) {
    input.dispatchEvent(new CustomEvent('destination:selected', { bubbles: true, detail: { city } }));
  }
  function setupPicker(countryId, cityId, options = {}) {
    const key = `${countryId}:${cityId}`;
    if (controllers.has(key)) { controllers.get(key).setOptions(options); return controllers.get(key); }
    const countryInput = document.getElementById(countryId), cityInput = document.getElementById(cityId);
    if (!countryInput || !cityInput) return null;
    let selected = null, expanded = false, choosing = false, countryActive = -1, countryMatches = [];
    let config = options;
    countryInput.closest('.modal')?.classList.add('destination-modal');
    countryInput.autocomplete = 'off'; cityInput.autocomplete = 'off';
    countryInput.placeholder = 'Search countries / 搜索国家, or type your own';
    cityInput.placeholder = 'Search cities / 搜索城市, or add your own';
    const countryWrap = document.createElement('div');
    countryWrap.className = 'destination-country-field';
    countryInput.before(countryWrap); countryWrap.append(countryInput);
    const countryList = document.createElement('div');
    countryList.className = 'destination-country-list hidden'; countryList.id = `${countryId}-options`; countryList.role = 'listbox';
    countryWrap.append(countryList);
    countryInput.setAttribute('role', 'combobox'); countryInput.setAttribute('aria-autocomplete', 'list');
    countryInput.setAttribute('aria-controls', countryList.id); countryInput.setAttribute('aria-expanded', 'false');
    const countryHot = document.createElement('div'); countryHot.className = 'destination-country-hot'; countryWrap.after(countryHot);
    const cityWrap = document.createElement('div'); cityWrap.className = 'destination-city-field';
    cityInput.before(cityWrap); cityWrap.append(cityInput);
    const cityResults = document.createElement('div'); cityResults.className = 'destination-city-results';
    cityWrap.append(cityResults);
    const status = document.createElement('span'); status.className = 'destination-sr-only'; status.setAttribute('role', 'status'); cityWrap.append(status);
    cityInput.setAttribute('aria-describedby', `${cityId}-hint`);
    function closeCountry() {
      countryList.classList.add('hidden'); countryInput.setAttribute('aria-expanded', 'false');
      countryInput.removeAttribute('aria-activedescendant'); countryActive = -1;
    }
    function renderCountry(query = '') {
      countryMatches = searchCountries(query); countryActive = -1;
      countryInput.removeAttribute('aria-activedescendant');
      countryList.innerHTML = countryMatches.length ? countryMatches.map((country, index) => `<button type="button" role="option" id="${countryId}-option-${index}" aria-selected="${countryFor(countryInput.value)?.code === country.code}" data-country="${escape(country.code)}"><span>${flag(country.code)}</span><span>${escape(country.name)}<small>${escape(terms(country.aliases).find(alias => /[^\x00-\x7F]/.test(alias)) || '')}</small></span></button>`).join('') : '<div class="destination-custom-hint">A place of your own. Keep typing to use a custom country.</div>';
      countryList.classList.remove('hidden'); countryInput.setAttribute('aria-expanded', 'true');
    }
    function renderHot() {
      const popular = ['AU', 'JP', 'FR', 'IT', 'TH', 'ID'].map(code => countryFor(code)).filter(Boolean);
      countryHot.innerHTML = popular.map(country => `<button type="button" class="destination-chip${countryFor(countryInput.value)?.code === country.code ? ' active' : ''}" data-country="${country.code}">${flag(country.code)} ${escape(country.name)}</button>`).join('') + `<button type="button" class="destination-chip destination-chip-more" data-all-countries>All ${data.countries.length} countries ↓</button>`;
    }
    function emit() { announce(cityInput, selected); config.onSelect?.(selected); }
    function selectCountry(country) {
      const before = countryFor(countryInput.value)?.code || norm(countryInput.value);
      countryInput.value = country.name;
      if (before !== country.code && selected && !cityCountryMatches(selected, country)) {
        cityInput.value = ''; selected = null; emit();
      }
      if (cityInput.value && !selected) selected = findCity(cityInput.value, country.name);
      choosing = true; expanded = false; closeCountry(); renderHot(); renderCities();
      countryInput.dispatchEvent(new Event('change', { bubbles: true }));
      cityInput.focus();
    }
    function selectCity(city) {
      if (!city) return;
      selected = city; countryInput.value = city.country; cityInput.value = city.name;
      choosing = false; expanded = false; closeCountry(); renderHot(); renderCities(); emit();
      cityInput.dispatchEvent(new Event('change', { bubbles: true }));
      status.textContent = `${city.name}, ${city.country} selected. Its real destination photo will be used as your cover.`;
    }
    function renderCities() {
      status.textContent = selected ? `${selected.name}, ${selected.country} selected. Its real destination photo will be used as your cover.` : cityInput.value.trim() ? 'Custom destination. You can add your own cover after creating the trip.' : '';
      const matched = findCity(cityInput.value, countryInput.value);
      if (matched && !selected) selected = matched;
      if (selected && !choosing) {
        cityResults.innerHTML = `<div class="destination-selected">${photoMarkup(selected.photo, selected.name, '', true)}<div><span class="destination-kicker">YOUR NEXT CHAPTER</span><strong>${escape(selected.name)} <span>${flag(selected.countryCode)}</span></strong><p>${escape(selected.description)}</p>${creditMarkup(selected.photo)}<span id="${cityId}-hint" class="destination-cover-note">Real destination photo · automatic trip cover</span></div><button type="button" class="destination-change" data-change-city aria-label="Choose a different city">Change</button></div>`;
        cityResults.querySelector('[data-change-city]').onclick = () => { choosing = true; renderCities(); cityInput.focus(); cityInput.select(); };
        handleImages(cityResults); return;
      }
      const query = selected && choosing ? '' : cityInput.value;
      const matches = searchCities(query, countryInput.value);
      const visible = matches.slice(0, expanded || norm(query) ? 60 : 4);
      const label = norm(query) ? `${matches.length} matching ${matches.length === 1 ? 'city' : 'cities'}` : countryInput.value.trim() ? `Explore ${countryFor(countryInput.value)?.name || countryInput.value}` : 'A few places to fall in love with';
      cityResults.innerHTML = `<div class="destination-result-label"><span>${escape(label)}</span><small id="${cityId}-hint">Pick a city or keep your custom name</small></div>${visible.length ? `<div class="destination-mini-grid${expanded || norm(query) ? ' expanded' : ''}">${visible.map(city => `<button type="button" class="destination-mini-card" data-city="${escape(city.id)}" aria-label="Select ${escape(city.name)}, ${escape(city.country)}">${photoMarkup(city.photo, city.name)}<span><strong>${escape(city.name)}</strong><small>${escape(city.country)}</small></span></button>`).join('')}</div>` : `<div class="destination-custom-state"><span>◎</span><div><strong>${norm(cityInput.value) ? escape(cityInput.value) + ' — make it yours.' : 'Some places are yours to discover.'}</strong><p>Your custom destination works too. Add your own cover after creating the trip.</p></div></div>`}${!expanded && !norm(query) && matches.length > 4 ? `<button type="button" class="destination-show-all">See all ${matches.length} cities ↓</button>` : ''}`;
      cityResults.querySelectorAll('[data-city]').forEach(button => button.onclick = () => selectCity(getCity(button.dataset.city)));
      const more = cityResults.querySelector('.destination-show-all');
      if (more) more.onclick = () => { expanded = true; renderCities(); };
      handleImages(cityResults);
    }
    countryInput.addEventListener('focus', () => renderCountry(countryFor(countryInput.value) ? '' : countryInput.value));
    countryInput.addEventListener('input', () => {
      if (selected && (!countryInput.value.trim() || !cityCountryMatches(selected, countryFor(countryInput.value) || countryInput.value))) {
        selected = null; cityInput.value = ''; emit();
      }
      choosing = true; expanded = false; renderCountry(countryInput.value); renderHot(); renderCities();
    });
    countryInput.addEventListener('keydown', event => {
      if (event.key === 'Escape') { closeCountry(); event.stopPropagation(); return; }
      if (event.key === 'Tab') { closeCountry(); return; }
      if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
        event.preventDefault();
        if (countryList.classList.contains('hidden')) renderCountry('');
        if (!countryMatches.length) return;
        countryActive = (countryActive + (event.key === 'ArrowDown' ? 1 : -1) + countryMatches.length) % countryMatches.length;
        countryList.querySelectorAll('[role="option"]').forEach((option, index) => option.classList.toggle('keyboard-active', index === countryActive));
        const active = countryList.querySelectorAll('[role="option"]')[countryActive];
        countryInput.setAttribute('aria-activedescendant', active.id); active.scrollIntoView({ block: 'nearest' });
      } else if (event.key === 'Enter' && countryActive >= 0 && !countryList.classList.contains('hidden')) {
        event.preventDefault(); selectCountry(countryMatches[countryActive]);
      }
    });
    [countryList, countryHot].forEach(element => element.addEventListener('click', event => {
      const button = event.target.closest('[data-country]');
      if (button) selectCountry(countryFor(button.dataset.country));
      if (event.target.closest('[data-all-countries]')) { countryInput.focus(); renderCountry(''); }
    }));
    document.addEventListener('click', event => { if (!countryWrap.contains(event.target) && !countryHot.contains(event.target)) closeCountry(); });
    cityInput.addEventListener('input', () => {
      selected = findCity(cityInput.value, countryInput.value); choosing = !selected; expanded = false;
      renderCities(); emit();
    });
    const controller = {
      refresh() { selected = findCity(cityInput.value, countryInput.value); choosing = false; expanded = false; closeCountry(); renderHot(); renderCities(); setupStops(); },
      select(cityOrId) { selectCity(typeof cityOrId === 'string' ? getCity(cityOrId) || findCity(cityOrId) : cityOrId); },
      selected() { return findCity(cityInput.value, countryInput.value); },
      reset() { countryInput.value = ''; cityInput.value = ''; selected = null; choosing = false; expanded = false; closeCountry(); renderHot(); renderCities(); emit(); },
      setOptions(next) { config = { ...config, ...next }; }
    };
    controllers.set(key, controller); controller.refresh();
    if (!data.cities.length) init().catch(() => { status.textContent = 'Destination suggestions are unavailable. You can still enter any country and city.'; });
    return controller;
  }
  let stopsObserver;
  function setupStops() {
    if (typeof document === 'undefined') return;
    let list = document.getElementById('destination-city-stop-options');
    if (!list) { list = document.createElement('datalist'); list.id = 'destination-city-stop-options'; document.body.append(list); }
    if (list.children.length !== data.cities.length) list.innerHTML = data.cities.map(city => `<option value="${escape(city.name)}" label="${escape(city.country + ' · ' + terms(city.aliases).join(' · '))}"></option>`).join('');
    document.querySelectorAll('.leg-city').forEach(input => { input.setAttribute('list', list.id); input.placeholder = 'Choose or type a city'; input.autocomplete = 'off'; });
    if (!stopsObserver && typeof MutationObserver !== 'undefined') {
      stopsObserver = new MutationObserver(() => setupStops());
      ['createLegs', 'editLegs'].forEach(id => { const element = document.getElementById(id); if (element) stopsObserver.observe(element, { childList: true, subtree: true }); });
    }
  }
  async function render(container, options = {}) {
    if (typeof container === 'string') container = document.querySelector(container);
    if (!container) return;
    container.innerHTML = '<div class="atlas-loading" role="status">Opening your world of possibilities…</div>';
    try { await init(); } catch (error) {
      container.innerHTML = '<div class="atlas-empty"><h3>The atlas could not be loaded.</h3><p>You can still create a trip with any custom country or city.</p><button type="button" class="btn">Try again</button></div>';
      container.querySelector('button').onclick = () => render(container, options); return;
    }
    let activeRegion = '', query = '';
    const regions = [...new Set(data.cities.map(city => city.region).filter(Boolean))];
    const landmarkCount = data.cities.reduce((sum, city) => sum + (city.attractions || []).length, 0);
    const featured = getCity('kyoto') || getCity('tokyo') || data.cities[0];
    container.classList.add('destination-atlas');
    container.innerHTML = `<div class="atlas-intro"><div><div class="eyebrow">A LITTLE INSPIRATION. A BIG ADVENTURE.</div><h2>The world is calling.</h2><p>Find a place that moves you. Turn it into a trip.</p></div><div class="atlas-counts"><span><strong>${data.countries.length}</strong> countries</span><span><strong>${data.cities.length}</strong> cities</span><span><strong>${landmarkCount}</strong> landmarks</span></div></div>${featured ? `<section class="atlas-feature">${photoMarkup(featured.photo, featured.name, '', true)}<div class="atlas-feature-copy"><span class="atlas-feature-label">THE NEXT CHAPTER COULD BE HERE</span><h3>${escape(featured.name)} awaits.</h3><p>${escape(featured.description)}</p><button type="button" class="atlas-light-button" data-feature-plan>Let's go to ${escape(featured.name)} <span>↗</span></button></div><div class="atlas-feature-credit">${creditMarkup(featured.photo)}</div></section>` : ''}<div class="atlas-toolbar"><label class="atlas-search"><span aria-hidden="true">⌕</span><input type="search" placeholder="Search a city, country or landmark / 搜索目的地" aria-label="Search destinations"></label><div class="atlas-regions" role="group" aria-label="Filter destinations by region"><button type="button" class="destination-chip active" aria-pressed="true" data-region="">Everywhere</button>${regions.map(region => `<button type="button" class="destination-chip" aria-pressed="false" data-region="${escape(region)}">${escape(region)}</button>`).join('')}</div></div><div class="atlas-detail-slot"></div><div class="atlas-results-heading"><h3>Your next great story</h3><span class="atlas-result-count" role="status"></span></div><div class="atlas-grid"></div><p class="atlas-library-note">Real places, real photographs. Every image links to its source. Travel notes are inspiration; check current access, opening times and entry requirements before you go.</p>`;
    const grid = container.querySelector('.atlas-grid'), detail = container.querySelector('.atlas-detail-slot');
    const count = container.querySelector('.atlas-result-count');
    const plan = city => options.onPlan?.(city);
    if (featured) container.querySelector('[data-feature-plan]').onclick = () => plan(featured);
    function showCity(city) {
      if (options.onExplore) { options.onExplore(city); return; }
      detail.innerHTML = `<section class="atlas-city-detail"><button type="button" class="atlas-detail-close" aria-label="Close destination details">×</button><div class="atlas-detail-heading"><div><span class="destination-kicker">${flag(city.countryCode)} ${escape(city.country)} · ${escape(city.region)}</span><h3>A little more ${escape(city.name)}.</h3><p>${escape(city.description)}</p></div><button type="button" class="btn primary" data-detail-plan>Plan a trip here ↗</button></div><div class="atlas-landmarks">${(city.attractions || []).map(attraction => `<article class="atlas-landmark">${photoMarkup(attraction.photo, attraction.name)}<div><span class="destination-kicker">${escape(attraction.category || 'EXPLORE')}</span><h4>${escape(attraction.name)}</h4><p>${escape(attraction.description)}</p><small>${escape(attraction.duration || 'Take your time')}</small>${creditMarkup(attraction.photo)}</div></article>`).join('')}</div><p class="atlas-detail-note">Create your trip to add these places straight to your itinerary and calendar.</p></section>`;
      detail.querySelector('.atlas-detail-close').onclick = () => { detail.innerHTML = ''; grid.querySelector(`[data-explore="${CSS.escape(city.id)}"]`)?.focus(); };
      detail.querySelector('[data-detail-plan]').onclick = () => plan(city);
      handleImages(detail); detail.scrollIntoView({ behavior: 'smooth', block: 'start' });
    }
    function draw() {
      const cities = searchCities(query, '', activeRegion);
      count.textContent = `${cities.length} ${cities.length === 1 ? 'destination' : 'destinations'} to discover`;
      grid.innerHTML = cities.length ? cities.map(city => `<article class="atlas-city-card"><button type="button" class="atlas-card-image" data-explore="${escape(city.id)}" aria-label="Explore ${escape(city.name)} and its landmarks">${photoMarkup(city.photo, city.name)}<span class="atlas-region-badge">${escape(city.region)}</span><span class="atlas-image-arrow" aria-hidden="true">↗</span></button><div class="atlas-card-body"><div class="atlas-card-location"><span>${flag(city.countryCode)} ${escape(city.country)}</span><small>${(city.attractions || []).length} highlights</small></div><h3>${escape(city.name)}</h3><p>${escape(city.description)}</p><div class="atlas-card-actions"><button type="button" class="atlas-explore-button" data-explore="${escape(city.id)}">Explore places <span>→</span></button><button type="button" class="atlas-plan-button" data-plan="${escape(city.id)}" aria-label="Plan a trip to ${escape(city.name)}">Plan trip +</button></div>${creditMarkup(city.photo)}</div></article>`).join('') : `<div class="atlas-empty"><span>◎</span><h3>Go beyond the atlas.</h3><p>No matches yet. Try another spelling, or create a trip with your own destination.</p><button type="button" class="btn" data-clear-search>Clear filters</button></div>`;
      grid.querySelectorAll('[data-explore]').forEach(button => button.onclick = () => showCity(getCity(button.dataset.explore)));
      grid.querySelectorAll('[data-plan]').forEach(button => button.onclick = () => plan(getCity(button.dataset.plan)));
      grid.querySelector('[data-clear-search]')?.addEventListener('click', () => { query = ''; activeRegion = ''; container.querySelector('input[type="search"]').value = ''; updateRegions(); draw(); });
      handleImages(grid);
    }
    function updateRegions() {
      container.querySelectorAll('[data-region]').forEach(button => { const active = button.dataset.region === activeRegion; button.classList.toggle('active', active); button.setAttribute('aria-pressed', String(active)); });
    }
    container.querySelector('input[type="search"]').addEventListener('input', event => { query = event.target.value; detail.innerHTML = ''; draw(); });
    container.querySelectorAll('[data-region]').forEach(button => button.onclick = () => { activeRegion = button.dataset.region; detail.innerHTML = ''; updateRegions(); draw(); });
    draw(); handleImages(container);
    return { showCity, refresh: draw };
  }
  const api = { init, setupCreate: options => setupPicker('country', 'dest', options), setupEdit: options => setupPicker('editCountry', 'editDest', options), setupStops, render, getData: () => data, getCity, findCity, getCover, searchCities, searchCountries };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  global.Destinations = api;
})(typeof window !== 'undefined' ? window : globalThis);
