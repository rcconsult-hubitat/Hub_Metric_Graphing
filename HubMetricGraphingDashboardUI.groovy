library(
    name: "HubMetricGraphingDashboardUI",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    category: "Utility",
    description: "Shared UI2 CSS/Prelude, Sub-App Accordion HTML, and Shared Data/Live Polling JS for Hub Metric Graphing."
)

String getSharedUi2HeadLinks() {
    return """<meta name="referrer" content="same-origin"><link rel="stylesheet" href="/ui2/css/vue-hub2.min.css">"""
}

String getSharedJsPrelude() {
    String tzId = ((location.timeZone ?: TimeZone.getDefault()).ID ?: "UTC").toString().replace("'", "")
    String tempScale = getHubTempScale()
    String timeFmt = getHubTimeFormat()
    return stripLibraryMarkers("""window._rcHubTimeZone = '${tzId}';
window._rcHubTempScale = '${tempScale}';
window._rcHubTimeFormat = '${timeFmt}';
function escapeHtml(str) { if (!str) return ''; return String(str).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#039;'); }
function natCmp(a, b) { return String(a || '').localeCompare(String(b || ''), 'da', { numeric: true, sensitivity: 'base' }); }
window.initHubitatPrimeSwitches = function(rootEl) {
var root = rootEl || document;
if (!window._pvSwitchFormFlushBound) {
window._pvSwitchFormFlushBound = true;
document.addEventListener('submit', function() { document.querySelectorAll('.p-inputswitch').forEach(function(sw) { if (sw._pvSyncState) sw._pvSyncState(); }); }, true);
}
root.querySelectorAll('label.mdl-switch').forEach(function(swLabel) {
if (swLabel.closest && swLabel.closest('#rcModernMetricSelector')) return;
var cb = swLabel.querySelector('input[type="checkbox"]'); if (!cb) return;
var txtEl = swLabel.querySelector('.mdl-switch__label'), labelHtml = txtEl ? txtEl.innerHTML : '';
var rowWrap = document.createElement('div'); rowWrap.className = 'flex align-items-center py-1';
var pvSwitch = document.createElement('div'), isChecked = Boolean(cb.checked), isDisabled = Boolean(cb.disabled);
pvSwitch.className = 'p-inputswitch p-component p-inputswitch-fixed-width mr-3' + (isChecked ? ' p-highlight' : '') + (isDisabled ? ' p-disabled' : '');
pvSwitch.setAttribute('data-pc-name', 'inputswitch'); pvSwitch.setAttribute('data-pc-section', 'root');
pvSwitch.setAttribute('data-p-highlight', isChecked ? 'true' : 'false'); pvSwitch.setAttribute('data-p-disabled', isDisabled ? 'true' : 'false');
pvSwitch.style.position = 'relative';
cb.classList.remove('mdl-switch__input'); cb.classList.add('p-inputswitch-input');
cb.setAttribute('role', 'switch'); cb.setAttribute('aria-checked', isChecked ? 'true' : 'false'); cb.setAttribute('data-pc-section', 'input');
var slider = document.createElement('span'); slider.className = 'p-inputswitch-slider'; slider.setAttribute('data-pc-section', 'slider');
swLabel.parentNode.insertBefore(rowWrap, swLabel);
swLabel.querySelectorAll('input[type="hidden"]').forEach(function(hid) { rowWrap.appendChild(hid); });
pvSwitch.appendChild(cb); pvSwitch.appendChild(slider); rowWrap.appendChild(pvSwitch);
if (labelHtml) {
var newLbl = document.createElement('label'); if (cb.id) newLbl.setAttribute('for', cb.id);
newLbl.className = 'ml-1 cursor-pointer pl-2 rc-pv-switch-label' + (isDisabled ? ' is-disabled' : ''); newLbl.innerHTML = labelHtml; rowWrap.appendChild(newLbl);
}
swLabel.remove();
});
root.querySelectorAll('.p-inputswitch').forEach(function(pvSwitch) {
if (pvSwitch._pvSwitchBound || (pvSwitch.closest && pvSwitch.closest('#rcModernMetricSelector'))) return;
pvSwitch._pvSwitchBound = true;
var cb = pvSwitch.querySelector('input[type="checkbox"]'); if (!cb) return;
function syncHiddenBoolInputs(checked) {
var rawNm = String(cb.getAttribute('name') || '');
if (!rawNm) return;
var lbIdx = rawNm.indexOf('['), rbIdx = rawNm.lastIndexOf(']');
var settingKey = (lbIdx > 0 && rbIdx > lbIdx) ? rawNm.substring(lbIdx + 1, rbIdx) : rawNm;
if (!settingKey) return;
var valStr = checked ? 'true' : 'false';
document.querySelectorAll('input[type="hidden"][name="settings[' + settingKey + ']"], input[type="hidden"][name="' + settingKey + '"]').forEach(function(hid) { hid.value = valStr; hid.setAttribute('value', valStr); });
}
function syncSwitchState() {
var checked = Boolean(cb.checked), disabled = Boolean(cb.disabled);
pvSwitch.classList.toggle('p-highlight', checked); pvSwitch.classList.toggle('p-disabled', disabled);
pvSwitch.setAttribute('data-p-highlight', checked ? 'true' : 'false'); pvSwitch.setAttribute('data-p-disabled', disabled ? 'true' : 'false');
cb.setAttribute('aria-checked', checked ? 'true' : 'false');
syncHiddenBoolInputs(checked);
}
pvSwitch._pvSyncState = syncSwitchState;
cb.addEventListener('change', syncSwitchState); cb.addEventListener('click', function() { setTimeout(syncSwitchState, 0); }); syncSwitchState();
});
};
window.initHubitatPrimeDropdowns = function(rootEl) {
var root = rootEl || document;
document.querySelectorAll('body > .p-dropdown-panel').forEach(function(staleP) { if (!staleP._pvSelect || !staleP._pvSelect.isConnected) { try { staleP.remove(); } catch (eRm) {} } });
if (!window._pvDropdownOutsideBound) {
window._pvDropdownOutsideBound = true;
document.addEventListener('click', function(e) {
document.querySelectorAll('.p-dropdown.p-overlay-open').forEach(function(dd) {
if (!dd.contains(e.target) && (!dd._pvPanel || !dd._pvPanel.contains(e.target))) { if (dd._pvClose) dd._pvClose(); }
});
}, true);
document.addEventListener('keydown', function(e) {
var k = e && (e.key || e.code || '');
if (k === 'Escape' || k === 'Esc' || (e && e.keyCode === 27)) {
var openDds = document.querySelectorAll('.p-dropdown.p-overlay-open');
if (openDds.length > 0) {
e.preventDefault(); e.stopPropagation();
openDds.forEach(function(dd) { if (dd._pvClose) dd._pvClose(); });
}
}
}, true);
window.addEventListener('resize', function() { document.querySelectorAll('.p-dropdown.p-overlay-open').forEach(function(dd) { if (dd._pvPosition) dd._pvPosition(); }); });
window.addEventListener('scroll', function(e) {
document.querySelectorAll('.p-dropdown.p-overlay-open').forEach(function(dd) {
if (dd._pvPanel && e && e.target && dd._pvPanel.contains(e.target)) return;
if (dd._pvPosition) dd._pvPosition();
});
}, true);
}
root.querySelectorAll('select').forEach(function(sel) {
if (sel.multiple) return;
if (sel._pvDropdown) { if (sel._pvSync) sel._pvSync(); return; }
var isCompact = Boolean(sel.closest('.rc-export-date-range') || sel.classList.contains('rc-pv-select-compact'));
var dd = document.createElement('div');
dd.className = 'p-dropdown p-component p-inputwrapper p-inputwrapper-filled border-round-3xl ' + (isCompact ? 'rc-pv-dropdown-compact' : 'w-full');
dd.setAttribute('data-pc-name', 'dropdown'); dd.setAttribute('data-pc-section', 'root'); dd.style.position = 'relative';
var labelSpan = document.createElement('span');
labelSpan.className = 'p-dropdown-label p-inputtext'; labelSpan.setAttribute('tabindex', '0'); labelSpan.setAttribute('role', 'combobox');
labelSpan.setAttribute('aria-haspopup', 'listbox'); labelSpan.setAttribute('aria-expanded', 'false'); labelSpan.setAttribute('data-pc-section', 'input');
var triggerDiv = document.createElement('div'); triggerDiv.className = 'p-dropdown-trigger'; triggerDiv.setAttribute('data-pc-section', 'trigger');
triggerDiv.innerHTML = '<svg width="14" height="14" viewBox="0 0 14 14" fill="none" xmlns="http://www.w3.org/2000/svg" class="p-icon p-dropdown-trigger-icon" aria-hidden="true" data-pc-section="dropdownicon"><path d="M7.01744 10.398C6.91269 10.3985 6.8089 10.378 6.71215 10.3379C6.61541 10.2977 6.52766 10.2386 6.45405 10.1641L1.13907 4.84913C1.03306 4.69404 0.985221 4.5065 1.00399 4.31958C1.02276 4.13266 1.10693 3.95838 1.24166 3.82747C1.37639 3.69655 1.55301 3.61742 1.74039 3.60402C1.92777 3.59062 2.11386 3.64382 2.26584 3.75424L7.01744 8.47394L11.769 3.75424C11.9189 3.65709 12.097 3.61306 12.2748 3.62921C12.4527 3.64535 12.6199 3.72073 12.7498 3.84328C12.8797 3.96582 12.9647 4.12842 12.9912 4.30502C13.0177 4.48162 12.9841 4.662 12.8958 4.81724L7.58083 10.1322C7.50996 10.2125 7.42344 10.2775 7.32656 10.3232C7.22968 10.3689 7.12449 10.3944 7.01744 10.398Z" fill="currentColor"></path></svg>';
dd.appendChild(labelSpan); dd.appendChild(triggerDiv);
var panel = document.createElement('div'); panel.className = 'p-dropdown-panel p-component'; panel.setAttribute('data-pc-section', 'panel');
panel.style.display = 'none'; panel.style.position = 'fixed'; panel.style.zIndex = '100005';
var itemsWrapper = document.createElement('div'); itemsWrapper.className = 'p-dropdown-items-wrapper'; itemsWrapper.setAttribute('data-pc-section', 'wrapper');
itemsWrapper.style.maxHeight = '220px'; itemsWrapper.style.overflowY = 'auto';
var ul = document.createElement('ul'); ul.className = 'p-dropdown-items'; ul.setAttribute('role', 'listbox'); ul.setAttribute('data-pc-section', 'list');
itemsWrapper.appendChild(ul); panel.appendChild(itemsWrapper); document.body.appendChild(panel);
sel.classList.add('p-hidden-accessible'); sel.style.display = 'none'; sel.parentNode.insertBefore(dd, sel.nextSibling);
sel._pvDropdown = dd; dd._pvPanel = panel; panel._pvSelect = sel;
function syncFromSelect() {
var selectedOpt = sel.options[sel.selectedIndex] || sel.options[0];
labelSpan.textContent = selectedOpt ? selectedOpt.textContent : '';
dd.classList.toggle('p-disabled', Boolean(sel.disabled));
if (dd.classList.contains('p-overlay-open')) rebuildItems();
}
function rebuildItems() {
ul.innerHTML = '';
Array.prototype.forEach.call(sel.options, function(opt, idx) {
var li = document.createElement('li'), isSel = (idx === sel.selectedIndex);
li.className = 'p-dropdown-item' + (isSel ? ' p-highlight' : '') + (opt.disabled ? ' p-disabled' : '');
li.setAttribute('role', 'option'); li.setAttribute('aria-label', opt.textContent); li.setAttribute('aria-selected', isSel ? 'true' : 'false');
li.setAttribute('data-p-highlight', isSel ? 'true' : 'false'); li.setAttribute('data-p-focused', 'false');
li.setAttribute('data-p-disabled', opt.disabled ? 'true' : 'false'); li.setAttribute('data-pc-section', 'item');
li.textContent = opt.textContent;
li.addEventListener('click', function(e) {
e.preventDefault(); e.stopPropagation(); if (opt.disabled) return;
if (sel.selectedIndex !== idx || sel.value !== opt.value) {
sel.selectedIndex = idx; sel.value = opt.value; syncFromSelect(); sel.dispatchEvent(new Event('change', { bubbles: true }));
} else syncFromSelect();
closePanel();
});
ul.appendChild(li);
});
}
function positionPanel() {
var rect = dd.getBoundingClientRect(), minW = Math.max(rect.width, isCompact ? 148 : 160);
panel.style.minWidth = minW + 'px';
var spaceBelow = window.innerHeight - rect.bottom - 12, spaceAbove = rect.top - 12;
panel.style.left = Math.min(rect.left, Math.max(8, window.innerWidth - minW - 12)) + 'px';
if (spaceBelow < 180 && spaceAbove > spaceBelow) { panel.style.top = 'auto'; panel.style.bottom = (window.innerHeight - rect.top + 4) + 'px'; }
else { panel.style.bottom = 'auto'; panel.style.top = (rect.bottom + 4) + 'px'; }
}
function openPanel() {
if (sel.disabled) return;
document.querySelectorAll('.p-dropdown.p-overlay-open').forEach(function(other) { if (other !== dd && other._pvClose) other._pvClose(); });
rebuildItems(); panel.style.display = 'block'; dd.classList.add('p-focus', 'p-overlay-open', 'p-inputwrapper-focus');
labelSpan.setAttribute('aria-expanded', 'true'); positionPanel();
var activeLi = ul.querySelector('.p-dropdown-item.p-highlight');
if (activeLi && activeLi.scrollIntoView) activeLi.scrollIntoView({ block: 'nearest' });
}
function closePanel() {
panel.style.display = 'none'; dd.classList.remove('p-focus', 'p-overlay-open', 'p-inputwrapper-focus'); labelSpan.setAttribute('aria-expanded', 'false');
}
dd._pvClose = closePanel; dd._pvPosition = positionPanel; sel._pvSync = syncFromSelect;
dd.addEventListener('click', function(e) { e.preventDefault(); e.stopPropagation(); if (dd.classList.contains('p-overlay-open')) closePanel(); else openPanel(); });
labelSpan.addEventListener('keydown', function(e) {
if (e.key === 'Enter' || e.key === ' ' || e.key === 'ArrowDown') { e.preventDefault(); if (!dd.classList.contains('p-overlay-open')) openPanel(); }
else if (e.key === 'Escape') closePanel();
});
sel.addEventListener('change', syncFromSelect);
if (window.MutationObserver) { var mo = new MutationObserver(function() { syncFromSelect(); }); mo.observe(sel, { childList: true, subtree: true, attributes: true }); }
var valDesc = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, 'value');
if (valDesc && valDesc.set && valDesc.get) {
Object.defineProperty(sel, 'value', { get: function() { return valDesc.get.call(this); }, set: function(v) { valDesc.set.call(this, v); syncFromSelect(); }, configurable: true });
}
syncFromSelect();
});
};
window.autoCommitHubitatAppInstall = function(appId, alreadyCommitted) {
if (!appId) return;
var targetId = String(appId), storageFlag = 'rc_install_committed_' + targetId;
if (alreadyCommitted === true) { try { localStorage.setItem(storageFlag, 'true'); } catch (eA) {} return; }
try { if (localStorage.getItem(storageFlag) === 'true' || sessionStorage.getItem(storageFlag) === 'true') return; } catch (eStorage) {}
setTimeout(function() {
try {
var bodyParams = new URLSearchParams();
var form = document.querySelector('form[action*="/installedapp/"]') || document.getElementById('formApp') || document.querySelector('form');
var formIdEl = form ? form.querySelector('input[name="id"]') : null;
if (form && (!formIdEl || String(formIdEl.value) === targetId)) {
var fd = new FormData(form);
fd.forEach(function(val, key) { if (typeof val === 'string') bodyParams.append(key, val); });
}
bodyParams.set('id', targetId);
var nextBtn = form ? form.querySelector('#btnNext, button[name="_action_next"], input[name="_action_next"]') : document.getElementById('btnNext');
var updBtn = form ? form.querySelector('#Done, button[name="_action_update"], input[name="_action_update"]') : document.getElementById('Done');
if (nextBtn && !updBtn) {
bodyParams.delete('_action_update');
bodyParams.set(nextBtn.getAttribute('name') || '_action_next', nextBtn.getAttribute('value') || 'Next');
if (!bodyParams.get('formAction')) bodyParams.set('formAction', 'next');
} else {
if (!bodyParams.get('formAction')) bodyParams.set('formAction', 'update');
if (!bodyParams.get('_action_update')) bodyParams.set('_action_update', 'Done');
}
fetch('/installedapp/update/json', {
method: 'POST', credentials: 'same-origin', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8', 'X-Requested-With': 'XMLHttpRequest' }, body: bodyParams.toString()
}).then(function(resp) { if (resp && resp.ok && (!resp.redirected || String(resp.url || '').indexOf('/login') === -1)) { try { localStorage.setItem(storageFlag, 'true'); sessionStorage.setItem(storageFlag, 'true'); } catch (eS) {} } }).catch(function(err) { if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Auto-commit failed:', err && err.message ? err.message : err); });
} catch (eCommit) {}
}, 150);
};
window.bindRcHelpPopups = function() {
if (window._rcHelpTriggersBound) return;
window._rcHelpTriggersBound = true;
document.documentElement.classList.add('rc-help-portal-ready');
var portal = null, activeTrig = null, pinned = false, hideTimer = null, SEL = '.rc-help-trigger, [data-hover-html]';
function ensurePortal() {
if (portal && portal.parentNode) return portal;
portal = document.getElementById('rcGlobalHelpPortal');
if (!portal) {
portal = document.createElement('div');
portal.id = 'rcGlobalHelpPortal';
portal.className = 'rc-help-portal p-overlaypanel p-component surface-overlay border-1 surface-border border-round';
portal.setAttribute('role', 'tooltip');
document.body.appendChild(portal);
}
return portal;
}
function getHtml(t) {
if (!t) return null;
var ah = t.getAttribute('data-hover-html');
if (ah) return ah;
var s = t.querySelector('.rc-help-popup');
return s ? s.innerHTML : null;
}
function posPortal(trig) {
var p = ensurePortal(), src = trig.querySelector ? trig.querySelector('.rc-help-popup') : null;
var sz = trig.getAttribute('data-help-width') || (src ? src.getAttribute('data-help-width') : '') || '';
var isTop = trig.classList.contains('rc-topbar-help-trigger') || Boolean(src && src.classList.contains('rc-topbar-help-popup'));
var maxW = (sz === 'lg' || isTop) ? 460 : (sz === 'md' ? 400 : 340);
p.style.width = Math.min(maxW, Math.max(220, window.innerWidth - 24)) + 'px';
p.style.visibility = 'hidden'; p.style.display = 'block';
var pr = p.getBoundingClientRect(), tr = trig.getBoundingClientRect();
var left = Math.max(12, Math.min(isTop ? (tr.right - pr.width) : tr.left, window.innerWidth - pr.width - 12)), top;
if (isTop) { top = tr.bottom + 8; if (top + pr.height > window.innerHeight - 12) top = Math.max(12, window.innerHeight - pr.height - 12); }
else if (tr.top - pr.height - 8 >= 12) { top = tr.top - pr.height - 8; }
else { top = Math.min(Math.max(12, window.innerHeight - pr.height - 12), tr.bottom + 8); }
p.style.left = Math.round(left) + 'px'; p.style.top = Math.round(top) + 'px'; p.style.visibility = 'visible';
}
function showHelp(trig, pinIt) {
if (!trig) return;
var h = getHtml(trig);
if (!h) return;
clearTimeout(hideTimer);
var p = ensurePortal();
if (!pinIt && activeTrig !== trig) pinned = false;
if (activeTrig !== trig || p.style.display === 'none') p.innerHTML = h;
if (activeTrig && activeTrig !== trig) activeTrig.classList.remove('rc-help-open');
activeTrig = trig;
if (pinIt) { pinned = true; trig.classList.add('rc-help-open'); }
posPortal(trig);
}
function hideHelp() { clearTimeout(hideTimer); if (activeTrig) activeTrig.classList.remove('rc-help-open'); activeTrig = null; pinned = false; if (portal) { portal.style.display = 'none'; portal.innerHTML = ''; } }
window.hideRcHelpPortal = hideHelp;
function schedHide() { if (pinned) return; clearTimeout(hideTimer); hideTimer = setTimeout(hideHelp, 130); }
document.addEventListener('mouseover', function(e) { var t = e.target && e.target.closest ? e.target.closest(SEL) : null, inP = e.target && e.target.closest ? e.target.closest('#rcGlobalHelpPortal') : null; if (t) showHelp(t, false); else if (inP) clearTimeout(hideTimer); });
document.addEventListener('mouseout', function(e) { var fT = e.target && e.target.closest ? e.target.closest(SEL) : null, fP = e.target && e.target.closest ? e.target.closest('#rcGlobalHelpPortal') : null; if (!fT && !fP) return; var rel = e.relatedTarget, tT = rel && rel.closest ? rel.closest(SEL) : null, tP = rel && rel.closest ? rel.closest('#rcGlobalHelpPortal') : null; if (tT === activeTrig || tP) return; schedHide(); });
document.addEventListener('focusin', function(e) { var t = e.target && e.target.closest ? e.target.closest(SEL) : null; if (t) showHelp(t, false); });
document.addEventListener('focusout', function(e) { var t = e.target && e.target.closest ? e.target.closest(SEL) : null; if (t) schedHide(); });
document.addEventListener('click', function(e) { var trig = e.target && e.target.closest ? e.target.closest('.rc-help-trigger') : null, inP = e.target && e.target.closest ? e.target.closest('#rcGlobalHelpPortal') : null; if (inP) return; if (trig) { e.preventDefault(); e.stopPropagation(); if (activeTrig === trig && pinned) hideHelp(); else showHelp(trig, true); } else hideHelp(); });
document.addEventListener('keydown', function(e) { if (e.key === 'Escape') hideHelp(); });
window.addEventListener('scroll', function(e) { if (!activeTrig || !portal || portal.style.display === 'none') return; if (e && e.target && portal.contains(e.target)) return; if (!document.body.contains(activeTrig)) { hideHelp(); return; } posPortal(activeTrig); }, true);
window.addEventListener('resize', function() { if (!activeTrig || !portal || portal.style.display === 'none') return; if (!document.body.contains(activeTrig)) { hideHelp(); return; } posPortal(activeTrig); });
};
window.bindRcHelpPopups();""")
}

String getSharedCssBlock() {
    return getCachedStaticString("sharedCssBlock") {
        getCriticalAntiFoucCss() + "\n" + stripLibraryMarkers('''
        a.p-button, a.p-button:hover, a.p-button:visited, .mdl-card a.p-button, .mdl-card a.p-button:hover, .mdl-card a.p-button:visited { text-decoration: none !important; }
        html body .rc-hub-topbar :is(a, button, span).p-button.p-button-text.home-page-icon-button, html body .rc-hub-topbar :is(a, button, span).p-button.p-button-text.home-page-icon-button:hover, html body .rc-hub-topbar :is(a, button, span).p-button.p-button-text.home-page-icon-button:focus, html body .rc-hub-topbar :is(a, button, span).p-button.p-button-text.home-page-icon-button:active, html body .rc-hub-topbar :is(a, button, span).p-button.p-button-text.home-page-icon-button:visited, html body .rc-hub-topbar :is(a, button, span).p-button.p-button-text.home-page-icon-button .p-button-icon { color: var(--hubitat-control-text, var(--text-color, var(--text-primary, #363636))) !important; text-decoration: none !important; }
        #divAppUISettings #rcBackToParentLink { color: var(--primary-color, #3f51b5) !important; background: transparent !important; border: none !important; box-shadow: none !important; text-decoration: none !important; display: inline-flex; align-items: center; justify-content: center; cursor: pointer; }
        #divAppUISettings #rcBackToParentLink > i { pointer-events: none; }
        .p-inputtext, .p-dropdown-label, .p-dropdown-item, .p-button, .p-component { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 1rem; }
        input.p-inputtext { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; }
        #newSubAppNameInput { height: 2.75rem !important; min-height: 2.75rem !important; padding: 0.5rem 1rem !important; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; border-radius: 1.5rem !important; box-sizing: border-box !important; }
        .p-dropdown { cursor: pointer; user-select: none; display: inline-flex !important; align-items: center !important; position: relative; margin: 0 !important; box-sizing: border-box !important; vertical-align: middle; }
        .p-dropdown .p-dropdown-label { flex: 1 1 auto; width: 1%; display: block !important; align-self: center !important; height: auto !important; margin: 0 !important; padding-right: 0 !important; border: 0 none !important; background: transparent !important; outline: none !important; box-shadow: none !important; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; cursor: pointer; line-height: 1.25 !important; }
        .p-dropdown .p-dropdown-trigger { display: flex !important; align-items: center !important; justify-content: center !important; align-self: stretch !important; flex-shrink: 0; width: 2.5rem; margin: 0 !important; color: var(--text-secondary); }
        .p-dropdown.w-full { height: 2.75rem !important; min-height: 2.75rem !important; }
        .p-dropdown.w-full .p-dropdown-label { padding: 0 0.25rem 0 1rem !important; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; }
        .p-dropdown-panel .p-dropdown-items { margin: 0 !important; padding: 0.25rem 0 !important; list-style-type: none !important; }
        .p-dropdown-panel .p-dropdown-item { cursor: pointer; padding: 0.625rem 1rem; margin: 0; border: 0 none; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 1rem; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
        .rc-pv-dropdown-compact { height: 2.4rem !important; min-height: 2.4rem !important; width: auto !important; min-width: 148px !important; max-width: 260px !important; flex-shrink: 0; align-items: center !important; }
        .rc-pv-dropdown-compact .p-dropdown-label { width: auto !important; flex: 1 1 auto !important; height: auto !important; align-self: center !important; padding: 0 0.25rem 0 0.875rem !important; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; line-height: 1.25 !important; color: var(--text-color, var(--text-primary)) !important; }
        .rc-pv-dropdown-compact .p-dropdown-trigger { width: 2rem !important; }
        .rc-live-datatable .p-datatable-table { width: 100%; border-collapse: collapse; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 1rem; }
        .rc-live-datatable .p-datatable-thead > tr > th { padding: 0.75rem 1rem; text-align: left; font-weight: 600; color: var(--text-primary); background: var(--th-sticky-bg); border-bottom: 1px solid var(--surface-border, var(--border-color)); border-right: none; user-select: none; }
        .rc-live-datatable .p-datatable-thead > tr > th.rc-th-right, .rc-live-datatable .p-datatable-tbody > tr > td.rc-td-right { text-align: right; }
        .rc-live-datatable .p-datatable-thead > tr > th.rc-th-right .rc-th-inner { justify-content: flex-end; }
        .rc-live-datatable .rc-sortable-th { cursor: pointer; transition: background-color 0.12s ease, color 0.12s ease; }
        .rc-live-datatable .rc-sortable-th:hover { background: var(--th-sticky-hover-bg) !important; }
        .rc-live-datatable .rc-sortable-th.is-sorted { background: var(--th-sticky-sorted-bg) !important; color: var(--highlight-text-color, var(--primary-color, var(--text-primary))) !important; }
        .rc-live-datatable .rc-th-inner { display: inline-flex; align-items: center; gap: 0.5rem; }
        .rc-live-datatable .p-datatable-tbody > tr > td { padding: 0.75rem 1rem; color: var(--text-primary); border-bottom: 1px solid var(--surface-border, var(--border-color)); border-right: none; vertical-align: middle; }
        .rc-live-datatable .p-datatable-tbody > tr:hover { background: var(--surface-hover, rgba(128, 128, 128, 0.08)); }
        .p-inputswitch.p-inputswitch-fixed-width { flex-shrink: 0; }
        .p-inputswitch .p-inputswitch-input { position: absolute; top: 0; left: 0; width: 100%; height: 100%; opacity: 0; z-index: 2; margin: 0; padding: 0; cursor: pointer; }
        .p-inputswitch.p-disabled { opacity: 0.5; pointer-events: none; cursor: not-allowed; }
        .rc-pv-switch-label { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 1rem; font-weight: 400; color: var(--text-primary); line-height: 1.4; }
        .rc-pv-switch-label.is-disabled { opacity: 0.6; cursor: not-allowed; }
        .rc-help-trigger { position: relative; display: inline-flex; align-items: center; justify-content: center; color: var(--text-color-secondary, var(--text-secondary)); cursor: pointer; line-height: 1; outline: none; overflow: visible !important; margin-left: 0.375rem; transition: color 0.12s ease; }
        .rc-help-trigger:hover, .rc-help-trigger:focus-visible, .rc-help-trigger.rc-help-open { color: var(--primary-color, #3f51b5); }
        .rc-help-trigger.p-button { margin-left: 0; }
        .rc-help-popup { visibility: hidden; opacity: 0; position: absolute; left: 0; bottom: calc(100% + 8px); width: 340px; max-width: calc(100vw - 24px); background-color: var(--surface-overlay-fb, var(--surface-card, #ffffff)); color: var(--text-color, var(--text-primary, #212529)); border: 1px solid var(--surface-border, var(--border-color, #dee2e6)); border-radius: var(--border-radius, 0.375rem); padding: 0.75rem 1rem; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 0.875rem; font-weight: 400; line-height: 1.45; box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.16); z-index: 99999; pointer-events: none; transition: opacity 0.15s ease, visibility 0.15s ease; white-space: normal; text-align: left; }
        .rc-topbar-help-popup { left: auto !important; right: 0 !important; bottom: auto !important; top: calc(100% + 8px) !important; width: 460px !important; max-width: calc(100vw - 24px) !important; }
        .rc-help-trigger:hover .rc-help-popup, .rc-help-trigger:focus .rc-help-popup, .rc-help-trigger.rc-help-open .rc-help-popup { visibility: visible !important; opacity: 1 !important; pointer-events: auto !important; }
        html.rc-help-portal-ready .rc-help-popup { display: none !important; }
        .rc-help-portal { position: fixed; z-index: 2147483000; background-color: var(--surface-overlay-fb, var(--surface-card, #ffffff)); color: var(--text-color, var(--text-primary, #212529)); border: 1px solid var(--surface-border, var(--border-color, #dee2e6)); border-radius: var(--border-radius, 0.375rem); padding: 0.75rem 1rem; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 0.875rem; font-weight: 400; line-height: 1.45; box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.16); display: none; text-align: left; white-space: normal; pointer-events: auto; max-height: calc(100vh - 24px); overflow-y: auto; }
        [data-theme="dark"] .rc-help-portal, [data-hubitat-theme="dark"] .rc-help-portal, [data-theme="dark"] .rc-help-popup, [data-hubitat-theme="dark"] .rc-help-popup { box-shadow: 0 4px 18px 0 rgba(0, 0, 0, 0.42); }
        .rc-help-portal code, .rc-help-popup code { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 0.75rem; padding: 0.125rem 0.375rem; border-radius: var(--border-radius, 0.25rem); background: var(--surface-ground, rgba(128, 128, 128, 0.14)); border: 1px solid var(--surface-border, rgba(128, 128, 128, 0.22)); }
        .rc-hub-topbar, .rc-hub-topbar-actions, .rc-hub-topbar .home-page-icon-button, #topGearConfigBtn, .rc-topbar-help-trigger { position: relative !important; z-index: 500 !important; pointer-events: auto !important; }
        .rc-hub-topbar .home-page-icon-button > .p-button-icon, .rc-hub-topbar .home-page-icon-button > .p-button-label { pointer-events: none; }
        .reliability-center:has(.rc-hub-topbar), .mdl-cell:has(.rc-hub-topbar) { position: relative !important; z-index: 500 !important; }
        .mdl-cell:has(.rc-help-trigger:hover), .mdl-cell:has(.rc-help-trigger:focus-within), .mdl-cell:has(.rc-help-open), .p-card:has(.rc-help-trigger:hover), .p-card:has(.rc-help-open), details.hubitat-accordion:has(.rc-help-trigger:hover), details.hubitat-accordion:has(.rc-help-open) { position: relative !important; z-index: 99990 !important; }
        details.hubitat-accordion { overflow: visible; }
        details.hubitat-accordion > summary { cursor: pointer; padding: 1.25rem; user-select: none; outline: none; display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap; gap: 0.75rem; list-style: none !important; font-size: 1.25rem; font-weight: 700; color: var(--text-primary); }
        details.hubitat-accordion > summary::-webkit-details-marker, details.hubitat-accordion > summary::marker { display: none !important; content: "" !important; }
        details.hubitat-accordion[open] > summary { padding-bottom: 0.75rem; }
        .rc-accordion-body { padding: 0 1.25rem 1.25rem 1.25rem; display: flex; flex-direction: column; gap: 0.75rem; width: 100%; box-sizing: border-box; }
        .hubitat-summary-right { display: flex; align-items: center; gap: 0.75rem; margin-left: auto; flex-wrap: wrap; }
        .hubitat-accordion-icon { font-size: 0.875rem; color: var(--text-secondary); width: 1rem; text-align: center; display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0; transition: transform 0.18s ease; }
        details.hubitat-accordion[open] > summary > .hubitat-accordion-icon, details.hubitat-accordion[open] > summary > .hubitat-summary-right > .hubitat-accordion-icon { transform: rotate(180deg); }
        #subAppMgmtAccordion > .p-card-body { padding: 1.25rem !important; }
        #subAppMgmtAccordion .p-card-title { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 1.25rem !important; font-weight: 700 !important; color: var(--text-primary); }
        .reliability-healthy-icon { background-color: color-mix(in srgb, var(--green-500, #22c55e) 15%, transparent); color: var(--green-700, #15803d); }
        [data-theme="dark"] .reliability-healthy-icon, [data-hubitat-theme="dark"] .reliability-healthy-icon { background-color: color-mix(in srgb, var(--green-400, #4ade80) 20%, transparent); color: var(--green-400, #4ade80); }
        .rc-modal-overlay { position: fixed; inset: 0; height: 100%; width: 100%; left: 0; top: 0; display: none; align-items: center; justify-content: center; z-index: 100000; pointer-events: auto; }
        .rc-modal-overlay.rc-modal-open { display: flex !important; }
        .rc-sensor-mini-btn { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; padding: 0 1rem !important; height: 2.4rem !important; min-height: 2.4rem !important; white-space: nowrap !important; width: auto !important; min-width: 0 !important; }
        .rc-meta-pill { display: inline-flex; align-items: center; justify-content: center; vertical-align: middle; gap: 0.375rem; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 0.875rem; font-weight: 500; padding: 0.25rem 0.75rem; border-radius: 999px; white-space: nowrap; line-height: 1.25; border: 1px solid var(--surface-border, var(--border-color)); background: var(--surface-ground, rgba(128, 128, 128, 0.08)); color: var(--text-color, var(--text-primary)); max-width: none; box-sizing: border-box; }
        .rc-meta-pill i { font-size: 0.875rem; line-height: 1; display: inline-flex; align-items: center; opacity: 0.85; flex-shrink: 0; }
        .rc-meta-pill span { line-height: 1.25; }
        .rc-app-enable-btn { border: 1.5px solid transparent; padding: 0; margin: 0; cursor: pointer; outline: none; transition: background-color 0.14s ease, color 0.14s ease, border-color 0.14s ease, transform 0.12s ease; }
        .rc-app-enable-btn.is-enabled { background-color: color-mix(in srgb, var(--green-500, #22c55e) 15%, transparent); color: var(--green-700, #15803d); border-color: color-mix(in srgb, var(--green-600, #16a34a) 32%, transparent); }
        .rc-app-enable-btn.is-enabled:hover:not(:disabled) { background-color: color-mix(in srgb, var(--green-500, #22c55e) 25%, transparent); border-color: color-mix(in srgb, var(--green-600, #16a34a) 58%, transparent); transform: scale(1.04); }
        [data-theme="dark"] .rc-app-enable-btn.is-enabled, [data-hubitat-theme="dark"] .rc-app-enable-btn.is-enabled { background-color: color-mix(in srgb, var(--green-400, #4ade80) 20%, transparent); color: var(--green-400, #4ade80); border-color: color-mix(in srgb, var(--green-400, #4ade80) 36%, transparent); }
        [data-theme="dark"] .rc-app-enable-btn.is-enabled:hover:not(:disabled), [data-hubitat-theme="dark"] .rc-app-enable-btn.is-enabled:hover:not(:disabled) { background-color: color-mix(in srgb, var(--green-400, #4ade80) 30%, transparent); border-color: color-mix(in srgb, var(--green-400, #4ade80) 65%, transparent); transform: scale(1.04); }
        .rc-app-enable-btn.is-disabled { background-color: color-mix(in srgb, var(--red-500, #ef4444) 15%, transparent); color: var(--red-700, #b91c1c); border-color: color-mix(in srgb, var(--red-600, #dc2626) 32%, transparent); }
        .rc-app-enable-btn.is-disabled:hover:not(:disabled) { background-color: color-mix(in srgb, var(--red-500, #ef4444) 25%, transparent); border-color: color-mix(in srgb, var(--red-600, #dc2626) 58%, transparent); transform: scale(1.04); }
        [data-theme="dark"] .rc-app-enable-btn.is-disabled, [data-hubitat-theme="dark"] .rc-app-enable-btn.is-disabled { background-color: color-mix(in srgb, var(--red-400, #f87171) 20%, transparent); color: var(--red-400, #f87171); border-color: color-mix(in srgb, var(--red-400, #f87171) 36%, transparent); }
        [data-theme="dark"] .rc-app-enable-btn.is-disabled:hover:not(:disabled), [data-hubitat-theme="dark"] .rc-app-enable-btn.is-disabled:hover:not(:disabled) { background-color: color-mix(in srgb, var(--red-400, #f87171) 30%, transparent); border-color: color-mix(in srgb, var(--red-400, #f87171) 65%, transparent); transform: scale(1.04); }
        .rc-app-enable-btn:disabled { opacity: 0.6; cursor: wait; }
        ''')
    }
}

String getParentAppCssBlock() {
    return getCachedStaticString("parentAppCssBlock") {
        stripLibraryMarkers("""
        .rc-export-date-range { display: flex; flex-wrap: wrap; align-items: center; gap: 0.5rem; margin-top: 0.75rem; }
        .rc-export-date-label { font-weight: 700; font-size: 0.875rem; color: var(--text-primary); padding-left: 0.25rem; }
        """)
    }
}

String renderSubAppManagementAccordionHtml(Integer subAppCount = 0, Boolean viewsLoaded = true) {
    String totalText = (viewsLoaded == false) ? "Loading..." : "${subAppCount} total"
    return """<div id="subAppMgmtAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3" data-pc-name="card" data-pc-section="root"><div class="p-card-body" data-pc-section="body"><div class="p-card-caption" data-pc-section="caption"><div class="p-card-title" data-pc-section="title"><div class="flex align-items-center justify-content-between gap-2"><span>Graph Management</span><div class="hubitat-summary-right"><span id="subAppTotalCount" class="text-sm text-500 font-normal">${totalText}</span></div></div></div></div><div class="p-card-content" data-pc-section="content"><div class="mb-3"><label class="font-bold pl-2 flex align-items-center mb-2"><span>Existing Graphs</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Manage your saved Graphs. Click a Graph to configure graphs, preview live data, or copy fullscreen and SVG URLs.</span></span></label><div id="subAppListContainer" class="flex flex-column gap-2 w-full"></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-plus text-xl"></i></div><div class="flex-1 min-w-0"><label for="newSubAppNameInput" class="font-bold pl-2 flex align-items-center mb-1"><span>Create New Graph</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Enter a name for the new Graph (or leave blank to auto-name), then click Save or Save and Open Graph.</span></span></label><input type="text" id="newSubAppNameInput" class="p-inputtext p-component w-full border-round-3xl" placeholder="Enter Graph name..." aria-label="Enter Graph name..." data-pc-name="inputtext" data-pc-section="root"></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button type="button" id="saveNewSubAppBtn" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-floppy-disk"></span><span class="p-button-label">Save</span></button><button type="button" id="saveAndOpenNewSubAppBtn" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-arrow-up-right-from-square"></span><span class="p-button-label">Save and Open Graph</span></button></div></div></div></div></div>"""
}

String getStaticBottomAccordionsAndModalHtml() {
    return getCachedStaticString("staticBottomAccordionsAndModalHtml") {
        """<details id="advancedAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root"><summary><div class="hubitat-summary-left"><span>Live Values</span></div><div class="hubitat-summary-right"><span class="text-sm text-500 font-normal">Last Read: <span id="lastReadVal">--</span></span><span id="accordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div></summary><div class="rc-accordion-body"><div id="advancedContent"></div></div></details><details id="mgmtAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root"><summary><div class="hubitat-summary-left"><span>File Management</span></div><span id="mgmtAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></summary><div class="rc-accordion-body flex flex-column gap-3"><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-download text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Export Metric Data</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Download recorded metric data points and event annotations.</p><div id="exportDateRangeGroup" class="rc-export-date-range" style="display:none;"><span class="rc-export-date-label">From</span><select id="exportDateFrom" class="p-inputtext p-component border-round-3xl" data-pc-name="inputtext" data-pc-section="root"></select><span class="rc-export-date-label">To</span><select id="exportDateTo" class="p-inputtext p-component border-round-3xl" data-pc-name="inputtext" data-pc-section="root"></select></div></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button id="exportJsonBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0" style="display:none;"><span class="p-button-icon p-button-icon-left fa-regular fa-file-code"></span><span class="p-button-label">Export to JSON</span></button><button id="exportCsvBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0" style="display:none;"><span class="p-button-icon p-button-icon-left fa-regular fa-file-csv"></span><span class="p-button-label">Export to CSV</span></button></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-upload text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Import Metric Data</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Upload external JSON or CSV metrics files. Note: If duplicate entries exist, existing entries on Hubitat will be overwritten with the entries from the imported file.</p></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button id="importJsonBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-file-code"></span><span class="p-button-label">Import from JSON</span></button><button id="importCsvBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-file-csv"></span><span class="p-button-label">Import from CSV</span></button><input type="file" id="importJsonFileInput" accept=".json" style="display:none;"><input type="file" id="importCsvFileInput" accept=".csv" style="display:none;"></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-clock-rotate-left text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Import Events Retroactively</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Scan Hubitat's Location Event history and local backup records to backfill missing event annotations into your existing daily metric files.<br><strong>Imported events:</strong> Hub reboots, firmware updates, cloud backups &amp; failures, local backups, mode changes, and Zigbee radio on/off events.<br><strong>Not imported:</strong> Wi-Fi on/off, Ethernet on/off, Z-Wave on/off, and Matter on/off (Hubitat does not store historical timestamps for these).</p><div id="importRetroEventsError" class="text-sm mt-2 font-semibold" style="display:none; color: var(--red-500, #dc3545);"></div></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button id="importRetroEventsBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span id="importRetroEventsBtnIcon" class="p-button-icon p-button-icon-left fa-regular fa-clock-rotate-left"></span><span id="importRetroEventsBtnLabel" class="p-button-label">Import events retroactively</span></button></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem reliability-healthy-icon"><i class="fa-regular fa-folder-tree text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Hubitat File Manager</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Browse and manage stored metric files.</p></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><a href="/hub/fileManager" target="_blank" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 no-underline"><span class="p-button-icon p-button-icon-left fa-regular fa-folder-tree"></span><span class="p-button-label">View File Manager</span></a></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-danger"><i class="fa-regular fa-triangle-exclamation text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Reset Storage</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Permanently delete all historical metric files and reset active log caches.</p></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button id="clearDataBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded p-button-danger px-3 white-space-nowrap flex-shrink-0" style="display:none;"><span class="p-button-icon p-button-icon-left fa-regular fa-trash-can"></span><span class="p-button-label">Clear All Data</span></button></div></div></div></details><div id="rcConfirmModal" class="p-dialog-mask p-component-overlay p-component-overlay-enter rc-modal-overlay" data-pc-section="mask" style="display:none;"><div class="p-dialog p-component p-confirm-dialog hubitat-confirm-dialog" role="alertdialog" aria-labelledby="rcConfirmModalTitleText" aria-modal="true" data-pc-name="dialog" data-pc-section="root" style="display: flex; flex-direction: column; pointer-events: auto;" data-pd-focustrap="true"><span class="p-hidden-accessible p-hidden-focusable" tabindex="0" role="presentation" aria-hidden="true" data-p-hidden-accessible="true" data-p-hidden-focusable="true" data-pc-section="firstfocusableelement"></span><div class="p-dialog-header" data-pc-section="header"><span id="rcConfirmModalTitleText" class="p-dialog-title" data-pc-section="title">Confirmation</span><div class="p-dialog-header-icons" data-pc-section="icons"><button id="rcConfirmModalCloseBtn" class="p-dialog-header-icon p-dialog-header-close p-link" aria-label="Close" type="button" data-pc-section="closebutton" data-pc-group-section="headericon" data-pd-ripple="true"><i class="fa-regular fa-xmark" aria-hidden="true"></i><span role="presentation" aria-hidden="true" data-p-ink="true" data-p-ink-active="false" class="p-ink" data-pc-name="ripple" data-pc-section="root"></span></button></div></div><div class="p-dialog-content" data-pc-section="content"><span id="rcConfirmModalIcon" class="fa-regular fa-triangle-exclamation p-confirm-dialog-icon"></span><span id="rcConfirmModalBody" class="p-confirm-dialog-message">Are you sure?</span></div><div class="p-dialog-footer" data-pc-section="footer"><button id="rcConfirmModalCancelBtn" class="p-button p-component p-confirm-dialog-reject p-button-primary" type="button" aria-label="No" autofocus="" data-pc-name="rejectbutton" data-pc-extend="button" data-pc-section="root" data-pd-ripple="true"><span class="p-button-label" data-pc-section="label">No</span><span role="presentation" aria-hidden="true" data-p-ink="true" data-p-ink-active="false" class="p-ink" data-pc-name="ripple" data-pc-section="root"></span></button><button id="rcConfirmModalConfirmBtn" class="p-button p-component p-confirm-dialog-accept p-button-text" type="button" aria-label="Yes" data-pc-name="acceptbutton" data-pc-extend="button" data-pc-section="root" data-pd-ripple="true"><span id="rcConfirmModalConfirmText" class="p-button-label" data-pc-section="label">Yes</span><span role="presentation" aria-hidden="true" data-p-ink="true" data-p-ink-active="false" class="p-ink" data-pc-name="ripple" data-pc-section="root"></span></button></div><span class="p-hidden-accessible p-hidden-focusable" tabindex="0" role="presentation" aria-hidden="true" data-p-hidden-accessible="true" data-p-hidden-focusable="true" data-pc-section="lastfocusableelement"></span></div></div>"""
    }
}

String getParentDashboardBundleJs() {
    String modeSuffix = getModeAnnotationCatalogEntries().keySet().join("_")
    return getCachedStaticString("parentDashboardBundleJs_${modeSuffix}") {
        StringBuilder b = new StringBuilder(32768)
        b.append(getSharedJsPrelude())
        b.append("\nwindow._rcMountParentDashboard_${STATIC_BUNDLE_VERSION} = function(boot) {\n")
        b.append("if (boot && boot.hubTimeZone) window._rcHubTimeZone = boot.hubTimeZone;\n")
        b.append("if (boot && boot.hubTempScale) window._rcHubTempScale = boot.hubTempScale;\n")
        b.append("if (boot && boot.hubTimeFormat) window._rcHubTimeFormat = boot.hubTimeFormat;\n")
        b.append(stripLibraryMarkers("""
        var DashboardApp = Object.assign({
            appId: '0',
            isParentMainPage: true,
            installCommitted: false,
            dataRevision: 1,
            loadedDataPoints: [],
            currentFromDate: '',
            currentToDate: '',
            liveSortCol: 'name',
            liveSortAsc: true,
            init: function() {
                var self = this;
                if (window._rcMetricParentSpaCleanup) window._rcMetricParentSpaCleanup();
                var oldBack = document.getElementById('rcBackToParentWrap');
                if (oldBack) { try { oldBack.remove(); } catch (eBk) {} }
                var parentCleanedUp = false, parentUnmountObs = null;
                window._rcMetricParentSpaCleanup = function() {
                    if (parentCleanedUp) return;
                    parentCleanedUp = true;
                    if (parentUnmountObs) { try { parentUnmountObs.disconnect(); } catch (eUo) {} parentUnmountObs = null; }
                    if (window._rcMetricPollingTimer) { clearInterval(window._rcMetricPollingTimer); window._rcMetricPollingTimer = null; }
                    if (window._rcMetricVisibilityHandler) { document.removeEventListener('visibilitychange', window._rcMetricVisibilityHandler); window._rcMetricVisibilityHandler = null; }
                    ['_rcMetricThemeCleanup', '_rcMetricSubAppMgmtCleanup'].forEach(function(fnKey) {
                        if (window[fnKey]) { try { window[fnKey](); } catch (eFn) {} window[fnKey] = null; }
                    });
                    document.querySelectorAll('body > .p-dropdown-panel').forEach(function(staleP) {
                        if (!staleP._pvSelect || !staleP._pvSelect.isConnected) { try { staleP.remove(); } catch (eP) {} }
                    });
                };
                if (typeof MutationObserver !== 'undefined' && document.body) {
                    parentUnmountObs = new MutationObserver(function() {
                        if (!document.getElementById('dataCollectionProxyCard')) {
                            if (window._rcMetricParentSpaCleanup) window._rcMetricParentSpaCleanup();
                        }
                    });
                    parentUnmountObs.observe(document.body, { childList: true, subtree: true });
                }
                var liveAccEl = document.getElementById('advancedAccordion');
                if (liveAccEl) liveAccEl.open = false;
                var mgmtAccEl = document.getElementById('mgmtAccordion');
                if (mgmtAccEl) mgmtAccEl.open = false;
                this.setupAccordionToggles([
                    { id: 'advancedAccordion', icon: 'accordionIcon' },
                    { id: 'mgmtAccordion', icon: 'mgmtAccordionIcon' }
                ]);
                if (liveAccEl) {
                    liveAccEl.addEventListener('toggle', function() {
                        if (liveAccEl.open) {
                            if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
                            self.fetchLivePoint();
                        }
                    });
                }
                this.applyThemeAttribute('auto');
                this.setupHubitatThemeObserver();
                this.setupSubAppManagement();
                if (this.availableDates && this.availableDates.length > 0) {
                    this.currentFromDate = this.availableDates[0];
                    this.currentToDate = this.availableDates[this.availableDates.length - 1];
                }
                this.updateVisibilityAndRender();
                if (window.initHubitatPrimeDropdowns) window.initHubitatPrimeDropdowns(document);
                this.setupActionButtons();
                this.startLivePolling();
                this.setupVisibilityListener();
                this.setupSyntheticProxy();
                if (window.autoCommitHubitatAppInstall) {
                    window.autoCommitHubitatAppInstall(this.appId, this.installCommitted);
                    var viewsMap = this.savedViews || {};
                    Object.keys(viewsMap).forEach(function(cid) {
                        window.autoCommitHubitatAppInstall(cid, Boolean(viewsMap[cid] && viewsMap[cid].installCommitted));
                    });
                }
            },
        """))
        b.append(getSharedDataAndLiveJs())
        b.append(getParentManagementJs())
        b.append(getDashboardActionJs())
        b.append("}, boot || {});\nwindow.DashboardApp = DashboardApp;\nDashboardApp.init();\n};")
        b.toString()
    }
}

String renderBottomAccordionsHtml(Map<String, String> metricOptions, List<String> availableDates, Map liveMetrics, List<String> fileList, Map preloadedViews = null, Boolean viewsLoaded = true) {
    ensureParentTokens()
    String rawTok = (state.accessToken ?: "").toString()
    String tokenEnc = URLEncoder.encode(rawTok, "UTF-8")
    String editorKeyEnc = URLEncoder.encode((state.editorKey ?: "").toString(), "UTF-8")
    String apiClearPath = "/apps/api/${app.id}/api/clear?access_token=${tokenEnc}&editor_key=${editorKeyEnc}"
    String apiUploadPath = "/apps/api/${app.id}/api/uploadMetricFile?access_token=${tokenEnc}&editor_key=${editorKeyEnc}"
    String apiImportEventsPath = "/apps/api/${app.id}/api/importHistoricalEvents?access_token=${tokenEnc}&editor_key=${editorKeyEnc}"
    String apiImportEventsStatusPath = "/apps/api/${app.id}/api/importHistoricalEventsStatus?access_token=${tokenEnc}"
    String apiFilePath = "/apps/api/${app.id}/api/file?access_token=${tokenEnc}"
    String apiFilesBatchPath = "/apps/api/${app.id}/api/filesBatch?access_token=${tokenEnc}"
    String apiLivePath = "/apps/api/${app.id}/api/live?access_token=${tokenEnc}"
    String apiListViewsPath = "/apps/api/${app.id}/api/views/list?access_token=${tokenEnc}"
    String apiSaveViewPath = "/apps/api/${app.id}/api/views/save?access_token=${tokenEnc}&editor_key=${editorKeyEnc}"
    String apiDeleteViewPath = "/apps/api/${app.id}/api/views/delete?access_token=${tokenEnc}&editor_key=${editorKeyEnc}"
    String apiToggleEnabledPath = "/apps/api/${app.id}/api/toggleEnabled?access_token=${tokenEnc}&editor_key=${editorKeyEnc}"

    Boolean collectionDisabled = isAppDisabled()
    String appIdStr = app.id.toString()
    String tzId = ((location.timeZone ?: TimeZone.getDefault()).ID ?: "UTC").toString().replace("'", "")
    Map savedViews = (preloadedViews != null) ? preloadedViews : (hasCachedChildViewsSummary() ? (getChildViewsSummaryMap(false) ?: [:]) : [:])
    Boolean initialViewsLoaded = (viewsLoaded != false)
    List<String> pendingLines = getBufferedLinesForToday()
    Integer dataRev = getDataRevision()

    String bootJson = safeInlineJson([
        appId                     : appIdStr,
        parentId                  : appIdStr,
        hubTimeZone               : tzId,
        hubTempScale              : getHubTempScale(),
        hubTimeFormat             : getHubTimeFormat(),
        weeklyStorageKb           : getWeeklyStorageConsumptionKb(),
        isParentMainPage          : true,
        installCommitted          : (state.installCommitted == true),
        dataRevision              : dataRev,
        apiClearPath              : apiClearPath,
        apiUploadPath             : apiUploadPath,
        apiImportEventsPath       : apiImportEventsPath,
        apiImportEventsStatusPath : apiImportEventsStatusPath,
        apiFilePath               : apiFilePath,
        apiFilesBatchPath         : apiFilesBatchPath,
        apiLivePath               : apiLivePath,
        apiListViewsPath          : apiListViewsPath,
        apiSaveViewPath           : apiSaveViewPath,
        apiDeleteViewPath         : apiDeleteViewPath,
        apiToggleEnabledPath      : apiToggleEnabledPath,
        metricOptions             : metricOptions,
        availableDates            : availableDates,
        liveMetrics               : liveMetrics,
        fileList                  : fileList,
        savedViews                : savedViews,
        viewsLoaded               : initialViewsLoaded,
        pendingLines              : pendingLines,
        collectionDisabled        : collectionDisabled
    ])

    StringBuilder sb = new StringBuilder(8192)
    sb.append(renderSubAppManagementAccordionHtml(savedViews ? savedViews.size() : 0, initialViewsLoaded))
    sb.append(getStaticBottomAccordionsAndModalHtml())

    String mountFn = "_rcMountParentDashboard_${STATIC_BUNDLE_VERSION}"
    if (rawTok) {
        String modeSuffixEnc = URLEncoder.encode(getModeAnnotationCatalogEntries().keySet().join("_"), "UTF-8")
        String jsUrl = "/apps/api/${appIdStr}/api/asset?k=parent_js&v=${STATIC_BUNDLE_VERSION}&m=${modeSuffixEnc}&access_token=${tokenEnc}"
        sb.append("""<script>(function(){var b=${bootJson},fn='${mountFn}',u='${jsUrl}';if(typeof window[fn]==='function'){window[fn](b);return;}var s=document.createElement('script');s.src=u;s.async=false;s.onload=function(){if(typeof window[fn]==='function')window[fn](b);};document.head.appendChild(s);})();</script>""")
    } else {
        sb.append("<script>(function(){")
        sb.append(getParentDashboardBundleJs())
        sb.append("\nwindow['${mountFn}'](${bootJson});})();</script>")
    }
    return sb.toString()
}

String getSharedDataAndLiveJs() {
    Map<String, Map> modeEntries = getModeAnnotationCatalogEntries()
    String modeCacheSuffix = modeEntries.keySet().join("_")
    return getCachedStaticString("sharedDataAndLiveJs_${modeCacheSuffix}") {
        String modeCatalogLines = modeEntries.collect { String k, Map v ->
            String safeLblJson = safeInlineJson(UNSAFE_LABEL_CHARS_PATTERN.matcher(v.label.toString()).replaceAll(""))
            "${k}: { label: ${safeLblJson}, color: '${v.color}', icon: '${v.icon}' }"
        }.join(",\n")
        String modeCatalogSuffix = modeCatalogLines ? ",\n${modeCatalogLines}" : ""
        stripLibraryMarkers("""
annotationCatalog: {
reboot: { label: 'reboot', color: '#dc3545', icon: 'fa-rotate-right' },
update: { label: 'firmware update', color: '#6f42c1', icon: 'fa-cloud-arrow-down' },
backup: { label: 'cloud backup', color: '#198754', icon: 'fa-cloud-arrow-up' },
backup_fail: { label: 'cloud backup failed', color: '#fd7e14', icon: 'fa-triangle-exclamation' },
local_backup: { label: 'local backup', color: '#198754', icon: 'fa-floppy-disk' },
wifi_on: { label: 'wifi = on', color: '#198754', icon: 'fa-wifi' },
wifi_off: { label: 'wifi = off', color: '#fd7e14', icon: 'fa-wifi-slash' },
eth_on: { label: 'ethernet = on', color: '#198754', icon: 'fa-network-wired' },
eth_off: { label: 'ethernet = off', color: '#fd7e14', icon: 'fa-link-slash' },
zigbee_on: { label: 'zigbee = on', color: '#198754', icon: 'fa-tower-broadcast' },
zigbee_off: { label: 'zigbee = off', color: '#fd7e14', icon: 'fa-tower-broadcast' },
zwave_on: { label: 'zwave = on', color: '#198754', icon: 'fa-wave-square' },
zwave_off: { label: 'zwave = off', color: '#fd7e14', icon: 'fa-wave-square' },
matter_on: { label: 'matter = on', color: '#198754', icon: 'fa-share-nodes' },
matter_off: { label: 'matter = off', color: '#fd7e14', icon: 'fa-share-nodes' }${modeCatalogSuffix}
},
formatLocalDateStr: function(dtObj) {
var d = dtObj || new Date(), ts = d.getTime();
var offsetMs = this.getHubTzOffsetMs ? this.getHubTzOffsetMs(ts) : -(d.getTimezoneOffset() * 60000);
var adj = new Date(ts + offsetMs), y = adj.getUTCFullYear(), m = adj.getUTCMonth() + 1, day = adj.getUTCDate();
return y + '-' + (m < 10 ? '0' + m : m) + '-' + (day < 10 ? '0' + day : day);
},
getHubTzOffsetMs: function(epochMs) {
var hourKey = Math.floor(epochMs / 3600000);
if (!this._tzOffsetCache) this._tzOffsetCache = {};
if (this._tzOffsetCache[hourKey] !== undefined) return this._tzOffsetCache[hourKey];
var offsetMs = -(new Date(epochMs).getTimezoneOffset() * 60000), tzId = this.hubTimeZone || window._rcHubTimeZone;
if (tzId && typeof Intl !== 'undefined' && Intl.DateTimeFormat) {
try {
if (!this._hubDtf || this._hubDtfTz !== tzId) {
this._hubDtfTz = tzId;
this._hubDtf = new Intl.DateTimeFormat('en-US', { timeZone: tzId, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false });
}
var parts = this._hubDtf.formatToParts(new Date(epochMs)), p = {};
for (var i = 0; i < parts.length; i++) p[parts[i].type] = parts[i].value;
var hr = Number(p.hour); if (hr === 24) hr = 0;
var asUtc = Date.UTC(Number(p.year), Number(p.month) - 1, Number(p.day), hr, Number(p.minute), Number(p.second));
offsetMs = asUtc - (Math.floor(epochMs / 1000) * 1000);
} catch (eTz) {}
}
this._tzOffsetCache[hourKey] = offsetMs;
return offsetMs;
},
isBrowserDayFirst: function() {
if (this._isDayFirst !== undefined) return this._isDayFirst;
var dayFirst = false;
try {
if (typeof Intl !== 'undefined' && Intl.DateTimeFormat) {
var parts = new Intl.DateTimeFormat(undefined, { month: '2-digit', day: '2-digit' }).formatToParts(new Date(2026, 0, 25));
for (var i = 0; i < parts.length; i++) {
if (parts[i].type === 'day') { dayFirst = true; break; }
if (parts[i].type === 'month') { dayFirst = false; break; }
}
}
} catch (eDf) {}
this._isDayFirst = dayFirst;
return dayFirst;
},
formatEpochToHubTime: function(epochMs) {
if (!epochMs) return '';
var adj = new Date(epochMs + this.getHubTzOffsetMs(epochMs));
var m = adj.getUTCMonth() + 1, d = adj.getUTCDate(), hh = adj.getUTCHours(), mm = adj.getUTCMinutes();
var mStr = (m < 10 ? '0' + m : String(m)), dStr = (d < 10 ? '0' + d : String(d));
var datePart = this.isBrowserDayFirst() ? (dStr + '/' + mStr) : (mStr + '/' + dStr);
var mmStr = (mm < 10 ? '0' + mm : String(mm));
var tf = String(this.hubTimeFormat || window._rcHubTimeFormat || '24');
if (tf === '12') {
var suffix = hh >= 12 ? ' PM' : ' AM';
var h12 = hh % 12; if (h12 === 0) h12 = 12;
return datePart + ' ' + h12 + ':' + mmStr + suffix;
}
return datePart + ' ' + (hh < 10 ? '0' + hh : String(hh)) + ':' + mmStr;
},
isFahrenheitScale: function() {
return String(this.hubTempScale || window._rcHubTempScale || 'C').toUpperCase() === 'F';
},
getTempUnitLabel: function() {
return this.isFahrenheitScale() ? '°F' : '°C';
},
toDisplayMetricValue: function(k, rawVal) {
var n = (rawVal !== undefined && rawVal !== null && !isNaN(rawVal)) ? Number(rawVal) : 0;
if (k === 'temp' && this.isFahrenheitScale()) return Number(((n * 9 / 5) + 32).toFixed(2));
return n;
},
formatNumber: function(num, maxDecimals) {
if (num === undefined || num === null || isNaN(num)) return '0';
var maxD = (maxDecimals !== undefined) ? maxDecimals : 2;
return Number(num).toLocaleString(undefined, { minimumFractionDigits: 0, maximumFractionDigits: maxD });
},
getDefaultIcon: function(k) {
var icons = { freeOs: 'fa-memory', cpuAvg: 'fa-microchip', totalJava: 'fa-layer-group', freeJava: 'fa-cubes', directJava: 'fa-cube', dbSize: 'fa-database', storageSize: 'fa-hard-drive', gatewayPing: 'fa-signal', packetLoss: 'fa-link-slash', pingJitter: 'fa-wave-pulse', uptime: 'fa-clock', temp: 'fa-temperature-half' };
return icons[k] || 'fa-chart-line';
},
detectHubitatTheme: function() {
try {
var checkElFlags = function(el) {
if (!el) return null;
if (el.getAttribute('data-hubitat-theme') === 'dark') return 'dark';
if (el.getAttribute('data-hubitat-theme') === 'light') return 'light';
var cls = (el.className && typeof el.className === 'string') ? el.className.toLowerCase() : '';
if (cls.indexOf('dark') !== -1) return 'dark';
return null;
};
var docEl = document.documentElement, bodyEl = document.body;
var docFlag = checkElFlags(docEl) || checkElFlags(bodyEl);
if (docFlag) return docFlag;
try {
if (window.parent && window.parent !== window && window.parent.document) {
var pFlag = checkElFlags(window.parent.document.documentElement) || checkElFlags(window.parent.document.body);
if (pFlag) return pFlag;
}
} catch (eParent) {}
var darkLinks = document.querySelectorAll('link[rel="stylesheet"][href*="dark"], style[id*="dark"]');
if (darkLinks && darkLinks.length > 0) return 'dark';
var lsKeys = ['darkMode', 'theme', 'he_theme', 'hubitat_theme', 'uiMode', 'colorScheme'];
for (var k = 0; k < lsKeys.length; k++) {
var lsVal = localStorage.getItem(lsKeys[k]);
if (lsVal) {
var v = String(lsVal).toLowerCase();
if (v === 'true' || v === 'dark' || v.indexOf('dark') !== -1) return 'dark';
if (v === 'false' || v === 'light') return 'light';
}
}
var getLum = function(colorStr) {
if (!colorStr || colorStr === 'transparent' || colorStr === 'rgba(0, 0, 0, 0)') return null;
var m = colorStr.match(/rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)(?:,\\s*([\\d.]+))?\\)/);
if (!m || (m[4] !== undefined && parseFloat(m[4]) < 0.2)) return null;
return (0.299 * parseInt(m[1], 10)) + (0.587 * parseInt(m[2], 10)) + (0.114 * parseInt(m[3], 10));
};
var candidates = [], selList = ['body', 'html', 'main', '.mdl-layout__content', '.page-content', '.content', '.mdl-layout', '.wrapper', '#app'];
for (var s = 0; s < selList.length; s++) {
var found = document.querySelector(selList[s]);
if (found && candidates.indexOf(found) === -1) candidates.push(found);
}
try {
if (window.parent && window.parent !== window && window.parent.document) {
if (window.parent.document.body) candidates.push(window.parent.document.body);
if (window.parent.document.documentElement) candidates.push(window.parent.document.documentElement);
}
} catch (eP2) {}
for (var i = 0; i < candidates.length; i++) {
var el = candidates[i]; if (!el) continue;
var cs = window.getComputedStyle(el);
var bgLum = getLum(cs ? cs.backgroundColor : '');
if (bgLum !== null && bgLum < 128) return 'dark';
}
if (bodyEl) {
var bodyCs = window.getComputedStyle(bodyEl);
var fgLum = getLum(bodyCs ? bodyCs.color : '');
if (fgLum !== null && fgLum > 150) return 'dark';
}
} catch (e) {}
return (window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches) ? 'dark' : 'light';
},
applyThemeAttribute: function(themePref) {
var resolved = (themePref === 'dark' || themePref === 'light') ? themePref : (this.detectHubitatTheme ? this.detectHubitatTheme() : ((window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches) ? 'dark' : 'light'));
if (document.documentElement.getAttribute('data-theme') !== resolved) document.documentElement.setAttribute('data-theme', resolved);
if ((themePref === 'dark' || themePref === 'light') && document.documentElement.getAttribute('data-hubitat-theme') !== resolved) document.documentElement.setAttribute('data-hubitat-theme', resolved);
var thLink = document.getElementById('rcUi2ThemeCssLink');
if (thLink) {
var wantHref = '/ui2/themes/' + (resolved === 'dark' ? 'mdc-dark-indigo' : 'mdc-light-indigo') + '/theme.css';
if (thLink.getAttribute('href') !== wantHref) thLink.setAttribute('href', wantHref);
}
return resolved;
},
setupAccordionToggles: function(accList) {
accList.forEach(function(item) {
var el = document.getElementById(item.id), icon = document.getElementById(item.icon);
if (!el) return;
if (icon && !icon.querySelector('i')) icon.innerHTML = '<i class="fa-regular fa-chevron-down"></i>';
});
if (window.bindRcHelpPopups) window.bindRcHelpPopups();
},
isHtmlResponseText: function(txt) {
if (!txt) return false;
var s = String(txt).trim().slice(0, 120).toLowerCase();
return s.indexOf('<!doctype') !== -1 || s.indexOf('<html') !== -1 || s.indexOf('<head') !== -1 || s.indexOf('<body') !== -1;
},
pruneRamDateCaches: function(appNs, keepRevPrefix) {
if (!appNs || !keepRevPrefix || window._rcMetricLastPrunedRev === keepRevPrefix) return;
window._rcMetricLastPrunedRev = keepRevPrefix;
[window._rcMetricDateRawCache, window._rcMetricDateFileCache, window._rcMetricTodaySnapCache].forEach(function(store) {
if (!store) return;
Object.keys(store).forEach(function(k) {
if (k.indexOf(appNs) === 0 && k.indexOf(keepRevPrefix) !== 0) delete store[k];
});
});
},
fetchDateMetricText: async function(d, bustCache) {
var self = this, gzName = 'rc_hub_metrics_' + d + '.json.gz', rawName = 'rc_hub_metrics_' + d + '.json';
var hasGz = self.fileList && (self.fileList.indexOf(gzName) !== -1);
var hasRaw = self.fileList && (self.fileList.indexOf(rawName) !== -1);
if (!hasGz && !hasRaw && !self.apiFilePath) return '';
if (window._rcMetricUseApiFileFallback === undefined) {
try { window._rcMetricUseApiFileFallback = (sessionStorage.getItem('rc_metric_use_api_file_fallback') === '1'); } catch (eSs) { window._rcMetricUseApiFileFallback = false; }
}
if (!window._rcMetricUseApiFileFallback && (hasGz || hasRaw)) {
var url = hasGz ? ('/local/' + gzName) : ('/local/' + rawName);
var fetchUrl = bustCache ? (url + '?t=' + Date.now()) : (url + '?rev=' + encodeURIComponent(self.dataRevision || 1));
try {
var resp = await fetch(fetchUrl, { credentials: 'same-origin' });
var cType = (resp.headers && resp.headers.get) ? (resp.headers.get('content-type') || '').toLowerCase() : '';
if (resp.ok && !resp.redirected && cType.indexOf('text/html') === -1) {
var text = url.endsWith('.gz') ? await new Response(resp.body.pipeThrough(new DecompressionStream('gzip'))).text() : await resp.text();
if (text && !self.isHtmlResponseText(text)) return text;
}
window._rcMetricUseApiFileFallback = true;
try { sessionStorage.setItem('rc_metric_use_api_file_fallback', '1'); } catch (eS1) {}
} catch (eLocal) {
window._rcMetricUseApiFileFallback = true;
try { sessionStorage.setItem('rc_metric_use_api_file_fallback', '1'); } catch (eS2) {}
}
}
if (self.apiFilePath) {
try {
var sep = self.apiFilePath.indexOf('?') !== -1 ? '&' : '?';
var cacheParam = bustCache ? ('&_t=' + Date.now()) : ('&rev=' + encodeURIComponent(self.dataRevision || 1));
var apiResp = await fetch(self.apiFilePath + sep + 'date=' + encodeURIComponent(d) + cacheParam);
if (apiResp.ok && !apiResp.redirected) {
var apiText = await apiResp.text();
if (apiText && !self.isHtmlResponseText(apiText)) return apiText;
}
} catch (eApi) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Failed fetching metric file for ' + d + ':', eApi && eApi.message ? eApi.message : eApi);
}
}
return '';
},
fetchBatchDateMetrics: async function(datesArr, rawOutMap, opts) {
var self = this;
if (!self.apiFilesBatchPath || !Array.isArray(datesArr) || datesArr.length === 0) return false;
try {
var reqGranVal = (opts && opts.granularity > 1) ? opts.granularity : 1;
var granParam = reqGranVal > 1 ? ('&granularity=' + encodeURIComponent(reqGranVal)) : '';
var sinceParam = (opts && opts.todaySinceEpoch > 0) ? ('&todaySinceEpoch=' + encodeURIComponent(opts.todaySinceEpoch)) : '';
var granTag = (opts && opts.granTag) ? opts.granTag : '';
var todayStr = (opts && opts.todayStr) ? opts.todayStr : '';
var sep = self.apiFilesBatchPath.indexOf('?') !== -1 ? '&' : '?';
var batchUrl = self.apiFilesBatchPath + sep + 'dates=' + encodeURIComponent(datesArr.join(',')) + '&rev=' + encodeURIComponent(self.dataRevision || 1) + granParam + sinceParam;
var rawTxt = '';
var expectedPrefKey = datesArr.join(',') + '|' + String(self.dataRevision || 1) + '|' + String(reqGranVal);
if (window._rcMetricInitBatchFetch && window._rcMetricInitBatchFetch.key === expectedPrefKey && !(opts && opts.todaySinceEpoch > 0)) {
var pref = window._rcMetricInitBatchFetch;
window._rcMetricInitBatchFetch = null;
try { rawTxt = await pref.p; } catch (ePref) { rawTxt = ''; }
}
if (!rawTxt) {
var resp = await fetch(batchUrl);
if (!resp.ok || resp.redirected) return false;
rawTxt = await resp.text();
}
if (!rawTxt || self.isHtmlResponseText(rawTxt)) return false;
var payload = JSON.parse(rawTxt);
if (!payload || !payload.success || !payload.files || typeof payload.files !== 'object') return false;
if (payload.rev) self.dataRevision = payload.rev;
var appNs = 'met_' + String(self.parentId || self.appId || '0') + '_r', revPrefix = appNs + String(self.dataRevision || 1) + '_', pk = self.getAllowedParseKeys(), fCachePrefix = revPrefix + granTag + pk.sig + '_', rawPrefix = revPrefix + granTag;
window._rcMetricDateRawCache = window._rcMetricDateRawCache || {};
window._rcMetricDateFileCache = window._rcMetricDateFileCache || {};
window._rcMetricTodaySnapCache = window._rcMetricTodaySnapCache || {};
self.pruneRamDateCaches(appNs, revPrefix);
for (var i = 0; i < datesArr.length; i++) {
var d = datesArr[i];
var fTxt = typeof payload.files[d] === 'string' ? payload.files[d] : '';
if (todayStr && d === todayStr) {
var tRawKey = revPrefix + 'today_' + d, tPtsKey = revPrefix + pk.sig + '_today_' + d;
if (payload.todayDelta === true && window._rcMetricTodaySnapCache[tPtsKey]) {
var deltaPts = fTxt ? self.parseMetricContent(fTxt) : [];
var mergedPts = window._rcMetricTodaySnapCache[tPtsKey].slice();
for (var di = 0; di < deltaPts.length; di++) {
var dp = deltaPts[di];
if (dp && dp.epoch > (opts.todaySinceEpoch || 0)) mergedPts.push(dp);
}
var prevRaw = window._rcMetricDateRawCache[tRawKey] || '';
var nextRaw = fTxt ? (prevRaw ? (prevRaw.replace(/\\n+\$/, '') + '\\n' + fTxt) : fTxt) : prevRaw;
window._rcMetricDateRawCache[tRawKey] = nextRaw;
window._rcMetricTodaySnapCache[tPtsKey] = mergedPts;
if (rawOutMap && nextRaw) rawOutMap[tRawKey] = nextRaw;
} else {
var fullTodayPts = fTxt ? self.parseMetricContent(fTxt) : [];
window._rcMetricDateRawCache[tRawKey] = fTxt;
window._rcMetricTodaySnapCache[tPtsKey] = fullTodayPts;
if (rawOutMap && fTxt) rawOutMap[tRawKey] = fTxt;
}
} else {
window._rcMetricDateRawCache[rawPrefix + d] = fTxt;
window._rcMetricDateFileCache[fCachePrefix + d] = fTxt ? self.parseMetricContent(fTxt) : [];
if (rawOutMap) rawOutMap[rawPrefix + d] = fTxt;
}
}
return true;
} catch (eBatch) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Batch metric fetch failed:', eBatch && eBatch.message ? eBatch.message : eBatch);
return false;
}
},
_idbOpen: function() {
if (window._rcMetricGraphIdbPromise !== undefined) return window._rcMetricGraphIdbPromise;
if (typeof indexedDB === 'undefined' || !indexedDB) {
window._rcMetricGraphIdbPromise = Promise.resolve(null);
return window._rcMetricGraphIdbPromise;
}
window._rcMetricGraphIdbPromise = new Promise(function(resolve) {
var settled = false, timer = setTimeout(function() { if (!settled) { settled = true; resolve(null); } }, 450);
try {
var req = indexedDB.open('rc_metric_graph_day_cache_v1', 1);
req.onupgradeneeded = function(ev) {
try { var db = ev.target.result; if (!db.objectStoreNames.contains('days')) db.createObjectStore('days'); } catch (eU) {}
};
req.onsuccess = function(ev) { if (!settled) { settled = true; clearTimeout(timer); resolve(ev.target.result || null); } };
req.onerror = function() { if (!settled) { settled = true; clearTimeout(timer); resolve(null); } };
req.onblocked = function() { if (!settled) { settled = true; clearTimeout(timer); resolve(null); } };
} catch (eO) { if (!settled) { settled = true; clearTimeout(timer); resolve(null); } }
});
return window._rcMetricGraphIdbPromise;
},
_idbGetMany: async function(keys) {
if (!keys || keys.length === 0) return {};
var db = await this._idbOpen();
if (!db) return {};
return new Promise(function(resolve) {
var out = {}, pending = keys.length, done = false;
function finish() { if (!done) { done = true; resolve(out); } }
try {
var tx = db.transaction('days', 'readonly'), st = tx.objectStore('days');
tx.onabort = finish; tx.onerror = finish;
for (var i = 0; i < keys.length; i++) {
(function(k) {
var r = st.get(k);
r.onsuccess = function() { if (typeof r.result === 'string') out[k] = r.result; if (--pending <= 0) finish(); };
r.onerror = function() { if (--pending <= 0) finish(); };
})(keys[i]);
}
} catch (eTx) { finish(); }
});
},
_idbPutMany: async function(entries, appPrefix, keepPrefix) {
var ks = entries ? Object.keys(entries) : [];
if (ks.length === 0) return;
var db = await this._idbOpen();
if (!db) return;
try {
var tx = db.transaction('days', 'readwrite'), st = tx.objectStore('days');
for (var i = 0; i < ks.length; i++) st.put(entries[ks[i]], ks[i]);
if (appPrefix && keepPrefix && !window['_rcMetricIdbPruned_' + keepPrefix] && typeof IDBKeyRange !== 'undefined') {
window['_rcMetricIdbPruned_' + keepPrefix] = true;
var rng = IDBKeyRange.bound(appPrefix, appPrefix + String.fromCharCode(65535)), curReq = st.openCursor(rng);
curReq.onsuccess = function(ev) {
var cur = ev.target.result;
if (cur) {
var ck = String(cur.key || '');
if (ck.indexOf(keepPrefix) !== 0) { try { cur.delete(); } catch (eD) {} }
cur.continue();
}
};
}
} catch (eW) {}
},
getPointProto: function() {
if (!this._ptProto) {
var appRef = this, p = {};
Object.defineProperty(p, 'time', {
get: function() { return this._t !== undefined ? this._t : (this._t = appRef.formatEpochToHubTime(this.epoch)); },
set: function(v) { this._t = v; },""" + "\n" + """enumerable: true,
configurable: true
});
this._ptProto = p;
}
return this._ptProto;
},
getAllowedParseKeys: function() {
if (Array.isArray(this.activeMetrics) && !this.isParentMainPage && !this.childId) {
var m = {}, s = this.activeMetrics.slice().sort();
for (var i = 0; i < s.length; i++) m[s[i]] = true;
var wantAnn = (String(this.currentAnnotation || 'true') !== 'false');
if (wantAnn) m.annotation = true;
return { sig: 'vis:' + s.join(',') + (wantAnn ? '+a' : ''), map: m };
}
return { sig: 'all', map: null };
},
fetchLivePoint: async function() {
var self = this;
if (self.collectionDisabled) return;
var liveAcc = document.getElementById('advancedAccordion');
var isLiveAccOpen = Boolean(liveAcc && liveAcc.open);
if (self.isParentMainPage && !isLiveAccOpen) return;
if (!self.isParentMainPage && !self.isStandaloneEndpoint) {
var prevAcc = document.getElementById('previewAccordion');
if (!prevAcc || !prevAcc.open) return;
}
if (self.apiLivePath) {
try {
var sep = self.apiLivePath.indexOf('?') !== -1 ? '&' : '?';
var apiResp = await fetch(self.apiLivePath + sep + '_t=' + Date.now());
if (apiResp.ok) {
var snap = await apiResp.json();
if (snap && snap.success && snap.liveMetrics) {
Object.assign(self.liveMetrics, snap.liveMetrics);
if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
if (!self.isParentMainPage && self.onLivePointPolled) await self.onLivePointPolled();
return;
}
}
} catch (eApiLive) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Live metric poll failed:', eApiLive && eApiLive.message ? eApiLive.message : eApiLive);
}
}
try {
var resp = await fetch('/hub/advanced/freeOSMemoryLast?t=' + Date.now(), { credentials: 'same-origin' });
var cType = (resp.headers && resp.headers.get) ? (resp.headers.get('content-type') || '').toLowerCase() : '';
if (resp.ok && !resp.redirected && cType.indexOf('text/html') === -1) {
var text = await resp.text();
if (text && !self.isHtmlResponseText(text)) {
var lines = text.trim().split('\\n');
if (lines.length > 1) {
var cols = lines[1].split(',');
self.liveMetrics.epoch = Date.now();
if (cols.length > 1 && !isNaN(cols[1])) self.liveMetrics.freeOs = Number((Number(cols[1])/1024.0).toFixed(2));
if (cols.length > 2 && !isNaN(cols[2])) self.liveMetrics.cpuAvg = Number(Number(cols[2]).toFixed(2));
if (cols.length > 3 && !isNaN(cols[3])) self.liveMetrics.totalJava = Number((Number(cols[3])/1024.0).toFixed(2));
if (cols.length > 4 && !isNaN(cols[4])) self.liveMetrics.freeJava = Number((Number(cols[4])/1024.0).toFixed(2));
if (cols.length > 5 && !isNaN(cols[5])) self.liveMetrics.directJava = Number((Number(cols[5])/1024.0).toFixed(2));
if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
if (!self.isParentMainPage && self.onLivePointPolled) await self.onLivePointPolled();
}
}
}
} catch (e) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Fallback memory poll failed:', e && e.message ? e.message : e);
}
},
startLivePolling: function() {
var self = this;
if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
if (self.collectionDisabled) return;
var liveAcc = document.getElementById('advancedAccordion');
if (liveAcc && liveAcc.open) setTimeout(function() { self.fetchLivePoint(); }, 50);
if (window._rcMetricPollingTimer) clearInterval(window._rcMetricPollingTimer);
window._rcMetricPollingTimer = setInterval(function() {
if (!self.isStandaloneEndpoint && !document.getElementById('dataCollectionProxyCard') && !document.getElementById('rcChildPageRoot')) {
clearInterval(window._rcMetricPollingTimer); window._rcMetricPollingTimer = null; return;
}
if (!document.hidden) self.fetchLivePoint();
}, 60000);
},
setupVisibilityListener: function() {
var self = this;
if (window._rcMetricVisibilityHandler) document.removeEventListener('visibilitychange', window._rcMetricVisibilityHandler);
window._rcMetricVisibilityHandler = function() {
if (!self.isStandaloneEndpoint && !document.getElementById('dataCollectionProxyCard') && !document.getElementById('rcChildPageRoot')) {
document.removeEventListener('visibilitychange', window._rcMetricVisibilityHandler); window._rcMetricVisibilityHandler = null; return;
}
if (!document.hidden) {
var nowTs = Date.now();
if (self._lastVisRefreshTs && (nowTs - self._lastVisRefreshTs) < 3000) return;
self._lastVisRefreshTs = nowTs;
self.fetchLivePoint();
}
};
document.addEventListener('visibilitychange', window._rcMetricVisibilityHandler);
},
normalizePoint: function(raw) {
if (!raw) return null;
var epoch = raw.e !== undefined ? Number(raw.e) : 0;
if (!epoch) return null;
var pt = Object.create(this.getPointProto());
pt.epoch = epoch;
var allow = this._activeAllowMap || null;
if (!allow || allow.uptime) pt.uptime = raw.u !== undefined ? Number(raw.u) : 0;
if (!allow || allow.freeOs) pt.freeOs = raw.fo !== undefined ? Number(raw.fo) : 0.0;
if (!allow || allow.cpuAvg) pt.cpuAvg = raw.ca !== undefined ? Number(raw.ca) : 0.0;
if (!allow || allow.totalJava) pt.totalJava = raw.tj !== undefined ? Number(raw.tj) : 0.0;
if (!allow || allow.freeJava) pt.freeJava = raw.fj !== undefined ? Number(raw.fj) : 0.0;
if (!allow || allow.directJava) pt.directJava = raw.dj !== undefined ? Number(raw.dj) : 0.0;
if (!allow || allow.dbSize) pt.dbSize = raw.db !== undefined ? Number(raw.db) : 0.0;
if (!allow || allow.storageSize) pt.storageSize = raw.ls !== undefined ? Number(raw.ls) : 0.0;
if (!allow || allow.gatewayPing) pt.gatewayPing = raw.gp !== undefined ? Number(raw.gp) : 0.0;
if (!allow || allow.packetLoss) pt.packetLoss = raw.pl !== undefined ? Number(raw.pl) : 0.0;
if (!allow || allow.pingJitter) pt.pingJitter = raw.pj !== undefined ? Number(raw.pj) : 0.0;
if (!allow || allow.temp) pt.temp = raw.tp !== undefined ? Number(raw.tp) : 0.0;
if (!allow || allow.annotation) pt.annotation = raw.a || '';
if (raw._g) pt._g = Number(raw._g);
return pt;
},
parseColumnarMetricObj: function(obj) {
if (!obj || obj.v !== 2 || !Array.isArray(obj.e)) return [];
var n = obj.e.length; if (n === 0) return [];
var allow = this._activeAllowMap || null, proto = this.getPointProto();
var result = new Array(n), eArr = obj.e;
var uArr = (!allow || allow.uptime) ? obj.u : null;
var foArr = (!allow || allow.freeOs) ? obj.fo : null;
var caArr = (!allow || allow.cpuAvg) ? obj.ca : null;
var tjArr = (!allow || allow.totalJava) ? obj.tj : null;
var fjArr = (!allow || allow.freeJava) ? obj.fj : null;
var djArr = (!allow || allow.directJava) ? obj.dj : null;
var dbArr = (!allow || allow.dbSize) ? obj.db : null;
var lsArr = (!allow || allow.storageSize) ? obj.ls : null;
var gpArr = (!allow || allow.gatewayPing) ? obj.gp : null;
var plArr = (!allow || allow.packetLoss) ? obj.pl : null;
var pjArr = (!allow || allow.pingJitter) ? obj.pj : null;
var tpArr = (!allow || allow.temp) ? obj.tp : null;
var annMap = ((!allow || allow.annotation) && obj.a) ? obj.a : null;
var curE = 0, curU = 0, curFo = 0, curCa = 0, curTj = 0, curFj = 0, curDj = 0, curDb = 0, curLs = 0, curGp = 0, curPl = 0, curPj = 0, curTp = 0;
for (var i = 0; i < n; i++) {
curE += (eArr[i] || 0);
var pt = Object.create(proto);
pt.epoch = curE;
if (uArr) { curU += (uArr[i] || 0); pt.uptime = curU; } else if (!allow) pt.uptime = 0;
if (foArr) { curFo += (foArr[i] || 0); pt.freeOs = curFo / 100; } else if (!allow) pt.freeOs = 0;
if (caArr) { curCa += (caArr[i] || 0); pt.cpuAvg = curCa / 100; } else if (!allow) pt.cpuAvg = 0;
if (tjArr) { curTj += (tjArr[i] || 0); pt.totalJava = curTj / 100; } else if (!allow) pt.totalJava = 0;
if (fjArr) { curFj += (fjArr[i] || 0); pt.freeJava = curFj / 100; } else if (!allow) pt.freeJava = 0;
if (djArr) { curDj += (djArr[i] || 0); pt.directJava = curDj / 100; } else if (!allow) pt.directJava = 0;
if (dbArr) { curDb += (dbArr[i] || 0); pt.dbSize = curDb / 100; } else if (!allow) pt.dbSize = 0;
if (lsArr) { curLs += (lsArr[i] || 0); pt.storageSize = curLs / 100; } else if (!allow) pt.storageSize = 0;
if (gpArr) { curGp += (gpArr[i] || 0); pt.gatewayPing = curGp / 100; } else if (!allow) pt.gatewayPing = 0;
if (plArr) { curPl += (plArr[i] || 0); pt.packetLoss = curPl / 10; } else if (!allow) pt.packetLoss = 0;
if (pjArr) { curPj += (pjArr[i] || 0); pt.pingJitter = curPj / 100; } else if (!allow) pt.pingJitter = 0;
if (tpArr) { curTp += (tpArr[i] || 0); pt.temp = curTp / 10; } else if (!allow) pt.temp = 0;
if (annMap && annMap[i] !== undefined) pt.annotation = String(annMap[i]); else if (!allow) pt.annotation = '';
result[i] = pt;
}
return result;
},
parseMetricContent: function(text) {
var self = this, trimmed = text ? text.trim() : '';
if (!trimmed) return [];
var pk = self.getAllowedParseKeys ? self.getAllowedParseKeys() : { sig: 'all', map: null };
self._activeAllowMap = pk.map;
if (trimmed.startsWith('{"v":2')) {
try { var colObj = JSON.parse(trimmed); if (colObj && colObj.v === 2 && Array.isArray(colObj.e)) return self.parseColumnarMetricObj(colObj); } catch (eCol) {}
}
var jsonList = [];
var lines = trimmed.split(/\\r?\\n/);
for (var j = 0; j < lines.length; j++) {
var l = lines[j].trim();
if (l.length > 0 && l.startsWith('{') && l.endsWith('}')) {
try {
var obj = JSON.parse(l);
if (obj && obj.v === 2 && Array.isArray(obj.e)) {
var expanded = self.parseColumnarMetricObj(obj);
for (var k = 0; k < expanded.length; k++) jsonList.push(expanded[k]);
} else if (obj && obj.e !== undefined) {
var norm = self.normalizePoint(obj);
if (norm) jsonList.push(norm);
}
} catch (err) {}
}
}
return jsonList;
},
loadSelectedDateFiles: async function() {
var self = this;
if (!self.availableDates || self.availableDates.length === 0) {
self._isLoadingFiles = false; self.loadedDataPoints = [];
if (self.updateVisibilityAndRender) self.updateVisibilityAndRender();
else if (self.renderAllCharts) self.renderAllCharts();
return;
}
self._isLoadingFiles = true;
var fromVal = self.currentFromDate || self.availableDates[0], toVal = self.currentToDate || self.availableDates[self.availableDates.length - 1];
var selectedDates = self.availableDates.filter(function(d) { return d >= fromVal && d <= toVal; });
var todayStr = self.formatLocalDateStr(new Date());
var parsedGran = parseInt(self.currentGranularity, 10) || 1;
var reqGranMin = (!self.isParentMainPage && parsedGran >= 5) ? parsedGran : 1;
var granTag = reqGranMin > 1 ? ('g' + reqGranMin + '_') : '';
var appNs = 'met_' + String(self.parentId || self.appId || '0') + '_r', revPrefix = appNs + String(self.dataRevision || 1) + '_', rawPrefix = revPrefix + granTag, pk = self.getAllowedParseKeys(), fCachePrefix = rawPrefix + pk.sig + '_';
var todayRawKey = revPrefix + 'today_' + todayStr, todayPtsKey = revPrefix + pk.sig + '_today_' + todayStr;
window._rcMetricDateRawCache = window._rcMetricDateRawCache || {};
window._rcMetricDateFileCache = window._rcMetricDateFileCache || {};
window._rcMetricTodaySnapCache = window._rcMetricTodaySnapCache || {};
self.pruneRamDateCaches(appNs, revPrefix);
var idbCandidates = [];
for (var ic = 0; ic < selectedDates.length; ic++) {
var cd = selectedDates[ic];
if (cd < todayStr && window._rcMetricDateFileCache[fCachePrefix + cd] === undefined) {
if (window._rcMetricDateRawCache[rawPrefix + cd] !== undefined) {
var ramTxt = window._rcMetricDateRawCache[rawPrefix + cd];
window._rcMetricDateFileCache[fCachePrefix + cd] = ramTxt ? self.parseMetricContent(ramTxt) : [];
} else {
idbCandidates.push(rawPrefix + cd);
}
} else if (cd === todayStr && window._rcMetricTodaySnapCache[todayPtsKey] === undefined) {
if (window._rcMetricDateRawCache[todayRawKey] !== undefined) {
var tRam = window._rcMetricDateRawCache[todayRawKey];
window._rcMetricTodaySnapCache[todayPtsKey] = tRam ? self.parseMetricContent(tRam) : [];
} else {
idbCandidates.push(todayRawKey);
}
}
}
if (idbCandidates.length > 0) {
var idbHits = await self._idbGetMany(idbCandidates);
for (var ih = 0; ih < idbCandidates.length; ih++) {
var hk = idbCandidates[ih];
if (idbHits[hk] !== undefined) {
var ht = idbHits[hk];
window._rcMetricDateRawCache[hk] = ht;
if (hk === todayRawKey) {
window._rcMetricTodaySnapCache[todayPtsKey] = ht ? self.parseMetricContent(ht) : [];
} else {
var hd = hk.slice(rawPrefix.length);
window._rcMetricDateFileCache[fCachePrefix + hd] = ht ? self.parseMetricContent(ht) : [];
}
}
}
}
var cachedTodayPts = window._rcMetricTodaySnapCache[todayPtsKey];
var cachedTodaySince = (Array.isArray(cachedTodayPts) && cachedTodayPts.length > 0) ? Number(cachedTodayPts[cachedTodayPts.length - 1].epoch || 0) : 0;
var newIdbEntries = {};
async function fetchSingleDate(d) {
var isToday = (d === todayStr), fKey = fCachePrefix + d;
if (!isToday && window._rcMetricDateFileCache[fKey] !== undefined) return window._rcMetricDateFileCache[fKey];
if (isToday && self.apiFilesBatchPath) {
var okToday = await self.fetchBatchDateMetrics([todayStr], newIdbEntries, { todayStr: todayStr, todaySinceEpoch: cachedTodaySince });
if (okToday && window._rcMetricTodaySnapCache[todayPtsKey]) return window._rcMetricTodaySnapCache[todayPtsKey];
}
var text = await self.fetchDateMetricText(d, isToday);
if (text) {
var parsed = self.parseMetricContent(text);
if (!isToday) {
var nextRawP = appNs + String(self.dataRevision || 1) + '_' + granTag;
var nextFp = nextRawP + pk.sig + '_' + d, nextRk = nextRawP + d;
window._rcMetricDateRawCache[nextRk] = text;
window._rcMetricDateFileCache[nextFp] = parsed;
if (d < todayStr) newIdbEntries[nextRk] = text;
} else {
window._rcMetricDateRawCache[todayRawKey] = text;
window._rcMetricTodaySnapCache[todayPtsKey] = parsed;
newIdbEntries[todayRawKey] = text;
}
return parsed;
}
if (!isToday) {
window._rcMetricDateRawCache[rawPrefix + d] = '';
window._rcMetricDateFileCache[fKey] = [];
if (d < todayStr) newIdbEntries[rawPrefix + d] = '';
}
return [];
}
var uncachedPast = selectedDates.filter(function(d) { return d !== todayStr && window._rcMetricDateFileCache[fCachePrefix + d] === undefined; });
var hasTodaySel = selectedDates.indexOf(todayStr) !== -1;
var batchQueue = uncachedPast.slice();
if (hasTodaySel && self.apiFilesBatchPath) batchQueue.push(todayStr);
var batchFetchedToday = false;
if (self.apiFilesBatchPath && batchQueue.length >= 1) {
var chunks = [];
for (var cStart = 0; cStart < batchQueue.length; cStart += 45) {
chunks.push(batchQueue.slice(cStart, cStart + 45));
}
var chunkIdx = 0;
var chunkConcurrency = Math.min(3, chunks.length);
var chunkWorkers = [];
for (var cw = 0; cw < chunkConcurrency; cw++) {
chunkWorkers.push((async function() {
while (chunkIdx < chunks.length) {
var myChunk = chunks[chunkIdx++];
var hasT = myChunk.indexOf(todayStr) !== -1;
var okBatch = await self.fetchBatchDateMetrics(myChunk, newIdbEntries, { granularity: reqGranMin, granTag: granTag, todayStr: todayStr, todaySinceEpoch: hasT ? cachedTodaySince : 0 });
if (okBatch && hasT) batchFetchedToday = true;
}
})());
}
await Promise.all(chunkWorkers);
}
window._rcMetricInitBatchFetch = null;
revPrefix = appNs + String(self.dataRevision || 1) + '_';
rawPrefix = revPrefix + granTag;
fCachePrefix = rawPrefix + pk.sig + '_';
todayPtsKey = revPrefix + pk.sig + '_today_' + todayStr;
var batchResults = new Array(selectedDates.length), nextDateIdx = 0, maxConcurrent = Math.min(8, selectedDates.length);
var workers = [];
for (var w = 0; w < maxConcurrent; w++) {
workers.push((async function() {
while (nextDateIdx < selectedDates.length) {
var idx = nextDateIdx++;
var dt = selectedDates[idx];
if (dt === todayStr && batchFetchedToday && window._rcMetricTodaySnapCache[todayPtsKey] !== undefined) {
batchResults[idx] = window._rcMetricTodaySnapCache[todayPtsKey];
} else if (dt !== todayStr && window._rcMetricDateFileCache[fCachePrefix + dt] !== undefined) {
batchResults[idx] = window._rcMetricDateFileCache[fCachePrefix + dt];
} else {
batchResults[idx] = await fetchSingleDate(dt);
}
}
})());
}
await Promise.all(workers);
if (Object.keys(newIdbEntries).length > 0) {
self._idbPutMany(newIdbEntries, appNs, revPrefix);
}
var combined = [];
for (var b = 0; b < batchResults.length; b++) combined = combined.concat(batchResults[b]);
if (selectedDates.indexOf(todayStr) !== -1 && Array.isArray(self.pendingLines) && self.pendingLines.length > 0) {
var pendingParsed = self.parseMetricContent(self.pendingLines.join('\\n'));
for (var pIdx = 0; pIdx < pendingParsed.length; pIdx++) {
var pPt = pendingParsed[pIdx], dup = false;
for (var cIdx = Math.max(0, combined.length - 25); cIdx < combined.length; cIdx++) {
if (combined[cIdx].epoch === pPt.epoch) { dup = true; break; }
}
if (!dup) combined.push(pPt);
}
}
self.loadedDataPoints = combined.filter(function(item) { return item && Number(item.epoch) > 0; }).sort(function(a, b) { return (a.epoch || 0) - (b.epoch || 0); });
if (self.loadedDataPoints.length > 0 && self.liveMetrics && !Number(self.liveMetrics.epoch)) {
var latestPt = self.loadedDataPoints[self.loadedDataPoints.length - 1];
self.liveMetrics.epoch = latestPt.epoch || 0;
['freeOs','cpuAvg','totalJava','freeJava','directJava','dbSize','storageSize','gatewayPing','packetLoss','pingJitter','uptime','temp'].forEach(function(k) {
if (latestPt[k] !== undefined) self.liveMetrics[k] = latestPt[k];
});
if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
}
self._isLoadingFiles = false;
if (self.updateVisibilityAndRender) self.updateVisibilityAndRender();
else if (self.renderAllCharts) self.renderAllCharts();
},
""")
    }
}