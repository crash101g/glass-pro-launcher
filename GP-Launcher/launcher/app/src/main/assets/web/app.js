'use strict';
// Glass Pro Launcher · Advanced Settings (served by the TV itself; see WebApi.java)

(() => {
  const $ = (sel, el = document) => el.querySelector(sel);
  const el = (tag, attrs = {}, ...kids) => {
    const e = document.createElement(tag);
    for (const [k, v] of Object.entries(attrs)) {
      if (v == null || v === false) continue;
      if (k === 'class') e.className = v;
      else if (k === 'text') e.textContent = v;
      else if (k.startsWith('on')) e.addEventListener(k.slice(2), v);
      else e.setAttribute(k, v === true ? '' : v);
    }
    for (const kid of kids.flat()) if (kid != null) e.append(kid);
    return e;
  };

  // ---------------------------------------------------------------- key and session

  let key = null;
  const hash = new URLSearchParams(location.hash.slice(1));
  if (hash.get('k')) {
    key = hash.get('k');
    try { sessionStorage.setItem('glassKey', key); } catch (_) {}
    history.replaceState(null, '', location.pathname); // the key doesn't stay in the address bar
  } else {
    try { key = sessionStorage.getItem('glassKey'); } catch (_) {}
  }
  let session = null;
  try { session = sessionStorage.getItem('glassSession'); } catch (_) {}
  if (!session) {
    const b = new Uint8Array(16);
    crypto.getRandomValues(b);
    session = Array.from(b, x => x.toString(16).padStart(2, '0')).join('');
    try { sessionStorage.setItem('glassSession', session); } catch (_) {}
  }

  // ---------------------------------------------------------------- text

  let dict = {}, en = {};
  const t = (id, vars = {}) => {
    let s = dict[id] || en[id] || id;
    for (const [k, v] of Object.entries(vars)) s = s.split('{' + k + '}').join(String(v));
    return s;
  };

  // ---------------------------------------------------------------- talking to the TV

  let fatal = false;
  class ApiError extends Error {
    constructor(status, code, data) { super(code); this.status = status; this.code = code; this.data = data; }
  }

  async function api(path, { method = 'GET', json, body, type } = {}) {
    const headers = { 'X-Glass-Key': key || '', 'X-Glass-Session': session };
    if (json !== undefined) { headers['Content-Type'] = 'application/json'; body = JSON.stringify(json); }
    else if (type) headers['Content-Type'] = type;
    let res;
    try {
      res = await fetch(path, { method, headers, body, cache: 'no-store' });
    } catch (e) {
      throw new ApiError(0, 'offline');
    }
    return handle(res.status, res.headers.get('Content-Type') || '', () => res.json(), () => res.blob());
  }

  async function handle(status, ctype, readJson, readBlob) {
    let data = null;
    if (ctype.includes('json')) { try { data = await readJson(); } catch (_) {} }
    else if (status === 200) return readBlob();
    if (status === 200) return data;
    const code = data && (data.error || data.verdict) || 'error';
    if (status === 401) stop('err_key');
    else if (status === 403) stop('err_locked');
    else if (status === 423) stop('err_busy');
    throw new ApiError(status, code, data);
  }

  /** Uploads with progress (fetch can't report it). onProgress gets 0–100. */
  function upload(path, file, type, onProgress) {
    return new Promise((resolve, reject) => {
      const x = new XMLHttpRequest();
      x.open('POST', path);
      x.setRequestHeader('X-Glass-Key', key || '');
      x.setRequestHeader('X-Glass-Session', session);
      x.setRequestHeader('Content-Type', type);
      x.upload.onprogress = e => { if (e.lengthComputable && onProgress) onProgress(Math.round(e.loaded * 100 / e.total)); };
      x.onerror = () => reject(new ApiError(0, 'offline'));
      x.onload = () => {
        const ctype = x.getResponseHeader('Content-Type') || '';
        handle(x.status, ctype, async () => JSON.parse(x.responseText), async () => null).then(resolve, reject);
      };
      x.send(file);
    });
  }

  function stop(messageId) {
    if (fatal) return;
    fatal = true;
    clearInterval(pinger);
    $('#tabs').replaceChildren();
    $('#main').replaceChildren(el('p', { class: 'status error', text: t(messageId) }));
  }

  function errorText(e) {
    if (!(e instanceof ApiError)) return t('err_generic');
    if (e.status === 0) return t('err_offline');
    if (e.status === 507 || e.code === 'save') return t('err_space'); // a failed save is almost always a full disk
    if (e.status === 413) return t('file_too_big_any');
    return t('err_generic');
  }

  let toastTimer;
  function toast(text, bad = false) {
    const box = $('#toast');
    box.textContent = text;
    box.classList.toggle('bad', bad);
    box.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => box.classList.remove('show'), bad ? 5000 : 2200);
  }

  // ---------------------------------------------------------------- state and layout

  let S = null;
  let tab = 'apps';
  /** A page opened from a tab (only 'github' so far), or null. It has its own history entry, so the phone's Back closes it. */
  let page = null;
  let pinger = null;
  let openApp = null;
  let filter = '';

  async function load() {
    S = await api('/api/state');
    if (S.lang && S.lang !== 'en') {
      dict = (await fetchJson('/i18n.json'))[S.lang] || {};
      document.documentElement.lang = S.lang;
    } else {
      dict = {};
    }
    render();
  }

  async function fetchJson(path) {
    const res = await fetch(path, { cache: 'no-store' });
    return res.json();
  }

  function tierName(tier) { return t('tier_' + tier); }

  function resName(w, h) {
    const s = Math.min(w, h);
    return s >= 2160 ? '4K' : s >= 1440 ? '1440p' : s >= 1080 ? '1080p' : s + 'p';
  }

  // A 4K TV whose system draws apps at 1080p (Fire TV does): name both, so "1080p" doesn't read as a wrong guess
  function screenName(d) {
    const ui = resName(d.uiWidth, d.uiHeight);
    if (!(d.panelHeight > d.uiHeight)) return ui;
    return t('res_scaled', { panel: resName(d.panelHeight, d.panelHeight), ui });
  }

  function render() {
    if (fatal) return;
    $('#subtitle').textContent = t('subtitle');
    document.title = 'Glass Pro Launcher · ' + t('subtitle');
    const d = S.device;
    $('#device').textContent = t('device_line', { tier: tierName(d.tier), res: screenName(d), sdk: d.sdk });
    const tabs = [['apps', 'tab_apps'], ['background', 'tab_background'], ['display', 'tab_display'], ['more', 'tab_more']];
    $('#tabs').replaceChildren(...tabs.map(([id, label]) => el('button', {
      role: 'tab', 'aria-selected': String(tab === id), text: t(label),
      onclick: () => { tab = id; if (page) closePage(); render(); scrollTo(0, 0); },
    })));
    const main = $('#main');
    main.replaceChildren();
    if (page === 'github') renderGitHubPage(main);
    else if (tab === 'apps') renderApps(main);
    else if (tab === 'background') renderBackground(main);
    else if (tab === 'display') renderDisplay(main);
    else renderMore(main);
  }

  function openPage(name) {
    page = name;
    history.pushState({ page: name }, '');
    render();
    scrollTo(0, 0);
  }

  /** Leaves the page's history entry too; the popstate that follows finds the page already closed. */
  function closePage() {
    page = null;
    if (history.state && history.state.page) history.back();
  }

  addEventListener('popstate', () => {
    if (!page) return;
    page = null;
    render();
    scrollTo(0, 0);
  });

  // ---------------------------------------------------------------- apps

  function thumbUrl(app) {
    return '/api/thumb?pkg=' + encodeURIComponent(app.pkg) + '&v=' + app.stamp + '&n=' + encodeURIComponent(app.label);
  }

  /** Thumbnails need the key header, so they are fetched and shown as blob URLs. */
  const thumbCache = new Map();
  function setThumb(img, app, tries = 2) {
    const url = thumbUrl(app);
    if (thumbCache.has(url)) { img.src = thumbCache.get(url); return; }
    api(url).then(blob => {
      const u = URL.createObjectURL(blob);
      thumbCache.set(url, u);
      img.src = u;
    }).catch(e => {
      // A busy TV (503) or a dropped connection gets a short second chance
      const busy = e instanceof ApiError && (e.status === 503 || e.status === 0);
      if (busy && tries > 0 && img.isConnected) setTimeout(() => setThumb(img, app, tries - 1), 800);
    });
  }

  // ---------------------------------------------------------------- reorder (as Move does on the TV)

  /** While reordering: the dock's packages and the ones below, in their new order, and the one picked up. */
  let reorder = null;
  let saving = Promise.resolve();

  function startReorder() {
    const of = place => S.apps.filter(a => a.place === place).map(a => a.pkg);
    reorder = { dock: of('dock'), grid: of('grid'), picked: null };
    render();
    scrollTo(0, 0);
  }

  /** Done: the new order goes to the TV now, once (moving apps around only changes this page). */
  async function endReorder() {
    if (reorder && reorder.dirty) await saveOrder();
    await saving;
    reorder = null;
    try { await load(); } catch (err) { toast(errorText(err), true); }
  }

  /** Cancel: nothing was sent, so the TV keeps its order; the page goes back to it. */
  function cancelReorder() {
    reorder = null;
    drag = null;
    render();
  }

  /**
   * Moves pkg as the TV's Move does: into a full dock it swaps out the dock's last app (to the
   * first place below); out of the dock, the dock gets one shorter. to: an index in dock + grid.
   */
  function placeApp(pkg, to, intoDock) {
    const r = reorder, max = S.settings.dockApps;
    const all = [...r.dock, ...r.grid];
    let n = r.dock.length;
    const from = all.indexOf(pkg);
    if (from < 0 || to < 0 || to >= all.length + (intoDock ? 1 : 0)) return;
    const fromDock = from < n;
    all.splice(from, 1);
    all.splice(Math.min(to, all.length), 0, pkg);
    if (!fromDock && intoDock && n < max) n++;
    else if (fromDock && !intoDock) n--;
    r.dock = all.slice(0, n);
    r.grid = all.slice(n);
    r.dirty = true; // sent with Done
  }


  function saveOrder() {
    if (!reorder) return saving;
    const { dock, grid } = reorder;
    reorder.dirty = false;
    saving = saving.then(() => api('/api/order', { method: 'POST', json: { dock, grid } }))
      .then(() => toast(t('saved')))
      .catch(async err => {
        if (err instanceof ApiError && err.status === 409) { // the apps changed on the TV meanwhile
          toast(t('order_changed'), true);
          try { await load(); } catch (_) {}
          if (reorder) startReorder();
        } else {
          toast(errorText(err), true);
        }
      });
    return saving;
  }

  /** Hold this long on an app before it can be dragged (the ≡ grip drags at once). */
  const HOLD_MS = 300, SLOP_PX = 8;
  let drag = null;
  // While dragging, the finger moves the app, not the page
  document.addEventListener('touchmove', e => { if (drag) e.preventDefault(); }, { passive: false });

  function renderReorder(main) {
    const r = reorder, max = S.settings.dockApps;
    const byPkg = new Map(S.apps.map(a => [a.pkg, a]));
    const list = el('div', { class: 'apps reorder' });
    const card = el('section', { class: 'card' },
      el('div', { class: 'card-head' },
        el('h2', { text: t('reorder_title') }),
        el('div', { class: 'row' },
          el('button', { class: 'btn', text: t('cancel'), onclick: cancelReorder }),
          el('button', { class: 'btn primary', text: t('done'), onclick: endReorder }))),
      el('p', { class: 'desc', text: t('reorder_hint') }),
      list);
    main.append(card);
    let below = null; // the "Below the dock" heading: what's above it is the dock
    let justDragged = false; // the click that follows a drop isn't a tap
    draw();

    function draw() {
      const all = [...r.dock, ...r.grid], n = r.dock.length;
      const rows = [];
      const header = (text, intoDock, at, cls) => el('div', {
        class: 'section-head' + cls + (r.picked ? ' target' : ''),
        onclick: () => { if (r.picked) { placeApp(r.picked, at, intoDock); r.picked = null; draw(); } },
      }, text);
      const belowHead = () => header(t('reorder_below'), false, r.picked && r.dock.includes(r.picked) ? n - 1 : n, ' below');
      rows.push(header(t('reorder_dock', { n, max }), true, 0, ''));
      if (!n) rows.push(el('p', { class: 'note', text: t('reorder_dock_empty') }));
      all.forEach((pkg, i) => {
        if (i === n) rows.push(belowHead());
        const app = byPkg.get(pkg);
        if (!app) return;
        const img = el('img', { alt: '', loading: 'lazy', draggable: 'false' });
        setThumb(img, app);
        const picked = r.picked === pkg;
        const row = el('div', {
          class: 'app' + (picked ? ' picked' : r.picked ? ' target' : ''), 'data-pkg': pkg,
          onclick: () => {
            if (justDragged) { justDragged = false; return; }
            if (!r.picked) r.picked = pkg;
            else if (picked) r.picked = null;
            else { placeApp(r.picked, i, i < n); r.picked = null; }
            draw();
          },
          oncontextmenu: e => e.preventDefault(), // a long press is a drag, not the phone's menu
        }, img,
          el('div', {}, el('div', { class: 'name', text: app.label }),
            el('div', { class: 'meta', text: picked ? t('reorder_picked') : i < n ? t('reorder_in_dock', { i: i + 1 }) : '' })),
          el('div', { class: 'grip', 'aria-hidden': 'true', text: '≡' }));
        holdToDrag(row, pkg);
        rows.push(row);
      });
      if (!r.grid.length) rows.push(belowHead());
      list.replaceChildren(...rows);
      below = list.querySelector('.section-head.below');
    }

    /** Hold an app (or press its grip) and it follows the finger; a gap shows where it will land. */
    function holdToDrag(row, pkg) {
      let timer = null, startX = 0, startY = 0, id = null;
      const cancel = () => { clearTimeout(timer); timer = null; };
      row.addEventListener('pointerdown', e => {
        if (drag || e.button > 0) return;
        id = e.pointerId; startX = e.clientX; startY = e.clientY;
        if (e.target.classList.contains('grip')) { e.preventDefault(); begin(e); return; }
        timer = setTimeout(() => { timer = null; begin(e); }, HOLD_MS);
      });
      row.addEventListener('pointermove', e => {
        if (e.pointerId !== id) return;
        if (timer && Math.hypot(e.clientX - startX, e.clientY - startY) > SLOP_PX) cancel(); // scrolling, not holding
        if (drag && drag.row === row) follow(e.clientY);
      });
      const up = e => {
        if (e.pointerId !== id) return;
        cancel();
        if (drag && drag.row === row) drop();
      };
      row.addEventListener('pointerup', up);
      row.addEventListener('pointercancel', up);

      function begin(e) {
        const box = row.getBoundingClientRect();
        const gap = el('div', { class: 'app gap' });
        gap.style.height = box.height + 'px';
        row.after(gap);
        row.classList.add('dragging');
        // Fixed, but the frosted card (backdrop-filter) is what it is fixed to: placed from the card's corner
        const c = cardCorner();
        Object.assign(row.style, { position: 'fixed', left: (box.left - c.left) + 'px', top: (box.top - c.top) + 'px', width: box.width + 'px' });
        drag = { row, pkg, gap, offset: startY - box.top, y: startY };
        r.picked = null;
        try { row.setPointerCapture(id); } catch (_) {}
        if (navigator.vibrate) navigator.vibrate(12);
        follow(startY);
        scroller();
      }
    }

    /** Where the card's padding box is on screen: the dragged app is placed from there. */
    function cardCorner() {
      const b = card.getBoundingClientRect();
      return { left: b.left + card.clientLeft, top: b.top + card.clientTop };
    }

    function follow(y) {
      drag.y = y;
      drag.row.style.top = (y - drag.offset - cardCorner().top) + 'px';
      // The gap goes before the first app (or the "Below the dock" heading) whose middle is under the finger
      let before = null;
      for (const c of list.children) {
        if (c === drag.row || c === drag.gap || !(c.dataset.pkg || c === below)) continue;
        const b = c.getBoundingClientRect();
        if (y < b.top + b.height / 2) { before = c; break; }
      }
      if (before) { if (drag.gap.nextSibling !== before) list.insertBefore(drag.gap, before); }
      else if (list.lastChild !== drag.gap) list.append(drag.gap);
    }

    /** Near the top or bottom of the screen the page scrolls along. */
    function scroller() {
      if (!drag) return;
      const edge = 70, y = drag.y;
      const by = y < edge ? -(edge - y) / 4 : y > innerHeight - edge ? (y - innerHeight + edge) / 4 : 0;
      if (by) { scrollBy(0, by); follow(y); }
      requestAnimationFrame(scroller);
    }

    function drop() {
      const { row, pkg, gap } = drag;
      drag = null;
      justDragged = true;
      setTimeout(() => { justDragged = false; }, 400);
      // Where the gap is: how many other apps come before it, and whether it's above the "Below the dock" heading
      let to = 0;
      for (const c of list.children) {
        if (c === gap) break;
        if (c.dataset.pkg && c !== row) to++;
      }
      const intoDock = !below || !!(gap.compareDocumentPosition(below) & Node.DOCUMENT_POSITION_FOLLOWING);
      const n = r.dock.length;
      // The end of a full dock: the app goes in as its last, and the one there moves down (as on the TV)
      if (intoDock && !r.dock.includes(pkg) && n >= max && to >= n) to = n - 1;
      placeApp(pkg, to, intoDock);
      draw();
    }
  }

  function renderApps(main) {
    if (reorder) { renderReorder(main); return; }
    const card = el('section', { class: 'card' },
      el('div', { class: 'card-head' },
        el('h2', { text: t('tab_apps') }),
        el('button', { class: 'btn', text: t('reorder'), onclick: startReorder })),
      el('p', { class: 'desc', text: t('apps_hint') }));
    const search = el('input', { type: 'search', class: 'search', placeholder: t('apps_search'), value: filter,
      oninput: e => { filter = e.target.value; drawList(); } });
    const list = el('div', { class: 'apps' });
    card.append(search, list);
    main.append(card);
    function drawList() {
      const q = filter.trim().toLowerCase();
      list.replaceChildren(...S.apps.filter(a => !q || a.label.toLowerCase().includes(q) || a.pkg.toLowerCase().includes(q))
        .map(app => {
          const img = el('img', { alt: '', loading: 'lazy' });
          setThumb(img, app);
          const meta = [app.renamed || app.customIcon ? t('app_customized') : null, app.hidden ? t('app_hidden') : null].filter(Boolean).join(' · ');
          const row = el('div', { class: 'app' + (app.hidden ? ' hidden' : ''), onclick: () => { openApp = app.pkg; render(); } },
            img, el('div', {}, el('div', { class: 'name', text: app.label }), el('div', { class: 'meta', text: meta })));
          return row;
        }));
    }
    drawList();
    if (openApp) {
      const app = S.apps.find(a => a.pkg === openApp);
      if (app) showAppEditor(app);
    }
  }

  function showAppEditor(app) {
    const modal = $('#modal');
    const preview = el('img', { class: 'preview', alt: '' });
    setThumb(preview, app);
    const name = el('input', { type: 'text', value: app.label, maxlength: S.limits.nameMax, autocomplete: 'off' });
    const close = () => { modal.hidden = true; modal.replaceChildren(); openApp = null; };
    const pick = el('input', { type: 'file', accept: 'image/*', class: 'hide-input',
      onchange: e => { const f = e.target.files[0]; e.target.value = ''; if (f) cropPicture(f, 'icon', app); } });
    const hidden = el('input', { type: 'checkbox', checked: app.hidden,
      onchange: async e => {
        try { await api('/api/hidden', { method: 'POST', json: { pkg: app.pkg, hidden: e.target.checked } }); toast(t('saved')); await load(); }
        catch (err) { toast(errorText(err), true); e.target.checked = !e.target.checked; }
      } });
    modal.replaceChildren(el('div', { class: 'card', style: 'margin:auto 0; max-height:100%; overflow:auto' },
      el('h2', { text: app.label }),
      el('div', { class: 'editor' }, preview),
      el('label', { class: 'field', text: t('app_rename') }), name,
      el('div', { class: 'row', style: 'margin-top:10px' },
        el('button', { class: 'btn primary', text: t('save'), onclick: async () => {
          try { await api('/api/name', { method: 'POST', json: { pkg: app.pkg, name: name.value } }); toast(t('saved')); close(); await load(); }
          catch (err) { toast(errorText(err), true); }
        } }),
        app.renamed ? el('button', { class: 'btn', text: t('app_reset_name'), onclick: async () => {
          try { await api('/api/name', { method: 'POST', json: { pkg: app.pkg, name: '' } }); toast(t('saved')); close(); await load(); }
          catch (err) { toast(errorText(err), true); }
        } }) : null),
      el('div', { class: 'row', style: 'margin-top:10px' },
        el('button', { class: 'btn', text: t('app_change_icon'), onclick: () => pick.click() }), pick,
        app.customIcon ? el('button', { class: 'btn', text: t('app_reset_icon'), onclick: async () => {
          try { await api('/api/icon/reset', { method: 'POST', json: { pkg: app.pkg } }); toast(t('saved')); close(); await load(); }
          catch (err) { toast(errorText(err), true); }
        } }) : null),
      el('label', { class: 'switch' }, el('span', { text: t('app_hide') }), hidden),
      el('div', { class: 'row', style: 'margin-top:14px' }, el('button', { class: 'btn', text: t('close'), onclick: close }))));
    modal.hidden = false;
  }

  // ---------------------------------------------------------------- cropping (on the phone, so the TV does no picture work)

  function loadImage(file) {
    return new Promise((resolve, reject) => {
      const url = URL.createObjectURL(file);
      const img = new Image();
      img.onload = () => { resolve(img); };
      img.onerror = () => { URL.revokeObjectURL(url); reject(new Error('picture')); };
      img.src = url;
    });
  }

  /** Shrinks a decoded photo once (very large phone photos would otherwise strain the browser). */
  function downscale(img, maxSide) {
    const w = img.naturalWidth, h = img.naturalHeight;
    const s = Math.min(1, maxSide / Math.max(w, h));
    const c = document.createElement('canvas');
    c.width = Math.max(1, Math.round(w * s));
    c.height = Math.max(1, Math.round(h * s));
    c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
    URL.revokeObjectURL(img.src);
    return c;
  }

  async function cropPicture(file, kind, app) {
    let img;
    try { img = downscale(await loadImage(file), 4096); }
    catch (_) { toast(t('picture_err'), true); return; }
    const modal = $('#modal');
    let shape = kind === 'wallpaper' ? 'wide' : (img.width >= img.height * 1.4 ? 'wide' : 'square');
    const canvas = el('canvas');
    const ctx = canvas.getContext('2d');
    let scale = 1, minScale = 1, ox = 0, oy = 0;
    const zoom = el('input', { type: 'range', min: '1', max: '4', step: '0.01', value: '1' });
    function frame() {
      const box = $('.cropwrap', modal).getBoundingClientRect();
      const ratio = shape === 'wide' ? 16 / 9 : 1;
      let w = Math.min(box.width, 900), h = w / ratio;
      if (h > box.height) { h = box.height; w = h * ratio; }
      const dpr = window.devicePixelRatio || 1;
      canvas.width = Math.round(w * dpr); canvas.height = Math.round(h * dpr);
      canvas.style.width = w + 'px'; canvas.style.height = h + 'px';
      minScale = Math.max(canvas.width / img.width, canvas.height / img.height);
      scale = minScale * Number(zoom.value);
      clamp();
      draw();
    }
    function clamp() {
      const w = img.width * scale, h = img.height * scale;
      ox = Math.min(0, Math.max(canvas.width - w, ox));
      oy = Math.min(0, Math.max(canvas.height - h, oy));
    }
    function draw() {
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      ctx.drawImage(img, ox, oy, img.width * scale, img.height * scale);
    }
    function center() {
      ox = (canvas.width - img.width * scale) / 2;
      oy = (canvas.height - img.height * scale) / 2;
    }
    zoom.oninput = () => {
      const cx = canvas.width / 2, cy = canvas.height / 2;
      const ns = minScale * Number(zoom.value);
      ox = cx - (cx - ox) * ns / scale; oy = cy - (cy - oy) * ns / scale;
      scale = ns; clamp(); draw();
    };
    const pointers = new Map();
    let pinchStart = null;
    canvas.addEventListener('pointerdown', e => { canvas.setPointerCapture(e.pointerId); pointers.set(e.pointerId, [e.clientX, e.clientY]); pinchStart = null; });
    canvas.addEventListener('pointermove', e => {
      if (!pointers.has(e.pointerId)) return;
      const dpr = canvas.width / canvas.getBoundingClientRect().width;
      const prev = pointers.get(e.pointerId);
      pointers.set(e.pointerId, [e.clientX, e.clientY]);
      if (pointers.size === 1) {
        ox += (e.clientX - prev[0]) * dpr; oy += (e.clientY - prev[1]) * dpr;
      } else if (pointers.size === 2) {
        const [a, b] = [...pointers.values()];
        const dist = Math.hypot(a[0] - b[0], a[1] - b[1]);
        if (!pinchStart) pinchStart = { dist, zoom: Number(zoom.value) };
        zoom.value = String(Math.min(4, Math.max(1, pinchStart.zoom * dist / pinchStart.dist)));
        zoom.oninput();
        return;
      }
      clamp(); draw();
    });
    const end = e => { pointers.delete(e.pointerId); pinchStart = null; };
    canvas.addEventListener('pointerup', end);
    canvas.addEventListener('pointercancel', end);
    const shapes = kind === 'icon' ? el('div', { class: 'seg' },
      ['wide', 'square'].map(s => el('button', { class: shape === s ? 'on' : '', text: t(s === 'wide' ? 'shape_banner' : 'shape_icon'),
        onclick: () => { shape = s; zoom.value = '1'; $('.seg', modal).querySelectorAll('button').forEach((b, i) => b.classList.toggle('on', ['wide', 'square'][i] === s)); frame(); center(); draw(); } }))) : null;
    const progress = el('div', { class: 'progress', hidden: true }, el('div'));
    const useBtn = el('button', { class: 'btn primary', text: t('use') });
    const close = () => { modal.hidden = true; modal.replaceChildren(); window.removeEventListener('resize', onResize); };
    const onResize = () => { frame(); };
    modal.replaceChildren(
      el('h2', { text: t('crop_title') }), el('p', { text: t('crop_hint') }), shapes || '',
      el('div', { class: 'cropwrap' }, canvas),
      el('div', { class: 'zoom' }, el('span', { text: t('crop_zoom') }), zoom),
      progress,
      el('div', { class: 'row', style: 'margin-top:10px' }, el('button', { class: 'btn', text: t('cancel'), onclick: close }), useBtn));
    modal.hidden = false;
    window.addEventListener('resize', onResize);
    requestAnimationFrame(() => { frame(); center(); draw(); });
    useBtn.onclick = async () => {
      // Output size: the TV's own screen for a background, tile size (2x) for a picture on a tile
      let ow, oh;
      if (kind === 'wallpaper') { ow = Math.min(3840, Math.max(1280, S.device.uiWidth)); oh = Math.round(ow * 9 / 16); }
      else if (shape === 'wide') { ow = 640; oh = 360; }
      else { ow = 256; oh = 256; }
      const out = document.createElement('canvas');
      out.width = ow; out.height = oh;
      const octx = out.getContext('2d');
      octx.imageSmoothingQuality = 'high';
      const k = ow / canvas.width;
      octx.drawImage(img, ox * k, oy * k, img.width * scale * k, img.height * scale * k);
      const type = kind === 'icon' && shape === 'square' ? 'image/png' : 'image/jpeg';
      const blob = await new Promise(r => out.toBlob(r, type, 0.9));
      if (!blob) { toast(t('picture_err'), true); return; }
      const max = kind === 'wallpaper' ? S.limits.pictureMax : S.limits.iconMax;
      if (blob.size > max) { toast(t('file_too_big', { mb: Math.floor(max / 1048576) }), true); return; }
      useBtn.disabled = true;
      progress.hidden = false;
      try {
        const path = kind === 'wallpaper' ? '/api/wallpaper' : '/api/icon?pkg=' + encodeURIComponent(app.pkg);
        await upload(path, blob, type, p => { progress.firstChild.style.width = p + '%'; });
        toast(t('saved'));
        close();
        openApp = null;
        await load();
      } catch (err) {
        useBtn.disabled = false;
        progress.hidden = true;
        toast(err.code === 'picture' ? t('picture_err') : errorText(err), true);
      }
    };
  }

  // ---------------------------------------------------------------- background

  let stillUrl = null, stillStamp = -1;
  /** Tips about the video just sent (lighter choices for this TV), shown until another background is set. */
  let videoHint = '', videoHintStamp = -1;

  function renderBackground(main) {
    const L = S.limits;
    const preview = el('div', { class: 'bgpreview' });
    const tagText = t(S.background === 'video' ? 'bg_video' : S.background === 'image' ? 'bg_image' : 'bg_default');
    if (S.background !== 'default') {
      const img = el('img', { alt: '' });
      if (stillUrl && stillStamp === S.backgroundStamp) img.src = stillUrl;
      else api('/api/background/still').then(b => { if (stillUrl) URL.revokeObjectURL(stillUrl); stillUrl = URL.createObjectURL(b); stillStamp = S.backgroundStamp; img.src = stillUrl; }).catch(() => {});
      preview.append(img);
    }
    preview.append(el('span', { class: 'tag', text: tagText }));
    const pickImage = el('input', { type: 'file', accept: 'image/*', class: 'hide-input',
      onchange: e => { const f = e.target.files[0]; e.target.value = ''; if (f) cropPicture(f, 'wallpaper'); } });
    const pickVideo = el('input', { type: 'file', accept: 'video/mp4,video/quicktime,video/*', class: 'hide-input',
      onchange: e => { const f = e.target.files[0]; e.target.value = ''; if (f) sendVideo(f); } });
    const progress = el('div', { class: 'progress', hidden: true }, el('div'));
    const status = el('p', { class: 'note' });
    main.append(el('section', { class: 'card' },
      el('h2', { text: t('bg_current') }), preview,
      el('div', { class: 'row' },
        el('button', { class: 'btn', text: t('bg_pick_image'), onclick: () => pickImage.click() }), pickImage,
        el('button', { class: 'btn', text: t('bg_pick_video'), onclick: () => pickVideo.click() }), pickVideo),
      S.background !== 'default' ? el('div', { class: 'row', style: 'margin-top:8px' },
        el('button', { class: 'btn danger', text: t('bg_reset'), onclick: async () => {
          try { await api('/api/background/reset', { method: 'POST', json: {} }); toast(t('saved')); await load(); }
          catch (err) { toast(errorText(err), true); }
        } })) : null,
      progress, status,
      videoHint && videoHintStamp === S.backgroundStamp ? el('p', { class: 'warn', text: videoHint }) : null,
      el('p', { class: 'note', text: t('bg_picture_rules') }),
      el('p', { class: 'note', text: t('bg_video_rules', { hevc: L.hevc ? t('hevc_or') : '', res: L.videoShort >= 2160 ? '4K' : '1080p',
        sec: L.videoSeconds, mb: Math.floor(L.videoMax / 1048576) }) })));

    async function sendVideo(file) {
      if (file.size > L.videoMax) { toast(t('file_too_big', { mb: Math.floor(L.videoMax / 1048576) }), true); return; }
      // Quick checks on the phone first (length and size), so a wrong video isn't uploaded for nothing
      const meta = await videoMeta(file);
      if (meta) {
        if (meta.duration > L.videoSeconds + 0.5) { toast(t('video_err_too_long', { sec: L.videoSeconds }), true); return; }
        const lng = Math.max(meta.w, meta.h), sht = Math.min(meta.w, meta.h);
        if (lng > L.videoLong || sht > L.videoShort) { toast(t('video_err_too_big', { res: L.videoShort >= 2160 ? '4K' : '1080p' }), true); return; }
      }
      progress.hidden = false;
      status.textContent = t('uploading', { p: 0 });
      try {
        const res = await upload('/api/video', file, file.type || 'video/mp4', p => {
          progress.firstChild.style.width = p + '%';
          status.textContent = p < 100 ? t('uploading', { p }) : t('checking_video');
        }) || {};
        toast(t('saved'));
        // Lighter choices for this TV: it still plays, these only say what would cost less
        const hints = [];
        if (Math.min(res.width || 0, res.height || 0) > 1080) hints.push(t('video_hint_4k'));
        if ((res.frameRate || 0) > 31) hints.push(t('video_hint_fps', { fps: Math.round(res.frameRate) }));
        videoHint = hints.join(' ');
        await load();
        videoHintStamp = S.backgroundStamp;
        if (videoHint) render();
      } catch (err) {
        progress.hidden = true;
        status.textContent = '';
        const d = err.data || {};
        const v = err.code;
        const msg = v === 'too_slow' ? t('video_err_too_slow', { fps: d.decodeFps, need: Math.round(d.frameRate) })
          : v === 'format' ? t('video_err_format', { hevc: L.hevc ? t('hevc_or') : '' })
          : v === 'too_big' ? t('video_err_too_big', { res: L.videoShort >= 2160 ? '4K' : '1080p' })
          : v === 'too_long' ? t('video_err_too_long', { sec: L.videoSeconds })
          : v === 'hdr' ? t('video_err_hdr') : v === 'no_decoder' ? t('video_err_no_decoder')
          : v === 'not_video' ? t('video_err_not_video') : errorText(err);
        toast(msg, true);
        status.textContent = msg;
      }
    }
  }

  function videoMeta(file) {
    return new Promise(resolve => {
      const v = document.createElement('video');
      const url = URL.createObjectURL(file);
      const done = r => { URL.revokeObjectURL(url); resolve(r); };
      v.preload = 'metadata';
      v.muted = true;
      v.onloadedmetadata = () => done({ duration: v.duration, w: v.videoWidth, h: v.videoHeight });
      v.onerror = () => done(null); // the TV decides
      setTimeout(() => done(null), 8000);
      v.src = url;
    });
  }

  // ---------------------------------------------------------------- display

  function choice(on, title, desc, onclick, disabled) {
    return el('div', { class: 'choice' + (on ? ' on' : '') + (disabled ? ' off' : ''), role: 'radio', 'aria-checked': String(on),
      onclick: disabled ? null : onclick }, el('i', { class: 'dot' }), el('div', {}, el('b', { text: title }), desc ? el('span', { text: desc }) : null));
  }

  /**
   * A few short choices side by side in one row (or a grid of `cols`), the picked one lit; only the picked
   * one's explanation shows under them, so the page stays short. items: { on, label, desc, onclick, disabled }.
   */
  function seg(items, cols) {
    const list = items.filter(Boolean);
    const picked = list.find(i => i.on);
    return el('div', { class: 'seg-wrap' },
      el('div', { class: 'seg', role: 'radiogroup', style: 'grid-template-columns: repeat(' + (cols || list.length) + ', minmax(0, 1fr))' },
        list.map(i => el('button', { class: 'seg-item' + (i.on ? ' on' : ''), role: 'radio', 'aria-checked': String(!!i.on),
          disabled: i.disabled ? '' : null, text: i.label, onclick: i.on || i.disabled ? null : i.onclick }))),
      picked && picked.desc ? el('p', { class: 'desc seg-desc', text: picked.desc }) : null);
  }

  /**
   * A wheel like the iPhone's alarm clock: flick through the values, the one in the middle band is picked.
   * The TV is told once the wheel comes to rest. A tap on a value turns the wheel to it. explain (optional):
   * a value's explanation, shown under the wheel for the value in the middle as it turns.
   */
  function wheel(values, current, label, onpick, explain) {
    const ROW = 40; // one value's row: the same height as .wheel-item (style.css), the values either side peeking in
    const items = values.map(v => el('div', { class: 'wheel-item', text: label(v) }));
    const box = el('div', { class: 'wheel', role: 'listbox', tabindex: '0' }, el('div', { class: 'wheel-pad' }), items, el('div', { class: 'wheel-pad' }));
    let idx = Math.max(0, values.indexOf(current)), settle = null;
    const note = explain ? el('p', { class: 'desc seg-desc' }) : null;
    const shade = () => { // the farther from the middle, the fainter and the more turned away
      const mid = box.scrollTop / ROW;
      items.forEach((it, i) => {
        const d = Math.min(2, Math.abs(i - mid));
        it.style.opacity = String(1 - d * 0.38);
        it.style.transform = 'perspective(300px) rotateX(' + ((i - mid) * -22) + 'deg) scale(' + (1 - d * 0.08) + ')';
        it.classList.toggle('on', d < 0.5);
      });
      if (note) note.textContent = explain(values[Math.max(0, Math.min(values.length - 1, Math.round(mid)))]) || '';
    };
    const rest = () => {
      const i = Math.max(0, Math.min(values.length - 1, Math.round(box.scrollTop / ROW)));
      if (i !== idx) { idx = i; onpick(values[i]); }
    };
    box.addEventListener('scroll', () => { shade(); clearTimeout(settle); settle = setTimeout(rest, 180); }, { passive: true });
    items.forEach((it, i) => it.addEventListener('click', () => box.scrollTo({ top: i * ROW, behavior: 'smooth' })));
    box.addEventListener('keydown', e => {
      const d = e.key === 'ArrowUp' ? -1 : e.key === 'ArrowDown' ? 1 : 0;
      if (!d) return;
      e.preventDefault();
      box.scrollTo({ top: Math.max(0, Math.min(values.length - 1, idx + d)) * ROW, behavior: 'smooth' });
    });
    requestAnimationFrame(() => { box.scrollTop = idx * ROW; shade(); });
    return el('div', {}, el('div', { class: 'wheel-wrap' }, box), note);
  }

  async function setSetting(json) {
    try { await api('/api/settings', { method: 'POST', json }); toast(t('saved')); await load(); }
    catch (err) { toast(errorText(err), true); }
  }

  /**
   * A size, 60% to 100% in steps of 5 (the dock, the clock). The number follows the finger; the TV is
   * only told once the finger lets go, so dragging doesn't send (and redraw the TV for) every step.
   */
  function sizeSlider(key, size, desc, disabled) {
    const label = n => n + '%' + (n === 100 ? ' · ' + t('dock_size_full') : '');
    const value = el('b', { class: 'value', text: label(size) });
    const range = el('input', { type: 'range', min: '60', max: '100', step: '5', value: String(size),
      disabled: disabled ? '' : null,
      'aria-label': t('dock_size'),
      oninput: e => { value.textContent = label(+e.target.value); },
      onchange: e => { const n = +e.target.value; if (n !== size) setSetting({ [key]: n }); } });
    return el('div', { class: 'slider' + (disabled ? ' off' : '') }, el('div', { class: 'slider-row' }, range, value),
      desc ? el('p', { class: 'desc', text: t(desc) }) : null);
  }

  function renderDisplay(main) {
    const s = S.settings, d = S.device;
    const custom = S.background !== 'default';
    // Before Android 12 frosted glass can't follow a video: the TV shows clear glass, and frost can't be picked
    const frostBarred = S.background === 'video' && d.frostVideo === false;
    const glass = frostBarred && s.glass === 'frost' ? 'clear' : s.glass;
    const secs = n => t('fade_n', { n });
    main.append(el('section', { class: 'card' },
      el('h2', { text: t('glass_title') }),
      seg([
        { on: glass === 'basic', label: t('glass_basic'), desc: t('glass_basic_desc'), onclick: () => setSetting({ glass: 'basic' }) },
        { on: glass === 'frost', label: t('glass_frost'), desc: t('glass_frost_desc'), onclick: () => setSetting({ glass: 'frost' }), disabled: frostBarred },
        { on: glass === 'clear', label: t('glass_clear'), desc: t('glass_clear_desc'), onclick: () => setSetting({ glass: 'clear' }) }]),
      !custom ? el('p', { class: 'note', text: t('glass_frost_need_bg') }) : null,
      frostBarred ? el('p', { class: 'note', text: t('glass_frost_video_old') }) : null,
      custom && !frostBarred && S.background === 'video' && glass === 'frost' && !d.liveFrost ? el('p', { class: 'note', text: t('glass_frost_still') }) : null));

    main.append(el('section', { class: 'card' },
      el('h2', { text: t('dock_title') }),
      el('h3', { text: t('dock_size') }),
      sizeSlider('dockSize', s.dockSize || 100, 'dock_size_desc'),
      el('h3', { text: t('dock_apps') }),
      seg([4, 5, 6].map(n => ({ on: (s.dockApps || 4) === n, label: String(n), onclick: () => setSetting({ dockApps: n }) }))),
      el('h3', { text: t('dock_hide') }),
      seg([
        { on: s.dockHide !== 'idle', label: t('dock_hide_off'), onclick: () => setSetting({ dockHide: 'off' }) },
        { on: s.dockHide === 'idle', label: t('dock_hide_idle'), desc: t('dock_hide_idle_desc'), onclick: () => setSetting({ dockHide: 'idle' }) }]),
      // with the fade on: how soon, and whether the clock and date go too
      s.dockHide === 'idle' ? el('h3', { text: t('fade_after') }) : null,
      s.dockHide === 'idle' ? wheel([5, 10, 20, 30, 60], s.fadeSeconds || 10, secs, n => setSetting({ fadeSeconds: n })) : null,
      // compact: the same choice is about the time pill, there being no big clock
      s.dockHide === 'idle' ? el('h3', { text: t(s.compact ? 'fade_pill' : 'fade_clock') }) : null,
      s.dockHide === 'idle' ? seg([
        { on: !s.fadeClock, label: t('fade_clock_stay'), onclick: () => setSetting({ fadeClock: 'off' }) },
        { on: !!s.fadeClock, label: t('fade_clock_fade'), onclick: () => setSetting({ fadeClock: 'on' }) }]) : null,
      // the glow is the dock's: coloured light behind it
      el('h3', { text: t('glow_title') }), el('p', { class: 'desc', text: t('glow_desc') }),
      seg([
        { on: s.glow === 'auto', label: t('glow_auto'), desc: t('glow_auto_desc'), onclick: () => setSetting({ glow: 'auto' }) },
        { on: s.glow === 'on', label: t('glow_on'), onclick: () => setSetting({ glow: 'on' }) },
        { on: s.glow === 'off', label: t('glow_off'), onclick: () => setSetting({ glow: 'off' }) }])));

    const left = s.pillSide === 'left', lineUp = s.alignDock !== false;
    const place = (align, side) => () => setSetting({ alignDock: align ? 'on' : 'off', pillSide: side });
    main.append(el('section', { class: 'card' },
      el('h2', { text: t('clock_title') }),
      el('h3', { text: t('clock_style') }),
      seg([
        { on: !s.compact, label: t('clock_standard'), desc: t('clock_standard_desc'), onclick: () => setSetting({ compact: 'off' }) },
        { on: !!s.compact, label: t('clock_compact'), desc: t('clock_compact_desc'), onclick: () => setSetting({ compact: 'on' }) }]),
      // compact: how soon the buttons fold back into the time pill (the same steps as the idle fade)
      s.compact ? el('h3', { text: t('fold_after') }) : null,
      s.compact ? wheel([5, 10, 20, 30, 60], s.foldSeconds || 10, secs, n => setSetting({ foldSeconds: n })) : null,
      // compact: the time pill and buttons line up with the dock's left or right edge (and go to that corner
      // when it fades), or stay near the top left or top right corner
      s.compact ? el('h3', { text: t('pill_place') }) : null,
      s.compact ? seg([
        { on: lineUp && left, label: t('pill_dock_left'), onclick: place(true, 'left') },
        { on: lineUp && !left, label: t('pill_dock_right'), onclick: place(true, 'right') },
        { on: !lineUp && left, label: t('pill_corner_left'), onclick: place(false, 'left') },
        { on: !lineUp && !left, label: t('pill_corner'), onclick: place(false, 'right') }], 2) : null,
      // the size is the big clock's: compact has none
      !s.compact ? el('h3', { text: t('dock_size') }) : null,
      !s.compact ? sizeSlider('clockSize', s.clockSize || 100, 'clock_size_desc') : null));



    const tiers = ['entry', 'mid', 'high'];
    const auto = d.measuredTier || d.specTier;
    main.append(el('section', { class: 'card' },
      el('h2', { text: t('tier_title') }), el('p', { class: 'desc', text: t('tier_explain') }),
      d.suggestion && s.tier === 'auto' ? el('div', { class: 'card', style: 'background:rgba(52,199,89,.12)' },
        el('p', { style: 'margin:0 0 10px', text: t('tier_suggest', { tier: tierName(d.suggestion) }) }),
        el('button', { class: 'btn primary', text: t('tier_accept'), onclick: async () => {
          try { await api('/api/tier/accept', { method: 'POST', json: {} }); toast(t('saved')); setTimeout(load, 600); }
          catch (err) { toast(errorText(err), true); }
        } })) : null,
      wheel(['auto', ...tiers], s.tier, x => x === 'auto' ? t('tier_auto', { tier: tierName(auto) }) : tierName(x),
        x => setSetting({ tier: x }), x => x === 'auto' ? null : t('tier_' + x + '_desc')),
      s.tier !== 'auto' && d.lastLate >= 10 ? el('p', { class: 'warn', text: t('tier_struggling', { p: d.lastLate }) })
        : s.tier !== 'auto' && tiers.indexOf(s.tier) > tiers.indexOf(auto) ? el('p', { class: 'warn', text: t('tier_manual_warn') }) : null,
      // The resolution the effects are drawn at: a choice only where the system draws at 1440p or more (power
      // saving draws them at 1080p); elsewhere there is nothing to pick, so it isn't shown
      s.qualityChoice ? el('h3', { text: t('quality_sub') }) : null,
      s.qualityChoice ? wheel(['native', 'saver'], s.quality === 'saver' ? 'saver' : 'native',
        q => q === 'saver' ? t('quality_saver') : t('quality_native', { res: resName(d.uiWidth, d.uiHeight) }),
        q => setSetting({ quality: q })) : null,
      s.qualityChoice ? el('p', { class: 'note', text: t('quality_warn') }) : null));
  }

  // ---------------------------------------------------------------- more

  async function setPref(json, reloadLater) {
    try {
      await api('/api/prefs', { method: 'POST', json });
      toast(t('saved'));
      setTimeout(load, reloadLater ? 700 : 300); // the TV applies it in its main process first
    } catch (err) { toast(errorText(err), true); }
  }

  /** Asks the TV to do something (it shows its own prompts there). */
  async function onTv(path, json = {}) {
    return api(path, { method: 'POST', json });
  }

  const sleep = ms => new Promise(r => setTimeout(r, ms));

  /**
   * The More tab: first what only the phone does well (ADB Shell, then putting apps on the TV and keeping
   * them up to date: Push APK, GitHub Subscriptions (a summary here, the list on its own page), and Glass Pro Launcher's own updates, whose daily switch the
   * subscriptions share), then what the TV's own Settings does just as easily (language, screensaver), then
   * where it comes from (GitHub), and last the backup, which is needed least often.
   */
  function renderMore(main) {
    const p = S.prefs;
    main.append(adbCard(p), pushCard(), githubCard(), updatesCard(p), languageCard(p), screensaverCard(p), aboutCard(p), backupCard());
  }

  /**
   * GitHub Subscriptions on the More tab: one line of how they stand, and the way into their own page,
   * so 30 subscriptions never make the More tab long.
   */
  function githubCard() {
    const line = el('p', { class: 'note', style: 'margin:0 0 10px', text: '…' });
    const card = el('section', { class: 'card' },
      el('h2', { text: t('gh_title') }), el('p', { class: 'desc', text: t('gh_desc') }), line,
      el('div', { class: 'row' }, el('button', { class: 'btn', text: t('gh_manage') + ' ›', onclick: () => openPage('github') })));
    api('/api/github').then(data => {
      const n = data.subs.length, u = data.subs.filter(s => s.update).length;
      line.className = u ? 'good' : 'note';
      line.textContent = !n ? t('gh_none')
        : u ? t('gh_summary_updates', { n, u })
        : data.subs.every(s => s.state === 'ok' && s.installed != null) ? t('gh_summary_latest', { n })
        : t('gh_summary', { n });
    }).catch(err => { line.className = 'warn'; line.textContent = errorText(err); });
    return card;
  }

  /**
   * The GitHub Subscriptions page: other apps on the TV that come from GitHub Releases, checked with
   * Glass Pro Launcher's own updates. One line per app (tap it for the file and Unsubscribe; an update
   * shows its Install button either way), then the form to subscribe to another. The TV keeps the
   * list (the home screen writes it); this page asks it to change and reads it back until the TV has
   * caught up.
   */
  function renderGitHubPage(main) {
    const body = el('div', {}, el('p', { class: 'note', text: '…' }));
    const tools = el('div', {});
    const addCard = el('section', { class: 'card' });
    const card = el('section', { class: 'card' },
      el('button', { class: 'back-link', text: '‹ ' + t('back'), onclick: () => { closePage(); render(); scrollTo(0, 0); } }),
      el('h2', { text: t('gh_title') }), el('p', { class: 'desc', text: t('gh_desc') }), tools, body);
    main.append(card, addCard);
    let data = null;
    const open = new Set(); // apps whose details are shown

    const fill = () => {
      tools.replaceChildren();
      if (!data.daily) tools.append(el('p', { class: 'warn', style: 'margin:0 0 10px', text: t('gh_off') }));
      if (data.subs.length) {
        const checkBtn = el('button', { class: 'btn', text: t('gh_check'), onclick: async () => {
          checkBtn.disabled = true; checkBtn.textContent = t('updates_checking');
          const before = data.triedAt;
          try {
            await onTv('/api/github/check');
            for (let i = 0; i < 20 && data.triedAt === before; i++) { await sleep(1500); await reload(false); }
            await sleep(1500); await reload(false); // the last app's answer lands just after
            const n = data.subs.filter(s => s.update).length;
            toast(n ? t('gh_updates_found', { n }) : data.subs.every(s => s.state === 'ok') ? t('gh_all_latest') : t('gh_checked'));
          } catch (err) { toast(errorText(err), true); }
          if (card.isConnected) fill();
        } });
        tools.append(el('div', { class: 'row', style: 'margin:0 0 14px' }, checkBtn));
      }
      body.replaceChildren(...data.subs.map(subRow));
      if (!data.subs.length) body.append(el('p', { class: 'note', style: 'margin:0', text: t('gh_none') }));
      const form = addForm();
      addCard.replaceChildren(...(form ? [form] : []));
      addCard.hidden = !form;
    };

    async function reload(redraw = true) {
      data = await api('/api/github');
      if (redraw && card.isConnected) fill();
    }

    /** Polls until the TV has handled the change (the app's entry looks as wanted). */
    async function until(done) {
      for (let i = 0; i < 40; i++) {
        await sleep(i < 4 ? 700 : 1500);
        await reload(false);
        if (done()) break;
      }
      if (card.isConnected) fill();
    }

    const stateText = s => {
      if (s.state === 'verifying') return [t('gh_state_verifying'), 'note'];
      if (s.state === 'ok') {
        if (s.installed == null) return [t('gh_state_gone'), 'warn'];
        if (s.update) return [t('gh_state_update', { v: s.version || s.tag, now: s.installed }), 'good'];
        return [t('gh_state_latest', { v: s.installed }) + (s.verified ? '' : ' · ' + t('gh_state_unverified')), 'note'];
      }
      const why = 'gh_state_' + s.state;
      return [t(why) === why ? t('gh_state_failed') : t(why), 'warn'];
    };

    const thumb = s => { const img = el('img', { alt: '' }); setThumb(img, { pkg: s.pkg, label: s.label, stamp: 0 }); return img; };

    function subRow(s) {
      const [text, cls] = stateText(s);
      const shown = open.has(s.pkg);
      const row = el('div', { class: 'gh-app' + (shown ? ' open' : '') },
        el('button', { class: 'gh-head', 'aria-expanded': String(shown),
          onclick: () => { if (open.has(s.pkg)) open.delete(s.pkg); else open.add(s.pkg); fill(); } },
          thumb(s),
          el('div', {}, el('div', { class: 'name', text: s.label }), el('div', { class: cls + ' state', text })),
          el('span', { class: 'chev', 'aria-hidden': 'true', text: '›' })));
      if (s.update) row.append(el('div', { class: 'row', style: 'margin-top:8px' },
        el('button', { class: 'btn primary', text: t('gh_install', { v: s.version || s.tag }), onclick: async () => {
          try { await onTv('/api/github/install', { pkg: s.pkg }); toast(t('updates_installing')); }
          catch (err) { toast(err.code === 'none' ? t('gh_all_latest') : errorText(err), true); }
        } })));
      if (!shown) return row;
      const more = el('div', { class: 'gh-more' },
        el('a', { class: 'meta', href: 'https://github.com/' + s.repo + '/releases', target: '_blank', rel: 'noopener', text: s.repo }));
      if (s.state !== 'verifying') {
        const ch = el('select', { 'aria-label': t('gh_channel'), onchange: async e => {
          const channel = e.target.value;
          try { await onTv('/api/github/channel', { pkg: s.pkg, channel }); toast(t('gh_checking_file'));
            await until(() => { const x = data.subs.find(y => y.pkg === s.pkg); return !x || x.state !== 'verifying'; }); }
          catch (err) { toast(errorText(err), true); }
        } }, [['stable', t('gh_channel_stable')], ['beta', t('gh_channel_beta')]].map(([v, text]) =>
          el('option', { value: v, selected: (v === 'beta') === !!s.beta, text })));
        more.append(el('label', { class: 'field', text: t('gh_channel') + (s.channelChosen ? '' : ' · ' + t('gh_file_auto')) }), ch);
      }
      if (s.assets.length > 1 && s.state !== 'verifying') {
        const sel = el('select', { 'aria-label': t('gh_file'), onchange: async e => {
          const asset = e.target.value;
          try { await onTv('/api/github/asset', { pkg: s.pkg, asset }); toast(t('gh_checking_file'));
            await until(() => { const x = data.subs.find(y => y.pkg === s.pkg); return !x || x.state !== 'verifying' && x.asset === asset; }); }
          catch (err) { toast(errorText(err), true); }
        } }, s.assets.map(a => el('option', { value: a, selected: a === s.asset, text: a })));
        more.append(el('label', { class: 'field', text: t('gh_file') + (s.chosen ? '' : ' · ' + t('gh_file_auto')) }), sel);
      } else if (s.asset) {
        more.append(el('p', { class: 'note', style: 'margin:4px 0 0', text: t('gh_file') + ': ' + s.asset }));
      }
      more.append(el('div', { class: 'row', style: 'margin-top:8px' },
        el('button', { class: 'btn danger', text: t('gh_remove'), onclick: async () => {
          if (!confirm(t('gh_remove_confirm', { app: s.label }))) return;
          try { await onTv('/api/github/unfollow', { pkg: s.pkg }); open.delete(s.pkg); await until(() => !data.subs.some(y => y.pkg === s.pkg)); }
          catch (err) { toast(errorText(err), true); }
        } })));
      row.append(more);
      return row;
    }

    function addForm() {
      if (data.subs.length >= data.max) return el('p', { class: 'note', style: 'margin:0', text: t('gh_full', { n: data.max }) });
      if (!data.apps.length) return data.subs.length ? null : el('p', { class: 'note', style: 'margin:0', text: t('gh_no_apps') }); // all subscribed already
      const repo = el('input', { type: 'text', class: 'mono', autocapitalize: 'off', autocomplete: 'off', spellcheck: 'false',
        placeholder: 'owner/repo', 'aria-label': t('gh_repo') });
      const app = el('select', { 'aria-label': t('gh_app') },
        data.apps.map(a => el('option', { value: a.pkg, text: a.label })));
      const add = el('button', { class: 'btn primary', text: t('gh_follow'), onclick: async () => {
        const pkg = app.value, r = repo.value.trim();
        if (!r) { repo.focus(); return; }
        add.disabled = true;
        try {
          await onTv('/api/github/follow', { pkg, repo: r });
          toast(t('gh_checking_file'));
          await until(() => { const x = data.subs.find(y => y.pkg === pkg); return x && x.state !== 'verifying'; });
        } catch (err) {
          toast(err.code === 'repo' ? t('gh_bad_repo') : err.code === 'full' ? t('gh_full', { n: data.max }) : errorText(err), true);
          add.disabled = false;
        }
      } });
      return el('div', {},
        el('h2', { text: t('gh_add') }),
        el('label', { class: 'field', text: t('gh_app') }), app,
        el('label', { class: 'field', text: t('gh_repo') }), repo,
        el('p', { class: 'note', style: 'margin:6px 0 10px', text: t('gh_repo_hint') }),
        el('div', { class: 'row' }, add));
    }

    reload().catch(err => { body.replaceChildren(el('p', { class: 'warn', text: errorText(err) })); });
  }

  function languageCard(p) {
    const lang = el('select', { 'aria-label': t('pref_language'), onchange: e => setPref({ language: e.target.value }, true) },
      p.languages.map(([tag, name]) => el('option', { value: tag, selected: tag === p.language, text: name })));
    return el('section', { class: 'card' }, el('h2', { text: t('pref_language') }), el('p', { class: 'desc', text: t('lang_desc') }), lang);
  }

  function screensaverCard(p) {
    const saver = el('select', { 'aria-label': t('pref_screensaver'), onchange: e => setPref({ screensaver: Number(e.target.value) }) },
      p.screensaverChoices.map(m => el('option', { value: String(m), selected: m === p.screensaver,
        text: m === 0 ? t('screensaver_off') : t('screensaver_after', { n: m }) })));
    return el('section', { class: 'card' },
      el('h2', { text: t('pref_screensaver') }), el('p', { class: 'desc', text: t('screensaver_desc') }),
      saver,
      el('div', { class: 'row', style: 'margin-top:10px' },
        el('button', { class: 'btn', text: '▶ ' + t('screensaver_preview'), onclick: async () => {
          try { await onTv('/api/screensaver/preview'); toast(t('sent_tv')); } catch (err) { toast(errorText(err), true); }
        } })));
  }

  function updatesCard(p) {
    const u = p.updates;
    const checkBtn = el('button', { class: 'btn', text: t('updates_check'), onclick: async () => {
      const before = { checked: u.checkedAt, tried: u.triedAt };
      checkBtn.disabled = true;
      checkBtn.textContent = t('updates_checking');
      try {
        await onTv('/api/updates/check');
        // The TV asks GitHub in the background: wait for its answer (it shows it on the TV too)
        for (let i = 0; i < 8; i++) {
          await sleep(1500);
          await load();
          const now = S.prefs.updates;
          if (now.checkedAt !== before.checked) { toast(now.available ? t('updates_available', { v: now.available }) : t('updates_latest')); return; }
          if (now.triedAt !== before.tried && i >= 2) { toast(t('updates_failed'), true); return; }
        }
        toast(t('updates_failed'), true);
      } catch (err) { toast(errorText(err), true); render(); }
    } });
    return el('section', { class: 'card' },
      el('h2', { text: t('updates_title') }), el('p', { class: 'desc', text: t('updates_desc', { v: S.version }) }),
      u.available ? el('div', { class: 'card highlight' },
        el('b', { text: t('updates_available', { v: u.available }) }),
        u.notes ? el('p', { class: 'note', style: 'margin:4px 0 10px', text: u.notes }) : null,
        el('button', { class: 'btn primary', text: t('updates_install'), onclick: async () => {
          if (!confirm(t('updates_install_confirm'))) return;
          try { await onTv('/api/updates/install'); toast(t('updates_installing')); }
          catch (err) { toast(err.code === 'none' ? t('updates_latest') : errorText(err), true); }
        } })) : null,
      el('div', { class: 'choices' },
        choice(u.daily, t('updates_daily'), null, () => setPref({ updates: 'daily' })),
        choice(!u.daily, t('updates_manual'), null, () => setPref({ updates: 'off' }))),
      // the TV's "What's new" panel after an update; its "Don't show again" switches this off
      el('label', { class: 'switch' }, el('span', { text: t('updates_whats_new') }),
        el('input', { type: 'checkbox', checked: u.whatsNew !== false, onchange: e => setPref({ whatsNew: e.target.checked }) })),
      el('div', { class: 'row', style: 'margin-top:12px' }, checkBtn));
  }

  /**
   * Push APK: the install in progress, kept when the page redraws. The TV streams the upload
   * straight into Android's installer and shows its own "install?" screen; this page only watches.
   * While it watches the TV keeps the install open; when the page closes the TV gives it up.
   */
  const push = { id: null, name: '', pct: 0, state: null, reason: null, label: null, version: null, paint: () => {} };
  const pushActive = () => push.state === 'upload' || push.state === 'waiting' || push.state === 'confirm';

  addEventListener('pagehide', () => {
    if (!push.id || !pushActive()) return;
    fetch('/api/apk/cancel', { method: 'POST', keepalive: true, body: JSON.stringify({ id: push.id }),
      headers: { 'X-Glass-Key': key || '', 'X-Glass-Session': session, 'Content-Type': 'application/json' } }).catch(() => {});
  });

  function pushCard() {
    // No accept filter: mobile file pickers (especially iOS Files and Android DocumentsUI) often grey out .apk/.apks/.xapk.
    // send() and ApkPush validate the extension and ZIP header.
    const pick = el('input', { type: 'file', class: 'hide-input',
      onchange: e => { const f = e.target.files[0]; e.target.value = ''; if (f) send(f); } });
    const pickBtn = el('button', { class: 'btn primary', text: t('push_pick'), onclick: () => pick.click() });
    const cancelBtn = el('button', { class: 'btn', text: t('push_cancel'), onclick: async () => {
      const id = push.id;
      push.state = 'failed'; push.reason = 'cancelled'; push.paint();
      try { await api('/api/apk/cancel', { method: 'POST', json: { id } }); } catch (_) {}
    } });
    const progress = el('div', { class: 'progress' }, el('div'));
    const status = el('p', { class: 'note' });
    const card = el('section', { class: 'card' },
      el('h2', { text: t('push_title') }), el('p', { class: 'desc', text: t('push_desc') }),
      el('div', { class: 'row' }, pickBtn, cancelBtn, pick), progress, status);

    const draw = () => {
      const active = pushActive();
      pickBtn.disabled = active;
      cancelBtn.hidden = !(push.state === 'waiting' || push.state === 'confirm');
      progress.hidden = !active;
      const busy = push.state === 'waiting' || push.state === 'confirm';
      progress.classList.toggle('busy', busy);
      progress.firstChild.style.width = busy ? '' : push.pct + '%';
      status.hidden = !push.state;
      status.className = push.state === 'installed' ? 'good' : push.state === 'failed' ? 'warn' : 'note';
      status.style.marginTop = '12px';
      const name = push.name;
      if (push.state === 'upload') status.textContent = t('push_uploading', { name, pct: push.pct });
      else if (push.state === 'waiting') status.textContent = t('push_waiting');
      else if (push.state === 'confirm') status.textContent = t('push_confirm', { name });
      else if (push.state === 'installed') {
        status.textContent = '✓ ' + t('push_installed', { app: push.label || name }) + (push.version ? ' · ' + push.version : '');
      } else if (push.state === 'failed') {
        const why = 'push_failed_' + push.reason;
        status.textContent = (t(why) === why ? t('push_failed') : t(why))
          + (push.reason === 'busy' || push.reason === 'offline' ? '' : ' ' + t('push_nothing_left'));
      }
    };
    // Redraws this card, or the whole tab if the page was redrawn since (an upload outlives its card)
    push.paint = () => { if (card.isConnected) draw(); else if (tab === 'more' && !fatal) render(); };
    draw();
    return card;
  }

  async function send(f) {
    if (pushActive()) return;
    if (f.size > S.limits.apkMax) { toast(t('file_too_big', { mb: Math.floor(S.limits.apkMax / 1048576) }), true); return; }
    const bundle = /\.(apks|xapk)$/i.test(f.name);
    if (!bundle && !/\.apk$/i.test(f.name)) { toast(t('push_failed_apk'), true); return; }
    Object.assign(push, { id: null, name: f.name, pct: 0, state: 'upload', reason: null, label: null, version: null });
    push.paint();
    try {
      const r = await upload('/api/apk' + (bundle ? '?kind=bundle' : ''), f, 'application/vnd.android.package-archive',
        p => { push.pct = p; push.paint(); });
      push.id = r.id;
      if (pushActive()) { push.state = 'waiting'; push.paint(); }
      // Asking every second is also how the TV knows this page is still open
      for (let offline = 0; pushActive() && offline < 150;) {
        await sleep(1000);
        let s;
        try { s = await api('/api/apk/status?id=' + encodeURIComponent(push.id)); offline = 0; }
        catch (err) { if (err.status === 0) { offline++; continue; } throw err; }
        if (!pushActive()) break; // cancelled here meanwhile
        if (s.state === 'gone') Object.assign(push, { state: 'failed', reason: 'gone' });
        else Object.assign(push, { state: s.state, reason: s.reason || null, label: s.label || null, version: s.version || null });
        push.paint();
      }
      if (pushActive()) Object.assign(push, { state: 'failed', reason: 'offline' });
    } catch (err) {
      const why = err.code === 'busy' || err.code === 'apk' ? err.code
        : err.status === 507 ? 'space' : err.status === 413 ? 'big' : err.status === 0 ? 'offline' : 'failed';
      Object.assign(push, { state: 'failed', reason: why });
    }
    push.paint();
  }

  function backupCard() {
    const pick = el('input', { type: 'file', accept: '.zip,application/zip', class: 'hide-input',
      onchange: async e => {
        const f = e.target.files[0]; e.target.value = '';
        if (!f) return;
        if (f.size > S.limits.importMax) { toast(t('file_too_big', { mb: Math.floor(S.limits.importMax / 1048576) }), true); return; }
        if (!confirm(t('backup_import_confirm'))) return;
        try { await upload('/api/import', f, 'application/zip'); toast(t('backup_import_done')); setTimeout(load, 700); }
        catch (err) { toast(err.code === 'backup' ? t('backup_import_err') : errorText(err), true); }
      } });
    return el('section', { class: 'card' },
      el('h2', { text: t('backup_title') }), el('p', { class: 'desc', text: t('backup_desc') }),
      el('div', { class: 'row' },
        el('button', { class: 'btn', text: t('backup_export'), onclick: async () => {
          try {
            const blob = await api('/api/export');
            const a = el('a', { href: URL.createObjectURL(blob), download: 'glass-pro-launcher-backup.zip' });
            document.body.append(a); a.click(); a.remove();
            setTimeout(() => URL.revokeObjectURL(a.href), 30000);
          } catch (err) { toast(errorText(err), true); }
        } }),
        el('button', { class: 'btn', text: t('backup_import'), onclick: () => pick.click() }), pick));
  }

  /** The last command and what it printed: kept when the page redraws. */
  const adb = { cmd: '', output: null, running: false };

  function adbCard(p) {
    const out = el('pre', { class: 'console', hidden: adb.output == null && !adb.running }, adb.running ? t('adb_running') : adb.output || '');
    const input = el('input', { type: 'text', class: 'mono', value: adb.cmd, placeholder: t('adb_placeholder'),
      autocapitalize: 'off', autocorrect: 'off', spellcheck: 'false', 'aria-label': t('adb_command'),
      oninput: e => { adb.cmd = e.target.value; },
      onkeydown: e => { if (e.key === 'Enter') { e.preventDefault(); run(); } } });
    const runBtn = el('button', { class: 'btn primary', text: t('adb_run'), disabled: adb.running, onclick: () => run() });
    async function run() {
      const cmd = input.value.trim();
      if (!cmd || adb.running) return;
      adb.cmd = cmd; adb.running = true; adb.output = null;
      runBtn.disabled = true; out.hidden = false; out.textContent = t('adb_running');
      try {
        const { id } = await onTv('/api/adb/run', { cmd });
        // The first time the TV waits for "Allow USB debugging?", so give it a while
        for (let i = 0; i < 130; i++) {
          await sleep(1000);
          const r = await api('/api/adb/result?id=' + encodeURIComponent(id));
          if (r.done) { adb.output = r.output; break; }
        }
        if (adb.output == null) adb.output = t('adb_timeout');
      } catch (err) { adb.output = errorText(err); }
      adb.running = false;
      runBtn.disabled = false; out.textContent = adb.output;
      if (!out.isConnected && tab === 'more') render(); // the page was redrawn meanwhile
    }
    return el('section', { class: 'card' },
      el('h2', { text: t('adb_title') }), el('p', { class: 'desc', text: t('adb_desc') }),
      el('p', { class: p.adbSetUp ? 'good' : 'warn', style: 'margin:0 0 10px', text: p.adbSetUp ? '✓ ' + t('adb_ready') : t('adb_not_ready') }),
      el('div', { class: 'row' },
        el('button', { class: 'btn', text: t(p.adbSetUp ? 'adb_setup' : 'adb_setup_first'), onclick: async () => {
          try { await onTv('/api/adb/setup'); toast(t('adb_setup_sent')); setTimeout(load, 15000); } catch (err) { toast(errorText(err), true); }
        } })),
      el('h3', { text: t('adb_command') }),
      el('div', { class: 'cmd-row' }, input, runBtn),
      out);
  }

  function aboutCard(p) {
    return el('section', { class: 'card about' },
      el('img', { src: 'icon.png', alt: '', class: 'about-icon' }),
      el('div', { class: 'about-text' },
        el('h2', { text: t('about', { v: S.version }) }),
        el('p', { class: 'desc', text: t('about_desc') }),
        el('a', { class: 'btn', href: p.github, target: '_blank', rel: 'noopener noreferrer', text: t('about_github') + ' ↗' })));
  }

  // ---------------------------------------------------------------- start

  async function start() {
    try { en = (await fetchJson('/i18n.json')).en || {}; } catch (_) {}
    if (!key) { stop('err_key'); return; }
    try {
      await load();
    } catch (err) {
      if (!fatal) stop(err.status === 0 ? 'err_offline' : 'err_generic');
      return;
    }
    // Checking in keeps this phone's place; a phone that stops for 2 minutes lets another one in
    pinger = setInterval(() => {
      api('/api/ping', { method: 'POST', json: {} }).catch(err => { if (err.status === 0) toast(t('lost'), true); });
    }, 30000);
  }

  start();
})();
