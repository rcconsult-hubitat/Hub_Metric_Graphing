library(
    name: "HubMetricGraphingViewEditorHTML",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    category: "Utility",
    description: "Sub-App Editor Page HTML, Graph Settings Accordions, and Shared Editor Methods JS for Hub Metric Graphing Graph."
)

String getSharedChartPreloadLinks(Boolean includeZoom = false) {
    String zoomPreloads = includeZoom ? stripLibraryMarkers("""
        <link rel="preload" href="https://cdn.jsdelivr.net/npm/hammerjs@2.0.8/hammer.min.js" as="script" integrity="sha384-Cs3dgUx6+jDxxuqHvVH8Onpyj2LF1gKZurLDlhqzuJmUqVYMJ0THTWpxK5Z086Zm" crossorigin="anonymous">
        <link rel="preload" href="https://cdn.jsdelivr.net/npm/chartjs-plugin-zoom@2.0.1/dist/chartjs-plugin-zoom.min.js" as="script" integrity="sha384-zPzbVRXfR492Sd5D+HydTYCxxgHAfgVO8KERbLlpeH5unsmbAEXrscGUUqLZG9BM" crossorigin="anonymous">
    """) : ""
    return stripLibraryMarkers("""
        <link rel="preconnect" href="https://cdn.jsdelivr.net" crossorigin>
        <link rel="preconnect" href="https://cdnjs.cloudflare.com" crossorigin>
        <link rel="preload" href="https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js" as="script" integrity="sha384-JUh163oCRItcbPme8pYnROHQMC6fNKTBWtRG3I3I0erJkzNgL7uxKlNwcrcFKeqF" crossorigin="anonymous">
        <link rel="preload" href="https://cdnjs.cloudflare.com/ajax/libs/chartjs-plugin-annotation/3.0.1/chartjs-plugin-annotation.min.js" as="script" integrity="sha512-Hn1w6YiiFw6p6S2lXv6yKeqTk0PLVzeCwWY9n32beuPjQ5HLcvz5l2QsP+KilEr1ws37rCTw3bZpvfvVIeTh0Q==" crossorigin="anonymous">
        ${zoomPreloads}
    """)
}

String getSubAppJsPrelude() {
    return getCachedChildStaticString("subAppJsPrelude") {
        stripLibraryMarkers("""
var CDN_SRI_MAP = {
'https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js': 'sha384-JUh163oCRItcbPme8pYnROHQMC6fNKTBWtRG3I3I0erJkzNgL7uxKlNwcrcFKeqF',
'https://cdnjs.cloudflare.com/ajax/libs/chartjs-plugin-annotation/3.0.1/chartjs-plugin-annotation.min.js': 'sha512-Hn1w6YiiFw6p6S2lXv6yKeqTk0PLVzeCwWY9n32beuPjQ5HLcvz5l2QsP+KilEr1ws37rCTw3bZpvfvVIeTh0Q==',
'https://cdn.jsdelivr.net/npm/hammerjs@2.0.8/hammer.min.js': 'sha384-Cs3dgUx6+jDxxuqHvVH8Onpyj2LF1gKZurLDlhqzuJmUqVYMJ0THTWpxK5Z086Zm',
'https://cdn.jsdelivr.net/npm/chartjs-plugin-zoom@2.0.1/dist/chartjs-plugin-zoom.min.js': 'sha384-zPzbVRXfR492Sd5D+HydTYCxxgHAfgVO8KERbLlpeH5unsmbAEXrscGUUqLZG9BM'
};
function loadScriptChain(urls, callback, skipReadyFlag) {
var list = Array.isArray(urls) ? urls.filter(Boolean) : [];
if (list.length === 0) {
if (!skipReadyFlag) window._rcMetricChartLibsReady = true;
if (callback) callback();
return;
}
var remaining = 0, finished = false;
function markOneDone() {
if (finished) return;
remaining--;
if (remaining <= 0) {
finished = true;
if (!skipReadyFlag) window._rcMetricChartLibsReady = true;
if (callback) callback();
}
}
for (var i = 0; i < list.length; i++) {
(function(currentUrl) {
var existing = document.querySelector('script[src="' + currentUrl + '"]');
if (existing && existing.getAttribute('data-loaded') === 'true') {
return;
}
remaining++;
if (existing) {
existing.addEventListener('load', markOneDone, { once: true });
existing.addEventListener('error', markOneDone, { once: true });
return;
}
var s = document.createElement('script');
s.src = currentUrl;
s.async = false;
if (CDN_SRI_MAP[currentUrl]) {
s.crossOrigin = 'anonymous';
s.integrity = CDN_SRI_MAP[currentUrl];
}
s.setAttribute('data-loading', 'true');
s.onload = function() {
s.removeAttribute('data-loading');
s.setAttribute('data-loaded', 'true');
markOneDone();
};
s.onerror = function() {
s.removeAttribute('data-loading');
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Failed loading script:', currentUrl);
markOneDone();
};
document.head.appendChild(s);
})(list[i]);
}
if (remaining === 0) {
finished = true;
if (!skipReadyFlag) window._rcMetricChartLibsReady = true;
if (callback) callback();
}
}
""")
    }
}

String getSubAppCssBlock() {
    return getCachedChildStaticString("subAppCssBlock") {
        stripLibraryMarkers("""
        .rc-settings-grid {
            display: grid;
            grid-template-columns: 1fr;
            gap: 1rem;
            align-items: start;
        }
        .rc-settings-left, .rc-settings-right {
            display: flex;
            flex-direction: column;
            gap: 1rem;
        }
        details.hubitat-accordion.rc-sub-accordion > summary {
            padding: 0.75rem 1rem;
            font-size: 1rem;
            font-weight: 600;
            background: var(--surface-ground, rgba(128, 128, 128, 0.06));
            border-radius: var(--border-radius, 0.5rem);
        }
        details.hubitat-accordion.rc-sub-accordion[open] > summary {
            border-bottom: 1px solid var(--surface-border, var(--border-color));
            border-bottom-left-radius: 0;
            border-bottom-right-radius: 0;
            padding-bottom: 0.75rem;
            margin-bottom: 0;
        }
        details.hubitat-accordion.rc-sub-accordion > .rc-accordion-body {
            padding: 1.25rem;
        }
        details.hubitat-accordion > summary .hubitat-summary-right .rc-meta-pill {
            max-width: 100%;
            white-space: normal;
            text-align: center;
        }
        #generalSettingsAccordion > .rc-accordion-body, #urlsAccordion .rc-urls-fields {
            gap: 1.25rem !important;
        }
        .rc-cfg-field {
            display: flex;
            flex-direction: column;
            gap: 0;
            width: 100%;
        }
        .rc-cfg-field > label {
            font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif);
            font-size: 1rem;
            font-weight: 600;
            color: var(--text-primary);
            margin: 0 0 0.375rem 0 !important;
            padding: 0 0 0 0.25rem !important;
            display: flex;
            align-items: center;
            line-height: 1.4;
        }
        #subAppNameInput, #fsHeightInput, #childSvgFull, #childSvgCompact, #childFsFull, #childFsCompact {
            height: 2.75rem !important;
            min-height: 2.75rem !important;
            padding: 0.5rem 1rem !important;
            font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important;
            font-size: 1rem !important;
            border-radius: 1.5rem !important;
            box-sizing: border-box !important;
        }
        .rc-date-range-inline {
            display: flex;
            align-items: center;
            gap: 0.5rem;
            margin-top: 0.5rem;
            padding: 0.5rem 0.75rem;
            background-color: var(--surface-card, var(--bg-primary));
            border: 1px solid var(--surface-border, var(--border-color));
            border-radius: var(--border-radius, 0.5rem);
        }
        .rc-date-range-inline .p-dropdown {
            flex: 1 1 0;
            min-width: 0;
        }
        #chartsLoadingSpinner {
            display: flex;
            flex-direction: column;
            align-items: center;
            justify-content: center;
            text-align: center;
            width: 100%;
            min-height: 180px;
            padding: 0.75rem 1rem 2.25rem 1rem;
            gap: 1rem;
            box-sizing: border-box;
        }
        #chartsLoadingSpinner .rc-loading-text {
            font-size: 1rem;
            line-height: 1.4;
            font-weight: 400;
            color: var(--text-color, var(--text-primary));
        }
        #chartsLoadingSpinner .fa-spinner {
            font-size: 1.5rem !important;
        }
        .metric-item-row {
            display: flex;
            align-items: center;
            justify-content: space-between;
            flex-wrap: nowrap;
            gap: 0.5rem;
            min-height: 2.75rem;
            padding: 0.5rem 0.75rem;
            margin-bottom: 0;
            border: 1px solid var(--surface-border, var(--border-color));
            border-radius: var(--border-radius, 0.5rem);
            background-color: var(--surface-card, var(--bg-primary));
            cursor: grab;
            user-select: none;
            box-sizing: border-box;
            box-shadow: none !important;
            transition: background-color 0.15s ease, border-color 0.15s ease;
        }
        .metric-item-row:hover {
            background-color: var(--surface-hover, rgba(0, 0, 0, 0.03));
        }
        .metric-item-row.dragging { opacity: 0.45; border: 1px dashed var(--primary-color, #3f51b5); }
        .metric-item-row.drag-over { border-top: 2px solid var(--primary-color, #3f51b5); }
        .metric-item-left { display: flex; align-items: center; gap: 0.75rem; flex: 1 1 auto; min-width: 0; }
        .metric-item-row .p-inputswitch { margin-right: 0; flex-shrink: 0; }
        input.p-inputtext.metric-title-input, .metric-title-input {
            height: 2.4rem !important;
            min-height: 2.4rem !important;
            padding: 0.375rem 0.875rem !important;
            font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important;
            font-size: 1rem !important;
            flex: 1 1 auto !important;
            min-width: 140px !important;
            box-sizing: border-box !important;
        }
        .rc-sensor-mini-btn {
            font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important;
            font-size: 1rem !important;
            padding: 0 1rem !important;
            height: 2.4rem !important;
            min-height: 2.4rem !important;
            white-space: nowrap !important;
            width: auto !important;
            min-width: 0 !important;
        }
        input.metric-color-input {
            -webkit-appearance: none;
            -moz-appearance: none;
            appearance: none;
            width: 26px !important;
            height: 26px !important;
            min-width: 26px !important;
            max-width: 26px !important;
            border: 1px solid var(--surface-border, var(--border-color)) !important;
            border-radius: 50% !important;
            padding: 0 !important;
            margin: 0 2px !important;
            cursor: pointer;
            background: transparent !important;
            flex-shrink: 0;
            overflow: hidden;
        }
        input.metric-color-input::-webkit-color-swatch-wrapper { padding: 0 !important; }
        input.metric-color-input::-webkit-color-swatch { border: none !important; border-radius: 50% !important; }
        input.metric-color-input::-moz-color-swatch { border: none !important; border-radius: 50% !important; }
        .metric-order-tag {
            font-size: 0.75rem !important;
            font-weight: 600 !important;
            color: var(--text-color-secondary, var(--text-secondary)) !important;
            min-width: 22px;
            text-align: right;
        }
        .drag-handle {
            color: var(--text-color-secondary, var(--text-secondary));
            font-size: 0.875rem;
            line-height: 1;
            margin-right: 2px;
            cursor: grab;
        }
        .chart-card-main {
            position: relative;
            background: var(--surface-card, var(--bg-primary));
            border-radius: var(--border-radius, 0.5rem);
            padding: 1rem;
            margin-bottom: 1rem;
            border: 1px solid var(--surface-border, var(--border-color));
            box-shadow: none;
            min-width: 0;
            box-sizing: border-box;
            transition: border-color 0.15s ease, opacity 0.15s ease;
        }
        .chart-card-main.dragging { opacity: 0.45; border: 1px dashed var(--primary-color, #3f51b5); }
        .chart-card-main.drag-over { border-top: 2px solid var(--primary-color, #3f51b5); }
        .chart-card-drag-handle {
            position: absolute;
            top: 0.5rem;
            left: 0.75rem;
            z-index: 10;
            color: var(--text-color-secondary, var(--text-secondary));
            font-size: 1rem;
            line-height: 1;
            padding: 0.25rem 0.375rem;
            border-radius: 0.375rem;
            cursor: grab;
            user-select: none;
            transition: color 0.15s ease, background-color 0.15s ease;
        }
        .chart-card-drag-handle:hover {
            color: var(--text-color, var(--text-primary));
            background-color: var(--surface-hover, rgba(0, 0, 0, 0.05));
        }
        .chart-card-drag-handle:active {
            cursor: grabbing;
        }
        .chart-card-header {
            display: flex;
            justify-content: center;
            text-align: center;
            align-items: center;
            width: 100%;
            min-width: 0;
            padding: 0 1.75rem;
            box-sizing: border-box;
            overflow-wrap: anywhere;
            gap: 0.5rem;
            margin-bottom: 0.5rem;
            font-weight: 600 !important;
            font-size: 1rem !important;
            color: var(--text-color, var(--text-primary)) !important;
        }
        .rc-chart-footer { display: flex; justify-content: space-between; align-items: center; margin-top: 0.5rem; flex-wrap: wrap; gap: 0.5rem; }
        .rc-chart-badges { display: flex; gap: 0.5rem; flex-wrap: wrap; margin-left: auto; }
        .rc-chart-canvas-wrap { position: relative; height: 260px; max-height: 260px; width: 100%; }
        .rc-smoothing-help-popup { width: 400px !important; max-width: calc(100vw - 24px) !important; }
        .ann-group-section {
            display: flex;
            flex-direction: column;
            gap: 0.5rem;
            padding: 0.75rem;
            border: 1px solid var(--surface-border, var(--border-color));
            border-radius: var(--border-radius, 0.5rem);
            background-color: var(--surface-ground, rgba(128, 128, 128, 0.06));
        }
        .ann-group-header {
            display: flex;
            align-items: center;
            gap: 0.5rem;
            font-size: 0.75rem;
            font-weight: 700;
            text-transform: uppercase;
            letter-spacing: 0.03em;
            color: var(--text-color-secondary, var(--text-secondary));
            padding-left: 0.25rem;
        }
        """)
    }
}

String getChildEditorBundleJs() {
    String modeSuffix = (parent?.getModeAnnotationCatalogEntries()?.keySet()?.join("_") ?: "")
    return getCachedChildStaticString("childEditorBundleJs_${modeSuffix}") {
        Map pBoot = parent?.getChildSharedJsBlocks() ?: [:]
        StringBuilder b = new StringBuilder(49152)
        b.append(pBoot.jsPrelude ?: "")
        b.append("\n")
        b.append(getSubAppJsPrelude())
        b.append("\nwindow._rcMountMetricChildEditor_${CHILD_STATIC_VERSION} = function(boot) {\n")
        b.append("if (boot && boot.hubTimeZone) window._rcHubTimeZone = boot.hubTimeZone;\n")
        b.append("if (boot && boot.hubTempScale) window._rcHubTempScale = boot.hubTempScale;\n")
        b.append("if (boot && boot.hubTimeFormat) window._rcHubTimeFormat = boot.hubTimeFormat;\n")
        b.append(stripLibraryMarkers("""
        var ChildEditorApp = Object.assign({
            appId: '0',
            childId: '0',
            parentId: '0',
            dataRevision: 1,
            suiteTitle: 'Hub Metric Graphing',
            appTypeName: 'Hub Metric Graphing Graph',
            serverAppLabel: 'Graph',
            rememberChildAccordions: true,
            chartInstances: {},
            loadedDataPoints: [],
            metricOrder: [],
            metricVisibility: {},
            metricColors: {},
            metricCustomLabels: {},
            annotationVisibility: {},
            annotationColors: {},
            annotationCustomLabels: {},
            userEditedSubAppName: false,
            enableZoomPan: false,
            enableSyncScrub: true,
            currentTheme: 'auto',
            currentYScale: 'adjusted',
            currentGranularity: '60',
            currentSmoothing: 'off',
            currentPreset: 'month',
            currentAnnotation: 'true',
            showTitles: 'true',
            showStats: 'true',
            currentLayout: '1',
            currentFromDate: '',
            currentToDate: '',
            fsHeight: '320px',
            _isLoadingFiles: false,
            _settingsControlsHydrated: false,
            _visibleGraphsHydrated: false,
            _annotationsHydrated: false,
            _urlsHydrated: false,
            storageKey: function(key) { return 'rc_child_' + this.childId + '_' + key; },
        """))
        b.append(pBoot.dataAndLiveJs ?: "")
        b.append("\n")
        b.append(getSharedChartEndpointConfigJs())
        b.append("\n")
        b.append(getSharedEditorMethodsJs())
        b.append("\n")
        b.append(getDashboardChartJs(false))
        b.append("\n")
        b.append(getSubAppInitJs())
        b.append(stripLibraryMarkers("""
        }, boot || {});
        window.DashboardApp = ChildEditorApp;
        ChildEditorApp.init();
        var initLibs = [
            'https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js',
            'https://cdnjs.cloudflare.com/ajax/libs/chartjs-plugin-annotation/3.0.1/chartjs-plugin-annotation.min.js'
        ];
        if (ChildEditorApp.enableZoomPan) {
            initLibs.push(
                'https://cdn.jsdelivr.net/npm/hammerjs@2.0.8/hammer.min.js',
                'https://cdn.jsdelivr.net/npm/chartjs-plugin-zoom@2.0.1/dist/chartjs-plugin-zoom.min.js'
            );
        }
        loadScriptChain(initLibs, function() {
            ChildEditorApp.applySubAppTheme(ChildEditorApp.currentTheme);
            ChildEditorApp.renderAllCharts();
        });
        };"""))
        b.toString()
    }
}

String renderSubAppPageHtml(Long childId, String childToken, Map cfg) {
    Map boot = parent.getSubAppBootstrapData(childId, cfg, !childToken) ?: [:]
    Map urls = buildViewUrlsForChild(childId, childToken, cfg)
    Map metricOptions = (boot.metricOptions instanceof Map) ? (Map) boot.metricOptions : [:]
    List fileList = (boot.fileList instanceof List) ? (List) boot.fileList : []
    List availableDates = (boot.availableDates instanceof List) ? (List) boot.availableDates : []
    Map liveMetrics = (boot.liveMetrics instanceof Map) ? (Map) boot.liveMetrics : [:]
    List pendingLines = (boot.pendingLines instanceof List) ? (List) boot.pendingLines : []
    Boolean collectionDisabled = (boot.collectionDisabled == true)
    Boolean rememberChildAccordions = (boot.rememberChildAccordions != false)
    Boolean includeZoom = (cfg?.zoom?.toString() == "true")
    Integer dataRev = (boot.dataRevision ?: 1) as Integer
    String hubTz = (boot.hubTimeZone ?: "UTC").toString()
    String hubTempScale = (boot.hubTempScale ?: "C").toString()
    String hubTimeFormat = (boot.hubTimeFormat ?: "24").toString()
    String childIdStr = childId.toString()
    String parentIdStr = (boot.parentId ?: "").toString()
    String tokenEnc = URLEncoder.encode((childToken ?: "").toString(), "UTF-8")
    String editorKeyEnc = URLEncoder.encode((state.editorKey ?: "").toString(), "UTF-8")
    String apiUpdatePath = "/apps/api/${childIdStr}/api/updateConfig?access_token=${tokenEnc}&editor_key=${editorKeyEnc}"
    String apiFilePath = "/apps/api/${childIdStr}/api/file?access_token=${tokenEnc}"
    String apiFilesBatchPath = "/apps/api/${childIdStr}/api/filesBatch?access_token=${tokenEnc}"
    String apiLivePath = "/apps/api/${childIdStr}/api/live?access_token=${tokenEnc}"

    String oauthAlert = !childToken ? stripLibraryMarkers("""
        <div class="surface-card border-1 surface-border border-round-lg p-3 mb-3 flex align-items-center gap-3">
            <div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning">
                <i class="fa-regular fa-triangle-exclamation text-xl"></i>
            </div>
            <div class="text-sm text-900 line-height-3">
                <strong>OAuth Setup Required on Child App:</strong> Go to <em>Developer Tools &rarr; Apps Code</em>, open <strong>Hub Metric Graphing Graph</strong>, click <strong>OAuth</strong> in the top toolbar, enable it, and click <strong>Update</strong>.
            </div>
        </div>
    """) : ""

    String viewHeaderTitle = (cfg?.label ?: app.label ?: "Graph #${childIdStr}").toString()
    String topNavBarHtml = stripLibraryMarkers("""
        <div class="reliability-center w-full mb-3">
            <div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-wrap align-items-center justify-content-between gap-3">
                <div class="flex align-items-center gap-3 min-w-0">
                    <span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info" aria-hidden="true"><i class="fa-regular fa-chart-line text-xl"></i></span>
                    <div class="min-w-0">
                        <div id="childViewHeaderTitle" class="text-xl font-bold text-900" style="overflow-wrap:anywhere;">${viewHeaderTitle.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')}</div>
                        <div class="text-sm text-600 mt-1">Hub Metric Graphing &middot; Graph</div>
                    </div>
                </div>
            </div>
        </div>
    """)

    String initBatchUrl = ""
    String initBatchKey = ""
    if (childToken && availableDates && !availableDates.isEmpty()) {
        try {
            String presetStr = (cfg?.preset ?: "month").toString()
            String fromStr = ""
            String toStr = availableDates[-1].toString()
            if (presetStr == "custom") {
                String cfgFrom = (cfg?.fromDate ?: "").toString()
                String cfgTo = (cfg?.toDate ?: "").toString()
                fromStr = availableDates.contains(cfgFrom) ? cfgFrom : availableDates[0].toString()
                toStr = availableDates.contains(cfgTo) ? cfgTo : availableDates[-1].toString()
            } else {
                String latestStr = availableDates[-1].toString()
                String[] p = latestStr.split("-")
                if (p.length == 3) {
                    Calendar cal = Calendar.getInstance()
                    cal.clear()
                    cal.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]))
                    if (presetStr == "week") cal.add(Calendar.DAY_OF_MONTH, -6)
                    else if (presetStr == "month") cal.add(Calendar.MONTH, -1)
                    else if (presetStr == "year") cal.add(Calendar.YEAR, -1)
                    String candFrom = String.format("%04d-%02d-%02d", cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
                    List filt = availableDates.findAll { def dt -> String ds = dt.toString(); ds >= candFrom && ds <= latestStr }
                    fromStr = filt ? filt[0].toString() : availableDates[0].toString()
                    toStr = latestStr
                }
            }
            List<String> initSelectedDates = availableDates.findAll { def dt ->
                String ds = dt.toString()
                ds >= fromStr && ds <= toStr
            }.collect { it.toString() }
            if (initSelectedDates.size() >= 1 && initSelectedDates.size() <= 45) {
                String rawGranStr = (cfg?.granularity ?: "60").toString().trim()
                int initGran = rawGranStr.isInteger() ? (rawGranStr as Integer) : 60
                int reqGran = (initGran >= 5) ? initGran : 1
                String joinedDates = initSelectedDates.join(",")
                initBatchUrl = "${apiFilesBatchPath}&dates=${URLEncoder.encode(joinedDates, 'UTF-8')}&rev=${dataRev}${reqGran > 1 ? '&granularity=' + reqGran : ''}"
                initBatchKey = "${joinedDates}|${dataRev}|${reqGran}"
            }
        } catch (Exception ignored) {}
    }

    String bootJson = safeInlineJson([
        appId                  : childIdStr,
        childId                : childIdStr,
        parentId               : parentIdStr,
        installCommitted       : (state.installCommitted == true),
        hubTimeZone            : hubTz,
        hubTempScale           : hubTempScale,
        hubTimeFormat          : hubTimeFormat,
        dataRevision           : dataRev,
        suiteTitle             : "Hub Metric Graphing",
        appTypeName            : "Hub Metric Graphing Graph",
        serverAppLabel         : (app.label ?: viewHeaderTitle).toString(),
        apiUpdatePath          : apiUpdatePath,
        apiFilePath            : apiFilePath,
        apiFilesBatchPath      : apiFilesBatchPath,
        apiLivePath            : apiLivePath,
        initBatchUrl           : initBatchUrl,
        initBatchKey           : initBatchKey,
        cfg                    : cfg,
        urls                   : urls,
        metricOptions          : metricOptions,
        availableDates         : availableDates,
        fileList               : fileList,
        liveMetrics            : liveMetrics,
        pendingLines           : pendingLines,
        collectionDisabled     : collectionDisabled,
        rememberChildAccordions: rememberChildAccordions
    ])

    String parentStaticVer = (boot.staticVersion ?: "v84").toString()
    String modeSuffixEnc = URLEncoder.encode((boot.modeCacheSuffix ?: "").toString(), "UTF-8")
    String mountFn = "_rcMountMetricChildEditor_${CHILD_STATIC_VERSION}"

    StringBuilder sb = new StringBuilder(10240)
    sb.append(boot.headLinks ?: "")
    sb.append(getSharedChartPreloadLinks(includeZoom))
    if (childToken) {
        String cssHref = "/apps/api/${childIdStr}/api/asset?k=child_css&v=${CHILD_STATIC_VERSION}_${parentStaticVer}&access_token=${tokenEnc}"
        sb.append("<style class=\"rc-critical-style\">")
        sb.append(boot.criticalCss ?: "")
        sb.append("#chartsLoadingSpinner{display:flex;flex-direction:column;align-items:center;justify-content:center;text-align:center;width:100%;min-height:180px;padding:0.75rem 1rem 2.25rem 1rem;gap:1rem;box-sizing:border-box}</style>")
        sb.append("<link rel=\"stylesheet\" href=\"${cssHref}\">")
    } else {
        sb.append("<style class=\"rc-theme-style\">")
        sb.append(boot.cssBlock ?: "")
        sb.append("\n")
        sb.append(getSubAppCssBlock())
        sb.append("</style>")
    }
    sb.append("<div id=\"rcChildPageRoot\" class=\"w-full\">")
    sb.append(oauthAlert)
    sb.append(topNavBarHtml)

    // 1. Graph Settings Accordion (Top - always minimized on load)
    sb.append(renderSharedGraphSettingsAccordionHtml())

    // 2. Preview Accordion (Middle - open by default)
    sb.append("""<details id="previewAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root" open><summary><div class="hubitat-summary-left"><span>Preview</span></div><div class="hubitat-summary-right"><span id="previewAccBadge" class="rc-meta-pill"></span><span id="previewAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div></summary><div class="rc-accordion-body"><div id="mainChartsContainer"><div id="chartsLoadingSpinner"><div class="rc-loading-text">Please wait, loading graphs ...</div><i class="fa-regular fa-spinner fa-spin text-2xl text-600" role="status" aria-label="Loading"></i></div></div></div></details>""")

    // 3. Fullscreen and SVG Image URLs Accordion (Bottom - always minimized on load)
    sb.append("""<details id="urlsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root"><summary><div class="hubitat-summary-left"><span>Fullscreen and SVG Image URLs</span></div><div class="hubitat-summary-right"><span id="urlsAccBadge" class="rc-meta-pill"></span><span id="urlsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div></summary><div class="rc-accordion-body"><div class="rc-urls-fields flex flex-column"><div class="rc-cfg-field"><label for="childSvgFull"><span>SVG URL (Full Parameters)</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Standalone SVG image URL with all graph, color, and annotation parameters embedded directly in the query string.</span></span></label><div class="flex align-items-center gap-2 w-full"><input type="text" id="childSvgFull" class="p-inputtext p-component w-full border-round-3xl flex-1" data-pc-name="inputtext" data-pc-section="root" readonly><button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 btn-copy-url" data-target="childSvgFull"><span class="p-button-icon p-button-icon-left fa-regular fa-copy"></span><span class="p-button-label">Copy</span></button></div></div><div class="rc-cfg-field"><label for="childSvgCompact"><span>Compact SVG URL (App ID #${childIdStr})</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Short SVG image URL that loads this Graph's saved settings automatically by ID. Any changes made above take effect immediately without changing this URL.</span></span></label><div class="flex align-items-center gap-2 w-full"><input type="text" id="childSvgCompact" class="p-inputtext p-component w-full border-round-3xl flex-1" data-pc-name="inputtext" data-pc-section="root" readonly><button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 btn-copy-url" data-target="childSvgCompact"><span class="p-button-icon p-button-icon-left fa-regular fa-copy"></span><span class="p-button-label">Copy</span></button></div></div><div class="rc-cfg-field"><label for="childFsFull"><span>Fullscreen URL (Full Parameters)</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Interactive Chart.js fullscreen page URL with all parameters embedded in the query string.</span></span></label><div class="flex align-items-center gap-2 w-full"><input type="text" id="childFsFull" class="p-inputtext p-component w-full border-round-3xl flex-1" data-pc-name="inputtext" data-pc-section="root" readonly><button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 btn-copy-url" data-target="childFsFull"><span class="p-button-icon p-button-icon-left fa-regular fa-copy"></span><span class="p-button-label">Copy</span></button></div></div><div class="rc-cfg-field"><label for="childFsCompact"><span>Fullscreen Compact URL (App ID #${childIdStr})</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Short interactive fullscreen URL tied to App ID #${childIdStr}. Updating settings above automatically updates this view.</span></span></label><div class="flex align-items-center gap-2 w-full"><input type="text" id="childFsCompact" class="p-inputtext p-component w-full border-round-3xl flex-1" data-pc-name="inputtext" data-pc-section="root" readonly><button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 btn-copy-url" data-target="childFsCompact"><span class="p-button-icon p-button-icon-left fa-regular fa-copy"></span><span class="p-button-label">Copy</span></button></div></div></div></div></details>""")
    sb.append("</div>")

    if (childToken) {
        String jsUrl = "/apps/api/${childIdStr}/api/asset?k=editor_js&v=${CHILD_STATIC_VERSION}_${parentStaticVer}&m=${modeSuffixEnc}&access_token=${tokenEnc}"
        sb.append("""<script>(function(){var b=${bootJson},fn='${mountFn}',u='${jsUrl}';try{if(b&&b.initBatchUrl&&!window._rcMetricDateFileCache){window._rcMetricInitBatchFetch={key:b.initBatchKey,p:fetch(b.initBatchUrl).then(function(r){return(r&&r.ok&&!r.redirected)?r.text():'';}).catch(function(){return '';})};}}catch(ePf){}try{var pId=String((b&&b.parentId)||'').trim(),bar=document.getElementById('divAppUISettings');if(pId&&pId!=='0'&&bar&&!document.getElementById('rcBackToParentWrap')){var pUrl='/installedapp/configure/'+encodeURIComponent(pId)+'/mainPage',w=document.createElement('div'),a=document.createElement('a'),ic=document.createElement('i'),ttl='Back to '+((b&&b.suiteTitle)||'Hub Metric Graphing'),tEl=document.getElementById('divAppUIAppTitle');w.id='rcBackToParentWrap';w.className='p-2';a.id='rcBackToParentLink';a.className='no-underline';a.href=pUrl;a.title=ttl;a.setAttribute('aria-label',ttl);var goP=function(ev){if(ev&&(ev.ctrlKey||ev.metaKey||ev.shiftKey||ev.altKey||(ev.button!=null&&ev.button!==0)))return;if(ev){ev.preventDefault();ev.stopPropagation();}window.location.href=pUrl;};a.addEventListener('click',goP);a.addEventListener('keydown',function(ev){if(ev&&(ev.key==='Enter'||ev.key===' '))goP(ev);});ic.className='fa-regular fa-arrow-left text-2xl';a.appendChild(ic);w.appendChild(a);if(tEl&&tEl.parentElement===bar)bar.insertBefore(w,tEl.nextSibling);else bar.insertBefore(w,bar.firstChild);}}catch(eB){}if(typeof window[fn]==='function'){window[fn](b);return;}var s=document.createElement('script');s.src=u;s.async=false;s.onload=function(){if(typeof window[fn]==='function')window[fn](b);};document.head.appendChild(s);})();</script>""")
    } else {
        sb.append("<script>(function(){")
        sb.append(getChildEditorBundleJs())
        sb.append("\nwindow['${mountFn}'](${bootJson});})();</script>")
    }

    return sb.toString()
}

String renderSharedGraphSettingsAccordionHtml() {
    return getCachedChildStaticString("sharedGraphSettingsAccordionHtml") {
        stripLibraryMarkers("""
        <details id="graphSettingsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root">
            <summary>
                <div class="hubitat-summary-left"><span>Graph Settings</span></div>
                <div class="hubitat-summary-right"><span id="graphSettingsAccBadge" class="rc-meta-pill"></span><span id="graphSettingsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div>
            </summary>
            <div class="rc-accordion-body">
                <div class="rc-settings-grid">
                    <div class="rc-settings-left">
                        <details id="generalSettingsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none hubitat-accordion rc-sub-accordion" data-pc-name="card" data-pc-section="root">
                            <summary>
                                <div class="hubitat-summary-left flex align-items-center">
                                    <span>General Settings</span>
                                    <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Configure the Graph name, date range, granularity, smoothing, scaling, titles, stats, crosshair (synchronized scrubbing), theme, zoom, columns, and graph height.</span></span>
                                </div>
                                <div class="hubitat-summary-right"><span id="generalSettingsAccBadge" class="rc-meta-pill"></span><span id="generalSettingsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div>
                            </summary>
                            <div class="rc-accordion-body">
                                <div class="rc-cfg-field">
                                    <label for="subAppNameInput">
                                        <span>Graph Name</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Name of this Graph in Hub Metric Graphing and your Hubitat Apps list. Leave empty or edit as desired.</span></span>
                                    </label>
                                    <input type="text" id="subAppNameInput" class="p-inputtext p-component w-full border-round-3xl" placeholder="e.g. All metrics" aria-label="Graph Name" data-pc-name="inputtext" data-pc-section="root">
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="datePresetSelector">
                                        <span>Date Range</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Select which time window of recorded metric files to load and display on the graphs.</span></span>
                                    </label>
                                    <select id="datePresetSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="day">Latest Day</option>
                                        <option value="week">Latest Week</option>
                                        <option value="month" selected>Latest Month</option>
                                        <option value="year">Latest Year</option>
                                        <option value="custom">Specific Date Range...</option>
                                    </select>
                                    <div id="customDateRangeGroup" class="rc-date-range-inline" style="display:none;">
                                        <select id="dateFilterFrom" class="p-inputtext p-component border-round-3xl rc-pv-select-compact" data-pc-name="inputtext" data-pc-section="root"></select>
                                        <span class="text-sm text-600 font-semibold">to</span>
                                        <select id="dateFilterTo" class="p-inputtext p-component border-round-3xl rc-pv-select-compact" data-pc-name="inputtext" data-pc-section="root"></select>
                                    </div>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="granularitySelector">
                                        <span>View Granularity</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Aggregate data points over 5, 15, or 60 minutes to smooth out short spikes and speed up long-range views.</span></span>
                                    </label>
                                    <select id="granularitySelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="1">Raw (1m)</option>
                                        <option value="5">5-Minute Average</option>
                                        <option value="15">15-Minute Average</option>
                                        <option value="60" selected>1-Hour Average</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="smoothingSelector">
                                        <span>Graph Smoothing</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup rc-smoothing-help-popup"><span class="block mb-1">Smooths the displayed graph line only &mdash; stored raw metric data and Min/Max/Avg stats are never altered:</span><span class="block mb-1"><strong>Off:</strong> Plots exact raw/granular metric readings with no filtering.</span><span class="block mb-1"><strong>Light:</strong> Removes brief 1&ndash;3 min CPU/ping spikes (~7m median + moving average) while keeping fast real changes.</span><span class="block mb-1"><strong>Medium:</strong> Filters out short background jitter and step noise (~15m median + weighted average) while keeping memory/CPU trends crisp.</span><span class="block"><strong>High:</strong> Applies a broad ~30&ndash;45m median + weighted trend filter for clean long-term multi-day curves.</span></span></span>
                                    </label>
                                    <select id="smoothingSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="off" selected>Off (Raw Data)</option>
                                        <option value="light">Light</option>
                                        <option value="medium">Medium</option>
                                        <option value="high">High</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="yScaleSelector">
                                        <span>Y-Axis Scaling</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Full Range starts the Y-axis at 0. Adjusted Range zooms the Y-axis to ±10% around the visible min/max values.</span></span>
                                    </label>
                                    <select id="yScaleSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="adjusted" selected>Adjusted Range (±10%)</option>
                                        <option value="full">Full Range</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="showTitlesSelector">
                                        <span>Graph Titles</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Show or hide the metric title header above each graph card.</span></span>
                                    </label>
                                    <select id="showTitlesSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="false">Hide Titles</option>
                                        <option value="true" selected>Show Titles</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="showStatsSelector">
                                        <span>Min / Max / Avg Stats</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Show or hide the Maximum, Minimum, and Average summary badges on each graph card.</span></span>
                                    </label>
                                    <select id="showStatsSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="false">Hide Stats</option>
                                        <option value="true" selected>Show Stats</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="syncScrubbingSelector">
                                        <span>Crosshair / Synchronized Scrubbing</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">When enabled, hovering over any graph draws a vertical time crosshair and displays synchronized tooltips across all visible graphs at that exact timestamp.</span></span>
                                    </label>
                                    <select id="syncScrubbingSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="false">Disabled</option>
                                        <option value="true" selected>Enabled (Sync All Tooltips &amp; Crosshairs)</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="themeSelector">
                                        <span>Theme</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Choose Auto to follow your Hubitat UI2 or system color scheme, or force Dark or Light mode.</span></span>
                                    </label>
                                    <select id="themeSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="auto" selected>Auto (Follow Hubitat / System)</option>
                                        <option value="dark">Dark</option>
                                        <option value="light">Light</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="zoomPanSelector">
                                        <span>Graph Zoom &amp; Pan</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Enable mouse-wheel/pinch zooming and click-drag panning along the time axis.</span></span>
                                    </label>
                                    <select id="zoomPanSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="false" selected>Disabled</option>
                                        <option value="true">Enabled</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="layoutSelector">
                                        <span>Columns</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Choose how many columns (1 to 10) to display per row. Additional selected graphs automatically wrap onto the next row(s).</span></span>
                                    </label>
                                    <select id="layoutSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="1" selected>1 Column (Stacked)</option>
                                        <option value="2">2 Columns</option>
                                        <option value="3">3 Columns</option>
                                        <option value="4">4 Columns</option>
                                        <option value="5">5 Columns</option>
                                        <option value="6">6 Columns</option>
                                        <option value="7">7 Columns</option>
                                        <option value="8">8 Columns</option>
                                        <option value="9">9 Columns</option>
                                        <option value="10">10 Columns</option>
                                    </select>
                                </div>
                                <div class="rc-cfg-field">
                                    <label for="fsHeightInput">
                                        <span>Graph Height</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Height of each graph in px (min 100px), % or vh (0 to 100% of viewport), rem, or em. Tap or hold Up/Down arrow keys to adjust in 1-unit steps with accelerating speed.</span></span>
                                    </label>
                                    <input type="text" id="fsHeightInput" class="p-inputtext p-component w-full border-round-3xl" value="320px" placeholder="e.g. 320px or 50%" aria-label="Graph Height" data-pc-name="inputtext" data-pc-section="root">
                                </div>
                            </div>
                        </details>
                    </div>
                    <div class="rc-settings-right">
                        <details id="visibleGraphsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none hubitat-accordion rc-sub-accordion" data-pc-name="card" data-pc-section="root">
                            <summary>
                                <div class="hubitat-summary-left flex align-items-center">
                                    <span>Visible Graphs and Display Order</span>
                                    <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Toggle metrics to show them, drag rows (or drag the grip handle in the upper-left corner of any graph in Preview) to reorder, edit the text box to rename a graph, or click the color swatch to customize its line color.</span></span>
                                </div>
                                <div class="hubitat-summary-right"><span id="visibleGraphsAccBadge" class="rc-meta-pill"></span><span id="visibleGraphsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div>
                            </summary>
                            <div class="rc-accordion-body">
                                <div class="flex justify-content-end align-items-center">
                                    <button type="button" id="resetMetricListBtn" class="p-button p-component reliability-action-button p-button-rounded rc-sensor-mini-btn white-space-nowrap flex-shrink-0" title="Reset all graph names, colors, order, and selection to defaults"><span class="p-button-icon p-button-icon-left fa-regular fa-rotate-left"></span><span class="p-button-label">Reset to Default</span></button>
                                </div>
                                <div id="metricOrderList" class="flex flex-column gap-2"></div>
                            </div>
                        </details>
                        <details id="eventAnnotationsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none hubitat-accordion rc-sub-accordion" data-pc-name="card" data-pc-section="root">
                            <summary>
                                <div class="hubitat-summary-left flex align-items-center">
                                    <span>Event Annotations</span>
                                    <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Toggle vertical event markers on the graphs, customize their labels, or change their marker colors.</span></span>
                                </div>
                                <div class="hubitat-summary-right"><span id="eventAnnotationsAccBadge" class="rc-meta-pill"></span><span id="eventAnnotationsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div>
                            </summary>
                            <div class="rc-accordion-body">
                                <div class="flex justify-content-end align-items-center">
                                    <button type="button" id="resetAnnotationListBtn" class="p-button p-component reliability-action-button p-button-rounded rc-sensor-mini-btn white-space-nowrap flex-shrink-0" title="Reset all event annotations, titles, and colors to defaults"><span class="p-button-icon p-button-icon-left fa-regular fa-rotate-left"></span><span class="p-button-label">Reset to Default</span></button>
                                </div>
                                <div id="annotationOrderList" class="flex flex-column gap-2"></div>
                            </div>
                        </details>
                    </div>
                </div>
            </div>
        </details>
        """)
    }
}

String getSharedEditorMethodsJs() {
    return getCachedChildStaticString("sharedEditorMethodsJs") {
        stripLibraryMarkers("""
        getSuggestedSubAppName: function() {
            var self = this;
            return (self.cfg && self.cfg.viewNumber) ? ('Graph #' + self.cfg.viewNumber) : (self.childId ? ('Graph #' + self.childId) : 'Graph');
        },
        updateChildAccordionBadges: function() {
            var self = this;
            var presetMap = { day: 'Latest Day', week: 'Latest Week', month: 'Latest Month', year: 'Latest Year' };
            var fromD = String(self.currentFromDate || '').trim();
            var toD = String(self.currentToDate || '').trim();
            var dateSpan = (fromD && toD) ? (fromD === toD ? fromD : (fromD + ' \u2013 ' + toD)) : (fromD || toD || '');
            var presetLbl = (self.currentPreset === 'custom')
                ? (dateSpan || 'Custom Range')
                : (presetMap[self.currentPreset] || 'Latest Month');
            var granMap = { '1': 'Raw (1m)', '5': '5m Avg', '15': '15m Avg', '60': '1h Avg' };
            var granLbl = granMap[String(self.currentGranularity || '60')] || (String(self.currentGranularity || '60') + 'm');
            var smoothMap = { off: 'Off', light: 'Light', medium: 'Medium', high: 'High' };
            var smoothLbl = smoothMap[String(self.currentSmoothing || 'off')] || 'Off';
            var yLbl = (String(self.currentYScale || 'adjusted') === 'full') ? 'Full' : 'Adjusted';
            var colsNum = parseInt(self.currentLayout || '1', 10) || 1;
            var colsLbl = colsNum + (colsNum === 1 ? ' Column' : ' Columns');
            var allKeys = self.metricOptions ? Object.keys(self.metricOptions) : [];
            var totalCnt = allKeys.length;
            var visCnt = allKeys.filter(function(k) { return Boolean(self.metricVisibility && self.metricVisibility[k]); }).length;
            var annKeys = self.annotationCatalog ? Object.keys(self.annotationCatalog) : [];
            var annTotal = annKeys.length;
            var annCnt = annKeys.filter(function(k) { return !self.annotationVisibility || self.annotationVisibility[k] !== false; }).length;
            var setB = function(id, txt) {
                var el = document.getElementById(id);
                if (el && el.textContent !== txt) el.textContent = txt;
            };
            setB('graphSettingsAccBadge', presetLbl + ' \u00b7 ' + granLbl + ' \u00b7 ' + visCnt + ' / ' + totalCnt + ' metrics \u00b7 ' + annCnt + ' annotations');
            setB('generalSettingsAccBadge', presetLbl + ' \u00b7 ' + granLbl + ' \u00b7 Smooth: ' + smoothLbl + ' \u00b7 Y-Axis: ' + yLbl + ' \u00b7 ' + colsLbl);
            setB('visibleGraphsAccBadge', visCnt + ' / ' + totalCnt + ' visible');
            setB('eventAnnotationsAccBadge', annCnt === 0 ? 'Off' : (annCnt + ' / ' + annTotal + ' enabled'));
            setB('previewAccBadge', visCnt === 0 ? 'No graphs selected' : (visCnt + (visCnt === 1 ? ' graph' : ' graphs') + (dateSpan ? (' \u00b7 ' + dateSpan) : '')));
            setB('urlsAccBadge', (self.urls && self.urls.compactSvgUrl) ? ('4 URLs Ready \u00b7 App #' + self.childId) : 'OAuth Required');
        },
        updateSuggestedSubAppName: function(forceReset) {
            var self = this;
            var nameInput = document.getElementById('subAppNameInput');
            if (!nameInput) return;
            if (forceReset && !self.userEditedSubAppName) {
                nameInput.value = self.getSuggestedSubAppName();
            } else if (!self.userEditedSubAppName && nameInput.value.trim() === '') {
                nameInput.value = self.getSuggestedSubAppName();
            }
            var hdrTitleEl = document.getElementById('childViewHeaderTitle');
            var resolvedTitle = nameInput.value.trim() || (self.cfg && self.cfg.label ? String(self.cfg.label).trim() : '') || self.getSuggestedSubAppName();
            if (hdrTitleEl && resolvedTitle !== '') hdrTitleEl.textContent = resolvedTitle;
        },
        syncHostPageTitleAndHeader: function() {
            var self = this;
            if (self._pageUnloading || self._syncingHostHeader) return;
            if (window.frameElement && !window.frameElement.isConnected) return;
            self._syncingHostHeader = true;
            try {
                var suiteTitle = self.suiteTitle || 'Hub Metric Graphing';
                var candidates = [];
                function addCandidate(s) {
                    var t = String(s || '').trim();
                    if (t && t !== suiteTitle && candidates.indexOf(t) === -1) candidates.push(t);
                }
                addCandidate(self.serverAppLabel);
                addCandidate(self.appTypeName);
                if (self.cfg && self.cfg.label) addCandidate(self.cfg.label);
                var nameInput = document.getElementById('subAppNameInput');
                if (nameInput && nameInput.value) addCandidate(nameInput.value);
                if (Array.isArray(self._knownChildLabels)) {
                    for (var hi = 0; hi < self._knownChildLabels.length; hi++) addCandidate(self._knownChildLabels[hi]);
                }
                self._knownChildLabels = candidates.slice();

                var docs = [document];
                try {
                    if (window.parent && window.parent !== window && window.parent.document) {
                        docs.push(window.parent.document);
                    }
                } catch (eCross) {}

                docs.forEach(function(doc) {
                    if (!doc) return;
                    try {
                        var curTitle = String(doc.title || '').trim();
                        var replacedTitle = false;
                        for (var ci = 0; ci < candidates.length; ci++) {
                            var cand = candidates[ci];
                            if (curTitle === cand) {
                                doc.title = suiteTitle;
                                replacedTitle = true;
                                break;
                            } else if (curTitle.indexOf(cand) !== -1) {
                                doc.title = curTitle.split(cand).join(suiteTitle);
                                replacedTitle = true;
                                break;
                            }
                        }
                        if (!replacedTitle && (!curTitle || doc === document)) {
                            doc.title = suiteTitle;
                        }
                    } catch (eTitle) {}

                    if (!doc.body || !doc.createTreeWalker) return;
                    try {
                        var walker = doc.createTreeWalker(doc.body, 4, null, false);
                        var toUpdate = [];
                        var node;
                        while ((node = walker.nextNode())) {
                            var p = node.parentElement;
                            if (!p) continue;
                            var tag = p.tagName ? p.tagName.toUpperCase() : '';
                            if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'NOSCRIPT' || tag === 'TEXTAREA' || tag === 'OPTION' || tag === 'SELECT' || tag === 'INPUT' || tag === 'BUTTON') continue;
                            if (p.closest && p.closest('#rcChildPageRoot, .reliability-center, .p-dropdown-panel, .rc-modal-overlay, aside, .layout-sidebar, .p-sidebar, .mdl-layout__drawer')) continue;
                            if (p.closest) {
                                var anchor = p.closest('a');
                                if (anchor) {
                                    var href = String(anchor.getAttribute('href') || '');
                                    var inBreadcrumb = Boolean(anchor.closest('.p-breadcrumb, .breadcrumb, [aria-label*="breadcrumb" i]'));
                                    if (!inBreadcrumb && href.indexOf('installedapp') === -1) continue;
                                    if (href === '/installedapp/list' || href.indexOf('/installedapp/list?') === 0 || href === '/') continue;
                                }
                            }
                            var rawVal = node.nodeValue || '';
                            var trimmed = rawVal.trim();
                            if (!trimmed || trimmed === suiteTitle) continue;
                            for (var k = 0; k < candidates.length; k++) {
                                if (trimmed === candidates[k]) {
                                    toUpdate.push({ node: node, raw: rawVal });
                                    break;
                                }
                            }
                        }
                        for (var u = 0; u < toUpdate.length; u++) {
                            var item = toUpdate[u];
                            var leadMatch = item.raw.match(/^\\s*/);
                            var trailMatch = item.raw.match(/\\s*\$/);
                            var nextVal = (leadMatch ? leadMatch[0] : '') + suiteTitle + (trailMatch ? trailMatch[0] : '');
                            if (item.node.nodeValue !== nextVal) {
                                item.node.nodeValue = nextVal;
                            }
                        }
                    } catch (eWalk) {}
                    try {
                        var pId = String(self.parentId || '').trim();
                        var settingsBar = doc.getElementById('divAppUISettings');
                        if (pId && pId !== '0' && settingsBar && !doc.getElementById('rcBackToParentWrap')) {
                            var parentMainUrl = '/installedapp/configure/' + encodeURIComponent(pId) + '/mainPage';
                            var backTitle = 'Back to ' + suiteTitle;
                            var wrap = doc.createElement('div');
                            wrap.id = 'rcBackToParentWrap';
                            wrap.className = 'p-2';
                            var link = doc.createElement('a');
                            link.id = 'rcBackToParentLink';
                            link.className = 'no-underline';
                            link.href = parentMainUrl;
                            link.title = backTitle;
                            link.setAttribute('aria-label', backTitle);
                            var goParent = function(ev) {
                                if (ev && (ev.ctrlKey || ev.metaKey || ev.shiftKey || ev.altKey || (ev.button != null && ev.button !== 0))) return;
                                if (ev) { ev.preventDefault(); ev.stopPropagation(); }
                                window.location.href = parentMainUrl;
                            };
                            link.addEventListener('click', goParent);
                            link.addEventListener('keydown', function(ev) {
                                if (ev && (ev.key === 'Enter' || ev.key === ' ')) goParent(ev);
                            });
                            var icon = doc.createElement('i');
                            icon.className = 'fa-regular fa-arrow-left text-2xl';
                            link.appendChild(icon);
                            wrap.appendChild(link);
                            var titleEl = doc.getElementById('divAppUIAppTitle');
                            if (titleEl && titleEl.parentElement === settingsBar) {
                                settingsBar.insertBefore(wrap, titleEl.nextSibling);
                            } else {
                                var firstIcon = settingsBar.querySelector('a[href*="/installedapp/status/"], #divExpandAppUI, a[href*="/logs"]');
                                var refWrap = firstIcon ? (firstIcon.parentElement === settingsBar ? firstIcon : firstIcon.parentElement) : settingsBar.firstChild;
                                settingsBar.insertBefore(wrap, refWrap);
                            }
                        }
                    } catch (eBack) {}
                });
            } finally {
                self._syncingHostHeader = false;
            }
        },
        setupHostHeaderObserver: function() {
            var self = this;
            self.syncHostPageTitleAndHeader();
            setTimeout(function() { self.syncHostPageTitleAndHeader(); }, 50);
            setTimeout(function() { self.syncHostPageTitleAndHeader(); }, 200);
            setTimeout(function() { self.syncHostPageTitleAndHeader(); }, 600);
            if (typeof MutationObserver === 'undefined') return;
            if (window._rcMetricHostObsCleanup) window._rcMetricHostObsCleanup();
            var observers = [];
            var rafScheduled = false;
            function onMutate() {
                if (self._pageUnloading || self._syncingHostHeader || rafScheduled) return;
                if (!document.getElementById('rcChildPageRoot') || (window.frameElement && !window.frameElement.isConnected)) {
                    cleanupObservers();
                    return;
                }
                rafScheduled = true;
                requestAnimationFrame(function() {
                    rafScheduled = false;
                    if (!document.getElementById('rcChildPageRoot')) { cleanupObservers(); return; }
                    self.syncHostPageTitleAndHeader();
                });
            }
            function attachDocObserver(doc) {
                if (!doc || !doc.documentElement) return;
                try {
                    var obs = new MutationObserver(onMutate);
                    obs.observe(doc.documentElement, { childList: true, characterData: true, subtree: true });
                    observers.push(obs);
                } catch (eObs) {}
            }
            function cleanupObservers() {
                self._pageUnloading = true;
                while (observers.length > 0) {
                    try { observers.pop().disconnect(); } catch (eDisc) {}
                }
                window.removeEventListener('pagehide', cleanupObservers);
                window.removeEventListener('beforeunload', cleanupObservers);
            }
            window._rcMetricHostObsCleanup = cleanupObservers;
            attachDocObserver(document);
            try {
                if (window.parent && window.parent !== window && window.parent.document) {
                    attachDocObserver(window.parent.document);
                }
            } catch (eParentObs) {}
            window.addEventListener('pagehide', cleanupObservers);
            window.addEventListener('beforeunload', cleanupObservers);
        },
        buildViewConfigPayload: function() {
            var self = this;
            var active = self.metricOrder.filter(function(k) { return self.metricVisibility[k]; });
            var anyAnnEnabled = Object.keys(self.annotationCatalog).some(function(k) { return self.annotationVisibility[k] !== false; });
            var hydrated = Boolean(self._settingsControlsHydrated);
            var nameInput = hydrated ? document.getElementById('subAppNameInput') : null;
            var savedLbl = (self.cfg && self.cfg.label && String(self.cfg.label).trim() !== '') ? String(self.cfg.label).trim() : '';
            var chosenLabel = (nameInput && nameInput.value.trim() !== '') ? nameInput.value.trim() : (savedLbl || self.getSuggestedSubAppName());
            var valOf = function(id, fallback) {
                if (!hydrated) return fallback;
                var el = document.getElementById(id);
                return (el && el.value !== undefined) ? el.value : fallback;
            };
            return {
                label: chosenLabel,
                metrics: active,
                metricOrder: self.metricOrder,
                preset: valOf('datePresetSelector', self.currentPreset || 'month'),
                fromDate: valOf('dateFilterFrom', self.currentFromDate || ''),
                toDate: valOf('dateFilterTo', self.currentToDate || ''),
                granularity: valOf('granularitySelector', self.currentGranularity || '60'),
                smoothing: valOf('smoothingSelector', self.currentSmoothing || 'off'),
                yScale: valOf('yScaleSelector', self.currentYScale || 'adjusted'),
                annotation: anyAnnEnabled ? 'true' : 'false',
                showTitles: valOf('showTitlesSelector', self.showTitles || 'true'),
                showStats: valOf('showStatsSelector', self.showStats || 'true'),
                syncScrub: valOf('syncScrubbingSelector', self.enableSyncScrub !== false ? 'true' : 'false'),
                theme: valOf('themeSelector', self.currentTheme || 'auto'),
                zoom: valOf('zoomPanSelector', self.enableZoomPan ? 'true' : 'false'),
                cols: valOf('layoutSelector', self.currentLayout || '1'),
                height: self.sanitizeHeight(valOf('fsHeightInput', self.fsHeight || '320px') || '320px'),
                colors: self.metricColors || {},
                labels: self.metricCustomLabels || {},
                annVis: self.annotationVisibility || {},
                annColors: self.annotationColors || {},
                annLabels: self.annotationCustomLabels || {}
            };
        },
        renderMetricOrderList: function() {
            var self = this;
            var listEl = document.getElementById('metricOrderList');
            if (!listEl) return;
            var html = '';
            self.metricOrder.forEach(function(k, idx) {
                var isChecked = Boolean(self.metricVisibility[k]);
                var checked = isChecked ? 'checked' : '';
                var defaultTitle = self.metricOptions[k] || k;
                var currentTitle = (self.metricCustomLabels && self.metricCustomLabels[k] !== undefined && self.metricCustomLabels[k].trim() !== '') ? self.metricCustomLabels[k] : defaultTitle;
                var currentColor = self.sanitizeHexColor(self.metricColors && self.metricColors[k], self.getDefaultColor(k));
                var iconClass = self.getDefaultIcon(k);
                var safeTitle = escapeHtml(currentTitle);
                var safeDefaultTitle = escapeHtml(defaultTitle);
                var switchHtml = '<div class="p-inputswitch p-component p-inputswitch-fixed-width' + (isChecked ? ' p-highlight' : '') + '" data-pc-name="inputswitch" data-pc-section="root" data-p-highlight="' + (isChecked ? 'true' : 'false') + '" data-p-disabled="false" style="position: relative;">' +
                                 '<input type="checkbox" role="switch" class="p-inputswitch-input" id="chk_' + k + '" data-metric="' + k + '" aria-checked="' + (isChecked ? 'true' : 'false') + '" data-pc-section="input" ' + checked + '>' +
                                 '<span class="p-inputswitch-slider" data-pc-section="slider"></span>' +
                                 '</div>';
                var colorInput = '<input type="color" class="metric-color-input" data-metric="' + k + '" value="' + currentColor + '" title="Click to choose graph color">';
                var titleInput = '<input type="text" class="p-inputtext p-component w-full border-round-3xl metric-title-input" data-pc-name="inputtext" data-pc-section="root" data-metric="' + k + '" value="' + safeTitle + '" placeholder="' + safeDefaultTitle + '" aria-label="Edit graph name" title="Edit graph name">';
                html += '<div class="metric-item-row" draggable="true" data-index="' + idx + '">' +
                        '<div class="metric-item-left">' +
                        '<span class="drag-handle"><i class="fa-regular fa-grip-dots-vertical" aria-hidden="true"></i></span>' +
                        switchHtml +
                        '<i class="fa-regular ' + iconClass + ' text-600 fa-fw flex-shrink-0"></i>' +
                        titleInput +
                        '</div>' +
                        '<div class="flex align-items-center gap-2 flex-shrink-0">' +
                        colorInput +
                        '<span class="metric-order-tag">#' + (idx + 1) + '</span>' +
                        '</div>' +
                        '</div>';
            });
            listEl.innerHTML = html;
            if (window.initHubitatPrimeSwitches) window.initHubitatPrimeSwitches(listEl);

            listEl.querySelectorAll('input[type="checkbox"]').forEach(function(chk) {
                chk.addEventListener('change', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    var m = chk.getAttribute('data-metric');
                    self.metricVisibility[m] = chk.checked;
                    self.updateSuggestedSubAppName(false);
                    if (self.updateChildAccordionBadges) self.updateChildAccordionBadges();
                    if (self.renderAllCharts) self.renderAllCharts();
                    if (self.onConfigChanged) self.onConfigChanged(true);
                });
            });
            listEl.querySelectorAll('.metric-color-input').forEach(function(inp) {
                inp.addEventListener('input', function() {
                    var m = inp.getAttribute('data-metric');
                    self.metricColors[m] = self.sanitizeHexColor(inp.value, self.getDefaultColor(m));
                    if (self.renderAllCharts) self.renderAllCharts();
                    if (self.onConfigChanged) self.onConfigChanged(false);
                });
                inp.addEventListener('change', function() {
                    if (self.onConfigChanged) self.onConfigChanged(true);
                });
            });
            listEl.querySelectorAll('.metric-title-input').forEach(function(inp) {
                inp.addEventListener('input', function() {
                    var m = inp.getAttribute('data-metric');
                    var val = inp.value.trim();
                    if (val === '' || val === (self.metricOptions[m] || m)) {
                        delete self.metricCustomLabels[m];
                    } else {
                        self.metricCustomLabels[m] = inp.value;
                    }
                    self.updateSuggestedSubAppName(false);
                    if (self.renderAllCharts) self.renderAllCharts();
                    if (self.onConfigChanged) self.onConfigChanged(false);
                });
                inp.addEventListener('change', function() {
                    if (self.onConfigChanged) self.onConfigChanged(true);
                });
            });
            var resetBtn = document.getElementById('resetMetricListBtn');
            if (resetBtn && !resetBtn._hasListener) {
                resetBtn._hasListener = true;
                resetBtn.addEventListener('click', function(e) {
                    e.preventDefault();""" + "\n" + """                    e.stopPropagation();
                    self.metricColors = {};
                    self.metricCustomLabels = {};
                    self.metricOrder = Object.keys(self.metricOptions);
                    self.metricVisibility = {};
                    self.metricOrder.forEach(function(k) {
                        self.metricVisibility[k] = false;
                    });
                    self.renderMetricOrderList();
                    self.updateSuggestedSubAppName(false);
                    if (self.renderAllCharts) self.renderAllCharts();
                    if (self.onConfigChanged) self.onConfigChanged(true);
                });
            }
            var rows = listEl.querySelectorAll('.metric-item-row');
            rows.forEach(function(row) {
                row.addEventListener('dragstart', function(e) {
                    self.draggedIndex = parseInt(row.getAttribute('data-index'), 10);
                    row.classList.add('dragging');
                    e.dataTransfer.effectAllowed = 'move';
                    try { e.dataTransfer.setData('text/plain', self.draggedIndex); } catch (err) {}
                });
                row.addEventListener('dragend', function(e) {
                    if (e) { e.preventDefault(); e.stopPropagation(); }
                    row.classList.remove('dragging');
                    rows.forEach(function(r) { r.classList.remove('drag-over'); });
                    self.draggedIndex = null;
                });
                row.addEventListener('dragover', function(e) {
                    e.preventDefault();
                    e.dataTransfer.dropEffect = 'move';
                    row.classList.add('drag-over');
                });
                row.addEventListener('dragleave', function(e) {
                    if (e) { e.preventDefault(); e.stopPropagation(); }
                    row.classList.remove('drag-over');
                });
                row.addEventListener('drop', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    row.classList.remove('drag-over');
                    var targetIndex = parseInt(row.getAttribute('data-index'), 10);
                    if (self.draggedIndex !== null && self.draggedIndex !== targetIndex) {
                        var item = self.metricOrder.splice(self.draggedIndex, 1)[0];
                        self.metricOrder.splice(targetIndex, 0, item);
                        self.renderMetricOrderList();
                        self.updateSuggestedSubAppName(false);
                        if (self.renderAllCharts) self.renderAllCharts();
                        if (self.onConfigChanged) self.onConfigChanged(true);
                    }
                });
            });
            self.updateSuggestedSubAppName(false);
        },
        renderAnnotationList: function() {
            var self = this;
            var listEl = document.getElementById('annotationOrderList');
            if (!listEl) return;
            var modeKeys = Object.keys(self.annotationCatalog).filter(function(k) { return k.indexOf('mode_') === 0; }).sort(function(a, b) {
                var la = (self.annotationCatalog[a] && self.annotationCatalog[a].label) || a;
                var lb = (self.annotationCatalog[b] && self.annotationCatalog[b].label) || b;
                return natCmp(la, lb);
            });
            var groupsSpec = [
                {
                    title: 'Backups',
                    icon: 'fa-floppy-disk',
                    rows: [
                        ['backup', 'backup_fail'],
                        ['local_backup']
                    ]
                },
                {
                    title: 'Hub Modes',
                    icon: 'fa-house-night',
                    rows: modeKeys.length > 0 ? [modeKeys] : []
                },
                {
                    title: 'Network',
                    icon: 'fa-network-wired',
                    rows: [
                        ['eth_on', 'eth_off'],
                        ['wifi_on', 'wifi_off']
                    ]
                },
                {
                    title: 'Radios',
                    icon: 'fa-tower-broadcast',
                    rows: [
                        ['matter_on', 'matter_off'],
                        ['zigbee_on', 'zigbee_off'],
                        ['zwave_on', 'zwave_off']
                    ]
                },
                {
                    title: 'System',
                    icon: 'fa-microchip',
                    rows: [
                        ['update'],
                        ['reboot']
                    ]
                }
            ];
            var assignedKeys = {};
            groupsSpec.forEach(function(g) {
                g.rows.forEach(function(rk) {
                    rk.forEach(function(k) { assignedKeys[k] = true; });
                });
            });
            var extraKeys = Object.keys(self.annotationCatalog).filter(function(k) { return !assignedKeys[k]; }).sort(function(a, b) {
                var la = (self.annotationCatalog[a] && self.annotationCatalog[a].label) || a;
                var lb = (self.annotationCatalog[b] && self.annotationCatalog[b].label) || b;
                return natCmp(la, lb);
            });
            if (extraKeys.length > 0) {
                groupsSpec.push({
                    title: 'Other',
                    icon: 'fa-tag',
                    rows: extraKeys.map(function(k) { return [k]; })
                });
            }
            groupsSpec.sort(function(a, b) {
                return natCmp(a.title, b.title);
            });
            function renderAnnotationRowHtml(rowKeys) {
                var validKeys = rowKeys.filter(function(k) { return Boolean(self.annotationCatalog[k]); });
                if (validKeys.length === 0) return '';
                if (validKeys.length > 1) {
                    var isIndividualModeGroup = validKeys.every(function(k) { return k.indexOf('mode_') === 0; });
                    var isChecked = isIndividualModeGroup ? false : validKeys.every(function(k) { return self.annotationVisibility[k] !== false; });
                    if (!isIndividualModeGroup) {
                        validKeys.forEach(function(k) { self.annotationVisibility[k] = isChecked; });
                    }
                    var checked = isChecked ? 'checked' : '';
                    var sharedSwitchHtml = '<div class="p-inputswitch p-component p-inputswitch-fixed-width' + (isChecked ? ' p-highlight' : '') + '" data-pc-name="inputswitch" data-pc-section="root" data-p-highlight="' + (isChecked ? 'true' : 'false') + '" data-p-disabled="false" style="position: relative;">' +
                                     '<input class="p-inputswitch-input ann-vis-chk" type="checkbox" role="switch" id="ann_chk_' + validKeys.join('_') + '" data-ann="' + validKeys.join(',') + '" aria-checked="' + (isChecked ? 'true' : 'false') + '" data-pc-section="input" ' + checked + '>' +
                                     '<span class="p-inputswitch-slider" data-pc-section="slider"></span>' +
                                     '</div>';
                    var spacerHtml = '<div class="p-inputswitch p-component p-inputswitch-fixed-width" style="visibility:hidden; pointer-events:none;" aria-hidden="true"><span class="p-inputswitch-slider"></span></div>';
                    var groupRowsHtml = validKeys.map(function(k, idx) {
                        var meta = self.annotationCatalog[k];
                        var defaultTitle = meta.label;
                        var currentTitle = (self.annotationCustomLabels && self.annotationCustomLabels[k] !== undefined && self.annotationCustomLabels[k].trim() !== '') ? self.annotationCustomLabels[k] : defaultTitle;
                        var currentColor = self.sanitizeHexColor(self.annotationColors && self.annotationColors[k], meta.color);
                        var titleInput = '<input type="text" class="p-inputtext p-component w-full border-round-3xl metric-title-input ann-title-input" style="min-width:0;" data-pc-name="inputtext" data-pc-section="root" data-ann="' + k + '" value="' + escapeHtml(currentTitle) + '" placeholder="' + escapeHtml(defaultTitle) + '" aria-label="Edit annotation title" title="Edit annotation title">';
                        var colorInput = '<input type="color" class="metric-color-input ann-color-input" data-ann="' + k + '" value="' + currentColor + '" title="Click to choose annotation color">';
                        var rowLeftControl = (idx === 0 ? sharedSwitchHtml : spacerHtml);
                        if (isIndividualModeGroup) {
                            var itemChecked = (self.annotationVisibility[k] !== false);
                            rowLeftControl = '<div class="p-inputswitch p-component p-inputswitch-fixed-width' + (itemChecked ? ' p-highlight' : '') + '" data-pc-name="inputswitch" data-pc-section="root" data-p-highlight="' + (itemChecked ? 'true' : 'false') + '" data-p-disabled="false" style="position: relative;">' +
                                             '<input class="p-inputswitch-input ann-vis-chk" type="checkbox" role="switch" id="ann_chk_' + k + '" data-ann="' + k + '" aria-checked="' + (itemChecked ? 'true' : 'false') + '" data-pc-section="input" ' + (itemChecked ? 'checked' : '') + '>' +
                                             '<span class="p-inputswitch-slider" data-pc-section="slider"></span>' +
                                             '</div>';
                        }
                        return '<div class="flex align-items-center justify-content-between gap-2 w-full min-w-0">' +
                               '<div class="metric-item-left">' +
                               rowLeftControl +
                               '<i class="fa-regular ' + meta.icon + ' text-600 fa-fw flex-shrink-0"></i>' +
                               titleInput +
                               '</div>' +
                               '<div class="flex align-items-center gap-2 flex-shrink-0">' +
                               colorInput +
                               '</div>' +
                               '</div>';
                    }).join('');
                    return '<div class="metric-item-row flex-column align-items-stretch gap-2" style="cursor:default!important;">' +
                           groupRowsHtml +
                           '</div>';
                }
                var k = validKeys[0];
                var meta = self.annotationCatalog[k];
                var isChecked = (self.annotationVisibility[k] !== false);
                var checked = isChecked ? 'checked' : '';
                var defaultTitle = meta.label;
                var currentTitle = (self.annotationCustomLabels && self.annotationCustomLabels[k] !== undefined && self.annotationCustomLabels[k].trim() !== '') ? self.annotationCustomLabels[k] : defaultTitle;
                var currentColor = self.sanitizeHexColor(self.annotationColors && self.annotationColors[k], meta.color);
                var safeTitle = escapeHtml(currentTitle);
                var safeDefaultTitle = escapeHtml(defaultTitle);
                var switchHtml = '<div class="p-inputswitch p-component p-inputswitch-fixed-width' + (isChecked ? ' p-highlight' : '') + '" data-pc-name="inputswitch" data-pc-section="root" data-p-highlight="' + (isChecked ? 'true' : 'false') + '" data-p-disabled="false" style="position: relative;">' +
                                 '<input class="p-inputswitch-input ann-vis-chk" type="checkbox" role="switch" id="ann_chk_' + k + '" data-ann="' + k + '" aria-checked="' + (isChecked ? 'true' : 'false') + '" data-pc-section="input" ' + checked + '>' +
                                 '<span class="p-inputswitch-slider" data-pc-section="slider"></span>' +
                                 '</div>';
                var colorInput = '<input type="color" class="metric-color-input ann-color-input" data-ann="' + k + '" value="' + currentColor + '" title="Click to choose annotation color">';
                var titleInput = '<input type="text" class="p-inputtext p-component w-full border-round-3xl metric-title-input ann-title-input" data-pc-name="inputtext" data-pc-section="root" data-ann="' + k + '" value="' + safeTitle + '" placeholder="' + safeDefaultTitle + '" aria-label="Edit annotation title" title="Edit annotation title">';
                return '<div class="metric-item-row" style="cursor:default!important;">' +
                       '<div class="metric-item-left">' +
                       switchHtml +
                       '<i class="fa-regular ' + meta.icon + ' text-600 fa-fw flex-shrink-0"></i>' +
                       titleInput +
                       '</div>' +
                       '<div class="flex align-items-center gap-2 flex-shrink-0">' +
                       colorInput +
                       '</div>' +
                       '</div>';
            }
            var html = '';
            groupsSpec.forEach(function(grp) {
                var sortedRows = grp.rows.slice().sort(function(a, b) {
                    var ka = a[0], kb = b[0];
                    var la = (self.annotationCatalog[ka] && self.annotationCatalog[ka].label) || ka;
                    var lb = (self.annotationCatalog[kb] && self.annotationCatalog[kb].label) || kb;
                    return natCmp(la, lb);
                });
                var rowsHtml = sortedRows.map(renderAnnotationRowHtml).filter(Boolean).join('');
                if (!rowsHtml) return;
                html += '<div class="ann-group-section">' +
                        '<div class="ann-group-header"><i class="fa-regular ' + grp.icon + ' fa-fw"></i><span>' + escapeHtml(grp.title) + '</span></div>' +
                        rowsHtml +
                        '</div>';
            });
            listEl.innerHTML = html;
            if (window.initHubitatPrimeSwitches) window.initHubitatPrimeSwitches(listEl);

            listEl.querySelectorAll('.ann-vis-chk').forEach(function(chk) {
                chk.addEventListener('change', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    var keys = (chk.getAttribute('data-ann') || '').split(',').filter(Boolean);
                    keys.forEach(function(k) {
                        self.annotationVisibility[k] = chk.checked;
                    });
                    var anyAnn = Object.keys(self.annotationCatalog).some(function(ak) { return self.annotationVisibility[ak] !== false; });
                    self.currentAnnotation = anyAnn ? 'true' : 'false';
                    if (self.updateChildAccordionBadges) self.updateChildAccordionBadges();
                    if (self.renderAllCharts) self.renderAllCharts();
                    if (self.onConfigChanged) self.onConfigChanged(true);
                });
            });
            listEl.querySelectorAll('.ann-color-input').forEach(function(inp) {
                inp.addEventListener('input', function() {
                    var k = inp.getAttribute('data-ann');
                    self.annotationColors[k] = self.sanitizeHexColor(inp.value, self.annotationCatalog[k].color);
                    if (self.renderAllCharts) self.renderAllCharts();
                    if (self.onConfigChanged) self.onConfigChanged(false);
                });
                inp.addEventListener('change', function() {
                    if (self.onConfigChanged) self.onConfigChanged(true);
                });
            });
            listEl.querySelectorAll('.ann-title-input').forEach(function(inp) {
                inp.addEventListener('input', function() {
                    var k = inp.getAttribute('data-ann');
                    var val = inp.value.trim();
                    if (val === '' || val === self.annotationCatalog[k].label) {
                        delete self.annotationCustomLabels[k];
                    } else {
                        self.annotationCustomLabels[k] = inp.value;
                    }
                    if (self.renderAllCharts) self.renderAllCharts();
                    if (self.onConfigChanged) self.onConfigChanged(false);
                });
                inp.addEventListener('change', function() {
                    if (self.onConfigChanged) self.onConfigChanged(true);
                });
            });
            var resetAnnBtn = document.getElementById('resetAnnotationListBtn');
            if (resetAnnBtn && !resetAnnBtn._hasListener) {
                resetAnnBtn._hasListener = true;
                resetAnnBtn.addEventListener('click', function(e) {
                    e.preventDefault();
                    e.stopPropagation();
                    self.annotationVisibility = {};
                    self.annotationColors = {};
                    self.annotationCustomLabels = {};
                    Object.keys(self.annotationCatalog).forEach(function(k) {
                        self.annotationVisibility[k] = true;
                    });
                    self.currentAnnotation = 'true';
                    self.renderAnnotationList();
                    if (self.renderAllCharts) self.renderAllCharts();
                    if (self.onConfigChanged) self.onConfigChanged(true);
                });
            }
        },
        """)
    }
}