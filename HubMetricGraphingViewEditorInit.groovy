library(
    name: "HubMetricGraphingViewEditorInit",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    category: "Utility",
    description: "Sub-App Interactive Editor Initialization and Chart Endpoint Configuration JS for Hub Metric Graphing Graph."
)

String getSubAppInitJs() {
    return getCachedChildStaticString("subAppInitJs") {
        stripLibraryMarkers("""
        _saveTimer: null,
        _isSaving: false,
        _pendingSave: false,
        init: function() {
            var self = this;
            var allKeys = Object.keys(self.metricOptions);
            var activeList = Array.isArray(self.cfg.metrics) ? self.cfg.metrics : String(self.cfg.metrics !== undefined ? self.cfg.metrics : '').split(',').filter(Boolean);
            var savedOrder = Array.isArray(self.cfg.metricOrder) && self.cfg.metricOrder.length > 0 ? self.cfg.metricOrder : activeList.slice();
            self.metricOrder = savedOrder.filter(function(k) { return self.metricOptions[k]; });
            allKeys.forEach(function(k) { if (self.metricOrder.indexOf(k) === -1) self.metricOrder.push(k); });

            allKeys.forEach(function(k) {
                self.metricVisibility[k] = (activeList.indexOf(k) !== -1);
            });
            self.metricColors = Object.assign({}, self.cfg.colors || {});
            self.metricCustomLabels = Object.assign({}, self.cfg.labels || {});

            Object.keys(self.annotationCatalog).forEach(function(k) {
                self.annotationVisibility[k] = (self.cfg.annVis && self.cfg.annVis[k] !== undefined) ? Boolean(self.cfg.annVis[k]) : true;
            });
            self.annotationColors = Object.assign({}, self.cfg.annColors || {});
            self.annotationCustomLabels = Object.assign({}, self.cfg.annLabels || {});

            var anyAnn = Object.keys(self.annotationCatalog).some(function(k) { return self.annotationVisibility[k] !== false; });
            self.currentAnnotation = anyAnn ? 'true' : 'false';
            self.currentPreset = self.cfg.preset || 'month';
            self.currentGranularity = self.cfg.granularity || '60';
            self.currentSmoothing = self.sanitizeSmoothing ? self.sanitizeSmoothing(self.cfg.smoothing || 'off') : (self.cfg.smoothing || 'off');
            self.currentYScale = self.cfg.yScale || 'adjusted';
            self.showTitles = String(self.cfg.showTitles !== 'false');
            self.showStats = String(self.cfg.showStats !== 'false');
            self.enableSyncScrub = (String(self.cfg.syncScrub) !== 'false');
            self.currentTheme = self.cfg.theme || 'auto';
            self.enableZoomPan = (String(self.cfg.zoom) === 'true');
            self.currentLayout = String(self.sanitizeCols ? self.sanitizeCols(self.cfg.cols || '1') : (self.cfg.cols || '1'));
            self.fsHeight = self.sanitizeHeight(self.cfg.height || '320px');

            var subAppAccordions = [
                { id: 'graphSettingsAccordion', icon: 'graphSettingsAccordionIcon', defaultOpen: false },
                { id: 'generalSettingsAccordion', icon: 'generalSettingsAccordionIcon', defaultOpen: false },
                { id: 'visibleGraphsAccordion', icon: 'visibleGraphsAccordionIcon', defaultOpen: false },
                { id: 'eventAnnotationsAccordion', icon: 'eventAnnotationsAccordionIcon', defaultOpen: false },
                { id: 'previewAccordion', icon: 'previewAccordionIcon', defaultOpen: true },
                { id: 'urlsAccordion', icon: 'urlsAccordionIcon', defaultOpen: false }
            ];
            var rememberAcc = (self.rememberChildAccordions !== false);
            var applyAccordionInitialStates = function() {
                subAppAccordions.forEach(function(item) {
                    var el = document.getElementById(item.id);
                    if (!el) return;
                    if (rememberAcc) {
                        var savedState = null;
                        try { savedState = localStorage.getItem(self.storageKey('acc_' + item.id)); } catch (eLs) {}
                        el.open = (savedState === 'true') ? true : ((savedState === 'false') ? false : Boolean(item.defaultOpen));
                    } else {
                        try { localStorage.removeItem(self.storageKey('acc_' + item.id)); } catch (eLs) {}
                        el.open = Boolean(item.defaultOpen);
                    }
                });
            };
            applyAccordionInitialStates();

            self.setupAccordionToggles(subAppAccordions);

            if (window._rcMetricChildSpaCleanup) window._rcMetricChildSpaCleanup();
            var spaCleanups = [];
            var cleanedUp = false;
            window._rcMetricChildSpaCleanup = function() {
                if (cleanedUp) return;
                cleanedUp = true;
                self._pageUnloading = true;
                if (self._progressiveRenderRaf) {
                    try { cancelAnimationFrame(self._progressiveRenderRaf); } catch (eRaf) {}
                    self._progressiveRenderRaf = null;
                }
                if (self._saveTimer) {
                    clearTimeout(self._saveTimer);
                    self._saveTimer = null;
                }
                if (window._rcMetricPollingTimer) {
                    clearInterval(window._rcMetricPollingTimer);
                    window._rcMetricPollingTimer = null;
                }
                if (window._rcMetricVisibilityHandler) {
                    document.removeEventListener('visibilitychange', window._rcMetricVisibilityHandler);
                    window._rcMetricVisibilityHandler = null;
                }
                if (self.chartInstances) {
                    Object.keys(self.chartInstances).forEach(function(k) {
                        try { if (self.chartInstances[k]) self.chartInstances[k].destroy(); } catch (eCh) {}
                    });
                    self.chartInstances = {};
                }
                ['_rcMetricHostObsCleanup', '_rcMetricResizeCleanup', '_rcMetricThemeCleanup', '_rcMetricHeightListenersCleanup', '_rcMetricChildMqlCleanup'].forEach(function(fnKey) {
                    if (window[fnKey]) {
                        try { window[fnKey](); } catch (eFn) {}
                        window[fnKey] = null;
                    }
                });
                document.querySelectorAll('body > .p-dropdown-panel').forEach(function(staleP) {
                    if (!staleP._pvSelect || !staleP._pvSelect.isConnected) { try { staleP.remove(); } catch (eP) {} }
                });
                var backWrap = document.getElementById('rcBackToParentWrap');
                if (backWrap) { try { backWrap.remove(); } catch (eBw) {} }
                while (spaCleanups.length > 0) {
                    try { spaCleanups.pop()(); } catch (eCl) {}
                }
            };
            if (typeof MutationObserver !== 'undefined' && document.body) {
                var unmountObs = new MutationObserver(function() {
                    if (!document.getElementById('rcChildPageRoot')) {
                        try { unmountObs.disconnect(); } catch (eUm) {}
                        if (window._rcMetricChildSpaCleanup) window._rcMetricChildSpaCleanup();
                    }
                });
                unmountObs.observe(document.body, { childList: true, subtree: true });
                spaCleanups.push(function() { try { unmountObs.disconnect(); } catch (eUm2) {} });
            }

            if (rememberAcc) {
                subAppAccordions.forEach(function(item) {
                    var el = document.getElementById(item.id);
                    if (!el) return;
                    el.addEventListener('toggle', function() {
                        try { localStorage.setItem(self.storageKey('acc_' + item.id), el.open ? 'true' : 'false'); } catch (eLs) {}
                    });
                });
            } else {
                var onChildPageShow = function(ev) {
                    if (!document.getElementById('rcChildPageRoot')) { if (window._rcMetricChildSpaCleanup) window._rcMetricChildSpaCleanup(); return; }
                    if (ev && ev.persisted) applyAccordionInitialStates();
                };
                window.addEventListener('pageshow', onChildPageShow);
                spaCleanups.push(function() { window.removeEventListener('pageshow', onChildPageShow); });
            }

            var previewAcc = document.getElementById('previewAccordion');
            if (previewAcc) {
                previewAcc.addEventListener('toggle', function() {
                    if (previewAcc.open) {
                        self.renderAllCharts();
                        self.fetchLivePoint();
                    }
                });
            }

            if (self.currentPreset === 'custom') {
                self.currentFromDate = (self.cfg.fromDate && self.availableDates.indexOf(self.cfg.fromDate) !== -1) ? self.cfg.fromDate : (self.availableDates[0] || '');
                self.currentToDate = (self.cfg.toDate && self.availableDates.indexOf(self.cfg.toDate) !== -1) ? self.cfg.toDate : (self.availableDates[self.availableDates.length - 1] || '');
            } else {
                var initRange = self.calculatePresetDates(self.currentPreset);
                self.currentFromDate = initRange.from;
                self.currentToDate = initRange.to;
            }
            if (self.updateChildAccordionBadges) self.updateChildAccordionBadges();

            self.setupHostHeaderObserver();
            self.setupWindowResizeListener();
            self.applySubAppTheme(self.currentTheme);

            self.ensureGeneralSettingsHydrated = function() {
                if (self._settingsControlsHydrated) return;
                self._settingsControlsHydrated = true;
                self.populateFormFields();
            };
            self.ensureVisibleGraphsHydrated = function() {
                if (self._visibleGraphsHydrated) return;
                self._visibleGraphsHydrated = true;
                self.renderMetricOrderList();
            };
            self.ensureAnnotationsHydrated = function() {
                if (self._annotationsHydrated) return;
                self._annotationsHydrated = true;
                self.renderAnnotationList();
            };
            self.ensureGraphSettingsHydrated = function() {
                self.ensureGeneralSettingsHydrated();
                self.ensureVisibleGraphsHydrated();
                self.ensureAnnotationsHydrated();
            };
            self.ensureUrlsHydrated = function() {
                if (self._urlsHydrated) return;
                self._urlsHydrated = true;
                self.renderUrls();
                self.setupCopyButtons();
            };

            var graphSettingsAcc = document.getElementById('graphSettingsAccordion');
            var generalSettingsAcc = document.getElementById('generalSettingsAccordion');
            var visibleGraphsAcc = document.getElementById('visibleGraphsAccordion');
            var eventAnnotationsAcc = document.getElementById('eventAnnotationsAccordion');
            if (graphSettingsAcc) {
                if (graphSettingsAcc.open) {
                    if (!generalSettingsAcc || generalSettingsAcc.open) self.ensureGeneralSettingsHydrated();
                    if (visibleGraphsAcc && visibleGraphsAcc.open) self.ensureVisibleGraphsHydrated();
                    if (eventAnnotationsAcc && eventAnnotationsAcc.open) self.ensureAnnotationsHydrated();
                } else {
                    graphSettingsAcc.addEventListener('toggle', function() {
                        if (graphSettingsAcc.open) {
                            if (!generalSettingsAcc || generalSettingsAcc.open) self.ensureGeneralSettingsHydrated();
                            if (visibleGraphsAcc && visibleGraphsAcc.open) self.ensureVisibleGraphsHydrated();
                            if (eventAnnotationsAcc && eventAnnotationsAcc.open) self.ensureAnnotationsHydrated();
                        }
                    });
                }
            }
            if (generalSettingsAcc) {
                generalSettingsAcc.addEventListener('toggle', function() {
                    if (generalSettingsAcc.open) self.ensureGeneralSettingsHydrated();
                });
                var genSummary = generalSettingsAcc.querySelector('summary');
                if (genSummary) {
                    genSummary.addEventListener('mouseenter', function() { self.ensureGeneralSettingsHydrated(); }, { once: true });
                    genSummary.addEventListener('focusin', function() { self.ensureGeneralSettingsHydrated(); }, { once: true });
                }
            }
            if (visibleGraphsAcc) {
                visibleGraphsAcc.addEventListener('toggle', function() {
                    if (visibleGraphsAcc.open) self.ensureVisibleGraphsHydrated();
                });
                var vgSummary = visibleGraphsAcc.querySelector('summary');
                if (vgSummary) {
                    vgSummary.addEventListener('mouseenter', function() { self.ensureVisibleGraphsHydrated(); }, { once: true });
                    vgSummary.addEventListener('focusin', function() { self.ensureVisibleGraphsHydrated(); }, { once: true });
                }
            }
            if (eventAnnotationsAcc) {
                eventAnnotationsAcc.addEventListener('toggle', function() {
                    if (eventAnnotationsAcc.open) self.ensureAnnotationsHydrated();
                });
                var eaSummary = eventAnnotationsAcc.querySelector('summary');
                if (eaSummary) {
                    eaSummary.addEventListener('mouseenter', function() { self.ensureAnnotationsHydrated(); }, { once: true });
                    eaSummary.addEventListener('focusin', function() { self.ensureAnnotationsHydrated(); }, { once: true });
                }
            }
            var urlsAcc = document.getElementById('urlsAccordion');
            if (urlsAcc) {
                if (urlsAcc.open) {
                    self.ensureUrlsHydrated();
                } else {
                    urlsAcc.addEventListener('toggle', function() {
                        if (urlsAcc.open) self.ensureUrlsHydrated();
                    });
                }
            }

            self._onInitialChartsPainted = function() {
                if (self._idleHydrationScheduled) return;
                self._idleHydrationScheduled = true;
                var runIdle = function() {
                    self.ensureGeneralSettingsHydrated();
                    self.ensureUrlsHydrated();
                    if (typeof window.requestIdleCallback === 'function') {
                        window.requestIdleCallback(function() {
                            self.ensureVisibleGraphsHydrated();
                            self.ensureAnnotationsHydrated();
                        }, { timeout: 1200 });
                    } else {
                        setTimeout(function() {
                            self.ensureVisibleGraphsHydrated();
                            self.ensureAnnotationsHydrated();
                        }, 350);
                    }
                };
                if (typeof window.requestIdleCallback === 'function') {
                    window.requestIdleCallback(runIdle, { timeout: 600 });
                } else {
                    setTimeout(runIdle, 250);
                }
            };

            self.loadSelectedDateFiles();

            setTimeout(function() {
                self.startLivePolling();
                self.setupVisibilityListener();
                self.syncHostPageTitleAndHeader();
                if (window.autoCommitHubitatAppInstall) {
                    window.autoCommitHubitatAppInstall(self.childId, self.installCommitted);
                }
            }, 0);
        },
        applySubAppTheme: function(themePref) {
            var self = this;
            var resolved = self.applyThemeAttribute(themePref);
            var isDark = (resolved === 'dark');
            var gridColor = isDark ? 'rgba(255, 255, 255, 0.08)' : 'rgba(0, 0, 0, 0.06)';
            var tickColor = isDark ? '#94a3b8' : '#6c757d';
            if (typeof Chart !== 'undefined') {
                Chart.defaults.font.family = 'Roboto, Helvetica, Arial, sans-serif';
                Chart.defaults.font.size = 12;
                Chart.defaults.color = tickColor;
                Chart.defaults.borderColor = gridColor;
            }
        },
        populateFormFields: function() {
            var self = this;
            var fromSelect = document.getElementById('dateFilterFrom');
            var toSelect = document.getElementById('dateFilterTo');
            var customRow = document.getElementById('customDateRangeGroup');
            self.populateDateRangeOptions(fromSelect, toSelect);

            function syncDateRangeState() {
                if (self.currentPreset === 'custom') {
                    if (customRow) customRow.style.display = 'flex';
                    self.currentFromDate = (fromSelect && fromSelect.value) ? fromSelect.value : ((self.cfg.fromDate && self.availableDates.indexOf(self.cfg.fromDate) !== -1) ? self.cfg.fromDate : (self.availableDates[0] || ''));
                    self.currentToDate = (toSelect && toSelect.value) ? toSelect.value : ((self.cfg.toDate && self.availableDates.indexOf(self.cfg.toDate) !== -1) ? self.cfg.toDate : (self.availableDates[self.availableDates.length - 1] || ''));
                } else {
                    if (customRow) customRow.style.display = 'none';
                    var range = self.calculatePresetDates(self.currentPreset);
                    self.currentFromDate = range.from;
                    self.currentToDate = range.to;
                }
                if (fromSelect) fromSelect.value = self.currentFromDate;
                if (toSelect) toSelect.value = self.currentToDate;
            }

            document.getElementById('datePresetSelector').value = self.currentPreset;
            if (fromSelect && self.cfg.fromDate && self.availableDates.indexOf(self.cfg.fromDate) !== -1) fromSelect.value = self.cfg.fromDate;
            if (toSelect && self.cfg.toDate && self.availableDates.indexOf(self.cfg.toDate) !== -1) toSelect.value = self.cfg.toDate;
            syncDateRangeState();

            document.getElementById('granularitySelector').value = self.currentGranularity;
            var smEl = document.getElementById('smoothingSelector');
            if (smEl) smEl.value = self.currentSmoothing || 'off';
            document.getElementById('yScaleSelector').value = self.currentYScale;
            document.getElementById('showTitlesSelector').value = self.showTitles;
            document.getElementById('showStatsSelector').value = self.showStats;
            document.getElementById('syncScrubbingSelector').value = String(self.enableSyncScrub);
            document.getElementById('themeSelector').value = self.currentTheme;
            document.getElementById('zoomPanSelector').value = String(self.enableZoomPan);
            document.getElementById('layoutSelector').value = self.currentLayout;
            document.getElementById('fsHeightInput').value = self.fsHeight;
            if (window.initHubitatPrimeDropdowns) window.initHubitatPrimeDropdowns(document);

            var nameInput = document.getElementById('subAppNameInput');
            if (nameInput) {
                var savedLabel = (self.cfg && self.cfg.label && String(self.cfg.label).trim() !== '') ? String(self.cfg.label).trim() : '';
                var initialName = savedLabel || self.getSuggestedSubAppName();
                nameInput.value = initialName;
                self.userEditedSubAppName = (savedLabel !== '' && savedLabel !== self.getSuggestedSubAppName());
                var initHdrTitleEl = document.getElementById('childViewHeaderTitle');
                if (initHdrTitleEl) initHdrTitleEl.textContent = initialName;
                nameInput.addEventListener('input', function() {
                    var trimmed = nameInput.value.trim();""" + "\n" + """                    self.userEditedSubAppName = (trimmed !== '' && trimmed !== self.getSuggestedSubAppName());
                    var hdrTitleEl = document.getElementById('childViewHeaderTitle');
                    if (hdrTitleEl) hdrTitleEl.textContent = trimmed || self.getSuggestedSubAppName();
                    self.syncHostPageTitleAndHeader();
                    self.onConfigChanged(false);
                });
                nameInput.addEventListener('change', function() {
                    self.syncHostPageTitleAndHeader();
                    self.onConfigChanged(true);
                });
            }

            var heightInput = document.getElementById('fsHeightInput');
            if (heightInput) {
                var postAdjustTimer = null;
                var hasUnrenderedHeightChange = false;
                var heldNonArrowKeys = {};
                var arrowHold = { keyDown: false, repeating: false, dir: 0, accelStartTs: 0, nextStepTs: 0, timer: null };

                var getNowMs = function() {
                    return (typeof performance !== 'undefined' && performance.now) ? performance.now() : Date.now();
                };

                var isAnyInputKeyHeld = function() {
                    if (arrowHold.keyDown) return true;
                    var keys = Object.keys(heldNonArrowKeys);
                    for (var i = 0; i < keys.length; i++) {
                        if (heldNonArrowKeys[keys[i]]) return true;
                    }
                    return false;
                };

                var cancelPostAdjustTimer = function() {
                    if (postAdjustTimer) {
                        clearTimeout(postAdjustTimer);
                        postAdjustTimer = null;
                    }
                };

                var clearHoldRepeatTimer = function() {
                    arrowHold.repeating = false;
                    if (arrowHold.timer) {
                        clearTimeout(arrowHold.timer);
                        arrowHold.timer = null;
                    }
                };

                var applySettledHeightUpdate = function() {
                    cancelPostAdjustTimer();
                    if (!hasUnrenderedHeightChange) return;
                    var raw = String(heightInput.value || '').trim();
                    if (!raw || !/^-?\\d+(\\.\\d+)?\\s*(px|%|vh|rem|em)?\$/i.test(raw)) {
                        return;
                    }
                    hasUnrenderedHeightChange = false;
                    self.fsHeight = self.sanitizeHeight(raw || '320px') || '320px';
                    self.renderAllCharts();
                    self.onConfigChanged(true);
                };

                var schedulePostReleaseRender = function() {
                    cancelPostAdjustTimer();
                    if (!hasUnrenderedHeightChange || isAnyInputKeyHeld()) {
                        return;
                    }
                    postAdjustTimer = setTimeout(function() {
                        postAdjustTimer = null;
                        if (isAnyInputKeyHeld()) return;
                        applySettledHeightUpdate();
                    }, 300);
                };

                var stepHeightOnce = function(dir) {
                    var rawStr = String(heightInput.value || '').trim();
                    var fallbackStr = String(self.fsHeight || '320px').trim();
                    var isPct = /%\\s*\$/.test(rawStr) || (rawStr === '' && /%\\s*\$/.test(fallbackStr));
                    var numMatch = rawStr.match(/-?\\d+(\\.\\d+)?/);
                    var fbMatch = fallbackStr.match(/-?\\d+(\\.\\d+)?/);
                    var curVal = numMatch ? parseFloat(numMatch[0]) : (fbMatch ? parseFloat(fbMatch[0]) : (isPct ? 50 : 320));
                    if (isNaN(curVal)) curVal = isPct ? 50 : 320;

                    var nextFormatted = '320px';
                    var atCap = false;
                    if (isPct) {
                        var rawNextPct = curVal + dir;
                        var clampedPct = Math.max(0, Math.min(100, Math.round(rawNextPct * 10) / 10));
                        atCap = (dir < 0 && clampedPct <= 0) || (dir > 0 && clampedPct >= 100);
                        nextFormatted = ((Math.abs(clampedPct - Math.round(clampedPct)) < 0.001) ? Math.round(clampedPct) : clampedPct) + '%';
                    } else {
                        var clampedPx = Math.max(100, Math.min(10000, Math.round(curVal) + dir));
                        atCap = (dir < 0 && clampedPx <= 100) || (dir > 0 && clampedPx >= 10000);
                        nextFormatted = clampedPx + 'px';
                    }
                    if (heightInput.value !== nextFormatted || self.fsHeight !== nextFormatted) {
                        heightInput.value = nextFormatted;
                        self.fsHeight = nextFormatted;
                        hasUnrenderedHeightChange = true;
                    }
                    return { isPct: isPct, atCap: atCap };
                };

                var releaseArrowHold = function(startDebounce) {
                    clearHoldRepeatTimer();
                    arrowHold.keyDown = false;
                    arrowHold.dir = 0;
                    if (startDebounce) {
                        schedulePostReleaseRender();
                    }
                };

                var computeAcceleratedIntervalMs = function(isPct, stepTs) {
                    var heldSec = Math.max(0, (stepTs - arrowHold.accelStartTs) / 1000);
                    if (isPct) {
                        return Math.max(8, 190 * Math.pow(0.34, heldSec));
                    }
                    return Math.max(0.4, 175 * Math.pow(0.28, heldSec));
                };

                var runHoldRepeatTick = function() {
                    arrowHold.timer = null;
                    if (!arrowHold.keyDown || !arrowHold.repeating) return;
                    if (document.activeElement !== heightInput || document.hidden) {
                        heldNonArrowKeys = {};
                        releaseArrowHold(true);
                        return;
                    }
                    var nowTs = getNowMs();
                    var stepsThisWake = 0;
                    while (nowTs >= arrowHold.nextStepTs && stepsThisWake < 12) {
                        cancelPostAdjustTimer();
                        var res = stepHeightOnce(arrowHold.dir);
                        stepsThisWake++;
                        if (res.atCap) {
                            clearHoldRepeatTimer();
                            return;
                        }
                        arrowHold.nextStepTs += computeAcceleratedIntervalMs(res.isPct, arrowHold.nextStepTs);
                    }
                    if (nowTs > arrowHold.nextStepTs) {
                        arrowHold.nextStepTs = nowTs;
                    }
                    var waitMs = Math.max(0, Math.floor(arrowHold.nextStepTs - getNowMs()));
                    arrowHold.timer = setTimeout(runHoldRepeatTick, waitMs);
                };

                heightInput.addEventListener('keydown', function(e) {
                    cancelPostAdjustTimer();
                    if (e.key !== 'ArrowUp' && e.key !== 'ArrowDown') {
                        if (arrowHold.keyDown) {
                            releaseArrowHold(false);
                        }
                        if (e.key && e.key !== 'Tab' && e.key !== 'Shift' && e.key !== 'Control' && e.key !== 'Alt' && e.key !== 'Meta') {
                            heldNonArrowKeys[e.key] = true;
                        }
                        return;
                    }
                    e.preventDefault();
                    var dir = (e.key === 'ArrowUp') ? 1 : -1;
                    if (arrowHold.keyDown && arrowHold.dir === dir) {
                        return;
                    }
                    clearHoldRepeatTimer();
                    arrowHold.keyDown = true;
                    arrowHold.dir = dir;
                    var firstRes = stepHeightOnce(dir);
                    if (firstRes.atCap) {
                        return;
                    }
                    arrowHold.repeating = true;
                    arrowHold.timer = setTimeout(function() {
                        arrowHold.timer = null;
                        if (!arrowHold.keyDown || !arrowHold.repeating) return;
                        if (document.activeElement !== heightInput || document.hidden) {
                            heldNonArrowKeys = {};
                            releaseArrowHold(true);
                            return;
                        }
                        cancelPostAdjustTimer();
                        var secondRes = stepHeightOnce(arrowHold.dir);
                        if (secondRes.atCap) {
                            clearHoldRepeatTimer();
                            return;
                        }
                        var nowTs = getNowMs();
                        arrowHold.accelStartTs = nowTs;
                        var firstRepeatDelay = computeAcceleratedIntervalMs(secondRes.isPct, nowTs);
                        arrowHold.nextStepTs = nowTs + firstRepeatDelay;
                        arrowHold.timer = setTimeout(runHoldRepeatTick, Math.max(0, Math.floor(firstRepeatDelay)));
                    }, 230);
                });

                heightInput.addEventListener('keyup', function(e) {
                    if (e.key === 'ArrowUp' || e.key === 'ArrowDown') {
                        var relDir = (e.key === 'ArrowUp') ? 1 : -1;
                        if (!arrowHold.keyDown || arrowHold.dir === relDir) {
                            releaseArrowHold(true);
                        }
                        return;
                    }
                    if (e.key && heldNonArrowKeys[e.key]) {
                        delete heldNonArrowKeys[e.key];
                    }
                    schedulePostReleaseRender();
                });

                var onHeightWinBlur = function() {
                    if (!document.getElementById('rcChildPageRoot')) return;
                    heldNonArrowKeys = {};
                    if (arrowHold.keyDown) {
                        releaseArrowHold(true);
                    } else {
                        schedulePostReleaseRender();
                    }
                };
                window.addEventListener('blur', onHeightWinBlur);

                var onHeightVisChange = function() {
                    if (!document.getElementById('rcChildPageRoot')) return;
                    if (document.hidden) {
                        heldNonArrowKeys = {};
                        if (arrowHold.keyDown) {
                            releaseArrowHold(true);
                        } else {
                            schedulePostReleaseRender();
                        }
                    }
                };
                document.addEventListener('visibilitychange', onHeightVisChange);
                if (window._rcMetricHeightListenersCleanup) window._rcMetricHeightListenersCleanup();
                window._rcMetricHeightListenersCleanup = function() {
                    window.removeEventListener('blur', onHeightWinBlur);
                    document.removeEventListener('visibilitychange', onHeightVisChange);
                };

                heightInput.addEventListener('input', function() {
                    if (arrowHold.keyDown) {
                        releaseArrowHold(false);
                    }
                    cancelPostAdjustTimer();
                    var raw = String(heightInput.value || '').trim();
                    if (!raw || !/^-?\\d+(\\.\\d+)?\\s*(px|%|vh|rem|em)?\$/i.test(raw)) {
                        return;
                    }
                    hasUnrenderedHeightChange = true;
                    if (!isAnyInputKeyHeld()) {
                        schedulePostReleaseRender();
                    }
                });

                var commitHeightInput = function() {
                    heldNonArrowKeys = {};
                    releaseArrowHold(false);
                    cancelPostAdjustTimer();
                    var normalized = self.sanitizeHeight(heightInput.value || '320px') || '320px';
                    var valueDiffers = (heightInput.value !== normalized) || (self.fsHeight !== normalized);
                    heightInput.value = normalized;
                    self.fsHeight = normalized;
                    if (hasUnrenderedHeightChange || valueDiffers) {
                        hasUnrenderedHeightChange = false;
                        self.renderAllCharts();
                        self.onConfigChanged(true);
                    }
                };
                heightInput.addEventListener('change', commitHeightInput);
                heightInput.addEventListener('blur', commitHeightInput);
            }

            self.applySubAppTheme(self.currentTheme);
            if (self.setupHubitatThemeObserver) {
                self.setupHubitatThemeObserver();
            }
            if (window.matchMedia) {
                if (window._rcMetricChildMqlCleanup) window._rcMetricChildMqlCleanup();
                var childMql = window.matchMedia('(prefers-color-scheme: dark)');
                var onChildMql = function() {
                    if (!document.getElementById('rcChildPageRoot')) { if (window._rcMetricChildMqlCleanup) window._rcMetricChildMqlCleanup(); return; }
                    if (self.currentTheme === 'auto') {
                        self.applySubAppTheme('auto');
                        self.renderAllCharts();
                    }
                };
                childMql.addEventListener('change', onChildMql);
                window._rcMetricChildMqlCleanup = function() { try { childMql.removeEventListener('change', onChildMql); } catch (eMq) {} };
            }

            document.getElementById('datePresetSelector').addEventListener('change', function(e) {
                self.currentPreset = e.target.value;
                syncDateRangeState();
                self.loadSelectedDateFiles();
                self.onConfigChanged(true);
            });
            if (fromSelect) {
                fromSelect.addEventListener('change', function() {
                    if (toSelect && fromSelect.value > toSelect.value) toSelect.value = fromSelect.value;
                    self.currentFromDate = fromSelect.value;
                    if (toSelect) self.currentToDate = toSelect.value;
                    self.loadSelectedDateFiles();
                    self.onConfigChanged(true);
                });
            }
            if (toSelect) {
                toSelect.addEventListener('change', function() {
                    if (fromSelect && toSelect.value < fromSelect.value) fromSelect.value = toSelect.value;
                    if (fromSelect) self.currentFromDate = fromSelect.value;
                    self.currentToDate = toSelect.value;
                    self.loadSelectedDateFiles();
                    self.onConfigChanged(true);
                });
            }
            document.getElementById('themeSelector').addEventListener('change', function(e) {
                self.currentTheme = e.target.value;
                self.applySubAppTheme(self.currentTheme);
                self.renderAllCharts();
                self.onConfigChanged(true);
            });

            var fieldMap = {
                granularitySelector: function(v) { self.currentGranularity = v; },
                smoothingSelector: function(v) { self.currentSmoothing = self.sanitizeSmoothing ? self.sanitizeSmoothing(v) : v; },""" + "\n" + """                yScaleSelector: function(v) { self.currentYScale = v; },
                showTitlesSelector: function(v) { self.showTitles = v; },
                showStatsSelector: function(v) { self.showStats = v; },
                syncScrubbingSelector: function(v) {
                    self.enableSyncScrub = (v === 'true');
                    if (!self.enableSyncScrub && self.clearSyncScrub) self.clearSyncScrub(null);
                },
                zoomPanSelector: function(v) { self.enableZoomPan = (v === 'true'); },
                layoutSelector: function(v) { self.currentLayout = v; }
            };
            Object.keys(fieldMap).forEach(function(id) {
                var el = document.getElementById(id);
                if (el) {
                    el.addEventListener('change', function() {
                        fieldMap[id](el.value);
                        if (id === 'granularitySelector') {
                            self.loadSelectedDateFiles();
                        } else if (id === 'zoomPanSelector' && self.enableZoomPan) {
                            self.ensureZoomLibsLoaded(function() {
                                self.renderAllCharts();
                            });
                        } else {
                            self.renderAllCharts();
                        }
                        self.onConfigChanged(true);
                    });
                }
            });
        },
        setupWindowResizeListener: function() {
            var self = this;
            if (window._rcMetricResizeCleanup) window._rcMetricResizeCleanup();
            var resizeTimer = null;
            var onWinResize = function() {
                if (self._pageUnloading || !document.getElementById('rcChildPageRoot')) {
                    if (!document.getElementById('rcChildPageRoot') && window._rcMetricResizeCleanup) window._rcMetricResizeCleanup();
                    return;
                }
                if (resizeTimer) clearTimeout(resizeTimer);
                resizeTimer = setTimeout(function() {
                    resizeTimer = null;
                    if (self.renderAllCharts) self.renderAllCharts();
                }, 100);
            };
            window.addEventListener('resize', onWinResize);
            var topWin = null;
            try {
                if (window.top && window.top !== window) {
                    topWin = window.top;
                    topWin.addEventListener('resize', onWinResize);
                }
            } catch (eTop) { topWin = null; }
            var cleanupResize = function() {
                if (resizeTimer) clearTimeout(resizeTimer);
                window.removeEventListener('resize', onWinResize);
                window.removeEventListener('pagehide', cleanupResize);
                window.removeEventListener('beforeunload', cleanupResize);
                if (topWin) {
                    try { topWin.removeEventListener('resize', onWinResize); } catch (eRm) {}
                }
            };
            window._rcMetricResizeCleanup = cleanupResize;
            window.addEventListener('pagehide', cleanupResize);
            window.addEventListener('beforeunload', cleanupResize);
        },
        renderUrls: function() {
            var self = this;
            var u = self.urls || {};
            document.getElementById('childSvgFull').value = window.location.origin + (u.svgUrl || '');
            document.getElementById('childSvgCompact').value = window.location.origin + (u.compactSvgUrl || '');
            document.getElementById('childFsFull').value = window.location.origin + (u.fullscreenUrl || '');
            document.getElementById('childFsCompact').value = window.location.origin + (u.compactFullscreenUrl || '');
        },
        setupCopyButtons: function() {
            document.querySelectorAll('.btn-copy-url').forEach(function(btn) {
                btn.addEventListener('click', function(e) {
                    e.preventDefault();
                    var inp = document.getElementById(btn.getAttribute('data-target'));
                    if (!inp) return;
                    inp.select();
                    if (navigator.clipboard && window.isSecureContext) {
                        navigator.clipboard.writeText(inp.value);
                    } else {
                        document.execCommand('copy');
                    }
                    var orig = btn.getAttribute('data-orig-html') || btn.innerHTML;
                    btn.setAttribute('data-orig-html', orig);
                    btn.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-check"></span><span class="p-button-label">Copied!</span>';
                    setTimeout(function() {
                        btn.innerHTML = orig;
                    }, 1500);
                });
            });
        },
        onConfigChanged: function(immediate) {
            var self = this;
            if (self.updateChildAccordionBadges) self.updateChildAccordionBadges();
            if (self._saveTimer) {
                clearTimeout(self._saveTimer);
                self._saveTimer = null;
            }
            if (immediate) {
                self.saveConfigNow();
            } else {
                self._saveTimer = setTimeout(function() {
                    self._saveTimer = null;
                    self.saveConfigNow();
                }, 150);
            }
        },
        saveConfigNow: async function() {
            var self = this;
            if (self._isSaving) {
                self._pendingSave = true;
                return;
            }
            self._isSaving = true;

            var payload = self.buildViewConfigPayload();

            try {
                var resp = await fetch(self.apiUpdatePath, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json' },
                    body: JSON.stringify(payload)
                });
                var data = await resp.json();
                if (resp.ok && data && data.success) {
                    self.cfg = data.config;
                    self.urls = data.urls;
                    if (self._urlsHydrated) self.renderUrls();
                    if (self.updateChildAccordionBadges) self.updateChildAccordionBadges();
                }
            } catch (err) {
                if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Failed saving Graph configuration:', err && err.message ? err.message : err);
            } finally {
                self._isSaving = false;
                if (self._pendingSave) {
                    self._pendingSave = false;
                    self.saveConfigNow();
                }
            }
        }
        """)
    }
}

String getSharedChartEndpointConfigJs() {
    return getCachedChildStaticString("sharedChartEndpointConfigJs") {
        stripLibraryMarkers("""
        classifyAnnotationKey: function(rawLabel) {
            var lower = String(rawLabel || '').trim().toLowerCase();
            if (!lower) return null;
            if (lower.indexOf('reboot') !== -1) return 'reboot';
            if (lower.indexOf('local') !== -1 && lower.indexOf('backup') !== -1) return 'local_backup';
            if (lower.indexOf('backup') !== -1 && lower.indexOf('fail') !== -1) return 'backup_fail';
            if (lower.indexOf('backup') !== -1) return 'backup';
            if (lower.indexOf('ethernet') !== -1 && lower.indexOf('off') !== -1) return 'eth_off';
            if (lower.indexOf('ethernet') !== -1 && lower.indexOf('on') !== -1) return 'eth_on';
            if (lower.indexOf('wifi') !== -1 && lower.indexOf('off') !== -1) return 'wifi_off';
            if (lower.indexOf('wifi') !== -1 && lower.indexOf('on') !== -1) return 'wifi_on';
            if (lower.indexOf('zigbee') !== -1 && lower.indexOf('off') !== -1) return 'zigbee_off';
            if (lower.indexOf('zigbee') !== -1 && lower.indexOf('on') !== -1) return 'zigbee_on';
            if (lower.indexOf('zwave') !== -1 && lower.indexOf('off') !== -1) return 'zwave_off';
            if (lower.indexOf('zwave') !== -1 && lower.indexOf('on') !== -1) return 'zwave_on';
            if (lower.indexOf('matter') !== -1 && lower.indexOf('off') !== -1) return 'matter_off';
            if (lower.indexOf('matter') !== -1 && lower.indexOf('on') !== -1) return 'matter_on';
            if (lower.indexOf('mode') === 0 || lower.indexOf('mode =') !== -1 || lower.indexOf('mode=') !== -1) {
                var modeSlug = lower.replace(/^mode\\s*=?\\s*/, '').trim().replace(/[^a-z0-9\u00C0-\u024F]+/g, '_').replace(/^_+|_+\$/g, '');
                if (modeSlug && this.annotationCatalog && this.annotationCatalog['mode_' + modeSlug]) {
                    return 'mode_' + modeSlug;
                }
                var catKeys = this.annotationCatalog ? Object.keys(this.annotationCatalog) : [];
                for (var mk = 0; mk < catKeys.length; mk++) {
                    if (catKeys[mk].indexOf('mode_') === 0) return catKeys[mk];
                }
            }
            return 'update';
        },
        sanitizeHeight: function(val) {
            if (val === undefined || val === null) return '';
            var trimmed = String(val).trim();
            if (!trimmed) return '';
            var m = trimmed.match(/^(-?\\d+(?:\\.\\d+)?)\\s*(px|%|vh|rem|em)?\$/i);
            if (m) {
                var num = parseFloat(m[1]);
                if (isNaN(num)) return '320px';
                var unit = (m[2] || 'px').toLowerCase();
                if (unit === '%') {
                    var clampedPct = Math.max(0, Math.min(100, num));
                    var cleanPct = (Math.abs(clampedPct - Math.round(clampedPct)) < 0.001) ? Math.round(clampedPct) : Number(clampedPct.toFixed(1));
                    return cleanPct + '%';
                }
                if (unit === 'px') {
                    var clampedPx = Math.max(100, Math.min(10000, Math.round(num)));
                    return clampedPx + 'px';
                }
                if (unit === 'vh') {
                    var clampedVh = Math.max(0, Math.min(100, Math.round(num)));
                    return clampedVh + 'vh';
                }
                return Math.max(1, Math.min(1000, Math.round(num))) + unit;
            }
            return '320px';
        },
        sanitizeHexColor: function(val, fallback) {
            if (val && /^#[0-9a-fA-F]{6}\$/.test(String(val).trim())) {
                return String(val).trim();
            }
            return fallback || '#007bff';
        },
        getDefaultColor: function(k) {
            var defaults = { freeOs: '#007bff', cpuAvg: '#dc3545', totalJava: '#17a2b8', freeJava: '#28a745', directJava: '#6f42c1', dbSize: '#fd7e14', storageSize: '#6610f2', gatewayPing: '#0dcaf0', packetLoss: '#dc3545', pingJitter: '#ffc107', uptime: '#20c997', temp: '#e83e8c' };
            return defaults[k] || '#007bff';
        },
        populateDateRangeOptions: function(fromSelect, toSelect) {
            if (!fromSelect || !toSelect || !this.availableDates) return;
            fromSelect.innerHTML = '';
            toSelect.innerHTML = '';
            this.availableDates.forEach(function(d) {
                var o1 = document.createElement('option'); o1.value = d; o1.textContent = d; fromSelect.appendChild(o1);
                var o2 = document.createElement('option'); o2.value = d; o2.textContent = d; toSelect.appendChild(o2);
            });
        },
        calculatePresetDates: function(preset) {
            if (!this.availableDates || this.availableDates.length === 0) return { from: '', to: '' };
            var latest = this.availableDates[this.availableDates.length - 1];
            var parts = latest.split('-');
            var latestDate = new Date(parts[0], parts[1] - 1, parts[2]);
            var fromDate = new Date(latestDate.getTime());
            if (preset === 'week') fromDate.setDate(fromDate.getDate() - 6);
            else if (preset === 'month') fromDate.setMonth(fromDate.getMonth() - 1);
            else if (preset === 'year') fromDate.setFullYear(fromDate.getFullYear() - 1);
            var y = fromDate.getFullYear();
            var m = String(fromDate.getMonth() + 1).padStart(2, '0');
            var d = String(fromDate.getDate()).padStart(2, '0');
            var fromStr = y + '-' + m + '-' + d;
            var filtered = this.availableDates.filter(function(dt) { return dt >= fromStr && dt <= latest; });
            return { from: filtered.length > 0 ? filtered[0] : this.availableDates[0], to: latest };
        },
        onLivePointPolled: async function() {
            var self = this;
            var latestAvailableDate = (self.availableDates && self.availableDates.length > 0) ? self.availableDates[self.availableDates.length - 1] : '';
            var includesLatestDate = (self.currentPreset !== 'custom') || (!latestAvailableDate) || (self.currentToDate >= latestAvailableDate);

            if (includesLatestDate) {
                var liveEpoch = (self.liveMetrics && Number(self.liveMetrics.epoch) > 0) ? Number(self.liveMetrics.epoch) : Date.now();
                var liveAnnotation = (self.liveMetrics && self.liveMetrics.annotation) ? String(self.liveMetrics.annotation) : '';

                var newPoint = self.normalizePoint({
                    epoch: liveEpoch,
                    freeOs: self.liveMetrics.freeOs,
                    cpuAvg: self.liveMetrics.cpuAvg,
                    totalJava: self.liveMetrics.totalJava,
                    freeJava: self.liveMetrics.freeJava,
                    directJava: self.liveMetrics.directJava,
                    dbSize: self.liveMetrics.dbSize,
                    storageSize: self.liveMetrics.storageSize,
                    gatewayPing: self.liveMetrics.gatewayPing,
                    packetLoss: self.liveMetrics.packetLoss || 0.0,
                    pingJitter: self.liveMetrics.pingJitter || 0.0,
                    uptime: self.liveMetrics.uptime,
                    temp: self.liveMetrics.temp,
                    annotation: liveAnnotation
                });
                if (!newPoint) return;

                var lastLoaded = self.loadedDataPoints.length > 0 ? self.loadedDataPoints[self.loadedDataPoints.length - 1] : null;
                if (lastLoaded && Math.floor(Number(lastLoaded.epoch || 0) / 60000) === Math.floor(Number(newPoint.epoch || 0) / 60000)) {
                    if (!newPoint.annotation && lastLoaded.annotation) {
                        newPoint.annotation = lastLoaded.annotation;
                    }
                    self.loadedDataPoints[self.loadedDataPoints.length - 1] = newPoint;
                } else {
                    self.loadedDataPoints.push(newPoint);
                }

                if (self.renderAllCharts) self.renderAllCharts();
            }
        },
        computeYAxisConfig: function(k, allRawValues, gridColor, tickColor) {
            var yAxisConfig = {
                grid: { color: gridColor },
                ticks: { color: tickColor },
                min: 0,
                beginAtZero: true
            };
            var hasData = Boolean(allRawValues && allRawValues.length > 0);
            var minVal = 0, maxVal = 0;
            if (hasData) {
                minVal = allRawValues[0];
                maxVal = allRawValues[0];
                for (var vIdx = 1; vIdx < allRawValues.length; vIdx++) {
                    var v = allRawValues[vIdx];
                    if (v < minVal) minVal = v;
                    if (v > maxVal) maxVal = v;
                }
            }
            if (this.currentYScale === 'adjusted' && hasData) {
                var cappedMaxForSpan = (k === 'cpuAvg') ? Math.min(4.0, maxVal) : maxVal;
                var cappedMinForSpan = (k === 'cpuAvg') ? Math.min(4.0, minVal) : minVal;
                var span = (cappedMaxForSpan - cappedMinForSpan) || (cappedMaxForSpan === 0 ? 1 : Math.abs(cappedMaxForSpan * 0.2));
                yAxisConfig.min = Math.max(0, cappedMinForSpan - (span * 0.10));
                yAxisConfig.max = cappedMaxForSpan + (span * 0.10);
                yAxisConfig.beginAtZero = false;
            }
            var rawMaxVal = hasData ? maxVal : 0;
            var roundStep = function(val) { return Math.round(val * 10000) / 10000; };
            var stepMap = {
                freeOs: 50,
                cpuAvg: 0.1,
                totalJava: 50,
                freeJava: 25,
                directJava: 5,
                dbSize: 5,
                storageSize: rawMaxVal <= 2 ? 0.1 : (rawMaxVal <= 10 ? 0.5 : 1.0),
                gatewayPing: 1,
                packetLoss: 1,
                pingJitter: rawMaxVal > 10 ? 5 : 1,
                uptime: 86400,
                temp: (this.isFahrenheitScale && this.isFahrenheitScale() && hasData && (maxVal - minVal) > 25) ? 10 : 5
            };
            var customStep = stepMap[k];
            if (customStep) {
                if (this.currentYScale === 'adjusted' && hasData) {
                    yAxisConfig.min = roundStep(Math.floor(yAxisConfig.min / customStep) * customStep);
                    yAxisConfig.max = roundStep(Math.ceil(yAxisConfig.max / customStep) * customStep);
                } else if (hasData) {
                    yAxisConfig.min = 0;
                    yAxisConfig.max = roundStep(Math.ceil((rawMaxVal * 1.05) / customStep) * customStep) || customStep;
                }
                if (k === 'cpuAvg') {
                    if (this.currentYScale === 'adjusted' && hasData) {
                        yAxisConfig.max = Math.min(4.0, Math.max(customStep, yAxisConfig.max));
                        yAxisConfig.min = Math.min(roundStep(yAxisConfig.max - customStep), Math.max(0, yAxisConfig.min));
                    } else {
                        yAxisConfig.min = 0;
                        yAxisConfig.max = 4.0;
                    }
                }
                var axisSpan = (yAxisConfig.max !== undefined ? yAxisConfig.max : rawMaxVal) - (yAxisConfig.min || 0);
                var tickStep = (axisSpan > 0 && (axisSpan / customStep) > 100)
                    ? roundStep(customStep * Math.ceil((axisSpan / customStep) / 20))
                    : customStep;
                yAxisConfig.ticks = Object.assign(yAxisConfig.ticks || {}, { stepSize: tickStep, color: tickColor });
            }
            return yAxisConfig;
        },
        sanitizeCols: function(raw) {
            var n = parseInt(String(raw || '1').trim(), 10);
            if (isNaN(n) || n < 1) return 1;
            if (n > 10) return 10;
            return n;
        },
        sanitizeSmoothing: function(raw) {
            var s = String(raw || 'off').trim().toLowerCase();
            return (s === 'light' || s === 'medium' || s === 'high') ? s : 'off';
        },
        applyEndpointConfigOrParams: function(defaultMetrics) {
            var params = new URLSearchParams(window.location.search);
            var cfg = this.savedConfig;
            if (cfg && cfg.id !== undefined) {
                this.activeMetrics = Array.isArray(cfg.metrics) ? cfg.metrics : String(cfg.metrics !== undefined ? cfg.metrics : (defaultMetrics || '')).split(',').filter(Boolean);
                this.currentPreset = cfg.preset || 'month';
                this.currentGranularity = cfg.granularity || '60';
                this.currentSmoothing = this.sanitizeSmoothing(cfg.smoothing || 'off');
                this.currentYScale = cfg.yScale || 'adjusted';
                this.currentAnnotation = cfg.annotation || 'true';
                this.showTitles = cfg.showTitles || 'true';
                this.showStats = cfg.showStats || 'true';
                this.currentTheme = cfg.theme || 'auto';
                this.layoutCols = String(this.sanitizeCols(cfg.cols || '1'));
                this.customHeight = this.sanitizeHeight(cfg.height || '');
                this.currentFromDate = cfg.fromDate || '';
                this.currentToDate = cfg.toDate || '';
                this.enableZoomPan = (String(cfg.zoom) === 'true');
                this.enableSyncScrub = (String(cfg.syncScrub) !== 'false');
                this.metricColors = cfg.colors || {};
                this.metricCustomLabels = cfg.labels || {};
                if (cfg.annVis) this.annotationVisibility = Object.assign(this.annotationVisibility, cfg.annVis);
                if (cfg.annColors) this.annotationColors = Object.assign(this.annotationColors, cfg.annColors);
                if (cfg.annLabels) this.annotationCustomLabels = Object.assign(this.annotationCustomLabels, cfg.annLabels);
            } else {
                this.activeMetrics = (params.has('metrics') ? params.get('metrics') : (defaultMetrics || '')).split(',').filter(Boolean);
                this.currentPreset = params.get('preset') || 'month';
                this.currentGranularity = params.get('granularity') || '60';
                this.currentSmoothing = this.sanitizeSmoothing(params.get('smoothing') || 'off');
                this.currentYScale = params.get('yScale') || 'adjusted';
                this.currentAnnotation = params.get('annotation') || 'true';
                this.showTitles = params.get('showTitles') || 'true';
                this.showStats = params.get('showStats') || 'true';
                this.currentTheme = params.get('theme') || 'auto';
                this.layoutCols = String(this.sanitizeCols(params.get('cols') || '1'));
                this.customHeight = this.sanitizeHeight(params.get('height') || '');
                this.currentFromDate = params.get('fromDate') || '';
                this.currentToDate = params.get('toDate') || '';
                this.enableZoomPan = (params.get('zoom') === 'true');
                this.enableSyncScrub = params.has('syncScrub') ? (params.get('syncScrub') === 'true') : true;
                var parseParamJson = function(paramKey) {
                    if (!params.has(paramKey)) return {};
                    var rawVal = params.get(paramKey);
                    if (!rawVal) return {};
                    try {
                        var parsed = JSON.parse(rawVal);
                        if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) return parsed;
                    } catch (e1) {
                        try {
                            var parsed2 = JSON.parse(decodeURIComponent(rawVal));
                            if (parsed2 && typeof parsed2 === 'object' && !Array.isArray(parsed2)) return parsed2;
                        } catch (e2) {}
                    }
                    return {};
                };
                this.metricColors = parseParamJson('colors');
                this.metricCustomLabels = parseParamJson('labels');
                Object.assign(this.annotationVisibility, parseParamJson('annVis'));
                Object.assign(this.annotationColors, parseParamJson('annColors'));
                Object.assign(this.annotationCustomLabels, parseParamJson('annLabels'));
            }
            if (this.currentPreset !== 'custom') {
                var range = this.calculatePresetDates(this.currentPreset);
                this.currentFromDate = range.from;
                this.currentToDate = range.to;
            }
        },
        setupAnnotationsState: function() {
            var self = this;
            var allKeys = Object.keys(self.annotationCatalog);
            self.annotationVisibility = self.annotationVisibility || {};
            self.annotationColors = self.annotationColors || {};
            self.annotationCustomLabels = self.annotationCustomLabels || {};
            allKeys.forEach(function(k) {
                if (self.annotationVisibility[k] === undefined) self.annotationVisibility[k] = true;
            });
        },
        ensureZoomLibsLoaded: function(cb) {
            if (!this.enableZoomPan) {
                if (cb) cb();
                return;
            }
            loadScriptChain([
                'https://cdn.jsdelivr.net/npm/hammerjs@2.0.8/hammer.min.js',
                'https://cdn.jsdelivr.net/npm/chartjs-plugin-zoom@2.0.1/dist/chartjs-plugin-zoom.min.js'
            ], cb, true);
        },
        """)
    }
}