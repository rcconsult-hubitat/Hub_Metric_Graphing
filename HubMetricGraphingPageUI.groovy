library(
    name: "HubMetricGraphingPageUI",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    category: "Utility",
    description: "Main Dashboard Page, Metric Collection Config Page, View Management JS, and Dashboard Actions JS for Hub Metric Graphing."
)

Map mainPage(Map params = null) {
    debugLog("mainPage loaded.")
    Boolean oauthActive = true
    if (!state.accessToken) {
        try {
            createAccessToken()
            debugLog("OAuth access token generated successfully.")
        } catch (Exception e) {
            oauthActive = false
            debugLog("Failed to generate OAuth token: ${e.message}")
        }
    }
    ensureInitialInstallAndDefaultChild()

    List<String> fileList = []
    try {
        fileList = getActualHubFiles()
    } catch (Exception e) {
        debugLog("mainPage: getActualHubFiles error: ${e.message}")
    }

    List<String> availableDates = []
    try {
        availableDates = getStoredDates(false, fileList)
    } catch (Exception e) {
        debugLog("mainPage: getStoredDates error: ${e.message}")
    }
    if (!state.weeklyStorageCalculatedOnce) {
        try {
            recalculateWeeklyStorageKb()
        } catch (Exception e) {
            debugLog("mainPage: recalculateWeeklyStorageKb error: ${e.message}")
        }
    }

    Map liveMetrics = [
        freeOs: 0.0, cpuAvg: 0.0, totalJava: 0.0, freeJava: 0.0,
        directJava: 0.0, dbSize: 0.0, storageSize: 0.0, gatewayPing: 0.0,
        packetLoss: 0.0, pingJitter: 0.0, uptime: 0, temp: 0.0, annotation: "", epoch: 0L
    ]
    try {
        liveMetrics = fetchCurrentMetricValues()
    } catch (Exception e) {
        debugLog("mainPage: fetchCurrentMetricValues error: ${e.message}")
    }

    Map<String, String> metricOptions = buildActiveMetricOptions()
    Boolean viewsPreloaded = hasCachedChildViewsSummary()
    Map savedViews = viewsPreloaded ? (getChildViewsSummaryMap(false) ?: [:]) : [:]

    Boolean paused = (settings?.enableCollection == false || isAppDisabled())

    dynamicPage(name: "mainPage", title: "", install: true, uninstall: true) {
        section {
            StringBuilder topHtml = new StringBuilder(16384)
            topHtml.append(renderAppHeaderOverview())
            if (!oauthActive) {
                topHtml.append(stripLibraryMarkers("""
                    <div class="reliability-center w-full"><div class="surface-card border-1 surface-border border-round-lg p-3 mb-3 flex align-items-center gap-3">
                        <span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning" aria-hidden="true"><i class="fa-regular fa-triangle-exclamation text-xl"></i></span>
                        <div class="text-sm line-height-3"><strong>OAuth Setup Required:</strong> To enable the standalone fullscreen and SVG views, go to <em>Developer Tools &rarr; Apps Code</em>, open this app, click the <strong>OAuth</strong> button in the top toolbar, and click <strong>Update</strong>.</div>
                    </div></div>
                """))
            }
            topHtml.append(stripLibraryMarkers("""
                <div id="appPausedBanner" class="reliability-center w-full" style="${paused ? '' : 'display:none;'}"><div class="surface-card border-1 surface-border border-round-lg p-3 mb-3 flex align-items-center gap-3">
                    <span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning" aria-hidden="true"><i class="fa-regular fa-circle-pause text-xl"></i></span>
                    <div class="text-sm line-height-3"><strong>Data Collection Paused:</strong> Metrics logging is currently disabled. Historical data remains viewable below.</div>
                </div></div>
            """))
            topHtml.append(renderTopCollectionProxyCard(metricOptions, availableDates, liveMetrics, fileList, savedViews, viewsPreloaded))
            paragraph topHtml.toString()

            href name: "toConfigPage",
                 title: "Metric Collection",
                 page: "configPage",
                 description: ""

            paragraph renderBottomAccordionsHtml(metricOptions, availableDates, liveMetrics, fileList, savedViews, viewsPreloaded)
        }
    }
}

String getAppTopbarHtml() {
    return getCachedStaticString("appTopbarHtml") {
        """<div class="reliability-center w-full"><div class="rc-hub-topbar flex justify-content-end align-items-center mb-3"><div class="rc-hub-topbar-actions flex flex-wrap gap-2"><span class="p-button p-component p-button-icon-only p-button-rounded p-button-text home-page-icon-button flex-shrink-0 rc-help-trigger rc-topbar-help-trigger" tabindex="0" aria-label="Overview &amp; Quick Guide" data-pc-name="button" data-pc-section="root"><span class="p-button-icon fa-regular fa-circle-question" data-pc-section="icon"></span><span class="p-button-label" data-pc-section="label">&nbsp;</span><span class="rc-help-popup rc-topbar-help-popup surface-card border-1 surface-border border-round-lg p-3"><span class="block font-semibold text-base text-900 mb-2">Overview &amp; Quick Guide</span><span class="block text-sm text-600 line-height-3 mb-2">Monitor, record, and visualize your Hubitat hub's CPU, OS/Java memory, database size, storage, temperature, uptime, and gateway ping health directly on your hub.</span><ol class="mt-2 pt-2 pl-4 mb-0 text-sm text-900 line-height-3 border-top-1 surface-border"><li class="mb-1"><strong>Enable/Disable &amp; Configure Metrics:</strong> Click the green/red <strong>gauge icon</strong> on the first card to pause or resume metric logging, or click <strong>Configure</strong> (or the gear icon) to choose which hub metrics to record and set retention.</li><li class="mb-1"><strong>Create &amp; Customize Graphs:</strong> In <strong>Graph Management</strong>, enter a name and click <strong>Save</strong> or <strong>Save and Open Graph</strong>. Open any Graph to customize time ranges, granularity, event annotations, layouts, and copy Fullscreen or SVG dashboard URLs.</li><li class="mb-1"><strong>Monitor Live Values:</strong> Expand <strong>Live Values</strong> to inspect real-time metric readings polled directly from the hub.</li><li><strong>Backfill Events, Export &amp; Manage Files:</strong> Expand <strong>File Management</strong> (or click the top-bar folder icon) to retroactively import hub reboot/backup/mode event markers, export date ranges to JSON/CSV, import backups, or reset storage.</li></ol></span></span><a href="/hub/fileManager" target="_blank" class="p-button p-component p-button-icon-only p-button-rounded p-button-text home-page-icon-button app-button-link flex-shrink-0" title="Open Hubitat File Manager" aria-label="Open Hubitat File Manager" data-pc-name="button" data-pc-section="root"><span class="p-button-icon fa-regular fa-folder-tree" data-pc-section="icon"></span><span class="p-button-label" data-pc-section="label">&nbsp;</span></a><button type="button" id="topGearConfigBtn" class="p-button p-component p-button-icon-only p-button-rounded p-button-text home-page-icon-button flex-shrink-0" title="Metric Collection Settings" aria-label="Metric Collection Settings" data-pc-name="button" data-pc-section="root"><span class="p-button-icon fa-regular fa-gear" data-pc-section="icon"></span><span class="p-button-label" data-pc-section="label">&nbsp;</span></button></div></div></div>"""
    }
}

String renderAppHeaderOverview() {
    String rawTok = (state.accessToken ?: "").toString()
    if (rawTok) {
        String tokenEnc = URLEncoder.encode(rawTok, "UTF-8")
        String cssUrl = "/apps/api/${app.id}/api/asset?k=parent_css&v=${STATIC_BUNDLE_VERSION}&access_token=${tokenEnc}"
        return """${getSharedUi2HeadLinks()}<style class="rc-critical-style">${getCriticalAntiFoucCss()}</style><link rel="stylesheet" href="${cssUrl}">${getAppTopbarHtml()}"""
    }
    return """${getSharedUi2HeadLinks()}<style class="rc-theme-style">${getCombinedParentCssBlock()}</style>${getAppTopbarHtml()}"""
}

String renderTopCollectionProxyCard(Map<String, String> metricOptions = [:], List<String> availableDates = [], Map liveMetrics = [:], List<String> fileList = [], Map savedViews = null, Boolean viewsLoaded = true) {
    Boolean paused = (settings?.enableCollection == false || isAppDisabled())
    Integer metricCount = metricOptions ? metricOptions.size() : 0
    Map viewsMap = (savedViews != null) ? savedViews : (hasCachedChildViewsSummary() ? (getChildViewsSummaryMap(false) ?: [:]) : [:])
    String subAppCountStr = (viewsLoaded == false) ? "--" : viewsMap.size().toString()
    Integer daysCount = availableDates ? availableDates.size() : 0
    Integer filesCount = fileList ? (fileList.count { isMetricFilename(it) } as Integer) : 0
    String pollStr = "1 Minute"
    String retStr = (settings?.retentionDays != null ? settings.retentionDays : 365).toString()
    String lastReadStr = "--"
    String weeklyStorageStr = "--"
    String collBtnStateCls = paused ? "is-disabled" : "is-enabled"
    String collBtnTitle = paused ? "Data collection disabled - click to enable" : "Data collection enabled - click to disable"
    String collTitle = paused ? "Collection paused" : "Metrics tracked"

    return """<div class="reliability-center w-full"><div class="grid mb-2"><div class="col-12 md:col-4"><section id="dataCollectionProxyCard" class="surface-card border-1 surface-border border-round-lg p-3 h-full flex align-items-center gap-3"><button type="button" id="appEnableToggleBtn" class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem rc-app-enable-btn ${collBtnStateCls}" data-enabled="${!paused}" title="${collBtnTitle}" aria-label="${collBtnTitle}"><i class="fa-regular fa-gauge-high text-xl"></i></button><div class="flex-1 min-w-0"><div class="text-2xl font-semibold">${metricCount}</div><div id="kpiCollectionStatusTitle" class="font-medium">${collTitle}</div><div class="text-sm text-600 mt-1">Polling every ${pollStr}</div></div><button type="button" id="openConfigPageBtn" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-sliders-up"></span><span class="p-button-label">Configure</span></button></section></div><div class="col-12 md:col-4"><section class="surface-card border-1 surface-border border-round-lg p-3 h-full flex align-items-center gap-3"><span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning" aria-hidden="true"><i class="fa-regular fa-chart-line text-xl"></i></span><div><div id="kpiSubAppCount" class="text-2xl font-semibold">${subAppCountStr}</div><div class="font-medium">Graphs</div><div class="text-sm text-600 mt-1">Configured graphs &amp; dashboard URLs</div></div></section></div><div class="col-12 md:col-4"><section class="surface-card border-1 surface-border border-round-lg p-3 h-full flex align-items-center gap-3"><span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info" aria-hidden="true"><i class="fa-regular fa-calendar-days text-xl"></i></span><div><div class="text-2xl font-semibold">${daysCount}</div><div class="font-medium">Days recorded</div><div class="text-sm text-600 mt-1">${filesCount} metric log file${filesCount == 1 ? '' : 's'} stored on hub</div></div></section></div></div><div class="flex flex-wrap align-items-center gap-2 text-sm text-600 mb-3" role="status"><span>${metricCount} metrics enabled</span><span aria-hidden="true">&middot;</span><span>Last read <span id="headerLastReadVal">${lastReadStr}</span></span><span aria-hidden="true">&middot;</span><span>Poll interval ${pollStr}</span><span aria-hidden="true">&middot;</span><span>Retention ${retStr} days; daily auto-compression enabled</span><span aria-hidden="true">&middot;</span><span>Average weekly storage consumption <span id="headerWeeklyStorageVal">${weeklyStorageStr}</span></span></div></div>"""
}

Map configPage(Map params = null) {
    debugLog("configPage opened.")
    ensureParentTokens()
    dynamicPage(name: "configPage", title: "", nextPage: "mainPage", nextText: "Done") {
        section {
            paragraph """<div class="rc-header-card native-config-hidden" style="display:none!important;">${renderConfigPageUi2Styles()}</div>"""
        }

        section("Collection and Retention") {
            input "enableCollection", "bool",
                title: "Enable Data Collection",
                defaultValue: true,
                width: 12

            paragraph(stripLibraryMarkers("""
                <div>
                    <label for="pollIntervalReadOnly" class="rc-poll-interval-label flex align-items-center">
                        <span>Poll Interval</span>
                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Fixed at 1 Minute for high-resolution diagnostics. Samples are RAM-buffered (flushed every 5 minutes) and auto-compressed nightly with columnar GZIP, using only ~2&ndash;10 KB of storage per day depending on enabled metrics.</span></span>
                    </label>
                    <input type="text" id="pollIntervalReadOnly" class="p-inputtext p-component p-disabled w-full border-round-3xl" value="1 Minute" disabled readonly aria-label="Poll Interval" data-pc-name="inputtext" data-pc-section="root">
                </div>
            """))

            input "retentionDays", "number",
                title: "Data Retention (Days: 1 to 3650)" + renderInlineRetentionValidation(),
                range: "1..3650",
                defaultValue: 365,
                required: false,
                width: 12
        }

        section("Metrics to Collect") {
            paragraph """<div id="rcModernMetricSelector"></div>"""
            getLocalizedMetricCollectionCatalog().each { Map m ->
                input(
                    name: m.setting as String,
                    type: "bool",
                    title: m.title as String,
                    defaultValue: true,
                    width: 12
                )
            }
        }

        section("Graphs") {
            input "rememberChildAccordions", "bool",
                title: "Remember expanded/collapsed accordions when opening a Graph (when disabled, all accordions start minimized except Preview)",
                defaultValue: true,
                width: 12
        }

        section("Security & OAuth Token") {
            paragraph(stripLibraryMarkers("""
                <div class="flex align-items-center justify-content-between gap-3 flex-wrap">
                    <div class="text-base text-900 line-height-3 mb-0" style="flex:1 1 240px; color: var(--text-primary);">
                        <span>Regenerate OAuth token if existing endpoints are compromised. All active embed URLs will stop functioning until updated.</span>
                    </div>
                    <div class="mgmt-btn-group">
                        <button type="button" id="proxyRegenerateOAuthBtn" class="p-button p-component reliability-action-button p-button-rounded p-button-danger px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-key"></span><span class="p-button-label">Regenerate OAuth Token</span></button>
                    </div>
                </div>
            """))
            input "regenerateTokenBtn", "button", title: "Regenerate OAuth Token", width: 12
        }

        section("Logging") {
            input "enableDebug", "bool",
                title: "Enable Debug Logging (automatically turns off after 30 minutes)",
                defaultValue: false,
                width: 12
        }
    }
}

String getConfigPageCssBlock() {
    return getCachedStaticString("configPageCssBlock") {
        stripLibraryMarkers("""${getSharedCssBlock()}
        ${getParentAppCssBlock()}
        .mdl-cell:empty, .mdl-card:empty { display: none !important; margin: 0 !important; padding: 0 !important; height: 0 !important; border: none !important; }
        .rc-header-section-wrapper, .mdl-card:has(.rc-config-section-card), .mdl-card:has(.rc-header-card), .rc-cfg-accordion-body .mdl-card, .form-horizontal { background: transparent !important; border: none !important; box-shadow: none !important; padding: 0 !important; margin: 0 !important; min-height: unset !important; height: auto !important; width: 100% !important; max-width: 100% !important; display: block !important; box-sizing: border-box !important; overflow: visible !important; }
        .rc-config-section-card { padding: 0 !important; margin: 0 0 1rem 0 !important; width: 100% !important; max-width: 100% !important; box-sizing: border-box !important; overflow: visible !important; display: block !important; background: var(--bg-primary) !important; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; color: var(--text-primary) !important; }
        details.rc-config-section-card > summary { padding: 1.25rem !important; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1.25rem !important; font-weight: 700 !important; color: var(--text-color, var(--text-primary)) !important; display: flex !important; align-items: center !important; justify-content: space-between !important; gap: 0.75rem !important; cursor: pointer !important; user-select: none !important; list-style: none !important; }
        details.rc-config-section-card > summary::-webkit-details-marker, details.rc-config-section-card > summary::marker { display: none !important; content: "" !important; }
        details.rc-config-section-card[open] > summary { border-bottom: 1px solid var(--surface-border, var(--border-color)) !important; padding-bottom: 1rem !important; }
        details.rc-config-section-card[open] > summary .hubitat-accordion-icon { transform: rotate(180deg); }
        .rc-cfg-accordion-body { padding: 1.25rem !important; display: flex !important; flex-direction: column !important; gap: 1.25rem !important; width: 100% !important; box-sizing: border-box !important; }
        .rc-cfg-accordion-body .mdl-card__supporting-text { display: flex !important; flex-direction: column !important; gap: 1.25rem !important; width: 100% !important; box-sizing: border-box !important; margin: 0 !important; padding: 0 !important; }
        .rc-cfg-native-heading-hidden { display: none !important; height: 0 !important; margin: 0 !important; padding: 0 !important; }
        .rc-cfg-acc-badge { max-width: 100% !important; white-space: normal !important; text-align: center !important; }
        .rc-config-section-card .mdl-grid { display: flex !important; flex-direction: column !important; gap: 1.25rem !important; position: relative !important; margin: 0 !important; padding: 0 !important; width: 100% !important; max-width: 100% !important; box-sizing: border-box !important; overflow: visible !important; }
        .rc-config-section-card .mdl-grid:not(:has(.mdl-cell:not(.capability):not(.native-config-hidden)):not(:has(.rc-cfg-native-heading-hidden))) { display: none !important; margin: 0 !important; padding: 0 !important; height: 0 !important; }
        .rc-config-section-card .mdl-grid > .form-group:not(:has(.mdl-cell)):not(:has(input:not([type="hidden"]))) { position: absolute !important; width: 0 !important; height: 0 !important; margin: 0 !important; padding: 0 !important; overflow: hidden !important; pointer-events: none !important; }
        .rc-cfg-accordion-body :is(.mdl-cell, [class*="mdl-cell--"], .col-12, .col-xs-12, .col-sm-12, .col-md-12, .col-lg-12, .col-xs-6, .col-sm-6, .col-md-6, .col-md-4, .col-md-8, .field, .p-field) { margin: 0 !important; padding: 0 !important; width: 100% !important; max-width: 100% !important; flex: 0 0 auto !important; min-height: unset !important; display: block !important; box-sizing: border-box !important; overflow: visible !important; }
        .rc-cfg-accordion-body .mdl-cell:has(> .rc-cfg-native-heading-hidden) { display: none !important; margin: 0 !important; }
        .rc-config-section-card .form-group, .rc-config-section-card .mdl-textfield, .rc-config-section-card .mdl-selectfield, .rc-config-section-card .input-field, .rc-config-section-card .he-input-wrapper, .rc-config-section-card .SumoSelect { margin: 0 !important; padding: 0 !important; width: 100% !important; max-width: 100% !important; display: block !important; position: relative !important; box-sizing: border-box !important; }
        .rc-config-section-card .mdl-textfield:after, .rc-config-section-card .mdl-textfield:before, .rc-config-section-card .mdl-selectfield:after, .rc-config-section-card .mdl-selectfield:before, .rc-config-section-card .mdl-textfield__label:after, .rc-config-section-card .mdl-selectfield__icon, .rc-config-section-card .mdl-selectfield i, .rc-config-section-card .mdl-textfield i.mdl-icon-toggle__label, .rc-config-section-card .form-group i.material-icons, .rc-config-section-card .mdl-cell i.material-icons, .rc-config-section-card .SumoSelect > .CaptionCont, .rc-config-section-card .SumoSelect > .optWrapper, .rc-config-section-card .select-wrapper span.caret { display: none !important; content: none !important; }
        .rc-config-section-card .p-dropdown.w-full { max-width: 380px !important; height: 2.75rem !important; min-height: 2.75rem !important; }
        .rc-config-section-card .p-dropdown.w-full .p-dropdown-label { padding: 0 0.25rem 0 1rem !important; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; }
        .rc-config-section-card .control-label, .rc-config-section-card label.mdl-textfield__label, .rc-config-section-card label.mdl-selectfield__label, .rc-config-section-card .rc-poll-interval-label, .rc-config-section-card .mdl-cell label:not(.mdl-switch):not(.mdl-checkbox):not(.rc-pv-switch-label), .rc-config-section-card .form-group > label:not(.mdl-switch):not(.mdl-checkbox):not(.rc-pv-switch-label), .rc-config-section-card .mdl-textfield > label:not(.mdl-switch):not(.mdl-checkbox):not(.rc-pv-switch-label) { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; font-weight: 600 !important; color: var(--text-color, var(--text-primary)) !important; margin: 0 0 0.375rem 0 !important; padding: 0 0 0 0.25rem !important; display: flex !important; align-items: center !important; position: static !important; top: auto !important; left: auto !important; transform: none !important; pointer-events: auto !important; width: 100% !important; line-height: 1.4 !important; }
        .rc-config-section-card input[type="number"], .rc-config-section-card input[type="text"], #pollIntervalReadOnly { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; height: 2.75rem !important; min-height: 2.75rem !important; padding: 0.5rem 1rem !important; border-radius: 1.5rem !important; border: 1px solid var(--surface-border, var(--border-color)) !important; background: var(--bg-primary) !important; color: var(--text-primary) !important; width: 100% !important; max-width: 380px !important; box-sizing: border-box !important; -moz-appearance: textfield !important; appearance: textfield !important; }
        .rc-config-section-card input.p-inputtext.border-round-3xl { border-radius: 1.5rem !important; }
        .rc-config-section-card .req-ind, .rc-config-section-card .required-indicator, .rc-config-section-card span.required-indicator, .rc-config-section-card .form-group .required-indicator { display: none !important; }
        .rc-config-section-card input[type="number"]::-webkit-outer-spin-button, .rc-config-section-card input[type="number"]::-webkit-inner-spin-button { -webkit-appearance: none !important; margin: 0 !important; display: none !important; }
        .rc-config-section-card div.flex.align-items-center.py-1 { padding: 0 !important; }
        #rcModernMetricSelector { width: 100%; box-sizing: border-box; }
        .rc-sensor-picker-toolbar { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.5rem; padding: 0.75rem 1rem; margin-bottom: 0.75rem; border-radius: var(--border-radius, 0.5rem); border: 1px solid var(--surface-border, var(--border-color)); background: var(--surface-ground, rgba(128, 128, 128, 0.06)); }
        .rc-sensor-picker-summary { display: flex; align-items: center; gap: 0.5rem; font-size: 0.875rem; color: var(--text-color, var(--text-primary)); }
        .rc-sensor-picker-summary i { font-size: 0.875rem; }
        .rc-sensor-picker-toolbar-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 0.5rem; margin-left: auto; }
        .rc-sensor-mini-btn { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; padding: 0 1rem !important; height: 2.4rem !important; min-height: 2.4rem !important; white-space: nowrap !important; width: auto !important; min-width: 0 !important; }
        .rc-sensor-dev-grid { display: flex; flex-direction: column; gap: 0.5rem; width: 100%; }
        .rc-sensor-dev-tile { display: flex; align-items: center; justify-content: space-between; flex-wrap: nowrap; gap: 0.5rem; padding: 0.5rem 0.75rem; min-height: 2.75rem; margin-bottom: 0; border: 1px solid var(--surface-border, var(--border-color)); border-radius: var(--border-radius, 0.5rem); background-color: var(--surface-card, var(--bg-primary)); cursor: pointer; user-select: none; width: 100%; box-sizing: border-box; min-width: 0; box-shadow: none !important; transition: background-color 0.15s ease, border-color 0.15s ease; }
        .rc-sensor-dev-tile:hover { background-color: var(--surface-hover, rgba(0, 0, 0, 0.03)); }
        [data-theme="dark"] .rc-sensor-dev-tile:hover, [data-hubitat-theme="dark"] .rc-sensor-dev-tile:hover { background-color: var(--surface-hover, rgba(255, 255, 255, 0.04)); }
        .rc-picker-item-left { display: flex; align-items: center; gap: 0.75rem; flex: 1 1 auto; min-width: 0; }
        .rc-picker-item-left .p-inputswitch { margin-right: 0; flex-shrink: 0; }
        .rc-sensor-dev-name { font-size: 1rem; font-weight: 400; color: var(--text-color, var(--text-primary)); line-height: 1.35; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; flex: 1 1 auto; min-width: 0; }""")
    }
}

String getConfigPageBundleJs() {
    return getCachedStaticString("configPageBundleJs") {
        stripLibraryMarkers("""${getSharedJsPrelude()}
window._rcMountMetricConfig_${STATIC_BUNDLE_VERSION} = function(boot) {
var BOOT = boot || {};
var appId = String(BOOT.appId || '0');
var metricCatalog = Array.isArray(BOOT.metricCatalog) ? BOOT.metricCatalog : [];
if (BOOT.hubTimeZone) window._rcHubTimeZone = BOOT.hubTimeZone;
if (BOOT.hubTempScale) window._rcHubTempScale = BOOT.hubTempScale;
if (BOOT.hubTimeFormat) window._rcHubTimeFormat = BOOT.hubTimeFormat;
var isMutating = false;
function findNativeSettingInput(settingName) {
return document.querySelector('input[name="settings[' + settingName + ']"], select[name="settings[' + settingName + ']"]') || document.querySelector('input[name="' + settingName + '"], select[name="' + settingName + '"]') || document.getElementById('settings[' + settingName + ']');
}
function findNativeMetricCheckbox(settingName) {
return document.querySelector('input[type="checkbox"][name="settings[' + settingName + ']"]') || document.querySelector('input[type="checkbox"][name="' + settingName + '"]') || document.getElementById('settings[' + settingName + ']');
}
function fmtPollInterval(rawPoll) {
var v = String(rawPoll || '1').trim();
var n = parseInt(v, 10);
if (!isNaN(n) && String(n) === v) return n + ' min';
if (v.toLowerCase() === '1 minute') return '1 min';
return v || '1 min';
}
function fmtRet(days) {
var d = parseInt(days, 10);
if (isNaN(d) || d < 1) d = 365;
return d === 365 ? '1 year (365 days)' : (d + (d === 1 ? ' day' : ' days'));
}
function setConfigSectionBadge(secKey, txt) {
var det = document.querySelector('details.rc-config-section-card[data-sec-key="' + secKey + '"]');
if (!det) return;
var b = det.querySelector('summary .rc-cfg-acc-badge');
if (b && b.textContent !== txt) b.textContent = txt;
}
function getInitialBadgeForSection(secKey) {
if (secKey === 'collection and retention') {
var enabled = (BOOT.enableCollection !== false);
var pollLbl = fmtPollInterval(BOOT.pollInterval);
var retDays = (BOOT.retentionDays != null) ? BOOT.retentionDays : 365;
return (enabled ? 'Enabled' : 'Paused') + ' \u00b7 ' + pollLbl + ' \u00b7 Retention: ' + fmtRet(retDays);
}
if (secKey === 'metrics to collect') {
var totalCnt = Number(BOOT.totalMetricsCount || metricCatalog.length || 0);
var selCnt = (BOOT.selectedMetricsCount != null) ? Number(BOOT.selectedMetricsCount) : metricCatalog.filter(function(m) { return m.selected; }).length;
return selCnt + ' / ' + totalCnt + ' metrics selected';
}
if (secKey === 'graphs') {
var remAcc = (BOOT.rememberChildAccordions !== false);
return remAcc ? 'Remember Accordions: On' : 'Preview Only on Open';
}
if (secKey === 'security & oauth token') {
return BOOT.hasAccessToken ? 'OAuth Active' : 'OAuth Off';
}
if (secKey === 'logging') {
return BOOT.enableDebugLogging ? 'Info + Debug (30m)' : 'Info & Warnings';
}
return '';
}
function refreshAllConfigSectionBadges() {
var enCb = findNativeSettingInput('enableCollection');
var enabled = enCb ? Boolean(enCb.checked) : (BOOT.enableCollection !== false);
var pollLbl = fmtPollInterval(BOOT.pollInterval);
var retInp = findNativeSettingInput('retentionDays');
var retDays = (retInp && String(retInp.value || '').trim() !== '') ? retInp.value.trim() : ((BOOT.retentionDays != null) ? BOOT.retentionDays : 365);
setConfigSectionBadge('collection and retention', (enabled ? 'Enabled' : 'Paused') + ' \u00b7 ' + pollLbl + ' \u00b7 Retention: ' + fmtRet(retDays));
var host = document.getElementById('rcModernMetricSelector');
var totalCnt = metricCatalog.length || Number(BOOT.totalMetricsCount || 0);
var selCnt = (host && host.getAttribute('data-rendered') === 'true')
? metricCatalog.filter(function(m) { return m.selected; }).length
: ((BOOT.selectedMetricsCount != null) ? Number(BOOT.selectedMetricsCount) : metricCatalog.filter(function(m) { return m.selected; }).length);
setConfigSectionBadge('metrics to collect', selCnt + ' / ' + totalCnt + ' metrics selected');
var remCb = findNativeSettingInput('rememberChildAccordions');
var remAcc = remCb ? Boolean(remCb.checked) : (BOOT.rememberChildAccordions !== false);
setConfigSectionBadge('graphs', remAcc ? 'Remember Accordions: On' : 'Preview Only on Open');
setConfigSectionBadge('security & oauth token', BOOT.hasAccessToken ? 'OAuth Active' : 'OAuth Off');
var dbgCb = findNativeSettingInput('enableDebug');
var dbgOn = dbgCb ? Boolean(dbgCb.checked) : Boolean(BOOT.enableDebugLogging);
setConfigSectionBadge('logging', dbgOn ? 'Info + Debug (30m)' : 'Info & Warnings');
}
function hideNativeMetricInputs() {
if (!Array.isArray(metricCatalog)) return;
metricCatalog.forEach(function(item) {
var cb = findNativeMetricCheckbox(item.setting);
if (!cb || cb.closest('#rcModernMetricSelector')) return;
var cell = cb.closest('.mdl-cell') || cb.closest('.form-group');
if (cell && !cell.querySelector('#rcModernMetricSelector')) {
cell.classList.add('native-config-hidden');
cell.style.setProperty('display', 'none', 'important');
}
});
}
function syncMetricToNative(item) {
var cb = findNativeMetricCheckbox(item.setting);
if (!cb) return;
cb.checked = Boolean(item.selected);
try { cb.dispatchEvent(new Event('change', { bubbles: true })); } catch (e) {}
}
function syncConfigTheme() {
try {
var checkEl = function(el) {
if (!el) return null;
var ht = el.getAttribute('data-hubitat-theme');
if (ht === 'dark' || ht === 'light') return ht;
var cls = (el.className && typeof el.className === 'string') ? el.className.toLowerCase() : '';
if (cls.indexOf('dark') !== -1 || el.getAttribute('data-bs-theme') === 'dark') return 'dark';
return null;
};
var resolved = checkEl(document.documentElement) || checkEl(document.body);
if (!resolved) {
try {
if (window.parent && window.parent !== window && window.parent.document) {
resolved = checkEl(window.parent.document.documentElement) || checkEl(window.parent.document.body);
}
} catch (eP) {}
}
if (!resolved) {
var darkLinks = document.querySelectorAll('link[rel="stylesheet"][href*="dark"], style[id*="dark"]');
if (darkLinks && darkLinks.length > 0) resolved = 'dark';
}
if (!resolved && window.localStorage) {
var lsKeys = ['darkMode', 'theme', 'he_theme', 'hubitat_theme', 'uiMode', 'colorScheme'];
for (var k = 0; k < lsKeys.length; k++) {
var v = String(localStorage.getItem(lsKeys[k]) || '').toLowerCase();
if (v === 'true' || v === 'dark' || v.indexOf('dark') !== -1) { resolved = 'dark'; break; }
if (v === 'false' || v === 'light') { resolved = 'light'; break; }
}
}
resolved = resolved || 'light';
if (document.documentElement.getAttribute('data-theme') !== resolved) {
document.documentElement.setAttribute('data-theme', resolved);
}
} catch (eTh) {}
}
function renderModernMetricPicker() {
var host = document.getElementById('rcModernMetricSelector');
if (!host || host.getAttribute('data-rendered') === 'true' || !Array.isArray(metricCatalog)) return;
metricCatalog.forEach(function(item) {
var cb = findNativeMetricCheckbox(item.setting);
if (cb) item.selected = Boolean(cb.checked);
});
host.setAttribute('data-rendered', 'true');
host.innerHTML =
'<div class="rc-sensor-picker-toolbar">' +
'<div id="rcMetricSummary" class="rc-sensor-picker-summary"></div>' +
'<div class="rc-sensor-picker-toolbar-actions">' +
'<button type="button" id="rcMetricSelectAllBtn" class="p-button p-component reliability-action-button p-button-rounded rc-sensor-mini-btn white-space-nowrap"><span class="p-button-label">Select All</span></button>' +
'<button type="button" id="rcMetricClearBtn" class="p-button p-component reliability-action-button p-button-rounded rc-sensor-mini-btn white-space-nowrap"><span class="p-button-label">Clear</span></button>' +
'</div></div>' +
'<div id="rcMetricTileGrid" class="rc-sensor-dev-grid"></div>';
var grid = document.getElementById('rcMetricTileGrid'), summaryEl = document.getElementById('rcMetricSummary'), selectAllBtn = document.getElementById('rcMetricSelectAllBtn'), clearBtn = document.getElementById('rcMetricClearBtn');
var tileControllers = [];
function refreshSummary() {
var selCnt = metricCatalog.filter(function(m) { return m.selected; }).length;
var totalCnt = metricCatalog.length;
summaryEl.innerHTML = (selCnt > 0 ? '<i class="fa-regular fa-circle-check text-green-500" aria-hidden="true"></i>' : '<i class="fa-regular fa-circle-info text-600" aria-hidden="true"></i>') + '<span><strong>' + selCnt + ' / ' + totalCnt + '</strong> metrics selected</span>';
if (selectAllBtn) {
var allSelected = totalCnt === 0 || selCnt === totalCnt;
selectAllBtn.disabled = allSelected;
selectAllBtn.classList.toggle('p-disabled', allSelected);
}
if (clearBtn) {
var noneSelected = selCnt === 0;
clearBtn.disabled = noneSelected;
clearBtn.classList.toggle('p-disabled', noneSelected);
}
setConfigSectionBadge('metrics to collect', selCnt + ' / ' + totalCnt + ' metrics selected');
}
metricCatalog.forEach(function(item) {
var isSel = Boolean(item.selected);
var tile = document.createElement('div');
tile.className = 'rc-sensor-dev-tile';
tile.title = item.title;
tile.innerHTML =
'<div class="rc-picker-item-left">' +
'<div class="p-inputswitch p-component p-inputswitch-fixed-width' + (isSel ? ' p-highlight' : '') + '" data-pc-name="inputswitch" data-pc-section="root" data-p-highlight="' + (isSel ? 'true' : 'false') + '" data-p-disabled="false" style="position:relative;">' +
'<input type="checkbox" role="switch" class="p-inputswitch-input" aria-checked="' + (isSel ? 'true' : 'false') + '" data-pc-section="input"' + (isSel ? ' checked' : '') + ' aria-label="' + escapeHtml(item.title) + '">' +
'<span class="p-inputswitch-slider" data-pc-section="slider"></span>' +
'</div>' +
'<i class="fa-regular ' + escapeHtml(item.icon) + ' text-600 fa-fw flex-shrink-0" aria-hidden="true"></i>' +
'<span class="rc-sensor-dev-name">' + escapeHtml(item.title) + '</span>' +
'</div>';
var sw = tile.querySelector('.p-inputswitch'), cb = tile.querySelector('input');
var tc = {
item: item,
el: tile,
setSelected: function(val) {
item.selected = Boolean(val);
cb.checked = item.selected;
cb.setAttribute('aria-checked', item.selected ? 'true' : 'false');
sw.classList.toggle('p-highlight', item.selected);
sw.setAttribute('data-p-highlight', item.selected ? 'true' : 'false');
syncMetricToNative(item);
}
};
tile.addEventListener('click', function(e) {
if (e.target === cb) return;
e.preventDefault();
tc.setSelected(!item.selected);
refreshSummary();
});
cb.addEventListener('change', function(e) {
e.stopPropagation();
tc.setSelected(Boolean(cb.checked));
refreshSummary();
});
tileControllers.push(tc);
grid.appendChild(tile);
});
if (selectAllBtn) selectAllBtn.addEventListener('click', function(e) { e.preventDefault(); tileControllers.forEach(function(tc) { if (!tc.item.selected) tc.setSelected(true); }); refreshSummary(); });
if (clearBtn) clearBtn.addEventListener('click', function(e) { e.preventDefault(); tileControllers.forEach(function(tc) { if (tc.item.selected) tc.setSelected(false); }); refreshSummary(); });
refreshSummary();
}
function isFooter(el) {
return Boolean(el && el.querySelector && (el.querySelector('#Done, button[id*="Done"], input[id*="Done"], button[name*="_action_"], input[name*="_action_"]') || el.id === 'Done'));
}
function ensureMetricConfigHostBackButton() {
var bar = document.getElementById('divAppUISettings');
var appIdStr = String((boot && boot.appId) || '').trim();
if (!bar || !appIdStr || appIdStr === '0' || document.getElementById('rcBackToParentWrap')) return;
var pUrl = '/installedapp/configure/' + encodeURIComponent(appIdStr) + '/mainPage';
var ttl = 'Back to Hub Metric Graphing';
var w = document.createElement('div');
w.id = 'rcBackToParentWrap';
w.className = 'p-2';
var a = document.createElement('a');
a.id = 'rcBackToParentLink';
a.href = pUrl;
a.title = ttl;
a.setAttribute('aria-label', ttl);
a.className = 'no-underline';
a.addEventListener('click', function(ev) {
if (ev && (ev.ctrlKey || ev.metaKey || ev.shiftKey || ev.altKey || (ev.button != null && ev.button !== 0))) return;
if (ev) { ev.preventDefault(); ev.stopPropagation(); }
var bk = document.getElementById('rcBackToParentWrap');
if (bk) { try { bk.remove(); } catch (eBk) {} }
window.location.href = pUrl;
});
var ic = document.createElement('i');
ic.className = 'fa-regular fa-arrow-left text-2xl';
a.appendChild(ic);
w.appendChild(a);
var tEl = document.getElementById('divAppUIAppTitle');
if (tEl && tEl.parentElement === bar) bar.insertBefore(w, tEl.nextSibling);
else {
var fIc = bar.querySelector('a[href*="/installedapp/status/"], #divExpandAppUI, a[href*="/logs"]');
var rW = fIc ? (fIc.parentElement === bar ? fIc : fIc.parentElement) : bar.firstChild;
bar.insertBefore(w, rW);
}
}
function applyUi2Styling() {
if (isMutating) return;
isMutating = true;
try {
syncConfigTheme();
ensureMetricConfigHostBackButton();
var headerCard = document.querySelector('.rc-header-card');
if (headerCard) {
var hdrCell = headerCard.closest('.mdl-cell');
if (hdrCell) { hdrCell.classList.add('native-config-hidden'); hdrCell.style.setProperty('display', 'none', 'important'); }
var parentMdlCard = headerCard.closest('.mdl-card');
if (parentMdlCard && !parentMdlCard.classList.contains('rc-header-section-wrapper')) parentMdlCard.classList.add('rc-header-section-wrapper');
}
var rawHeadings = document.querySelectorAll('.page-content h3, .content h3, .mdl-card h3, .page-content h4, .content h4, .mdl-card h4, .page-content legend, .content legend, .mdl-card legend, .section-title, .mdl-card__title-text, .collapse-title, h3, h4, legend');
var candHeadings = [];
rawHeadings.forEach(function(h) {
if (h.closest('.rc-header-card')) return;
var txt = (h.textContent || '').trim();
if (txt === 'Collection and Retention' || txt === 'Metrics to Collect' || txt === 'Graphs' || txt === 'Security & OAuth Token' || txt === 'Logging' || h.classList.contains('section-title') || h.classList.contains('mdl-card__title-text') || h.classList.contains('collapse-title')) {
if (candHeadings.indexOf(h) === -1) candHeadings.push(h);
}
});
var secHeadings = candHeadings.filter(function(h) { return !candHeadings.some(function(other) { return other !== h && other.contains(h); }); });
secHeadings.forEach(function(h) {
if (h.closest('.rc-config-section-card')) return;
var rawTitle = String(h.textContent || '').replace(/\\s+/g, ' ').trim();
var secKey = rawTitle.toLowerCase();
var cur = h.parentElement, topEl = h;
while (cur && cur !== document.body && cur.tagName !== 'FORM' && cur.tagName !== 'MAIN') {
if (cur.querySelector('.rc-header-card') || isFooter(cur)) break;
var hCount = 0;
for (var idx = 0; idx < secHeadings.length; idx++) { if (cur.contains(secHeadings[idx])) hCount++; }
if (hCount > 1) break;
topEl = cur;
cur = cur.parentElement;
}
if (topEl && topEl.parentElement) {
var det = document.createElement('details');
det.className = 'rc-config-section-card p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion';
det.setAttribute('data-sec-key', secKey);
var sumEl = document.createElement('summary');
var badgeTxt = getInitialBadgeForSection(secKey);
var badgeHtml = badgeTxt ? ('<span class="rc-meta-pill rc-cfg-acc-badge">' + escapeHtml(badgeTxt) + '</span>') : '';
sumEl.innerHTML = '<div class="hubitat-summary-left flex align-items-center"><span>' + escapeHtml(rawTitle) + '</span></div>' +
'<div class="hubitat-summary-right">' + badgeHtml + '<span class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div>';
var bodyWrap = document.createElement('div');
bodyWrap.className = 'rc-accordion-body rc-cfg-accordion-body';
det.appendChild(sumEl);
det.appendChild(bodyWrap);
topEl.parentElement.insertBefore(det, topEl);
h.classList.add('rc-cfg-native-heading-hidden');
var nx = topEl;
while (nx) {
var after = nx.nextElementSibling;
if (nx !== topEl) {
if (nx.classList && nx.classList.contains('rc-config-section-card')) break;
var hitsOther = secHeadings.some(function(sh) { return sh !== h && (nx === sh || nx.contains(sh)); });
if (hitsOther || isFooter(nx)) break;
}
bodyWrap.appendChild(nx);
nx = after;
}
bodyWrap.addEventListener('input', refreshAllConfigSectionBadges);
bodyWrap.addEventListener('change', refreshAllConfigSectionBadges);
bodyWrap.addEventListener('click', function() { setTimeout(refreshAllConfigSectionBadges, 0); });
}
});
hideNativeMetricInputs();
renderModernMetricPicker();
refreshAllConfigSectionBadges();
document.querySelectorAll('.rc-config-section-card input[type="text"]:not(.p-inputtext), .rc-config-section-card input[type="number"]:not(.p-inputtext), .rc-config-section-card input[type="password"]:not(.p-inputtext), .rc-config-section-card .mdl-textfield__input:not(.p-inputtext)').forEach(function(el) {
if (el.closest('#rcModernMetricSelector')) return;
el.classList.remove('form-control-sm', 'mdl-textfield__input', 'form-control');
el.classList.add('p-inputtext', 'p-component', 'w-full', 'border-round-3xl');
el.setAttribute('data-pc-name', 'inputtext'); el.setAttribute('data-pc-section', 'root');
if (el.value && el.value.trim() !== '') el.classList.add('p-filled');
var wrapper = el.closest('.mdl-textfield, .form-group, .mdl-cell');
if (wrapper) {
wrapper.classList.remove('mdl-textfield', 'mdl-js-textfield', 'mdl-textfield--floating-label', 'is-upgraded', 'is-dirty');
var lbl = wrapper.querySelector('label:not(.mdl-switch):not(.rc-pv-switch-label)');
if (lbl) { lbl.classList.remove('mdl-textfield__label'); lbl.classList.add('flex', 'align-items-center'); }
}
});
if (window.initHubitatPrimeSwitches) window.initHubitatPrimeSwitches(document);
if (window.initHubitatPrimeDropdowns) window.initHubitatPrimeDropdowns(document);
var nativeRegenBtn = null;
document.querySelectorAll('.rc-config-section-card button, .rc-config-section-card input[type="button"], .rc-config-section-card input[type="submit"]').forEach(function(btn) {
if (btn.id === 'proxyRegenerateOAuthBtn' || btn.closest('#rcModernMetricSelector')) return;
var bTxt = ((btn.getAttribute('name') || '') + ' ' + (btn.getAttribute('value') || '') + ' ' + (btn.innerText || btn.textContent || '')).toLowerCase();
if (bTxt.indexOf('regeneratetokenbtn') !== -1 || bTxt.indexOf('regenerate oauth token') !== -1) {
nativeRegenBtn = btn;
var cell = btn.closest('.mdl-cell');
if (cell && !cell.querySelector('#proxyRegenerateOAuthBtn')) { cell.classList.add('native-config-hidden'); cell.style.setProperty('display', 'none', 'important'); }
else { btn.classList.add('native-config-hidden'); btn.style.setProperty('display', 'none', 'important'); }
}
});
var proxyRegenBtn = document.getElementById('proxyRegenerateOAuthBtn');
if (proxyRegenBtn && !proxyRegenBtn._hasRegenListener) {
proxyRegenBtn._hasRegenListener = true;
proxyRegenBtn.addEventListener('click', function(e) {
e.preventDefault(); e.stopPropagation();
if (!nativeRegenBtn) return;
var m = document.getElementById('rcCfgRegenModal');
if (!m) {
m = document.createElement('div');
m.id = 'rcCfgRegenModal';
m.className = 'p-dialog-mask p-component-overlay p-component-overlay-enter rc-modal-overlay';
m.setAttribute('data-pc-section', 'mask');
m.innerHTML = '<div class="p-dialog p-component p-confirm-dialog hubitat-confirm-dialog" role="alertdialog" aria-labelledby="rcCfgRegenTitle" aria-modal="true" data-pc-name="dialog" data-pc-section="root" style="display:flex;flex-direction:column;pointer-events:auto;" data-pd-focustrap="true"><div class="p-dialog-header" data-pc-section="header"><span id="rcCfgRegenTitle" class="p-dialog-title" data-pc-section="title">Regenerate OAuth Token</span><div class="p-dialog-header-icons" data-pc-section="headericons"><button id="rcCfgRegenClose" class="p-dialog-header-icon p-dialog-header-close p-link" aria-label="Close" type="button" data-pc-section="closebutton" data-pc-group-section="headericon"><i class="fa-regular fa-xmark" aria-hidden="true"></i></button></div></div><div class="p-dialog-content" data-pc-section="content"><span class="fa-regular fa-triangle-exclamation p-confirm-dialog-icon"></span><span class="p-confirm-dialog-message">This will immediately revoke active OAuth tokens across this app and all child Graphs. Existing dashboard URLs will need to be updated. Continue?</span></div><div class="p-dialog-footer" data-pc-section="footer"><button id="rcCfgRegenNo" class="p-button p-component p-confirm-dialog-reject p-button-primary" type="button" aria-label="Cancel" autofocus="" data-pc-name="rejectbutton" data-pc-extend="button" data-pc-section="root"><span class="p-button-label" data-pc-section="label">Cancel</span></button><button id="rcCfgRegenYes" class="p-button p-component p-confirm-dialog-accept p-button-text" type="button" aria-label="Regenerate" data-pc-name="acceptbutton" data-pc-extend="button" data-pc-section="root"><span class="p-button-label" data-pc-section="label">Regenerate</span></button></div></div>';
document.body.appendChild(m);
var cls = function() { m.classList.remove('rc-modal-open'); m.style.display = 'none'; if (m._rcEsc) { document.removeEventListener('keydown', m._rcEsc); m._rcEsc = null; } };
m._cls = cls;
document.getElementById('rcCfgRegenClose').onclick = cls;
document.getElementById('rcCfgRegenNo').onclick = cls;
m.onclick = function(ev) { if (ev.target === m) cls(); };
document.getElementById('rcCfgRegenYes').onclick = function() { cls(); if (nativeRegenBtn) nativeRegenBtn.click(); };
}
if (m._rcEsc) document.removeEventListener('keydown', m._rcEsc);
m._rcEsc = function(ev) { if (ev.key === 'Escape' && m._cls) m._cls(); };
document.addEventListener('keydown', m._rcEsc);
m.style.display = ''; m.classList.add('rc-modal-open');
var noBtn = document.getElementById('rcCfgRegenNo');
if (noBtn) { try { noBtn.focus(); } catch (eF) {} }
});
}
} finally { isMutating = false; }
}
if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', applyUi2Styling);
else applyUi2Styling();
setTimeout(applyUi2Styling, 50); setTimeout(applyUi2Styling, 200);
if (window.MutationObserver) {
var rafPending = false;
var observer = new MutationObserver(function(mutations) {
if (!document.getElementById('rcModernMetricSelector') && !document.querySelector('.rc-header-card')) { observer.disconnect(); var oldBk = document.getElementById('rcBackToParentWrap'); if (oldBk) { try { oldBk.remove(); } catch (eRb) {} } var oldM = document.getElementById('rcCfgRegenModal'); if (oldM) { if (oldM._cls) oldM._cls(); try { oldM.remove(); } catch (eRmM) {} } return; }
if (isMutating || rafPending) return;
var hasRelevant = false;
for (var mi = 0; mi < mutations.length; mi++) {
var t = mutations[mi].target;
var elT = (t && t.nodeType === 1) ? t : (t ? t.parentElement : null);
if (!elT) continue;
if (elT.closest && elT.closest('.p-dropdown-panel, #rcGlobalHelpPortal, .rc-help-portal, #rcModernMetricSelector, #rcCfgRegenModal, .rc-cfg-acc-badge')) continue;
hasRelevant = true;
break;
}
if (!hasRelevant) return;
rafPending = true;
requestAnimationFrame(function() { rafPending = false; applyUi2Styling(); });
});
observer.observe(document.body, { childList: true, subtree: true });
}
};""")
    }
}

String renderConfigPageUi2Styles() {
    String appIdStr = app?.id ? app.id.toString() : "0"
    String tzId = ((location.timeZone ?: TimeZone.getDefault()).ID ?: "UTC").toString().replace("'", "")
    List<Map> metricPickerItems = getLocalizedMetricCollectionCatalog().collect { Map m ->
        String sName = m.setting as String
        Boolean isSel = (settings == null || settings[sName] != false)
        [setting: sName, title: (m.title as String), icon: (m.icon as String), selected: isSel]
    }
    String bootJson = safeInlineJson([
        appId                  : appIdStr,
        hubTimeZone            : tzId,
        hubTempScale           : getHubTempScale(),
        hubTimeFormat          : getHubTimeFormat(),
        metricCatalog          : metricPickerItems,
        enableCollection       : (settings?.enableCollection != false),
        pollInterval           : (settings?.pollInterval ?: "1").toString(),
        retentionDays          : (settings?.retentionDays != null ? (settings.retentionDays as Integer) : 365),
        rememberChildAccordions: isRememberChildAccordionsEnabled(),
        hasAccessToken         : Boolean.valueOf(state?.accessToken != null && state.accessToken.toString().length() > 0),
        enableDebugLogging     : isDebugEnabled(),
        selectedMetricsCount   : buildActiveMetricOptions().size(),
        totalMetricsCount      : METRIC_COLLECTION_CATALOG.size()
    ])
    String mountFn = "_rcMountMetricConfig_${STATIC_BUNDLE_VERSION}"
    String rawTok = (state.accessToken ?: "").toString()
    if (rawTok) {
        String tokenEnc = URLEncoder.encode(rawTok, "UTF-8")
        String cssUrl = "/apps/api/${appIdStr}/api/asset?k=config_css&v=${STATIC_BUNDLE_VERSION}&access_token=${tokenEnc}"
        String jsUrl = "/apps/api/${appIdStr}/api/asset?k=config_js&v=${STATIC_BUNDLE_VERSION}&access_token=${tokenEnc}"
        return """${getSharedUi2HeadLinks()}<style class="rc-critical-style">${getCriticalAntiFoucCss()}</style><link rel="stylesheet" href="${cssUrl}"><script>(function(){var b=${bootJson},fn='${mountFn}',u='${jsUrl}';if(typeof window[fn]==='function'){window[fn](b);return;}var s=document.createElement('script');s.src=u;s.async=false;s.onload=function(){if(typeof window[fn]==='function')window[fn](b);};document.head.appendChild(s);})();</script>"""
    }
    return """${getSharedUi2HeadLinks()}<style class="rc-theme-style">${getConfigPageCssBlock()}</style><script>(function(){${getConfigPageBundleJs()}window['${mountFn}'](${bootJson});})();</script>"""
}

String renderInlineRetentionValidation() {
    return getCachedStaticString("inlineRetentionValidation") {
        """<script>(function(){function setupValidation(){var input=document.querySelector('input[name="settings[retentionDays]"]')||document.querySelector('input[name="retentionDays"]');var form=input?input.closest('form'):document.querySelector('form');if(!input)return;if(form)form.setAttribute('novalidate','true');input.addEventListener('invalid',function(e){e.preventDefault();});function getActionButtons(){return document.querySelectorAll('input[name*="action"], button[name*="action"], input[type="submit"], button[type="submit"], .mdl-button--primary, #Done');}function validate(){var raw=input.value.trim(),val=Number(raw),isInvalid=raw===''||isNaN(val)||!Number.isInteger(val)||val<1||val>3650,buttons=getActionButtons();if(isInvalid){input.classList.add('p-invalid');buttons.forEach(function(btn){btn.disabled=true;btn.setAttribute('disabled','disabled');btn.classList.add('p-disabled');});}else{input.classList.remove('p-invalid');buttons.forEach(function(btn){btn.disabled=false;btn.removeAttribute('disabled');btn.classList.remove('p-disabled');});}}['input','keyup','change','paste','blur'].forEach(function(evt){input.addEventListener(evt,validate);});validate();}if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',setupValidation);else setupValidation();})();</script>"""
    }
}

String getParentManagementJs() {
    return getCachedStaticString("parentManagementJs") {
        stripLibraryMarkers("""
setupHubitatThemeObserver: function() {
var self = this, refreshTheme = function() { self.applyThemeAttribute('auto'); };
if (window._rcMetricThemeCleanup) window._rcMetricThemeCleanup();
var obs = null, mql = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;
if (typeof MutationObserver !== 'undefined') {
obs = new MutationObserver(function() {
if (!document.getElementById('dataCollectionProxyCard') && !document.getElementById('rcChildPageRoot')) {
if (window._rcMetricThemeCleanup) window._rcMetricThemeCleanup();
return;
}
refreshTheme();
});
if (document.documentElement) obs.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'data-bs-theme', 'data-hubitat-theme'] });
if (document.body) obs.observe(document.body, { attributes: true, attributeFilter: ['class', 'data-bs-theme', 'data-hubitat-theme'] });
}
if (mql) mql.addEventListener('change', refreshTheme);
window._rcMetricThemeCleanup = function() {
if (obs) { try { obs.disconnect(); } catch (eO) {} obs = null; }
if (mql) { try { mql.removeEventListener('change', refreshTheme); } catch (eM) {} }
};
},
setupSyntheticProxy: function() {
var self = this;
function findNativeElement() {
var all = document.querySelectorAll('a, button, input[type="submit"], input[type="button"]');
for (var i = 0; i < all.length; i++) {
var el = all[i];
if (el.id === 'dataCollectionProxyCard' || el.closest('#dataCollectionProxyCard') || el.id === 'topGearConfigBtn' || el.id === 'openConfigPageBtn' || el.id === 'appEnableToggleBtn') continue;
var txt = (el.innerText || el.textContent || el.value || '').trim();
var href = el.getAttribute('href') || '', name = el.getAttribute('name') || '';
if (txt === 'Metric Collection' || href.indexOf('configPage') !== -1 || name === 'toConfigPage' || name.indexOf('configPage') !== -1) return el;
}
return null;
}
function hideNativeRow() {
var el = findNativeElement();
if (el) {
var cell = el.closest('.mdl-cell') || el.closest('.form-group') || el.parentElement;
if (cell && cell !== document.body && !cell.contains(document.getElementById('dataCollectionProxyCard'))) {
cell.classList.add('native-config-hidden'); cell.style.setProperty('display', 'none', 'important');
} else {
el.classList.add('native-config-hidden'); el.style.setProperty('display', 'none', 'important');
}
}
}
hideNativeRow(); setTimeout(hideNativeRow, 50);
function openConfigPage(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
var target = findNativeElement();
if (target) {
if (typeof target.click === 'function') target.click();
else target.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, view: window }));
} else {
var form = document.querySelector('form');
if (form) {
var hidden = document.createElement('input');
hidden.type = 'hidden'; hidden.name = 'action_configPage'; hidden.value = 'Metric Collection';
form.appendChild(hidden); form.submit();
} else window.location.href = window.location.pathname + '?page=configPage';
}
}
var cfgBtn = document.getElementById('openConfigPageBtn');
if (cfgBtn) {
cfgBtn.addEventListener('click', openConfigPage);
cfgBtn.addEventListener('keydown', function(e) { if (e.key === 'Enter' || e.key === ' ') openConfigPage(e); });
}
var topGearBtn = document.getElementById('topGearConfigBtn');
if (topGearBtn) {
topGearBtn.addEventListener('click', openConfigPage);
topGearBtn.addEventListener('keydown', function(e) { if (e.key === 'Enter' || e.key === ' ') openConfigPage(e); });
}
var togBtn = document.getElementById('appEnableToggleBtn');
if (togBtn && self.apiToggleEnabledPath) {
togBtn.addEventListener('click', async function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
var curEn = togBtn.getAttribute('data-enabled') === 'true', wantEn = !curEn;
togBtn.disabled = true;
try {
var r = await fetch(self.apiToggleEnabledPath, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ enabled: wantEn }) });
var d = await r.json();
if (r.ok && d && d.success) {
var nowEn = (d.enabled === true);
var ttl = nowEn ? 'Data collection enabled - click to disable' : 'Data collection disabled - click to enable';
togBtn.setAttribute('data-enabled', nowEn ? 'true' : 'false');
togBtn.classList.toggle('is-enabled', nowEn);
togBtn.classList.toggle('is-disabled', !nowEn);
togBtn.setAttribute('title', ttl);
togBtn.setAttribute('aria-label', ttl);
var stEl = document.getElementById('kpiCollectionStatusTitle');
if (stEl) stEl.textContent = nowEn ? 'Metrics tracked' : 'Collection paused';
var ban = document.getElementById('appPausedBanner');
if (ban) ban.style.display = nowEn ? 'none' : '';
self.collectionDisabled = !nowEn;
if (nowEn) self.startLivePolling();
else if (window._rcMetricPollingTimer) { clearInterval(window._rcMetricPollingTimer); window._rcMetricPollingTimer = null; }
if (d.hubDisabled && wantEn) self.showNoticeModal('App Disabled in Hubitat', 'This app is currently disabled in Hubitat Apps list. Uncheck Disable on the Hubitat Apps page to resume collection.', false);
} else {
self.showNoticeModal('Toggle Failed', (d && d.error) || 'Could not update collection status.', true);
}
} catch (err) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Toggle collection failed:', err && err.message ? err.message : err);
self.showNoticeModal('Toggle Failed', 'Network error while toggling data collection.', true);
} finally {
togBtn.disabled = false;
}
});
}
},
showConfirmModal: function(options) {
var modal = document.getElementById('rcConfirmModal'), titleEl = document.getElementById('rcConfirmModalTitleText'), bodyEl = document.getElementById('rcConfirmModalBody'), iconEl = document.getElementById('rcConfirmModalIcon'), closeBtn = document.getElementById('rcConfirmModalCloseBtn'), cancelBtn = document.getElementById('rcConfirmModalCancelBtn'), confirmBtn = document.getElementById('rcConfirmModalConfirmBtn'), confirmTextEl = document.getElementById('rcConfirmModalConfirmText');
if (!modal || !confirmBtn || !cancelBtn) return;
var isNoticeOnly = Boolean(options && options.noticeOnly);
if (titleEl) titleEl.textContent = options.title || (isNoticeOnly ? 'Notice' : 'Confirmation');
if (bodyEl) bodyEl.innerHTML = options.htmlMessage || escapeHtml(options.message || 'Are you sure?');
if (iconEl) iconEl.className = 'fa-regular ' + (options.iconClass || (isNoticeOnly ? 'fa-circle-info' : 'fa-triangle-exclamation')) + ' p-confirm-dialog-icon';
var cText = options.confirmText || (isNoticeOnly ? 'OK' : 'Yes');
if (confirmTextEl) confirmTextEl.textContent = cText;
confirmBtn.setAttribute('aria-label', cText);
confirmBtn.className = isNoticeOnly ? 'p-button p-component p-confirm-dialog-accept p-button-primary' : 'p-button p-component p-confirm-dialog-accept p-button-text';
cancelBtn.style.display = isNoticeOnly ? 'none' : '';
function closeModal() { modal.classList.remove('rc-modal-open'); document.removeEventListener('keydown', onKeyDown); }
function onKeyDown(evt) { if (evt.key === 'Escape') closeModal(); }
if (closeBtn) closeBtn.onclick = function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } closeModal(); };
cancelBtn.onclick = function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } closeModal(); };
modal.onclick = function(e) { if (e && e.target === modal) closeModal(); };
confirmBtn.onclick = function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } closeModal(); if (typeof options.onConfirm === 'function') options.onConfirm(); };
document.addEventListener('keydown', onKeyDown);
modal.classList.add('rc-modal-open');
try { (isNoticeOnly ? confirmBtn : cancelBtn).focus(); } catch (err) {}
},
showNoticeModal: function(title, message, isError) {
this.showConfirmModal({
title: title || 'Notice',
message: message || '',
confirmText: 'OK',
noticeOnly: true,
iconClass: isError ? 'fa-circle-exclamation' : 'fa-circle-info'
});
},
renderSubAppList: function() {
var self = this, container = document.getElementById('subAppListContainer');
if (!container) return;
var kpiCountEl = document.getElementById('kpiSubAppCount');
var totalCountEl = document.getElementById('subAppTotalCount');
if (self.viewsLoaded === false) {
if (kpiCountEl) kpiCountEl.textContent = '--';
if (totalCountEl) totalCountEl.textContent = 'Loading...';
container.innerHTML = '<div class="surface-ground border-1 surface-border border-round-lg p-3 text-center text-600 text-sm flex align-items-center justify-content-center gap-2"><i class="fa-regular fa-spinner fa-spin"></i><span>Loading Graphs...</span></div>';
return;
}
var viewsMap = self.savedViews || {};
var ids = Object.keys(viewsMap).sort(function(a, b) {
var la = String((viewsMap[a] && viewsMap[a].label) || ('Graph #' + a));
var lb = String((viewsMap[b] && viewsMap[b].label) || ('Graph #' + b));
return natCmp(la, lb);
});
if (kpiCountEl) kpiCountEl.textContent = String(ids.length);
if (totalCountEl) totalCountEl.textContent = ids.length + ' total';
if (ids.length === 0) {
container.innerHTML = '<div class="surface-ground border-1 surface-border border-round-lg p-3 text-center text-600 text-sm">No Graphs created yet. Enter a name below and click Save to create one.</div>';
return;
}
var presetLabels = { day: 'Latest Day', week: 'Latest Week', month: 'Latest Month', year: 'Latest Year', custom: 'Specific Date Range' };
var granLabels = { '1': 'Raw (1m)', '5': '5-Minute Average', '15': '15-Minute Average', '60': '1-Hour Average' };
var themeLabels = { auto: 'Auto', light: 'Light', dark: 'Dark' };
var defaultAnnCatalog = self.annotationCatalog || {}, defaultAnnOrder = Object.keys(defaultAnnCatalog);
var html = '', tagCls = 'rc-meta-pill';
ids.forEach(function(id) {
var v = viewsMap[id] || {}, childId = v.id || id, label = v.label || ('Graph #' + childId);
var presetKey = String(v.preset || 'month'), dateRangeStr = presetLabels[presetKey] || presetKey;
if (presetKey === 'custom') dateRangeStr = (v.fromDate || '--') + ' to ' + (v.toDate || '--');
var granKey = String(v.granularity || '60'), granStr = granLabels[granKey] || (granKey + 'm');
var yScaleStr = (String(v.yScale || 'adjusted') === 'adjusted') ? 'Y-Scale: Adjusted (±10%)' : 'Y-Scale: Full Range';
var titlesStr = (String(v.showTitles || 'true') === 'false') ? 'Titles: Hidden' : 'Titles: Shown';
var statsStr = (String(v.showStats || 'true') === 'false') ? 'Stats: Hidden' : 'Stats: Shown';
var syncScrubStr = (String(v.syncScrub || 'true') === 'false') ? 'Crosshair: Off' : 'Crosshair: Synced';
var themeStr = 'Theme: ' + (themeLabels[String(v.theme || 'auto')] || String(v.theme || 'auto'));
var zoomStr = (String(v.zoom || 'false') === 'true') ? 'Zoom: On' : 'Zoom: Off';
var colsNum = Math.min(Math.max(parseInt(String(v.cols || '1'), 10) || 1, 1), 10);
var layoutStr = (colsNum === 1) ? '1 Column (Stacked)' : (colsNum + ' Columns');
var heightStr = 'Height: ' + String(v.height || '320px');
var metricsArr = Array.isArray(v.metrics) ? v.metrics : String(v.metrics !== undefined ? v.metrics : '').split(',').filter(Boolean);
var metricNames = metricsArr.map(function(k) { return (v.labels && v.labels[k]) ? v.labels[k] : (self.metricOptions && self.metricOptions[k] ? self.metricOptions[k] : k); }).join(', ') || 'None';
var annStr = 'None';
if (String(v.annotation || 'true') !== 'false') {
var enabledAnns = [];
defaultAnnOrder.forEach(function(ak) {
var isVis = (!v.annVis || v.annVis[ak] === undefined) ? true : Boolean(v.annVis[ak]);
if (isVis) {
var customAnnLbl = (v.annLabels && v.annLabels[ak]) ? v.annLabels[ak] : null;
var catEntry = defaultAnnCatalog[ak];
var defAnnLbl = (catEntry && typeof catEntry === 'object') ? (catEntry.label || catEntry.defaultLabel || ak) : (catEntry || ak);
enabledAnns.push(customAnnLbl || defAnnLbl);
}
});
enabledAnns.sort(natCmp);
annStr = enabledAnns.length > 0 ? enabledAnns.join(', ') : 'None';
}
var configUrl = '/installedapp/configure/' + encodeURIComponent(childId) + '/childMainPage';
html += '<div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3 cursor-pointer subapp-card-row" data-href="' + configUrl + '"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-chart-line text-xl"></i></div><div class="flex-1 min-w-0"><a href="' + configUrl + '" class="font-semibold text-900 text-base no-underline hover:underline subapp-card-link">' + escapeHtml(label) + '</a><div class="flex flex-wrap gap-1 mt-2">' +
'<span class="' + tagCls + '">' + escapeHtml(dateRangeStr) + '</span><span class="' + tagCls + '">' + escapeHtml(granStr) + '</span><span class="' + tagCls + '">' + escapeHtml(layoutStr) + '</span><span class="' + tagCls + '">' + escapeHtml(heightStr) + '</span><span class="' + tagCls + '">' + escapeHtml(yScaleStr) + '</span><span class="' + tagCls + '">' + escapeHtml(themeStr) + '</span><span class="' + tagCls + '">' + escapeHtml(titlesStr) + '</span><span class="' + tagCls + '">' + escapeHtml(statsStr) + '</span><span class="' + tagCls + '">' + escapeHtml(syncScrubStr) + '</span><span class="' + tagCls + '">' + escapeHtml(zoomStr) + '</span></div>' +
'<div class="text-sm text-600 line-height-3 mt-1"><strong class="text-900 font-semibold">Visible Graphs:</strong> ' + escapeHtml(metricNames) + '</div><div class="text-sm text-600 line-height-3 mt-1"><strong class="text-900 font-semibold">Event Annotations:</strong> ' + escapeHtml(annStr) + '</div></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button type="button" class="p-button p-component reliability-action-button p-button-rounded p-button-danger px-3 white-space-nowrap flex-shrink-0 btn-delete-subapp" data-id="' + escapeHtml(childId) + '" data-label="' + escapeHtml(label) + '"><span class="p-button-icon p-button-icon-left fa-regular fa-trash-can"></span><span class="p-button-label">Delete</span></button></div></div>';
});
container.innerHTML = html;
container.querySelectorAll('.subapp-card-link').forEach(function(lnk) {
lnk.addEventListener('click', function(ev) {
if (ev && (ev.ctrlKey || ev.metaKey || ev.shiftKey || ev.altKey || (ev.button != null && ev.button !== 0))) return;
if (ev) { ev.preventDefault(); ev.stopPropagation(); }
var href = lnk.getAttribute('href');
if (href) window.location.href = href;
});
lnk.addEventListener('keydown', function(ev) {
if (ev && ev.key === 'Enter') {
ev.preventDefault(); ev.stopPropagation();
var href = lnk.getAttribute('href');
if (href) window.location.href = href;
}
});
});
container.querySelectorAll('.subapp-card-row').forEach(function(card) {
card.addEventListener('click', function(e) {
if (e.target && e.target.closest && e.target.closest('button')) return;
if (window.getSelection && String(window.getSelection()).length > 0) return;
var href = card.getAttribute('data-href');
if (href) window.location.href = href;
});
});
container.querySelectorAll('.btn-delete-subapp').forEach(function(btn) {
btn.addEventListener('click', function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
var targetId = btn.getAttribute('data-id'), targetLabel = btn.getAttribute('data-label') || ('Graph #' + targetId);
self.showConfirmModal({
title: 'Delete Graph', htmlMessage: 'This will permanently remove <strong>' + escapeHtml(targetLabel) + '</strong>. Are you sure?', confirmText: 'Delete',
onConfirm: async function() {
btn.disabled = true; btn.innerHTML = '<span class="p-button-label">Deleting...</span>';
try {
var resp = await fetch(self.apiDeleteViewPath, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ id: targetId }) });
var data = await resp.json();
if (resp.ok && data && data.success) { self.savedViews = data.savedViews || {}; self.renderSubAppList(); }
else { btn.disabled = false; btn.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-trash-can"></span><span class="p-button-label">Delete</span>'; }
} catch (err) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Delete Graph failed:', err && err.message ? err.message : err);
btn.disabled = false; btn.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-trash-can"></span><span class="p-button-label">Delete</span>';
}
}
});
});
});
},
lazyRefreshSubAppList: async function() {
var self = this;
if (!self.apiListViewsPath || self._isRefreshingViews) return;
self._isRefreshingViews = true;
try {
var sep = self.apiListViewsPath.indexOf('?') !== -1 ? '&' : '?';
var resp = await fetch(self.apiListViewsPath + sep + 't=' + Date.now());
if (resp.ok) {
var data = await resp.json();
if (data && data.success && data.savedViews) {
var wasUnloaded = (self.viewsLoaded === false);
var viewsChanged = JSON.stringify(self.savedViews || {}) !== JSON.stringify(data.savedViews || {});
self.viewsLoaded = true;
if (wasUnloaded || viewsChanged) {
self.savedViews = data.savedViews;
self.renderSubAppList();
if (window.autoCommitHubitatAppInstall) {
Object.keys(self.savedViews || {}).forEach(function(cid) {
window.autoCommitHubitatAppInstall(cid, Boolean(self.savedViews[cid] && self.savedViews[cid].installCommitted));
});
}
}
} else if (self.viewsLoaded === false) {
self.viewsLoaded = true;
self.renderSubAppList();
}
} else if (self.viewsLoaded === false) {
self.viewsLoaded = true;
self.renderSubAppList();
}
} catch (err) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Refresh Graph list failed:', err && err.message ? err.message : err);
if (self.viewsLoaded === false) {
self.viewsLoaded = true;
self.renderSubAppList();
}
} finally { self._isRefreshingViews = false; }
},
setupSubAppManagement: function() {
var self = this;
self.renderSubAppList();
setTimeout(function() { self.lazyRefreshSubAppList(); }, self.viewsLoaded === false ? 0 : 100);
if (window._rcMetricSubAppMgmtCleanup) window._rcMetricSubAppMgmtCleanup();
var lastSubAppVisTs = 0;
var onPageShow = function() {
if (!document.getElementById('subAppMgmtAccordion')) { if (window._rcMetricSubAppMgmtCleanup) window._rcMetricSubAppMgmtCleanup(); return; }
setTimeout(function() { self.lazyRefreshSubAppList(); }, 50);
};
var onVisChange = function() {
if (!document.getElementById('subAppMgmtAccordion')) { if (window._rcMetricSubAppMgmtCleanup) window._rcMetricSubAppMgmtCleanup(); return; }
if (!document.hidden) {
var nowTs = Date.now();
if (lastSubAppVisTs && (nowTs - lastSubAppVisTs) < 3000) return;
lastSubAppVisTs = nowTs;
self.lazyRefreshSubAppList();
}
};
window.addEventListener('pageshow', onPageShow);
document.addEventListener('visibilitychange', onVisChange);
window._rcMetricSubAppMgmtCleanup = function() {
window.removeEventListener('pageshow', onPageShow);
document.removeEventListener('visibilitychange', onVisChange);
};
var nameInput = document.getElementById('newSubAppNameInput'), saveBtn = document.getElementById('saveNewSubAppBtn'), saveOpenBtn = document.getElementById('saveAndOpenNewSubAppBtn');
async function createSubApp(openAfterSave, triggerBtn) {
if (!triggerBtn) return;
if (saveBtn) saveBtn.disabled = true;
if (saveOpenBtn) saveOpenBtn.disabled = true;
var origHtml = triggerBtn.getAttribute('data-orig-html') || triggerBtn.innerHTML;
triggerBtn.setAttribute('data-orig-html', origHtml);
triggerBtn.innerHTML = '<span class="p-button-label">Saving...</span>';
var customLabel = (nameInput && nameInput.value.trim() !== '') ? nameInput.value.trim() : '';
try {
var resp = await fetch(self.apiSaveViewPath, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ label: customLabel }) });
var data = await resp.json();
if (resp.ok && data && data.success) {
if (data.id && window.autoCommitHubitatAppInstall) window.autoCommitHubitatAppInstall(data.id);
if (openAfterSave && data.id) { window.location.href = '/installedapp/configure/' + encodeURIComponent(data.id) + '/childMainPage'; return; }
self.savedViews = data.savedViews || {};
self.renderSubAppList();
if (nameInput) nameInput.value = '';
triggerBtn.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-check"></span><span class="p-button-label">Saved!</span>';
setTimeout(function() { triggerBtn.innerHTML = origHtml; if (saveBtn) saveBtn.disabled = false; if (saveOpenBtn) saveOpenBtn.disabled = false; }, 1500);
} else {
self.showNoticeModal('Could Not Create Graph', data && data.error ? data.error : 'Failed to create Graph. Ensure Hub Metric Graphing Graph is installed and OAuth-enabled in Apps Code.', true);
triggerBtn.innerHTML = origHtml; if (saveBtn) saveBtn.disabled = false; if (saveOpenBtn) saveOpenBtn.disabled = false;
}
} catch (err) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Create Graph failed:', err && err.message ? err.message : err);
self.showNoticeModal('Could Not Create Graph', err && err.message ? err.message : 'Unexpected network error.', true);
triggerBtn.innerHTML = origHtml; if (saveBtn) saveBtn.disabled = false; if (saveOpenBtn) saveOpenBtn.disabled = false;
}
}
if (saveBtn) saveBtn.addEventListener('click', function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } createSubApp(false, saveBtn); });
if (saveOpenBtn) saveOpenBtn.addEventListener('click', function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } createSubApp(true, saveOpenBtn); });
},
renderWeeklyStorage: function() {
var kw = document.getElementById('headerWeeklyStorageVal');
if (!kw) return;
var kb = this.weeklyStorageKb;
if (kb === null || kb === undefined || kb === '' || isNaN(kb) || Number(kb) < 0) { kw.textContent = '--'; return; }
var numKb = Number(kb);
kw.textContent = (numKb === 0 ? '0' : this.formatNumber(numKb, 1)) + ' KB';
},
renderAdvancedContent: function(metrics) {
var self = this;
var ep = metrics && metrics.epoch ? Number(metrics.epoch) : 0;
var lastReadText = ep > 0 ? self.formatEpochToHubTime(ep) : '--';
var lastReadSpan = document.getElementById('lastReadVal');
if (lastReadSpan) lastReadSpan.textContent = lastReadText;
var headerLastReadSpan = document.getElementById('headerLastReadVal');
if (headerLastReadSpan) headerLastReadSpan.textContent = lastReadText;
self.renderWeeklyStorage();
var liveAccEl = document.getElementById('advancedAccordion');
if (liveAccEl && !liveAccEl.open) return;
var contentEl = document.getElementById('advancedContent');
if (!contentEl) return;
var labels = { cpuAvg: '5 min. CPU Average', dbSize: 'Database Size', directJava: 'Direct Java', freeJava: 'Free Java', freeOs: 'Free OS', packetLoss: 'Gateway Packet Loss', pingJitter: 'Gateway Ping Jitter', gatewayPing: 'Gateway Ping Latency', temp: 'Hub Temperature', uptime: 'Hub Uptime', storageSize: 'Local Storage Utilization', totalJava: 'Total Java' };
var rows = Object.keys(labels).filter(function(k) { return metrics && metrics[k] !== undefined; }).map(function(k) {
var val = metrics[k], numVal = Number(val), displayVal = self.formatNumber(val);
if (k === 'freeOs' || k === 'totalJava' || k === 'freeJava' || k === 'directJava' || k === 'dbSize' || k === 'storageSize') displayVal = self.formatNumber(val) + ' MB';
else if (k === 'gatewayPing' || k === 'pingJitter') displayVal = self.formatNumber(val) + ' ms';
else if (k === 'packetLoss' || k === 'cpuAvg') displayVal = self.formatNumber(val) + ' %';
else if (k === 'uptime') displayVal = self.formatNumber(val) + ' s (' + self.formatNumber(Number(val || 0) / 86400, 1) + ' days)';
else if (k === 'temp') { numVal = Number(self.toDisplayMetricValue ? self.toDisplayMetricValue('temp', val) : val); displayVal = self.formatNumber(numVal) + ' ' + (self.getTempUnitLabel ? self.getTempUnitLabel() : '°C'); }
return { key: k, name: labels[k], num: isNaN(numVal) ? 0 : numVal, display: displayVal };
});
var sortCol = self.liveSortCol || 'name', sortAsc = (self.liveSortAsc !== false);
rows.sort(function(a, b) {
var cmp = (sortCol === 'value') ? (a.num - b.num) : natCmp(a.name, b.name);
if (cmp === 0) cmp = natCmp(a.name, b.name);
return sortAsc ? cmp : -cmp;
});
var iconFor = function(col) { return (sortCol !== col) ? 'fa-sort' : (sortAsc ? 'fa-arrow-up' : 'fa-arrow-down'); };
var clsFor = function(col, extra) { return 'rc-sortable-th p-sortable-column' + (extra ? (' ' + extra) : '') + (sortCol === col ? ' is-sorted p-highlight' : ''); };
var ariaFor = function(col) { return (sortCol !== col) ? 'none' : (sortAsc ? 'ascending' : 'descending'); };
var html = '<div class="p-datatable p-component p-datatable-sm p-datatable-hoverable-rows rc-live-datatable"><table class="w-full p-datatable-table"><thead class="p-datatable-thead"><tr>' +
'<th class="' + clsFor('name', '') + '" data-sort-col="name" data-p-sortable-column="true" aria-sort="' + ariaFor('name') + '" tabindex="0"><span class="rc-th-inner"><span>Metric</span><i class="fa-regular ' + iconFor('name') + '"></i></span></th>' +
'<th class="' + clsFor('value', 'rc-th-right') + '" data-sort-col="value" data-p-sortable-column="true" aria-sort="' + ariaFor('value') + '" tabindex="0"><span class="rc-th-inner"><span>Live Value</span><i class="fa-regular ' + iconFor('value') + '"></i></span></th>' +
'</tr></thead><tbody class="p-datatable-tbody">';
rows.forEach(function(r) {
html += '<tr><td><span class="font-semibold flex align-items-center gap-2 text-900"><i class="fa-regular ' + self.getDefaultIcon(r.key) + ' text-600 fa-fw"></i><span>' + escapeHtml(r.name) + '</span></span></td><td class="rc-td-right font-medium">' + escapeHtml(r.display) + '</td></tr>';
});
contentEl.innerHTML = html + '</tbody></table></div>';
contentEl.querySelectorAll('.rc-sortable-th').forEach(function(th) {
var toggleSort = function(ev) {
if (ev) { ev.preventDefault(); ev.stopPropagation(); }
var col = th.getAttribute('data-sort-col') || 'name';
if (self.liveSortCol === col) self.liveSortAsc = !(self.liveSortAsc !== false);
else { self.liveSortCol = col; self.liveSortAsc = true; }
self.renderAdvancedContent(self.liveMetrics);
};
th.addEventListener('click', toggleSort);
th.addEventListener('keydown', function(ev) { if (ev.key === 'Enter' || ev.key === ' ') toggleSort(ev); });
});
},
""")
    }
}

String getDashboardActionJs() {
    return getCachedStaticString("dashboardActionJs") {
        stripLibraryMarkers("""
updateVisibilityAndRender: function() {
var exportCsvBtn = document.getElementById('exportCsvBtn'), exportJsonBtn = document.getElementById('exportJsonBtn'), exportRangeGroup = document.getElementById('exportDateRangeGroup'), clearBtn = document.getElementById('clearDataBtn');
var hasFiles = Boolean(this.availableDates && this.availableDates.length > 0);
if (clearBtn) clearBtn.style.display = hasFiles ? 'inline-flex' : 'none';
if (exportCsvBtn) exportCsvBtn.style.display = hasFiles ? 'inline-flex' : 'none';
if (exportJsonBtn) exportJsonBtn.style.display = hasFiles ? 'inline-flex' : 'none';
if (exportRangeGroup) exportRangeGroup.style.display = hasFiles ? 'flex' : 'none';
if (hasFiles) this.renderExportDateOptions();
},
renderExportDateOptions: function() {
var fromSel = document.getElementById('exportDateFrom'), toSel = document.getElementById('exportDateTo'), dates = this.availableDates || [];
if (!fromSel || !toSel || dates.length === 0) return;
if (!this.currentFromDate || dates.indexOf(this.currentFromDate) === -1) this.currentFromDate = dates[0];
if (!this.currentToDate || dates.indexOf(this.currentToDate) === -1) this.currentToDate = dates[dates.length - 1];
if (this.currentFromDate > this.currentToDate) this.currentToDate = this.currentFromDate;
fromSel.innerHTML = '';
for (var i = 0; i < dates.length; i++) {
var dFrom = dates[i];
if (dFrom <= this.currentToDate) {
var optF = document.createElement('option'); optF.value = dFrom; optF.textContent = dFrom;
if (dFrom === this.currentFromDate) optF.selected = true;
fromSel.appendChild(optF);
}
}
toSel.innerHTML = '';
for (var j = 0; j < dates.length; j++) {
var dTo = dates[j];
if (dTo >= this.currentFromDate) {
var optT = document.createElement('option'); optT.value = dTo; optT.textContent = dTo;
if (dTo === this.currentToDate) optT.selected = true;
toSel.appendChild(optT);
}
}
if (window.initHubitatPrimeDropdowns) window.initHubitatPrimeDropdowns(document);
},
buildSparsePointObj: function(item) {
var rec = { e: item.epoch };
if (item.uptime) rec.u = item.uptime; if (item.freeOs) rec.fo = item.freeOs; if (item.cpuAvg) rec.ca = item.cpuAvg;
if (item.totalJava) rec.tj = item.totalJava; if (item.freeJava) rec.fj = item.freeJava; if (item.directJava) rec.dj = item.directJava;
if (item.dbSize) rec.db = item.dbSize; if (item.storageSize) rec.ls = item.storageSize; if (item.gatewayPing) rec.gp = item.gatewayPing;
if (item.packetLoss) rec.pl = item.packetLoss; if (item.pingJitter) rec.pj = item.pingJitter; if (item.temp) rec.tp = item.temp;
if (item.annotation) rec.a = item.annotation;
return rec;
},
processImportedPoints: async function(importedPoints, btnEl, e) {
var self = this;
if (e) { e.preventDefault(); e.stopPropagation(); }
if (!importedPoints || importedPoints.length === 0) {
if (btnEl) {
btnEl.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-triangle-exclamation"></span><span class="p-button-label">No Data Found</span>';
setTimeout(function() { btnEl.innerHTML = btnEl.getAttribute('data-original-html') || btnEl.getAttribute('data-original-text'); btnEl.disabled = false; }, 2000);
}
return;
}
self.loadedDataPoints = [];
var grouped = {};
importedPoints.forEach(function(item) {
var dt = new Date(Number(item.epoch));
if (isNaN(dt.getTime())) return;
var dateKey = self.formatLocalDateStr(dt);
if (!grouped[dateKey]) grouped[dateKey] = [];
grouped[dateKey].push(item);
});
var dateKeys = Object.keys(grouped);
for (var j = 0; j < dateKeys.length; j++) {
var dk = dateKeys[j], incomingLinesForDay = grouped[dk], existingLinesForDay = [];
var existingText = await self.fetchDateMetricText(dk, true);
if (existingText) existingLinesForDay = self.parseMetricContent(existingText);
var lineMap = {};
existingLinesForDay.forEach(function(item) { if (item && item.epoch) lineMap[item.epoch] = item; });
incomingLinesForDay.forEach(function(item) { if (item && item.epoch) lineMap[item.epoch] = item; });
var mergedLines = Object.values(lineMap).sort(function(a, b) { return (Number(a.epoch) || 0) - (Number(b.epoch) || 0); });
var fileContent = mergedLines.map(function(item) { return JSON.stringify(self.buildSparsePointObj(item)); }).join('\\n') + '\\n';
await fetch(self.apiUploadPath, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ name: 'rc_hub_metrics_' + dk + '.json', content: fileContent }) });
}
if (btnEl) {
btnEl.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-check"></span><span class="p-button-label">Imported (' + importedPoints.length + ')</span>';
setTimeout(function() { btnEl.innerHTML = btnEl.getAttribute('data-original-html') || btnEl.getAttribute('data-original-text'); btnEl.disabled = false; window.location.reload(); }, 1500);
}
},
parseCsvMetricFile: function(csvText) {
var self = this, cleanCsv = String(csvText || '');
if (cleanCsv.charCodeAt(0) === 0xFEFF) cleanCsv = cleanCsv.slice(1);
var lines = cleanCsv.split(/\\r?\\n/).filter(function(l) { return l.trim().length > 0; });
if (lines.length < 2) return [];
function parseCsvLine(str) {
var result = [], cur = '', inQuotes = false;
for (var i = 0; i < str.length; i++) {
var c = str[i];
if (c === '"') { if (inQuotes && str[i + 1] === '"') { cur += '"'; i++; } else inQuotes = !inQuotes; }
else if (c === ',' && !inQuotes) { result.push(cur.trim()); cur = ''; }
else cur += c;
}
result.push(cur.trim());
return result;
}
var headers = parseCsvLine(lines[0]).map(function(h) { return h.toLowerCase().replace(/[^a-z0-9\u00C0-\u024F]/g, ''); });
var records = [];
var shortKeyMap = { uptime: 'u', freeOs: 'fo', cpuAvg: 'ca', totalJava: 'tj', freeJava: 'fj', directJava: 'dj', dbSize: 'db', storageSize: 'ls', gatewayPing: 'gp', packetLoss: 'pl', pingJitter: 'pj', temp: 'tp' };
for (var i = 1; i < lines.length; i++) {
var cols = parseCsvLine(lines[i]);
if (cols.length < 2) continue;
var row = {};
for (var c = 0; c < headers.length; c++) {
var colName = headers[c], colVal = cols[c] !== undefined ? cols[c] : '';
if (colName === 'epoch' || colName === 'e') row.e = Number(colVal);
else if (colName === 'timestamp' || colName === 'time' || colName === 't') {}
else if (colName === 'annotation' || colName === 'a') row.a = colVal ? colVal.trim() : '';
else {
var matchedKey = null, importFromF = false;
Object.keys(self.metricOptions).forEach(function(k) {
var titleClean = (self.metricOptions[k] || k).toLowerCase().replace(/[^a-z0-9\u00C0-\u024F]/g, '');
if (colName === k.toLowerCase() || colName === titleClean) { matchedKey = k; if (k === 'temp' && colName === titleClean && self.isFahrenheitScale && self.isFahrenheitScale()) importFromF = true; }
});
if (matchedKey && shortKeyMap[matchedKey] && colVal !== '' && !isNaN(colVal)) {
var numParsed = Number(colVal);
if (matchedKey === 'temp' && importFromF) numParsed = Number(((numParsed - 32) * 5 / 9).toFixed(1));
row[shortKeyMap[matchedKey]] = numParsed;
}
}
}
var norm = self.normalizePoint(row);
if (norm) records.push(norm);
}
return records;
},
setupActionButtons: function() {
var self = this, fromSel = document.getElementById('exportDateFrom'), toSel = document.getElementById('exportDateTo');
if (fromSel) {
fromSel.addEventListener('change', function() {
self.currentFromDate = fromSel.value;
if (self.currentToDate < self.currentFromDate) self.currentToDate = self.currentFromDate;
self.loadedDataPoints = []; self.renderExportDateOptions();
});
}
if (toSel) {
toSel.addEventListener('change', function() {
self.currentToDate = toSel.value;
if (self.currentFromDate > self.currentToDate) self.currentFromDate = self.currentToDate;
self.loadedDataPoints = []; self.renderExportDateOptions();
});
}
var exportJsonBtn = document.getElementById('exportJsonBtn');
if (exportJsonBtn) {
exportJsonBtn.addEventListener('click', async function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
if (!self.loadedDataPoints || self.loadedDataPoints.length === 0) {
var origHtml = exportJsonBtn.innerHTML; exportJsonBtn.disabled = true; exportJsonBtn.textContent = 'Loading Data...';
try { await self.loadSelectedDateFiles(); } finally { exportJsonBtn.disabled = false; exportJsonBtn.innerHTML = origHtml; }
}
if (!self.loadedDataPoints || self.loadedDataPoints.length === 0) { self.showNoticeModal('No Metric Data', 'No metric data available in the selected date range to export.', false); return; }
var jsonlContent = self.loadedDataPoints.map(function(it) { return JSON.stringify(self.buildSparsePointObj(it)); }).join('\\n') + '\\n';
var blob = new Blob([jsonlContent], { type: 'application/json;charset=utf-8;' });
var link = document.createElement('a'), url = URL.createObjectURL(blob);
var rangeStr = (self.currentFromDate && self.currentToDate) ? (self.currentFromDate === self.currentToDate ? self.currentFromDate : (self.currentFromDate + '_to_' + self.currentToDate)) : self.formatLocalDateStr(new Date());
link.setAttribute('href', url); link.setAttribute('download', 'rc_hub_metrics_' + rangeStr + '.json');
link.style.visibility = 'hidden'; document.body.appendChild(link); link.click(); document.body.removeChild(link); URL.revokeObjectURL(url);
});
}
var exportCsvBtn = document.getElementById('exportCsvBtn');
if (exportCsvBtn) {
exportCsvBtn.addEventListener('click', async function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
if (!self.loadedDataPoints || self.loadedDataPoints.length === 0) {
var origHtml = exportCsvBtn.innerHTML; exportCsvBtn.disabled = true; exportCsvBtn.textContent = 'Loading Data...';
try { await self.loadSelectedDateFiles(); } finally { exportCsvBtn.disabled = false; exportCsvBtn.innerHTML = origHtml; }
}
if (!self.loadedDataPoints || self.loadedDataPoints.length === 0) { self.showNoticeModal('No Metric Data', 'No metric data available in the selected date range to export.', false); return; }
function quoteCsvCell(val) {
var s = String(val !== undefined && val !== null ? val : '');
if (/^[=+\\-@\\t\\r]/.test(s) && !/^-\\d+(\\.\\d+)?\$/.test(s)) s = "'" + s;
return '"' + s.replace(/"/g, '""') + '"';
}
var allMetricKeys = Object.keys(self.metricOptions), header = 'Epoch,Timestamp';
allMetricKeys.forEach(function(k) { header += ',' + quoteCsvCell(self.metricOptions[k] || k); });
var csvContent = header + ',Annotation\\n';
for (var i = 0; i < self.loadedDataPoints.length; i++) {
var row = self.loadedDataPoints[i], line = Number(row.epoch || 0) + ',' + quoteCsvCell(row.time || '');
allMetricKeys.forEach(function(k) {
var val = (row[k] !== undefined && row[k] !== null) ? (self.toDisplayMetricValue ? self.toDisplayMetricValue(k, row[k]) : Number(row[k])) : '';
line += ',' + (isNaN(val) ? '' : val);
});
line += ',' + quoteCsvCell((row.annotation && typeof row.annotation === 'string') ? row.annotation : '');
csvContent += line + '\\n';
}
var blob = new Blob([String.fromCharCode(0xFEFF) + csvContent], { type: 'text/csv;charset=utf-8;' });
var link = document.createElement('a'), url = URL.createObjectURL(blob);
var rangeStr = (self.currentFromDate && self.currentToDate) ? (self.currentFromDate === self.currentToDate ? self.currentFromDate : (self.currentFromDate + '_to_' + self.currentToDate)) : self.formatLocalDateStr(new Date());
link.setAttribute('href', url); link.setAttribute('download', 'rc_hub_metrics_' + rangeStr + '.csv');
link.style.visibility = 'hidden'; document.body.appendChild(link); link.click(); document.body.removeChild(link); URL.revokeObjectURL(url);
});
}
var importJsonBtn = document.getElementById('importJsonBtn'), importJsonFileInput = document.getElementById('importJsonFileInput');
if (importJsonBtn && importJsonFileInput) {
importJsonBtn.addEventListener('click', function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } importJsonFileInput.value = ''; importJsonFileInput.click(); });
importJsonFileInput.addEventListener('change', function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
var file = e.target.files && e.target.files[0]; if (!file) return;
importJsonBtn.disabled = true; importJsonBtn.setAttribute('data-original-html', importJsonBtn.innerHTML); importJsonBtn.setAttribute('data-original-text', 'Import from JSON'); importJsonBtn.textContent = 'Importing...';
var reader = new FileReader();
reader.onload = function(evt) { var jt = String(evt.target.result || ''); if (jt.charCodeAt(0) === 0xFEFF) jt = jt.slice(1); self.processImportedPoints(self.parseMetricContent(jt), importJsonBtn, e); };
reader.readAsText(file, 'UTF-8');
});
}
var importCsvBtn = document.getElementById('importCsvBtn'), importCsvFileInput = document.getElementById('importCsvFileInput');
if (importCsvBtn && importCsvFileInput) {
importCsvBtn.addEventListener('click', function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } importCsvFileInput.value = ''; importCsvFileInput.click(); });
importCsvFileInput.addEventListener('change', function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
var file = e.target.files && e.target.files[0]; if (!file) return;
importCsvBtn.disabled = true; importCsvBtn.setAttribute('data-original-html', importCsvBtn.innerHTML); importCsvBtn.setAttribute('data-original-text', 'Import from CSV'); importCsvBtn.textContent = 'Importing...';
var reader = new FileReader();
reader.onload = function(evt) { self.processImportedPoints(self.parseCsvMetricFile(evt.target.result), importCsvBtn, e); };
reader.readAsText(file, 'UTF-8');
});
}
var importRetroBtn = document.getElementById('importRetroEventsBtn'), importRetroIcon = document.getElementById('importRetroEventsBtnIcon'), importRetroLabel = document.getElementById('importRetroEventsBtnLabel'), importRetroErr = document.getElementById('importRetroEventsError');
if (importRetroBtn && self.apiImportEventsPath) {
importRetroBtn.addEventListener('click', async function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
importRetroBtn.disabled = true;
if (importRetroErr) { importRetroErr.style.display = 'none'; importRetroErr.textContent = ''; }
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-spinner fa-spin';
(importRetroLabel || importRetroBtn).textContent = 'Starting backfill...';
var pollStopped = false, pollBusy = false, pollTimer = null;
if (self.apiImportEventsStatusPath) {
pollTimer = setInterval(async function() {
if (pollStopped || pollBusy || document.hidden) return;
pollBusy = true;
try {
var sep = self.apiImportEventsStatusPath.indexOf('?') !== -1 ? '&' : '?';
var sr = await fetch(self.apiImportEventsStatusPath + sep + 't=' + Date.now());
if (!pollStopped && sr.ok) {
var st = await sr.json();
if (!pollStopped && st && st.success && st.running && st.message) {
(importRetroLabel || importRetroBtn).textContent = String(st.message);
}
}
} catch (ep) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Backfill status poll failed:', ep && ep.message ? ep.message : ep);
} finally {
pollBusy = false;
}
}, 300);
}
try {
var resp = await fetch(self.apiImportEventsPath, { method: 'POST' });
var rawText = await resp.text(), data = null;
pollStopped = true;
if (pollTimer) clearInterval(pollTimer);
try { data = rawText ? JSON.parse(rawText) : null; } catch (eJson) {}
if (resp.ok && data && data.success) {
var count = Number(data.importedCount || 0), daysUpdated = Number(data.daysUpdated || 0), pendingByDate = data.clientPendingByDate || {}, pendingDates = Object.keys(pendingByDate).sort();
if (pendingDates.length > 0) {
var fwRegex = /^\\d+\\.\\d+\\.\\d+(?:\\.\\d+)?\$/;
for (var dIdx = 0; dIdx < pendingDates.length; dIdx++) {
var dk = pendingDates[dIdx], dayEvs = pendingByDate[dk] || [];
if (dayEvs.length === 0) continue;
(importRetroLabel || importRetroBtn).textContent = 'Merging day ' + (dIdx + 1) + '/' + pendingDates.length + ' (' + count + ' added)...';
var fText = await self.fetchDateMetricText(dk, true);
var existingPts = fText ? self.parseMetricContent(fText) : [];
if (!existingPts || existingPts.length === 0) continue;
var dayModified = false;
for (var eIdx = 0; eIdx < dayEvs.length; eIdx++) {
var ev = dayEvs[eIdx], evEpoch = Number(ev.epoch || 0), evLabel = String(ev.label || ''), evCat = String(ev.category || '');
if (!evEpoch || !evLabel) continue;
var closestPt = null, minDiff = Infinity;
for (var pIdx = 0; pIdx < existingPts.length; pIdx++) {
var pt = existingPts[pIdx], diff = Math.abs(Number(pt.epoch || 0) - evEpoch);
if (diff < minDiff) { minDiff = diff; closestPt = pt; }
}
if (!closestPt || minDiff > 900000) continue;
var already = false;
for (var cIdx = 0; cIdx < existingPts.length; cIdx++) {
var cpt = existingPts[cIdx];
if (Math.abs(Number(cpt.epoch || 0) - evEpoch) <= 600000 || cpt === closestPt) {
var exA = String(cpt.annotation || '').trim();
if (exA) {
var toks = exA.split(';');
for (var tIdx = 0; tIdx < toks.length; tIdx++) {
var tok = toks[tIdx].trim(); if (!tok) continue;
if (evCat === 'systemStart') { if (tok.toLowerCase() === 'reboot' || fwRegex.test(tok)) { already = true; break; } }
else if (tok.toLowerCase() === evLabel.toLowerCase()) { already = true; break; }
}
}
}
if (already) break;
}
if (!already) {
var curA = String(closestPt.annotation || '').trim();
closestPt.annotation = (curA ? (curA + '; ' + evLabel) : evLabel).substring(0, 160);
dayModified = true; count++;
}
}
if (dayModified) {
(importRetroLabel || importRetroBtn).textContent = 'Saving day ' + (dIdx + 1) + '/' + pendingDates.length + ' (' + count + ' added)...';
var fileContent = existingPts.map(function(item) { return JSON.stringify(self.buildSparsePointObj(item)); }).join('\\n') + '\\n';
var upResp = await fetch(self.apiUploadPath, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ name: 'rc_hub_metrics_' + dk + '.json', content: fileContent }) });
if (upResp && upResp.ok) daysUpdated++;
}
}
}
self.loadedDataPoints = [];
window._rcMetricDateFileCache = {};
window._rcMetricDateRawCache = {};
window._rcMetricTodaySnapCache = {};
if (data.dataRevision) self.dataRevision = Number(data.dataRevision) || ((self.dataRevision || 1) + 1);
else if (daysUpdated > 0) self.dataRevision = (Number(self.dataRevision) || 1) + 1;
if (data.weeklyStorageKb !== undefined) { self.weeklyStorageKb = data.weeklyStorageKb; if (self.renderWeeklyStorage) self.renderWeeklyStorage(); }
var countFmt = self.formatNumber ? self.formatNumber(count) : String(count);
if (data.noMetricFiles && (!self.availableDates || self.availableDates.length === 0)) {
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-circle-info';
(importRetroLabel || importRetroBtn).textContent = 'No metric files yet';
} else {
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-check';
(importRetroLabel || importRetroBtn).textContent = count > 0
? ('Backfilled ' + countFmt + ' ' + (count === 1 ? 'event' : 'events') + ' (' + daysUpdated + ' ' + (daysUpdated === 1 ? 'day' : 'days') + ')')
: 'Up to date (0 events added)';
}
} else {
var errDetail = (data && data.error) ? data.error : ('HTTP ' + resp.status);
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-triangle-exclamation';
(importRetroLabel || importRetroBtn).textContent = 'Backfill failed';
if (importRetroErr) { importRetroErr.textContent = 'Error: ' + errDetail; importRetroErr.style.display = 'block'; }
}
} catch (err) {
if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Retroactive event backfill failed:', err && err.message ? err.message : err);
pollStopped = true;
if (pollTimer) clearInterval(pollTimer);
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-triangle-exclamation';
(importRetroLabel || importRetroBtn).textContent = 'Backfill failed';
if (importRetroErr) { importRetroErr.textContent = 'Error: ' + (err && err.message ? err.message : String(err)); importRetroErr.style.display = 'block'; }
} finally {
pollStopped = true;
if (pollTimer) clearInterval(pollTimer);
importRetroBtn.disabled = false;
}
});
}
var clearBtn = document.getElementById('clearDataBtn');
if (clearBtn) {
clearBtn.addEventListener('click', function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
self.showConfirmModal({
title: 'Clear All Data', htmlMessage: 'This will permanently remove all historical daily data files. Are you sure?', confirmText: 'Clear All Data',
onConfirm: async function() {
clearBtn.disabled = true; clearBtn.textContent = 'Clearing...';
try { await fetch(self.apiClearPath, { method: 'POST' }); } catch (err) { if (typeof console !== 'undefined' && console.warn) console.warn('[Hub Metric Graphing] Clear data failed:', err && err.message ? err.message : err); }
window.location.reload();
}
});
});
}
}
""")
    }
}