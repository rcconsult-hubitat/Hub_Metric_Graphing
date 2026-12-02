import groovy.transform.Field
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Field static ConcurrentHashMap<String, Map> MEMORY_CACHE = new ConcurrentHashMap<String, Map>()
@Field static ConcurrentHashMap<String, List<String>> WRITE_BUFFER = new ConcurrentHashMap<String, List<String>>()
@Field static ConcurrentHashMap<String, Map> BACKFILL_STATUS = new ConcurrentHashMap<String, Map>()
@Field static final String STATIC_BUNDLE_VERSION = "v56"
@Field static final Pattern METRIC_FILE_PATTERN = ~/^rc_hub_metrics_(\d{4}-\d{2}-\d{2})\.json(?:\.gz)?$/
@Field static final Pattern ISO_DATE_ONLY_PATTERN = ~/^\d{4}-\d{2}-\d{2}$/
@Field static final Pattern SAFE_FILE_NAME_PATTERN = ~/^[a-zA-Z0-9_\-\.]+\.(json|csv)(?:\.gz)?$/
@Field static final Pattern PING_AVG_PATTERN = ~/(?:avg|round-trip min\/avg\/max[^\/]*)\/\s*([\d.]+)/
@Field static final Pattern PING_MS_PATTERN = ~/time=([\d.]+)\s*ms/
@Field static final Pattern PING_LOSS_PATTERN = ~/(\d+(?:\.\d+)?)%\s*packet loss/
@Field static final Pattern PING_JITTER_PATTERN = ~/(?:mdev|stddev)\s*=\s*[\d.]+\/[\d.]+\/[\d.]+\/([\d.]+)/
@Field static final Map<String, Integer> COLUMNAR_METRIC_SCALES = [
    u : 1,
    fo: 100,
    ca: 100,
    tj: 100,
    fj: 100,
    dj: 100,
    db: 100,
    ls: 100,
    gp: 100,
    pl: 10,
    pj: 100,
    tp: 10
]

definition(
    name: "Hub Metric Graphing",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    description: "Diagnostic monitor with Dark/Light Theme Auto-Toggle, resilient Chart.js rendering, Metric-Embedded Event Annotations, native File Manager GZIP rollover, hardened endpoints, native Hubitat UI2 styling, and Child Graph View Sub-Apps.",
    category: "Utility",
    iconUrl: "",
    iconX2Url: "",
    installOnOpen: true,
    oauth: true
)

preferences {
    page(name: "mainPage")
    page(name: "configPage")
}

mappings {
    path("/api/clear") { action: [POST: "handleApiClear"] }
    path("/api/uploadMetricFile") { action: [POST: "handleApiUploadMetricFile"] }
    path("/api/importHistoricalEvents") { action: [POST: "handleApiImportHistoricalEvents"] }
    path("/api/importHistoricalEventsStatus") { action: [GET: "handleApiImportHistoricalEventsStatus"] }
    path("/api/file") { action: [GET: "handleApiGetMetricFile"] }
    path("/api/filesBatch") { action: [GET: "handleApiGetMetricFilesBatch"] }
    path("/api/asset") { action: [GET: "handleApiStaticAsset"] }
    path("/api/live") { action: [GET: "handleApiGetLiveMetrics"] }
    path("/api/views/list") { action: [GET: "handleApiListViews"] }
    path("/api/views/save") { action: [POST: "handleApiSaveView"] }
    path("/api/views/delete") { action: [POST: "handleApiDeleteView"] }
}

Boolean isDebugEnabled() {
    return (settings?.enableDebug == true)
}

void debugLog(String msg) {
    if (isDebugEnabled()) {
        log.debug("[Hub Metric Graphing] ${msg}")
    }
}

void logsOff() {
    log.info("[Hub Metric Graphing] Debug logging automatically disabled after 30 minutes.")
    app.updateSetting("enableDebug", [value: "false", type: "bool"])
}

Boolean isTokenMatch(String expectedToken, String providedToken) {
    if (!expectedToken || !providedToken) return false
    try {
        byte[] a = expectedToken.getBytes("UTF-8")
        byte[] b = providedToken.getBytes("UTF-8")
        return MessageDigest.isEqual(a, b)
    } catch (Exception e) {
        return false
    }
}

Boolean isConstantTimeTokenValid(String providedToken) {
    return isTokenMatch(state.accessToken as String, providedToken)
}

Boolean isSafeFilename(String fileName) {
    return (fileName != null && (fileName ==~ SAFE_FILE_NAME_PATTERN))
}

Boolean isMetricFilename(String fileName) {
    return (fileName != null && (fileName ==~ METRIC_FILE_PATTERN))
}

void appButtonHandler(String btn) {
    if (btn == "regenerateTokenBtn") {
        try {
            state.accessToken = null
            createAccessToken()
            getChildApps()?.each { child ->
                try {
                    child.regenerateChildToken()
                } catch (Exception ignored) {}
            }
            MEMORY_CACHE.remove("childViewsSummary")
            getChildViewsSummaryMap(true)
            debugLog("OAuth token revoked and regenerated for parent and all child sub-apps.")
        } catch (Exception e) {
            log.error("[Hub Metric Graphing] Failed to regenerate token: ${e.message}")
        }
    }
}

@Field static final List<Map> METRIC_COLLECTION_CATALOG = [
    [key: "cpuAvg",      setting: "trackCpuAvg",       title: "5m CPU avg",                        icon: "fa-microchip"],
    [key: "dbSize",      setting: "trackDatabaseSize", title: "Database Size (MB / H2 Disk)",      icon: "fa-database"],
    [key: "directJava",  setting: "trackDirectJava",   title: "Direct Java (MB)",                  icon: "fa-cube"],
    [key: "freeJava",    setting: "trackFreeJava",     title: "Free Java (MB)",                    icon: "fa-cubes"],
    [key: "freeOs",      setting: "trackFreeOs",       title: "Free OS (MB)",                      icon: "fa-memory"],
    [key: "packetLoss",  setting: "trackPacketLoss",   title: "Gateway Packet Loss (%)",           icon: "fa-link-slash"],
    [key: "pingJitter",  setting: "trackPingJitter",   title: "Gateway Ping Jitter (ms)",          icon: "fa-wave-pulse"],
    [key: "gatewayPing", setting: "trackGatewayPing",  title: "Gateway Ping Latency (ms)",         icon: "fa-signal"],
    [key: "temp",        setting: "trackTemperature",  title: "Hub Temperature (°C)",              icon: "fa-temperature-half"],
    [key: "uptime",      setting: "trackUptime",       title: "Hub Uptime (Seconds)",              icon: "fa-clock"],
    [key: "storageSize", setting: "trackStorageSize",  title: "Local Storage Utilization (MB)",    icon: "fa-hard-drive"],
    [key: "totalJava",   setting: "trackTotalJava",    title: "Total Java (MB)",                   icon: "fa-layer-group"]
]

Map<String, String> buildActiveMetricOptions() {
    Map<String, String> metricOptions = new LinkedHashMap<String, String>()
    if (settings?.trackCpuAvg != false)        metricOptions["cpuAvg"]        = "5m CPU avg"
    if (settings?.trackDatabaseSize != false)  metricOptions["dbSize"]        = "Database Size (MB)"
    if (settings?.trackDirectJava != false)    metricOptions["directJava"]    = "Direct Java (MB)"
    if (settings?.trackFreeJava != false)      metricOptions["freeJava"]      = "Free Java (MB)"
    if (settings?.trackFreeOs != false)        metricOptions["freeOs"]        = "Free OS (MB)"
    if (settings?.trackGatewayPing != false)   metricOptions["gatewayPing"]   = "Gateway Ping (ms)"
    if (settings?.trackUptime != false)        metricOptions["uptime"]        = "Hub Uptime (s)"
    if (settings?.trackStorageSize != false)   metricOptions["storageSize"]   = "Local Storage (MB)"
    if (settings?.trackPacketLoss != false)    metricOptions["packetLoss"]    = "Packet Loss (%)"
    if (settings?.trackPingJitter != false)    metricOptions["pingJitter"]    = "Ping Jitter (ms)"
    if (settings?.trackTemperature != false)   metricOptions["temp"]          = "Temperature (°C)"
    if (settings?.trackTotalJava != false)     metricOptions["totalJava"]     = "Total Java (MB)"
    return metricOptions
}

String getCachedStaticString(String cacheKey, Closure<String> generator) {
    String versionedKey = "${cacheKey}_${STATIC_BUNDLE_VERSION}"
    Map cached = MEMORY_CACHE.get(versionedKey)
    if (cached?.data instanceof String) {
        return (String) cached.data
    }
    String raw = generator.call() ?: ""
    String compacted = raw.readLines().collect { it.trim() }.findAll { it }.join("\n")
    MEMORY_CACHE.put(versionedKey, [time: now(), data: compacted])
    return compacted
}

Integer getDataRevision() {
    try {
        int rev = (state?.dataRevision ?: 1) as Integer
        return Math.max(rev, 1)
    } catch (Exception ignored) {
        return 1
    }
}

void evictHistoricalDayCache(String dateStr = null) {
    if (dateStr) {
        MEMORY_CACHE.remove("histDayText_${dateStr}")
        return
    }
    List<String> keys = new ArrayList<String>(MEMORY_CACHE.keySet())
    keys.each { String k ->
        if (k != null && k.startsWith("histDayText_")) {
            MEMORY_CACHE.remove(k)
        }
    }
}

Integer bumpDataRevision() {
    int nextRev = getDataRevision() + 1
    state.dataRevision = nextRev
    evictHistoricalDayCache(null)
    return nextRev
}

void cacheHistoricalDayText(String dateStr, String content) {
    if (!dateStr || !content) return
    long nowTime = now()
    MEMORY_CACHE.put("histDayText_${dateStr}", [time: nowTime, data: content])
    List<Map.Entry<String, Map>> histEntries = []
    MEMORY_CACHE.entrySet().each { entry ->
        if (entry.key != null && entry.key.startsWith("histDayText_")) {
            histEntries << entry
        }
    }
    if (histEntries.size() > 45) {
        histEntries.sort { a, b -> ((a.value?.time ?: 0L) as Long) <=> ((b.value?.time ?: 0L) as Long) }
        int toRemove = histEntries.size() - 45
        for (int i = 0; i < toRemove; i++) {
            MEMORY_CACHE.remove(histEntries[i].key)
        }
    }
}

String getCriticalAntiFoucCss() {
    return """:root,[data-theme="light"],[data-hubitat-theme="light"]{--bg-primary:var(--surface-card,#ffffff);--text-primary:var(--text-color,#212529);--text-secondary:var(--text-color-secondary,#6c757d);--border-color:var(--surface-border,#dee2e6)}[data-theme="dark"],[data-hubitat-theme="dark"]{--bg-primary:var(--surface-card,#1e1e24);--text-primary:var(--text-color,#dedede);--text-secondary:var(--text-color-secondary,#9ca3af);--border-color:var(--surface-border,#383842)}.mdl-card{min-height:unset!important;height:auto!important;background:transparent!important;border:none!important;box-shadow:none!important;padding:0!important;margin:0!important;width:100%!important;max-width:100%!important;overflow:visible!important}.mdl-card__supporting-text,.mdl-grid:not(.rc-config-section-card){padding:0!important;margin:0!important;width:100%!important;max-width:100%!important;box-sizing:border-box!important;overflow:visible!important}.page-content,.content,.mdl-layout__content{padding-top:0!important;margin-top:0!important}.mdl-cell,[class*="mdl-cell--"]{padding-left:0!important;padding-right:0!important;margin:0!important;width:100%!important;max-width:100%!important;box-sizing:border-box!important;overflow:visible!important}.native-config-hidden{display:none!important;visibility:hidden!important;height:0!important;margin:0!important;padding:0!important}"""
}

Boolean hasCachedChildViewsSummary() {
    Map cached = MEMORY_CACHE.get("childViewsSummary")
    return (cached?.data instanceof Map) || (state.childViewsSummary instanceof Map)
}

Map getChildViewsSummaryMap(Boolean forceRefresh = false) {
    if (!forceRefresh) {
        Map cached = MEMORY_CACHE.get("childViewsSummary")
        if (cached?.data instanceof Map) {
            return (Map) cached.data
        }
        if (state.childViewsSummary instanceof Map) {
            Map restored = new LinkedHashMap(state.childViewsSummary as Map)
            MEMORY_CACHE.put("childViewsSummary", [time: now(), data: restored])
            return restored
        }
    }
    Map result = [:]
    try {
        getChildApps()?.each { child ->
            Map cfg = child.getEffectiveConfig() ?: [:]
            Map entry = new LinkedHashMap(cfg)
            entry.id = child.id
            entry.label = child.label ?: "Graph View #${child.id}"
            result[child.id.toString()] = entry
        }
        state.childViewsSummary = result
        MEMORY_CACHE.put("childViewsSummary", [time: now(), data: result])
    } catch (Exception e) {
        debugLog("getChildViewsSummaryMap error: ${e.message}")
    }
    return result
}

void updateCachedChildViewEntry(Long childId, Map cfg) {
    if (childId == null || cfg == null) return
    String idStr = childId.toString()
    Map summary = new LinkedHashMap(getChildViewsSummaryMap(false) ?: [:])
    Map entry = new LinkedHashMap(cfg)
    entry.id = childId
    entry.label = (cfg.label ?: "Graph View #${childId}").toString()
    if (summary[idStr] == entry) {
        return
    }
    summary[idStr] = entry
    state.childViewsSummary = summary
    MEMORY_CACHE.put("childViewsSummary", [time: now(), data: summary])
}

void removeCachedChildViewEntry(Long childId) {
    if (childId == null) return
    Map summary = new LinkedHashMap(getChildViewsSummaryMap(false) ?: [:])
    summary.remove(childId.toString())
    state.childViewsSummary = summary
    MEMORY_CACHE.put("childViewsSummary", [time: now(), data: summary])
}

Map reconcileChildViewsSummary() {
    Map cachedMap = new LinkedHashMap(getChildViewsSummaryMap(false) ?: [:])
    Map reconciled = new LinkedHashMap()
    Boolean changed = false
    try {
        List children = getChildApps() ?: []
        Set<String> liveIds = new HashSet<String>()
        children.each { child ->
            if (child?.id != null) {
                String idStr = child.id.toString()
                liveIds.add(idStr)
                Map existing = (cachedMap[idStr] instanceof Map) ? new LinkedHashMap(cachedMap[idStr] as Map) : null
                if (existing != null) {
                    String liveLabel = child.label ?: (existing.label ?: "Graph View #${child.id}").toString()
                    if (existing.label != liveLabel) {
                        existing.label = liveLabel
                        changed = true
                    }
                    existing.id = child.id
                    reconciled[idStr] = existing
                } else {
                    Map cfg = child.getEffectiveConfig() ?: [:]
                    Map entry = new LinkedHashMap(cfg)
                    entry.id = child.id
                    entry.label = child.label ?: "Graph View #${child.id}"
                    reconciled[idStr] = entry
                    changed = true
                }
            }
        }
        if (cachedMap.size() != reconciled.size() || !cachedMap.keySet().equals(liveIds)) {
            changed = true
        }
        if (changed) {
            state.childViewsSummary = reconciled
            MEMORY_CACHE.put("childViewsSummary", [time: now(), data: reconciled])
        }
        return reconciled
    } catch (Exception e) {
        debugLog("reconcileChildViewsSummary error: ${e.message}")
        return cachedMap
    }
}

String getCombinedParentCssBlock() {
    return getCachedStaticString("combinedParentCssBlock") {
        getSharedCssBlock() + "\n" + getParentAppCssBlock()
    }
}

Map getSubAppBootstrapData(Long childId = null, Map cfg = null) {
    if (childId != null && cfg != null) {
        updateCachedChildViewEntry(childId, cfg)
    }
    List<String> fileList = getActualHubFiles()
    return [
        parentId               : app.id.toString(),
        dataRevision           : getDataRevision(),
        staticVersion          : STATIC_BUNDLE_VERSION,
        hubTimeZone            : ((location.timeZone ?: TimeZone.getDefault()).ID ?: "UTC").toString().replace("'", ""),
        metricOptions          : buildActiveMetricOptions(),
        fileList               : fileList,
        availableDates         : getStoredDates(false, fileList),
        liveMetrics            : fetchCurrentMetricValues(),
        pendingLines           : getBufferedLinesForToday(),
        collectionDisabled     : isAppDisabled(),
        rememberChildAccordions: isRememberChildAccordionsEnabled(),
        headLinks              : getSharedUi2HeadLinks(),
        criticalCss            : getCriticalAntiFoucCss(),
        cssBlock               : getCombinedParentCssBlock(),
        jsPrelude              : getSharedJsPrelude(),
        dataAndLiveJs          : getSharedDataAndLiveJs(),
        modeCacheSuffix        : getModeAnnotationCatalogEntries().keySet().join("_")
    ]
}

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
        packetLoss: 0.0, pingJitter: 0.0, uptime: 0, temp: 0.0, annotation: "", epoch: 0L, lastRead: "--"
    ]
    try {
        liveMetrics = fetchCurrentMetricValues()
    } catch (Exception e) {
        debugLog("mainPage: fetchCurrentMetricValues error: ${e.message}")
    }

    Map<String, String> metricOptions = buildActiveMetricOptions()
    Boolean viewsPreloaded = hasCachedChildViewsSummary()
    Map savedViews = viewsPreloaded ? (getChildViewsSummaryMap(false) ?: [:]) : [:]

    dynamicPage(name: "mainPage", title: "", install: true, uninstall: true) {
        if (!oauthActive) {
            section {
                paragraph """
                    <div class="surface-card border-1 surface-border border-round-lg p-3 mb-3 flex align-items-center gap-3">
                        <span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning" aria-hidden="true"><i class="fa-regular fa-triangle-exclamation text-xl"></i></span>
                        <div class="text-sm line-height-3"><strong>OAuth Setup Required:</strong> To enable the standalone fullscreen and SVG views, go to <em>Developer Tools &rarr; Apps Code</em>, open this app, click the <strong>OAuth</strong> button in the top toolbar, and click <strong>Update</strong>.</div>
                    </div>
                """
            }
        }

        if (settings?.enableCollection == false || isAppDisabled()) {
            section {
                paragraph """
                    <div class="surface-card border-1 surface-border border-round-lg p-3 mb-3 flex align-items-center gap-3">
                        <span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning" aria-hidden="true"><i class="fa-regular fa-circle-pause text-xl"></i></span>
                        <div class="text-sm line-height-3"><strong>Data Collection Paused:</strong> Metrics logging is currently disabled. Historical data remains viewable below.</div>
                    </div>
                """
            }
        }

        section {
            paragraph renderAppHeaderOverview() + renderTopCollectionProxyCard(metricOptions, availableDates, liveMetrics, fileList, savedViews, viewsPreloaded)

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
        """<div class="reliability-center w-full"><div class="rc-hub-topbar flex justify-content-end align-items-center mb-3"><div class="rc-hub-topbar-actions flex flex-wrap gap-2"><span class="p-button p-component p-button-icon-only p-button-rounded p-button-text home-page-icon-button flex-shrink-0 rc-help-trigger rc-topbar-help-trigger" tabindex="0" aria-label="Overview &amp; Quick Guide" data-pc-name="button" data-pc-section="root"><span class="p-button-icon fa-regular fa-circle-question" data-pc-section="icon"></span><span class="p-button-label" data-pc-section="label">&nbsp;</span><span class="rc-help-popup rc-topbar-help-popup surface-card border-1 surface-border border-round-lg p-3"><span class="block font-semibold text-base text-900 mb-2">Overview &amp; Quick Guide</span><span class="block text-sm text-600 line-height-3 mb-2">Monitor, record, and visualize your Hubitat hub's performance, memory, database, temperature, and network health directly on your hub.</span><ol class="mt-2 pt-2 pl-4 mb-0 text-sm text-900 line-height-3 border-top-1 surface-border"><li class="mb-1"><strong>Configure Metric Collection:</strong> Click the <strong>Metrics tracked</strong> card below (or the gear icon) to select which hub metrics to log, view your polling interval, and configure retention.</li><li class="mb-1"><strong>Create &amp; Manage Graph Views:</strong> In <strong>Graph View Management</strong>, enter a name and click <strong>Save</strong> or <strong>Save and Open View</strong>. Click any Graph View to customize graphs and copy Fullscreen or SVG URLs.</li><li class="mb-1"><strong>Monitor Live Values:</strong> Expand <strong>Live Values</strong> to inspect real-time metric readings polled directly from the hub.</li><li><strong>Manage &amp; Export Data:</strong> Expand <strong>File Management</strong> to export historical data to JSON/CSV, import backups, or reset storage.</li></ol></span></span><a href="/hub/fileManager" target="_blank" class="p-button p-component p-button-icon-only p-button-rounded p-button-text home-page-icon-button flex-shrink-0" title="Open Hubitat File Manager" aria-label="Open Hubitat File Manager" data-pc-name="button" data-pc-section="root"><span class="p-button-icon fa-regular fa-folder-open" data-pc-section="icon"></span><span class="p-button-label" data-pc-section="label">&nbsp;</span></a><button type="button" id="topGearConfigBtn" class="p-button p-component p-button-icon-only p-button-rounded p-button-text home-page-icon-button flex-shrink-0" title="Metric Collection Settings" aria-label="Metric Collection Settings" data-pc-name="button" data-pc-section="root"><span class="p-button-icon fa-regular fa-gear" data-pc-section="icon"></span><span class="p-button-label" data-pc-section="label">&nbsp;</span></button></div></div></div>"""
    }
}

String renderAppHeaderOverview() {
    String rawTok = (state.accessToken ?: "").toString()
    if (rawTok) {
        String tokenEnc = URLEncoder.encode(rawTok, "UTF-8")
        String cssHref = "/apps/api/${app.id}/api/asset?k=parent_css&v=${STATIC_BUNDLE_VERSION}&access_token=${tokenEnc}"
        return """${getSharedUi2HeadLinks()}<style class="rc-critical-style">${getCriticalAntiFoucCss()}</style><link rel="stylesheet" href="${cssHref}">${getAppTopbarHtml()}"""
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
    String lastReadStr = (liveMetrics?.lastRead ?: "--").toString()
    String weeklyStorageStr = formatWeeklyStorageConsumption()
    String collIconCircle = paused ? "flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning" : (metricCount == 0 ? "flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info" : "flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem reliability-healthy-icon")
    String collIconGlyph = paused ? "fa-circle-pause" : "fa-gauge-high"
    String collTitle = paused ? "Collection paused" : "Metrics tracked"

    return """<div class="reliability-center w-full"><div class="grid mb-1"><div class="col-12 md:col-4"><section id="dataCollectionProxyCard" class="surface-card border-1 surface-border border-round-lg p-3 h-full flex align-items-center gap-3 cursor-pointer" title="Click to open Metric Collection settings"><span class="${collIconCircle}" aria-hidden="true"><i class="fa-regular ${collIconGlyph} text-xl"></i></span><div class="flex-1 min-w-0"><div class="text-2xl font-semibold">${metricCount}</div><div class="font-medium">${collTitle}</div><div class="text-sm text-600 mt-1">Polling every ${pollStr} &middot; Click to configure</div></div><span class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-sliders-up"></span><span class="p-button-label">Configure</span></span></section></div><div class="col-12 md:col-4"><section class="surface-card border-1 surface-border border-round-lg p-3 h-full flex align-items-center gap-3"><span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning" aria-hidden="true"><i class="fa-regular fa-chart-line text-xl"></i></span><div><div id="kpiSubAppCount" class="text-2xl font-semibold">${subAppCountStr}</div><div class="font-medium">Graph Views</div><div class="text-sm text-600 mt-1">Configured views &amp; dashboard URLs</div></div></section></div><div class="col-12 md:col-4"><section class="surface-card border-1 surface-border border-round-lg p-3 h-full flex align-items-center gap-3"><span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info" aria-hidden="true"><i class="fa-regular fa-calendar-days text-xl"></i></span><div><div class="text-2xl font-semibold">${daysCount}</div><div class="font-medium">Days recorded</div><div class="text-sm text-600 mt-1">${filesCount} metric log file${filesCount == 1 ? '' : 's'} stored on hub</div></div></section></div></div><div class="flex flex-wrap align-items-center gap-2 text-sm text-600 mb-3" role="status"><span>${metricCount} metrics enabled (read-only)</span><span aria-hidden="true">&middot;</span><span>Last read <span id="headerLastReadVal">${lastReadStr}</span></span><span aria-hidden="true">&middot;</span><span>Poll interval ${pollStr}</span><span aria-hidden="true">&middot;</span><span>Retention ${retStr} days; daily auto-compression enabled</span><span aria-hidden="true">&middot;</span><span>Average weekly storage consumption <span id="headerWeeklyStorageVal">${weeklyStorageStr}</span></span></div></div>"""
}

Map configPage(Map params = null) {
    debugLog("configPage opened.")
    if (!state.accessToken) {
        try {
            createAccessToken()
        } catch (Exception ignored) {}
    }
    dynamicPage(name: "configPage", title: "", nextPage: "mainPage", nextText: "Done") {
        section {
            paragraph """<div class="rc-header-card native-config-hidden" style="display:none!important;">${renderConfigPageUi2Styles()}</div>"""
        }

        section("Collection and Retention") {
            input "enableCollection", "bool",
                title: "Enable Data Collection",
                defaultValue: true,
                width: 12

            paragraph """
                <div class="flex flex-column gap-1" style="margin-bottom: 0.85rem;">
                    <label for="pollIntervalReadOnly" class="rc-poll-interval-label font-bold pl-2 flex align-items-center mb-1">
                        <span>Poll Interval</span>
                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">This is hardcoded to 1 Minute because data collection only generates 10 KB data per day.</span></span>
                    </label>
                    <input type="text" id="pollIntervalReadOnly" class="p-inputtext p-component p-disabled w-full border-round-3xl" value="1 Minute" disabled readonly aria-label="Poll Interval" data-pc-name="inputtext" data-pc-section="root">
                </div>
            """

            input "retentionDays", "number",
                title: "Data Retention (Days: 1 to 3650)" + renderInlineRetentionValidation(),
                range: "1..3650",
                defaultValue: 365,
                required: false,
                width: 12
        }

        section("Metrics to Collect") {
            paragraph """<div id="rcModernMetricSelector"></div>"""
            METRIC_COLLECTION_CATALOG.each { Map m ->
                input(
                    name: m.setting as String,
                    type: "bool",
                    title: m.title as String,
                    defaultValue: true,
                    width: 12
                )
            }
        }

        section("Graph Views") {
            input "rememberChildAccordions", "bool",
                title: "Remember expanded/collapsed accordions when opening a Graph View (when disabled, all accordions start minimized except Preview)",
                defaultValue: true,
                width: 12
        }

        section("Security & OAuth Token") {
            paragraph """
                <div class="flex align-items-center justify-content-between gap-3 flex-wrap">
                    <div class="text-base text-900 line-height-3 mb-0" style="flex:1 1 240px; color: var(--text-primary);">
                        <span>Regenerate OAuth token if existing endpoints are compromised. All active embed URLs will stop functioning until updated.</span>
                    </div>
                    <div class="mgmt-btn-group">
                        <button type="button" id="proxyRegenerateOAuthBtn" class="p-button p-component reliability-action-button p-button-rounded p-button-danger px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-key"></span><span class="p-button-label">Regenerate OAuth Token</span></button>
                    </div>
                </div>
            """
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
        """${getSharedCssBlock()}
        ${getParentAppCssBlock()}
        .mdl-cell:empty, .mdl-card:empty { display: none !important; margin: 0 !important; padding: 0 !important; height: 0 !important; border: none !important; }
        .rc-header-section-wrapper, .mdl-card:has(.rc-config-section-card), .mdl-card:has(.rc-header-card), .form-horizontal { background: transparent !important; border: none !important; box-shadow: none !important; padding: 0 !important; margin: 0 !important; min-height: unset !important; height: auto !important; width: 100% !important; max-width: 100% !important; display: block !important; box-sizing: border-box !important; overflow: visible !important; }
        .rc-config-section-card { padding: 1.25rem !important; margin: 0 0 1rem 0 !important; width: 100% !important; max-width: 100% !important; box-sizing: border-box !important; overflow: visible !important; display: block !important; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; color: var(--text-primary) !important; }
        .rc-config-section-card h3, .rc-config-section-card h4, .rc-config-section-card legend, .rc-config-section-card .section-title, .rc-config-section-card .mdl-card__title-text, .rc-config-section-card .collapse-title { display: flex !important; align-items: center !important; gap: 0.5rem !important; font-family: var(--font-family) !important; font-size: 1.25rem !important; font-weight: 700 !important; color: var(--text-color) !important; margin: 0 0 1rem 0 !important; padding: 0 !important; border-bottom: none !important; text-transform: none !important; letter-spacing: normal !important; width: 100% !important; line-height: 1.4 !important; }
        .rc-config-section-card .mdl-cell, .rc-config-section-card [class*="mdl-cell--"], .rc-config-section-card .col-xs-12, .rc-config-section-card .col-sm-12, .rc-config-section-card .col-md-12, .rc-config-section-card .col-lg-12, .rc-config-section-card .col-xs-6, .rc-config-section-card .col-sm-6, .rc-config-section-card .col-md-6, .rc-config-section-card .col-md-4, .rc-config-section-card .col-md-8 { margin: 0 0 0.85rem 0 !important; padding: 0 !important; width: 100% !important; max-width: 100% !important; flex: 0 0 100% !important; min-height: unset !important; display: block !important; box-sizing: border-box !important; overflow: visible !important; }
        .rc-config-section-card .mdl-cell:has(> h3), .rc-config-section-card .mdl-cell:has(> h4), .rc-config-section-card .mdl-cell:has(> legend), .rc-config-section-card .mdl-cell:has(> .section-title), .rc-config-section-card .mdl-cell:has(> .mdl-card__title-text), .rc-config-section-card .mdl-cell:has(> .collapse-title), .mdl-cell:has(> .rc-header-card) { margin: 0 !important; }
        .rc-config-section-card .mdl-cell:has(.p-inputswitch):not(:has(#rcModernMetricSelector)) { margin: 0 0 0.5rem 0 !important; }
        .rc-config-section-card .mdl-cell:has(#rcModernMetricSelector) { margin-bottom: 0 !important; }
        .rc-config-section-card .mdl-cell:last-child { margin-bottom: 0 !important; }
        .rc-config-section-card .form-group, .rc-config-section-card .mdl-textfield, .rc-config-section-card .mdl-selectfield, .rc-config-section-card .input-field, .rc-config-section-card .he-input-wrapper, .rc-config-section-card .SumoSelect { margin: 0 !important; padding: 0 !important; width: 100% !important; max-width: 100% !important; display: block !important; position: relative !important; box-sizing: border-box !important; }
        .rc-config-section-card .mdl-textfield:after, .rc-config-section-card .mdl-textfield:before, .rc-config-section-card .mdl-selectfield:after, .rc-config-section-card .mdl-selectfield:before, .rc-config-section-card .mdl-textfield__label:after, .rc-config-section-card .mdl-selectfield__icon, .rc-config-section-card .mdl-selectfield i, .rc-config-section-card .mdl-textfield i.mdl-icon-toggle__label, .rc-config-section-card .form-group i.material-icons, .rc-config-section-card .mdl-cell i.material-icons, .rc-config-section-card .SumoSelect > .CaptionCont, .rc-config-section-card .SumoSelect > .optWrapper, .rc-config-section-card .select-wrapper span.caret { display: none !important; content: none !important; }
        .rc-config-section-card .control-label, .rc-config-section-card label.mdl-textfield__label, .rc-config-section-card label.mdl-selectfield__label, .rc-config-section-card .rc-poll-interval-label, .rc-config-section-card .mdl-cell label:not(.mdl-switch):not(.mdl-checkbox):not(.rc-pv-switch-label), .rc-config-section-card .form-group > label:not(.mdl-switch):not(.mdl-checkbox):not(.rc-pv-switch-label), .rc-config-section-card .mdl-textfield > label:not(.mdl-switch):not(.mdl-checkbox):not(.rc-pv-switch-label) { font-family: var(--font-family) !important; font-size: 1rem !important; font-weight: 700 !important; color: var(--text-color) !important; margin: 0 0 0.35rem 0 !important; padding: 0 0 0 0.5rem !important; display: flex !important; align-items: center !important; position: static !important; top: auto !important; left: auto !important; transform: none !important; pointer-events: auto !important; width: 100% !important; line-height: 1.4 !important; }
        .rc-config-section-card input.p-inputtext.border-round-3xl { border-radius: 1.5rem !important; }
        .rc-config-section-card .req-ind, .rc-config-section-card .required-indicator, .rc-config-section-card span.required-indicator, .rc-config-section-card .form-group .required-indicator { display: none !important; }
        .rc-config-section-card input[type="number"]::-webkit-outer-spin-button, .rc-config-section-card input[type="number"]::-webkit-inner-spin-button { -webkit-appearance: none !important; margin: 0 !important; display: none !important; }
        .rc-config-section-card input[type="number"] { -moz-appearance: textfield !important; appearance: textfield !important; }
        #rcModernMetricSelector { width: 100%; box-sizing: border-box; }
        .rc-sensor-picker-toolbar { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.5rem; padding: 0.6rem 0.75rem; margin-bottom: 0.75rem; border-radius: 0.65rem; border: 1px solid var(--border-color); background: var(--surface-ground, rgba(128, 128, 128, 0.06)); }
        .rc-sensor-picker-summary { display: flex; align-items: center; gap: 0.5rem; font-size: 0.875rem; color: var(--text-primary); }
        .rc-sensor-picker-summary i { font-size: 0.95rem; }
        .rc-sensor-picker-toolbar-actions { display: flex; flex-wrap: wrap; align-items: center; gap: 0.5rem; margin-left: auto; }
        .rc-sensor-mini-btn { font-size: 0.85rem !important; padding: 0 0.85rem !important; height: 2.2rem !important; min-height: 2.2rem !important; }
        .rc-sensor-dev-grid { display: flex; flex-direction: column; gap: 0.5rem; width: 100%; }
        .rc-sensor-dev-tile { display: flex; align-items: center; justify-content: space-between; flex-wrap: nowrap; gap: 0.5rem; padding: 0.45rem 0.75rem; min-height: 2.9rem; margin-bottom: 0; border: 1px solid var(--border-color); border-radius: 0.5rem; background-color: var(--bg-primary); cursor: pointer; user-select: none; width: 100%; box-sizing: border-box; min-width: 0; box-shadow: none !important; transition: background-color 0.15s ease, border-color 0.15s ease; }
        .rc-sensor-dev-tile:hover { background-color: var(--surface-hover, rgba(0, 0, 0, 0.03)); }
        [data-theme="dark"] .rc-sensor-dev-tile:hover, [data-hubitat-theme="dark"] .rc-sensor-dev-tile:hover { background-color: var(--surface-hover, rgba(255, 255, 255, 0.04)); }
        .rc-picker-item-left { display: flex; align-items: center; gap: 0.5rem; flex: 1 1 auto; min-width: 0; }
        .rc-sensor-dev-name { font-size: 0.86rem; font-weight: 400; color: var(--text-primary); line-height: 1.35; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; flex: 1 1 auto; min-width: 0; }"""
    }
}

String getConfigPageBundleJs() {
    return getCachedStaticString("configPageBundleJs") {
        """${getSharedJsPrelude()}
window._rcMountMetricConfig_${STATIC_BUNDLE_VERSION} = function(boot) {
var appId = String((boot && boot.appId) || '0');
var metricCatalog = (boot && Array.isArray(boot.metricCatalog)) ? boot.metricCatalog : [];
if (boot && boot.hubTimeZone) window._rcHubTimeZone = boot.hubTimeZone;
var isMutating = false;
function findNativeMetricCheckbox(settingName) {
return document.querySelector('input[type="checkbox"][name="settings[' + settingName + ']"]') || document.querySelector('input[type="checkbox"][name="' + settingName + '"]') || document.getElementById('settings[' + settingName + ']');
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
function applyUi2Styling() {
if (isMutating) return;
isMutating = true;
try {
syncConfigTheme();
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
if (txt === 'Collection and Retention' || txt === 'Collection & Retention' || txt === 'Metrics to Collect' || txt === 'Graph Views' || txt === 'Security & OAuth Token' || txt === 'Logging' || h.classList.contains('section-title') || h.classList.contains('mdl-card__title-text') || h.classList.contains('collapse-title')) {
if (candHeadings.indexOf(h) === -1) candHeadings.push(h);
}
});
var secHeadings = candHeadings.filter(function(h) { return !candHeadings.some(function(other) { return other !== h && other.contains(h); }); });
secHeadings.forEach(function(h) {
if (h.closest('.rc-config-section-card')) return;
var cur = h.parentElement, bestWrapper = null, highestSingleHeadingEl = h;
while (cur && cur !== document.body && cur.tagName !== 'FORM' && cur.tagName !== 'MAIN') {
if (cur.querySelector('.rc-header-card')) break;
var hCount = 0;
for (var idx = 0; idx < secHeadings.length; idx++) { if (cur.contains(secHeadings[idx])) hCount++; }
if (hCount > 1) break;
highestSingleHeadingEl = cur;
if (cur.querySelector('input, select, button, .mdl-switch')) bestWrapper = cur;
cur = cur.parentElement;
}
if (bestWrapper) {
bestWrapper.classList.add('rc-config-section-card', 'p-card', 'p-component', 'border-1', 'surface-border', 'border-round-lg', 'shadow-none', 'mb-3');
} else if (highestSingleHeadingEl && highestSingleHeadingEl.parentElement) {
var sharedParent = highestSingleHeadingEl.parentElement, cardWrap = document.createElement('div');
cardWrap.className = 'rc-config-section-card p-card p-component border-1 surface-border border-round-lg shadow-none mb-3';
sharedParent.insertBefore(cardWrap, highestSingleHeadingEl);
var nextNode = highestSingleHeadingEl;
while (nextNode) {
var afterNode = nextNode.nextElementSibling;
if (nextNode !== highestSingleHeadingEl) {
var hasNextHeading = false;
for (var j = 0; j < secHeadings.length; j++) { if (nextNode === secHeadings[j] || nextNode.contains(secHeadings[j])) { hasNextHeading = true; break; } }
if (hasNextHeading || (nextNode.querySelector && (nextNode.querySelector('#Done, button[id*="Done"], input[id*="Done"]') || nextNode.id === 'Done'))) break;
}
cardWrap.appendChild(nextNode);
nextNode = afterNode;
}
}
});
hideNativeMetricInputs();
renderModernMetricPicker();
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
if (lbl) { lbl.classList.remove('mdl-textfield__label'); lbl.classList.add('font-bold', 'pl-2', 'mb-1', 'flex', 'align-items-center'); }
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
proxyRegenBtn.addEventListener('click', function(e) { e.preventDefault(); e.stopPropagation(); if (nativeRegenBtn) nativeRegenBtn.click(); });
}
} finally { isMutating = false; }
}
if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', applyUi2Styling);
else applyUi2Styling();
setTimeout(applyUi2Styling, 50); setTimeout(applyUi2Styling, 200);
if (window.MutationObserver) {
var rafPending = false;
var observer = new MutationObserver(function() {
if (!document.getElementById('rcModernMetricSelector') && !document.querySelector('.rc-header-card')) { observer.disconnect(); return; }
if (isMutating || rafPending) return;
rafPending = true;
requestAnimationFrame(function() { rafPending = false; applyUi2Styling(); });
});
observer.observe(document.body, { childList: true, subtree: true });
}
};"""
    }
}

String renderConfigPageUi2Styles() {
    String appIdStr = app?.id ? app.id.toString() : "0"
    String tzId = ((location.timeZone ?: TimeZone.getDefault()).ID ?: "UTC").toString().replace("'", "")
    List<Map> metricPickerItems = METRIC_COLLECTION_CATALOG.collect { Map m ->
        String sName = m.setting as String
        Boolean isSel = (settings == null || settings[sName] != false)
        [setting: sName, title: (m.title as String), icon: (m.icon as String), selected: isSel]
    }
    String bootJson = groovy.json.JsonOutput.toJson([
        appId        : appIdStr,
        hubTimeZone  : tzId,
        metricCatalog: metricPickerItems
    ]).replace("</script>", "<\\/script>")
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

Boolean isAppDisabled() {
    return (settings?.enableCollection == false) || (app.hasProperty("disabled") && app.disabled == true)
}

Boolean isRememberChildAccordionsEnabled() {
    return (settings?.rememberChildAccordions != false)
}

void ensureInitialInstallAndDefaultChild() {
    if (state.initialSetupComplete) return
    state.initialSetupComplete = true
    try {
        if (settings?.enableCollection == null) app.updateSetting("enableCollection", [type: "bool", value: true])
        if (settings?.retentionDays == null) app.updateSetting("retentionDays", [type: "number", value: 365])
        if (settings?.rememberChildAccordions == null) app.updateSetting("rememberChildAccordions", [type: "bool", value: true])
        [
            "trackFreeOs", "trackCpuAvg", "trackTotalJava", "trackFreeJava",
            "trackDirectJava", "trackDatabaseSize", "trackStorageSize", "trackGatewayPing",
            "trackPacketLoss", "trackPingJitter", "trackUptime", "trackTemperature"
        ].each { String sName ->
            if (settings == null || settings[sName] == null) {
                app.updateSetting(sName, [type: "bool", value: true])
            }
        }
    } catch (Exception e) {
        debugLog("ensureInitialInstallAndDefaultChild: updateSetting error: ${e.message}")
    }
    try {
        initialize()
    } catch (Exception e) {
        debugLog("ensureInitialInstallAndDefaultChild: initialize error: ${e.message}")
    }
    try {
        List existingChildren = getChildApps() ?: []
        if (existingChildren.isEmpty()) {
            if (state.nextViewId == null) state.nextViewId = 1
            int viewNum = (state.nextViewId as Integer)
            state.nextViewId = viewNum + 1
            List<String> allMetrics = new ArrayList<String>(buildActiveMetricOptions().keySet())
            def childApp = addChildApp("rcHubMetricGraph", "Hub Metric Graphing View", "All metrics", [:])
            Map initPayload = [
                label      : "All metrics",
                metrics    : allMetrics,
                metricOrder: allMetrics,
                preset     : "month",
                granularity: "60",
                yScale     : "adjusted",
                annotation : "true",
                showTitles : "true",
                showStats  : "true",
                syncScrub  : "true",
                theme      : "auto",
                zoom       : "false",
                cols       : "1",
                height     : "320px"
            ]
            Map viewConfig = childApp.saveViewConfigFromParent(initPayload, viewNum)
            updateCachedChildViewEntry(childApp.id as Long, viewConfig)
            debugLog("Automatically created initial Child Sub-App 'All metrics' (ID #${childApp.id}).")
        } else {
            reconcileChildViewsSummary()
        }
    } catch (Exception e) {
        log.warn("[Hub Metric Graphing] Failed to auto-create initial 'All metrics' Child Sub-App: ${e.message}")
    }
}

void installed() {
    debugLog("installed() called.")
    state.installCommitted = true
    if (!state.accessToken) {
        try {
            createAccessToken()
        } catch (Exception ignored) {}
    }
    if (!state.initialSetupComplete) {
        ensureInitialInstallAndDefaultChild()
    } else {
        initialize()
    }
}

void updated() {
    debugLog("updated() called.")
    state.installCommitted = true
    flushWriteBuffer()
    if (!state.accessToken) {
        try {
            createAccessToken()
        } catch (Exception ignored) {}
    }
    unschedule()
    unsubscribe()
    initialize()
}

void initialize() {
    debugLog("initialize() started.")
    flushWriteBuffer()
    MEMORY_CACHE.clear()
    if (state.knownDates == null) state.knownDates = []
    if (state.pendingAnnotations == null) state.pendingAnnotations = []
    if (state.nextViewId == null) state.nextViewId = 1

    subscribe(location, "systemStart", "handleSystemStart")
    subscribe(location, "cloudBackup", "handleCloudBackup")
    subscribe(location, "mode", "handleModeChange")
    checkFirmwareUpdate()

    if (isDebugEnabled()) {
        debugLog("Debug logging is enabled and will automatically turn off in 30 minutes.")
        runIn(1800, "logsOff")
    }

    if (isAppDisabled()) {
        debugLog("App is disabled or data collection is turned off. Schedulers stopped.")
        return
    }

    String pollCron = "0 * * ? * *"
    schedule(pollCron, "takeMeasurement")
    schedule("0 2 0 * * ?", "nightlyGzipCleanup")
    debugLog("Schedulers active: takeMeasurement on '${pollCron}', nightlyGzipCleanup on '0 2 0 * * ?'")

    nightlyGzipCleanup()
    takeMeasurement()
}

void handleSystemStart(evt) {
    long nowTime = now()
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String timeLabel = new Date(nowTime).format("MM/dd HH:mm", tz)

    String currentVersion = location.hub?.firmwareVersionString ?: ""
    Boolean isFirmwareUpdate = (currentVersion && state.lastFirmwareVersion && state.lastFirmwareVersion != currentVersion)

    if (isFirmwareUpdate) {
        debugLog("System restart due to firmware update (${state.lastFirmwareVersion} -> ${currentVersion}). Annotating update only.")
        addHubAnnotation(nowTime, timeLabel, "${currentVersion}", "update", "#6f42c1")
        state.lastFirmwareVersion = currentVersion
    } else {
        debugLog("System restart detected at ${timeLabel}. Adding reboot annotation.")
        addHubAnnotation(nowTime, timeLabel, "reboot", "reboot", "#dc3545")
        if (currentVersion) {
            state.lastFirmwareVersion = currentVersion
        }
    }
    runIn(30, "nightlyGzipCleanup")
}

void handleCloudBackup(evt) {
    long nowTime = now()
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String timeLabel = new Date(nowTime).format("MM/dd HH:mm", tz)

    String val = (evt?.value ?: "").toString().trim().toLowerCase()
    Boolean isSuccess = (val == "true" || val == "success" || val == "ok")

    if (isSuccess) {
        debugLog("Cloud backup succeeded at ${timeLabel}. Adding cloud backup annotation.")
        addHubAnnotation(nowTime, timeLabel, "cloud backup", "backup", "#198754")
    } else {
        debugLog("Cloud backup failed (${evt?.value}) at ${timeLabel}. Adding failed cloud backup annotation.")
        addHubAnnotation(nowTime, timeLabel, "cloud backup failed", "backup_fail", "#fd7e14")
    }
}

List<String> getHubModeNames() {
    List<String> names = []
    try {
        location?.modes?.each { m ->
            String n = (m?.hasProperty("name") ? m.name : m)?.toString()?.trim()
            if (n && !names.contains(n)) names << n
        }
    } catch (Exception ignored) {}
    if (names.isEmpty()) {
        names = ["Away", "Day", "Evening", "Night"]
    }
    names.sort { a, b -> a.toLowerCase() <=> b.toLowerCase() }
    return names
}

String toModeAnnotationKey(String modeName) {
    String slug = (modeName ?: "").toString().trim().toLowerCase().replaceAll(/[^a-z0-9]+/, "_").replaceAll(/^_+|_+$/, "")
    return "mode_${slug ?: 'default'}"
}

Map<String, Map> getModeAnnotationCatalogEntries() {
    Map<String, Map> entries = new LinkedHashMap<String, Map>()
    List<String> modes = getHubModeNames()
    List<String> fallbackPalette = ["#0dcaf0", "#fd7e14", "#6f42c1", "#20c997", "#0d6efd", "#e83e8c"]
    int idx = 0
    modes.each { String mName ->
        String key = toModeAnnotationKey(mName)
        String lower = mName.toLowerCase()
        String color = fallbackPalette[idx % fallbackPalette.size()]
        String icon = "fa-compass"
        if (lower.contains("day")) { color = "#0dcaf0"; icon = "fa-sun" }
        else if (lower.contains("evening") || lower.contains("dusk") || lower.contains("sunset")) { color = "#fd7e14"; icon = "fa-clock" }
        else if (lower.contains("night") || lower.contains("sleep")) { color = "#6f42c1"; icon = "fa-moon" }
        else if (lower.contains("away") || lower.contains("vacation")) { color = "#20c997"; icon = "fa-location-dot" }
        entries[key] = [label: "mode = ${mName}", color: color, icon: icon]
        idx++
    }
    return entries
}

Set<String> getAllValidAnnotationKeys() {
    Set<String> keys = new LinkedHashSet<String>([
        "reboot", "update", "backup", "backup_fail", "local_backup",
        "eth_on", "eth_off", "wifi_on", "wifi_off",
        "zigbee_on", "zigbee_off", "zwave_on", "zwave_off", "matter_on", "matter_off"
    ])
    keys.addAll(getModeAnnotationCatalogEntries().keySet())
    return keys
}

void handleModeChange(evt) {
    String modeVal = (evt?.value ?: location?.currentMode ?: "").toString().trim()
    if (!modeVal) return
    long nowTime = now()
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String timeLabel = new Date(nowTime).format("MM/dd HH:mm", tz)
    String modeKey = toModeAnnotationKey(modeVal)
    Map<String, Map> modeCat = getModeAnnotationCatalogEntries()
    String modeColor = (modeCat[modeKey]?.color ?: "#0dcaf0").toString()
    debugLog("Location mode changed to '${modeVal}' at ${timeLabel}. Adding mode annotation (${modeKey}).")
    addHubAnnotation(nowTime, timeLabel, "mode = ${modeVal}", modeKey, modeColor)
    state.lastLocationMode = modeVal
}

void checkFirmwareUpdate() {
    String currentVersion = location.hub?.firmwareVersionString ?: ""
    if (currentVersion && state.lastFirmwareVersion && state.lastFirmwareVersion != currentVersion) {
        long nowTime = now()
        TimeZone tz = location.timeZone ?: TimeZone.getDefault()
        String timeLabel = new Date(nowTime).format("MM/dd HH:mm", tz)
        debugLog("Firmware update detected (${state.lastFirmwareVersion} -> ${currentVersion}).")
        addHubAnnotation(nowTime, timeLabel, "${currentVersion}", "update", "#6f42c1")
    }
    if (currentVersion) {
        state.lastFirmwareVersion = currentVersion
    }
}

void evaluateNetworkConfigAnnotations(String netJson, long nowTime, String timeLabel) {
    if (!netJson) return
    try {
        String trimmed = netJson.trim()
        if (!trimmed.startsWith("{")) return
        def parsed = new groovy.json.JsonSlurper().parseText(trimmed)
        if (!(parsed instanceof Map)) return

        if (parsed.containsKey("hasEthernet") && parsed.hasEthernet != null) {
            Boolean currentEth = Boolean.parseBoolean(parsed.hasEthernet.toString())
            if (state.lastHasEthernet != null && (state.lastHasEthernet as Boolean) != currentEth) {
                String ethLabel = currentEth ? "ethernet = on" : "ethernet = off"
                String ethColor = currentEth ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, ethLabel, "network", ethColor)
            }
            state.lastHasEthernet = currentEth
        }

        if (parsed.containsKey("hasWifi") && parsed.hasWifi != null) {
            Boolean currentWifi = Boolean.parseBoolean(parsed.hasWifi.toString())
            if (state.lastHasWifi != null && (state.lastHasWifi as Boolean) != currentWifi) {
                String wifiLabel = currentWifi ? "wifi = on" : "wifi = off"
                String wifiColor = currentWifi ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, wifiLabel, "network", wifiColor)
            }
            state.lastHasWifi = currentWifi
        }
    } catch (Exception e) {
        debugLog("evaluateNetworkConfigAnnotations error: ${e.message}")
    }
}

void evaluateHubDataAnnotations(String hubDataJson, long nowTime, String timeLabel) {
    if (!hubDataJson) return
    try {
        String trimmed = hubDataJson.trim()
        if (!trimmed.startsWith("{")) return
        def parsed = new groovy.json.JsonSlurper().parseText(trimmed)
        if (!(parsed instanceof Map)) return
        Map baseModel = (parsed.baseModel instanceof Map) ? (Map) parsed.baseModel : parsed

        // In /hub2/hubData baseModel, zigbeeStatus and zwaveStatus are "disabled" flags ("false" = enabled/on, "true" = disabled/off)
        if (baseModel.containsKey("zigbeeStatus") && baseModel.zigbeeStatus != null) {
            Boolean currentZigbeeOn = !Boolean.parseBoolean(baseModel.zigbeeStatus.toString())
            if (state.lastZigbeeOn != null && (state.lastZigbeeOn as Boolean) != currentZigbeeOn) {
                String zbLabel = currentZigbeeOn ? "zigbee = on" : "zigbee = off"
                String zbColor = currentZigbeeOn ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, zbLabel, "radio", zbColor)
            }
            state.lastZigbeeOn = currentZigbeeOn
        }

        if (baseModel.containsKey("zwaveStatus") && baseModel.zwaveStatus != null) {
            Boolean currentZwaveOn = !Boolean.parseBoolean(baseModel.zwaveStatus.toString())
            if (state.lastZwaveOn != null && (state.lastZwaveOn as Boolean) != currentZwaveOn) {
                String zwLabel = currentZwaveOn ? "zwave = on" : "zwave = off"
                String zwColor = currentZwaveOn ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, zwLabel, "radio", zwColor)
            }
            state.lastZwaveOn = currentZwaveOn
        }

        // In /hub2/hubData baseModel, matterOnline is "true" when Matter is online/on and "false" when offline/off
        if (baseModel.containsKey("matterOnline") && baseModel.matterOnline != null) {
            Boolean currentMatterOn = Boolean.parseBoolean(baseModel.matterOnline.toString())
            if (state.lastMatterOn != null && (state.lastMatterOn as Boolean) != currentMatterOn) {
                String mtLabel = currentMatterOn ? "matter = on" : "matter = off"
                String mtColor = currentMatterOn ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, mtLabel, "radio", mtColor)
            }
            state.lastMatterOn = currentMatterOn
        }
    } catch (Exception e) {
        debugLog("evaluateHubDataAnnotations error: ${e.message}")
    }
}

void evaluateLocalBackupsAnnotations(String localBackupsJson, long nowTime, String timeLabel) {
    if (!localBackupsJson) return
    try {
        String trimmed = localBackupsJson.trim()
        if (!trimmed.startsWith("[")) return
        def parsed = new groovy.json.JsonSlurper().parseText(trimmed)
        if (!(parsed instanceof List)) return

        String latestKey = null
        parsed.each { item ->
            if (item instanceof Map) {
                String k = (item.createTimeOrig ?: item.createTimeSort ?: item.createTime ?: item.name ?: "").toString().trim()
                if (k && (latestKey == null || k > latestKey)) {
                    latestKey = k
                }
            }
        }
        if (latestKey) {
            if (state.lastLocalBackupKey != null && state.lastLocalBackupKey.toString() != latestKey) {
                debugLog("New local backup detected (${state.lastLocalBackupKey} -> ${latestKey}). Adding local backup annotation.")
                addHubAnnotation(nowTime, timeLabel, "local backup", "local_backup", "#198754")
            }
            state.lastLocalBackupKey = latestKey
        }
    } catch (Exception e) {
        debugLog("evaluateLocalBackupsAnnotations error: ${e.message}")
    }
}

void addHubAnnotation(long epoch, String timeLabel, String label, String type, String color) {
    if (state.pendingAnnotations == null) state.pendingAnnotations = []
    Boolean exists = state.pendingAnnotations.any { Math.abs((it.epoch as Long) - epoch) < 60000 && it.label == label }
    if (!exists) {
        state.pendingAnnotations << [epoch: epoch, time: timeLabel, label: label, type: type, color: color]
        if (state.pendingAnnotations.size() > 50) {
            state.pendingAnnotations = state.pendingAnnotations.takeRight(50)
        }
        debugLog("Enqueued Annotation: ${label} @ ${timeLabel} (type: ${type})")
    }
}

String fetchEndpoint(String path, long ttlMs = 15000) {
    long nowTime = now()
    Map cached = MEMORY_CACHE.get(path)
    if (cached != null && (nowTime - (cached.time as Long)) < ttlMs) {
        return cached.data as String
    }

    try {
        Map params = [uri: "http://127.0.0.1:8080${path}", timeout: 3, textParser: true]
        String result = null
        httpGet(params) { resp ->
            if (resp && resp.data) {
                String str = resp.data.toString().trim()
                if (!str.toLowerCase().contains("<!doctype html") && !str.toLowerCase().contains("<html")) {
                    result = str
                }
            }
        }
        if (result != null) {
            MEMORY_CACHE.put(path, [time: nowTime, data: result])
        }
        return result
    } catch (Exception e) {
        debugLog("fetchEndpoint failed for ${path}: ${e.message}")
        return null
    }
}

Boolean writeHubFileDirect(String fileName, byte[] fileBytes, Boolean logWrite = true) {
    if (!isSafeFilename(fileName)) {
        log.error("[Hub Metric Graphing] Security reject: writeHubFileDirect invalid filename '${fileName}'")
        return false
    }
    try {
        uploadHubFile(fileName, fileBytes)
        if (fileName.endsWith(".json") && !fileName.endsWith(".json.gz") && fileBytes != null) {
            MEMORY_CACHE.put("activeDayFileBytes", [fileName: fileName, bytes: fileBytes])
        }
        MEMORY_CACHE.remove("storageSizeMb")
        Map cachedFiles = MEMORY_CACHE.get("hubFileNames")
        if (cachedFiles?.data instanceof List) {
            List<String> list = new ArrayList<String>((List<String>) cachedFiles.data)
            if (!list.contains(fileName)) {
                list << fileName
                MEMORY_CACHE.put("hubFileNames", [time: cachedFiles.time ?: now(), data: list])
                state.cachedHubFiles = list
            }
        }
        if (logWrite) {
            debugLog("writeHubFileDirect: Wrote ${fileName} (${fileBytes?.length ?: 0} bytes)")
        }
        return true
    } catch (Exception e) {
        log.error("[Hub Metric Graphing] writeHubFileDirect failed for ${fileName}: ${e.message}")
        return false
    }
}

Boolean writeHubFileDirect(String fileName, String fileContent) {
    try {
        return writeHubFileDirect(fileName, fileContent.getBytes("UTF-8"), true)
    } catch (Exception e) {
        log.error("[Hub Metric Graphing] writeHubFileDirect string failed for ${fileName}: ${e.message}")
        return false
    }
}

Boolean appendHubFileDirect(String fileName, byte[] newEntryBytes) {
    if (!isSafeFilename(fileName)) {
        log.error("[Hub Metric Graphing] Security reject: appendHubFileDirect invalid filename '${fileName}'")
        return false
    }
    ByteArrayOutputStream baos = null
    try {
        byte[] existingBytes = null
        Map cachedDay = MEMORY_CACHE.get("activeDayFileBytes")
        if (cachedDay != null && cachedDay.fileName == fileName && cachedDay.bytes instanceof byte[]) {
            existingBytes = (byte[]) cachedDay.bytes
        } else {
            try {
                existingBytes = downloadHubFile(fileName)
            } catch (Exception ignored) {}
        }

        int initialCap = (existingBytes != null ? existingBytes.length : 0) + newEntryBytes.length + 2
        baos = new ByteArrayOutputStream(initialCap)
        if (existingBytes != null && existingBytes.length > 0) {
            baos.write(existingBytes)
            if (existingBytes[existingBytes.length - 1] != (byte) 0x0A) {
                baos.write((byte) 0x0A)
            }
        }
        baos.write(newEntryBytes)
        baos.flush()
        byte[] combinedBytes = baos.toByteArray()
        Boolean res = writeHubFileDirect(fileName, combinedBytes, false)
        debugLog("appendHubFileDirect: Flushed +${newEntryBytes.length} bytes to ${fileName} (total: ${combinedBytes.length} bytes)")
        return res
    } catch (Exception e) {
        log.error("[Hub Metric Graphing] appendHubFileDirect failed for ${fileName}: ${e.message}")
        return false
    } finally {
        if (baos != null) {
            try { baos.close() } catch (Exception ignored) {}
        }
    }
}

synchronized Boolean bufferOrFlushMetricLine(String fileName, String entryJsonLine, Boolean forceFlush = false) {
    List<String> buf = WRITE_BUFFER.get(fileName)
    if (buf == null) {
        buf = new ArrayList<String>()
        WRITE_BUFFER.put(fileName, buf)
    }
    buf.add(entryJsonLine)

    if (forceFlush || buf.size() >= 5) {
        flushWriteBufferForFile(fileName)
        return true
    }
    return false
}

synchronized void flushWriteBufferForFile(String fileName) {
    List<String> buf = WRITE_BUFFER.remove(fileName)
    if (buf != null && !buf.isEmpty()) {
        String combined = buf.join("")
        appendHubFileDirect(fileName, combined.getBytes("UTF-8"))
    }
}

synchronized void flushWriteBuffer() {
    Map cachedLatest = MEMORY_CACHE.get("latestMetrics")
    if (cachedLatest?.data instanceof Map) {
        state.latestMetrics = (Map) cachedLatest.data
    }
    if (WRITE_BUFFER.isEmpty()) return
    List<String> keys = new ArrayList<String>(WRITE_BUFFER.keySet())
    keys.each { String fName ->
        flushWriteBufferForFile(fName)
    }
}

List<String> getBufferedLinesForToday() {
    try {
        TimeZone tz = location.timeZone ?: TimeZone.getDefault()
        String todayRaw = "rc_hub_metrics_${new Date(now()).format('yyyy-MM-dd', tz)}.json"
        List<String> buf = WRITE_BUFFER.get(todayRaw)
        if (buf != null && !buf.isEmpty()) {
            synchronized (buf) {
                return new ArrayList<String>(buf)
            }
        }
    } catch (Exception ignored) {}
    return []
}

void deleteHubFileDirect(String fileName) {
    if (!isSafeFilename(fileName)) {
        log.error("[Hub Metric Graphing] Security reject: deleteHubFileDirect invalid filename '${fileName}'")
        return
    }
    try {
        WRITE_BUFFER.remove(fileName)
        Map cachedDay = MEMORY_CACHE.get("activeDayFileBytes")
        if (cachedDay != null && cachedDay.fileName == fileName) {
            MEMORY_CACHE.remove("activeDayFileBytes")
        }
        deleteHubFile(fileName)
        java.util.regex.Matcher mDel = (fileName =~ METRIC_FILE_PATTERN)
        if (mDel.matches()) {
            evictHistoricalDayCache(mDel.group(1))
        }
        MEMORY_CACHE.remove("storageSizeMb")
        Map cachedFiles = MEMORY_CACHE.get("hubFileNames")
        if (cachedFiles?.data instanceof List) {
            List<String> list = new ArrayList<String>((List<String>) cachedFiles.data)
            if (list.remove(fileName)) {
                MEMORY_CACHE.put("hubFileNames", [time: cachedFiles.time ?: now(), data: list])
                state.cachedHubFiles = list
            }
        }
        debugLog("deleteHubFileDirect: Deleted ${fileName}")
    } catch (Exception e) {
        debugLog("deleteHubFileDirect failed for ${fileName}: ${e.message}")
    }
}

List<String> getActualHubFiles(Boolean forceRefresh = false) {
    long nowTime = now()
    if (!forceRefresh) {
        Map cachedFiles = MEMORY_CACHE.get("hubFileNames")
        if (cachedFiles != null && (nowTime - (cachedFiles.time as Long)) < 3600000L && cachedFiles.data instanceof List) {
            return new ArrayList<String>((List<String>) cachedFiles.data)
        }
        if (state.cachedHubFiles instanceof List && !((List) state.cachedHubFiles).isEmpty()) {
            List<String> restored = new ArrayList<String>((List<String>) state.cachedHubFiles)
            TimeZone tz = location.timeZone ?: TimeZone.getDefault()
            String todayRaw = "rc_hub_metrics_${new Date(nowTime).format('yyyy-MM-dd', tz)}.json"
            if (!restored.contains(todayRaw)) {
                restored << todayRaw
            }
            MEMORY_CACHE.put("hubFileNames", [time: nowTime, data: restored])
            return restored
        }
    }
    List<String> fileNames = []
    long totalBytes = 0L
    try {
        List hubFileList = getHubFiles()
        if (hubFileList && hubFileList instanceof List) {
            hubFileList.each { f ->
                if (f) {
                    if (f.name && isSafeFilename(f.name.toString())) {
                        fileNames << f.name.toString()
                    }
                    if (f.size != null) {
                        String sStr = f.size.toString().trim()
                        if (sStr.isNumber()) {
                            totalBytes += sStr.toLong()
                        }
                    }
                }
            }
            Double mb = ((totalBytes / (1024.0 * 1024.0)) as Double).round(2)
            state.lastStorageSizeMb = mb
            state.cachedHubFiles = fileNames
            MEMORY_CACHE.put("storageSizeMb", [time: nowTime, data: mb])
            MEMORY_CACHE.put("hubFileNames", [time: nowTime, data: fileNames])
        }
    } catch (Exception ignored) {}
    return fileNames
}

List<String> getStoredDates(Boolean forceRefresh = false, List<String> preloadedFiles = null) {
    if (!forceRefresh && state.knownDates && state.knownDates instanceof List && !state.knownDates.isEmpty()) {
        TimeZone tz = location.timeZone ?: TimeZone.getDefault()
        String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
        if (!state.knownDates.contains(todayStr)) {
            state.knownDates << todayStr
            state.knownDates.sort()
        }
        return (List<String>) state.knownDates
    }
    Set<String> dateSet = new HashSet<String>()
    List<String> files = (preloadedFiles != null) ? preloadedFiles : getActualHubFiles(forceRefresh)
    files.each { String fName ->
        java.util.regex.Matcher m = (fName =~ METRIC_FILE_PATTERN)
        if (m.find()) {
            dateSet.add(m.group(1))
        }
    }
    List<String> sorted = dateSet.toList().sort()
    state.knownDates = sorted
    debugLog("getStoredDates: Refreshed. Found ${sorted.size()} date(s).")
    return sorted
}

Double parsePingOutput(String pingRaw) {
    if (!pingRaw) return 0.0
    java.util.regex.Matcher m = (pingRaw =~ PING_AVG_PATTERN)
    if (m.find()) {
        return m.group(1).toDouble().round(2)
    }
    java.util.regex.Matcher mSimple = (pingRaw =~ PING_MS_PATTERN)
    if (mSimple.find()) {
        return mSimple.group(1).toDouble().round(2)
    }
    return 0.0
}

Double parsePingLossOutput(String pingRaw) {
    if (!pingRaw) return 0.0
    java.util.regex.Matcher m = (pingRaw =~ PING_LOSS_PATTERN)
    if (m.find()) {
        return m.group(1).toDouble().round(1)
    }
    return 0.0
}

Double parsePingJitterOutput(String pingRaw) {
    if (!pingRaw) return 0.0
    java.util.regex.Matcher m = (pingRaw =~ PING_JITTER_PATTERN)
    if (m.find()) {
        return m.group(1).toDouble().round(2)
    }
    return 0.0
}

Double calculateStorageSizeMb() {
    long nowTime = now()
    Map cached = MEMORY_CACHE.get("storageSizeMb")
    if (cached != null && (nowTime - (cached.time as Long)) < 300000L) {
        return (cached.data as Double) ?: 0.0
    }

    try {
        List hubFileList = getHubFiles()
        if (hubFileList && hubFileList instanceof List) {
            long totalBytes = 0L
            hubFileList.each { f ->
                if (f && f.size != null) {
                    String sStr = f.size.toString().trim()
                    if (sStr.isNumber()) {
                        totalBytes += sStr.toLong()
                    }
                }
            }
            Double mb = ((totalBytes / (1024.0 * 1024.0)) as Double).round(2)
            state.lastStorageSizeMb = mb
            MEMORY_CACHE.put("storageSizeMb", [time: nowTime, data: mb])
            debugLog("calculateStorageSizeMb: Calculated ${mb} MB (${totalBytes} bytes) via getHubFiles().")
            return mb
        }
    } catch (Exception ignored) {}

    return (state.lastStorageSizeMb != null) ? (state.lastStorageSizeMb as Double) : 0.0
}

byte[] gzipCompressBytes(byte[] inputBytes) {
    if (!inputBytes || inputBytes.length == 0) return new byte[0]
    ByteArrayOutputStream baos = null
    java.util.zip.GZIPOutputStream gzos = null
    ByteArrayInputStream bais = null
    try {
        int initSize = Math.max((int)(inputBytes.length / 2) + 64, 128)
        baos = new ByteArrayOutputStream(initSize)
        gzos = new java.util.zip.GZIPOutputStream(baos)
        bais = new ByteArrayInputStream(inputBytes)
        byte[] buffer = new byte[4096]
        int len
        while ((len = bais.read(buffer)) > 0) {
            gzos.write(buffer, 0, len)
        }
        gzos.finish()
        gzos.flush()
        return baos.toByteArray()
    } finally {
        if (gzos != null) try { gzos.close() } catch (Exception ignored) {}
        if (bais != null) try { bais.close() } catch (Exception ignored) {}
        if (baos != null) try { baos.close() } catch (Exception ignored) {}
    }
}

byte[] gzipDecompressBytes(byte[] compressedBytes) {
    if (!compressedBytes || compressedBytes.length == 0) return new byte[0]
    ByteArrayInputStream bais = null
    java.util.zip.GZIPInputStream gzis = null
    ByteArrayOutputStream baos = null
    try {
        bais = new ByteArrayInputStream(compressedBytes)
        gzis = new java.util.zip.GZIPInputStream(bais)
        baos = new ByteArrayOutputStream(Math.max(compressedBytes.length * 3, 512))
        byte[] buffer = new byte[4096]
        int len
        while ((len = gzis.read(buffer)) > 0) {
            baos.write(buffer, 0, len)
        }
        return baos.toByteArray()
    } finally {
        if (gzis != null) try { gzis.close() } catch (Exception ignored) {}
        if (bais != null) try { bais.close() } catch (Exception ignored) {}
        if (baos != null) try { baos.close() } catch (Exception ignored) {}
    }
}

String formatWeeklyStorageConsumption() {
    def raw = state?.avgWeeklyStorageKb
    if (raw == null) return "--"
    try {
        double d = (raw as Number).doubleValue()
        if (Double.isNaN(d) || Double.isInfinite(d) || d < 0.0d) return "--"
        if (d == 0.0d) return "0 KB"
        if (d == Math.rint(d)) return "${String.format(java.util.Locale.US, '%,d', (long) d)} KB"
        return "${String.format(java.util.Locale.US, '%,.1f', d)} KB"
    } catch (Exception ignored) {
        return "--"
    }
}

Double recalculateWeeklyStorageKb() {
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    long nowTime = now()
    String todayStr = new Date(nowTime).format("yyyy-MM-dd", tz)

    List<String> last7Dates = new ArrayList<String>(7)
    Calendar cal = Calendar.getInstance(tz)
    cal.setTimeInMillis(nowTime)
    for (int i = 7; i >= 1; i--) {
        Calendar c = (Calendar) cal.clone()
        c.add(Calendar.DAY_OF_YEAR, -i)
        last7Dates.add(c.getTime().format("yyyy-MM-dd", tz))
    }
    String windowStartStr = last7Dates[0]

    Map<String, Long> gzBytesByDate = new LinkedHashMap<String, Long>()
    Map<String, Long> rawBytesByDate = new LinkedHashMap<String, Long>()
    String earliestCompletedDate = null
    long totalHubBytes = 0L

    try {
        List hubFileList = getHubFiles()
        if (hubFileList instanceof List) {
            hubFileList.each { f ->
                if (!f) return
                long sz = 0L
                if (f.size != null) {
                    String sStr = f.size.toString().trim()
                    if (sStr.isNumber()) {
                        sz = sStr.toLong()
                        totalHubBytes += sz
                    }
                }
                String fName = f.name?.toString()
                if (!fName) return
                java.util.regex.Matcher m = (fName =~ METRIC_FILE_PATTERN)
                if (!m.matches()) return
                String dateStr = m.group(1)
                if (!dateStr || dateStr >= todayStr) return

                if (earliestCompletedDate == null || dateStr < earliestCompletedDate) {
                    earliestCompletedDate = dateStr
                }
                if (fName.endsWith(".gz")) {
                    gzBytesByDate[dateStr] = sz
                } else {
                    rawBytesByDate[dateStr] = sz
                }
            }
            Double mb = ((totalHubBytes / (1024.0d * 1024.0d)) as Double).round(2)
            state.lastStorageSizeMb = mb
            MEMORY_CACHE.put("storageSizeMb", [time: nowTime, data: mb])
        }
    } catch (Exception e) {
        debugLog("recalculateWeeklyStorageKb error: ${e.message}")
    }

    state.weeklyStorageCalculatedOnce = true

    if (earliestCompletedDate == null) {
        state.avgWeeklyStorageKb = null
        debugLog("recalculateWeeklyStorageKb: No completed daily files (< ${todayStr}) available yet.")
        return null
    }

    String effectiveStartStr = (earliestCompletedDate > windowStartStr) ? earliestCompletedDate : windowStartStr
    int windowDayCount = 0
    long totalWindowBytes = 0L
    last7Dates.each { String dStr ->
        if (dStr >= effectiveStartStr) {
            windowDayCount++
            if (gzBytesByDate.containsKey(dStr)) {
                totalWindowBytes += (gzBytesByDate[dStr] ?: 0L)
            } else if (rawBytesByDate.containsKey(dStr)) {
                totalWindowBytes += (rawBytesByDate[dStr] ?: 0L)
            }
        }
    }

    if (windowDayCount <= 0) {
        state.avgWeeklyStorageKb = null
        return null
    }

    double avgDailyKb = (totalWindowBytes / (double) windowDayCount) / 1024.0d
    double avgWeeklyKb = avgDailyKb * 7.0d
    Double roundedWeeklyKb = (avgWeeklyKb > 0.0d && avgWeeklyKb < 0.1d) ? 0.1d : (avgWeeklyKb as Double).round(1)
    state.avgWeeklyStorageKb = roundedWeeklyKb
    debugLog("recalculateWeeklyStorageKb: ${totalWindowBytes}B across ${windowDayCount} day(s) -> avg ${avgDailyKb.round(2)} KB/day, ${roundedWeeklyKb} KB/week")
    return roundedWeeklyKb
}

void nightlyGzipCleanup() {
    if (isAppDisabled()) {
        debugLog("nightlyGzipCleanup skipped: App or collection is disabled.")
        return
    }
    try {
        flushWriteBuffer()
        TimeZone tz = location.timeZone ?: TimeZone.getDefault()
        long nowTime = now()
        String todayStr = new Date(nowTime).format("yyyy-MM-dd", tz)
        debugLog("nightlyGzipCleanup started. Today is: ${todayStr}")

        List<String> files = new ArrayList<String>(getActualHubFiles(true))
        files.each { String fName ->
            Boolean isTarget = fName.startsWith("rc_hub_metrics_") && fName.endsWith(".json") && !fName.endsWith(".json.gz")
            if (isTarget) {
                String dateStr = fName.replace("rc_hub_metrics_", "").replace(".json", "")
                if (dateStr.length() == 10 && dateStr < todayStr) {
                    String gzJsonName = "rc_hub_metrics_${dateStr}.json.gz"
                    byte[] rawBytes = null
                    try {
                        rawBytes = downloadHubFile(fName)
                    } catch (Exception dlEx) {
                        debugLog("nightlyGzipCleanup: Skipped missing or unreadable file ${fName}: ${dlEx.message}")
                    }
                    if (rawBytes != null && rawBytes.length > 0) {
                        byte[] payloadBytes = rawBytes
                        try {
                            String rawText = new String(rawBytes, "UTF-8")
                            List<Map> records = parseMetricRecordsFromText(rawText, false)
                            String columnarJson = buildColumnarDeltaJson(records)
                            if (columnarJson) {
                                payloadBytes = columnarJson.getBytes("UTF-8")
                            }
                        } catch (Exception ignored) {}
                        byte[] compressed = gzipCompressBytes(payloadBytes)
                        if (compressed && compressed.length > 0) {
                            Boolean uploaded = writeHubFileDirect(gzJsonName, compressed)
                            if (uploaded) {
                                deleteHubFileDirect(fName)
                                debugLog("Columnar GZIP compressed ${fName} (${rawBytes.length}B -> ${compressed.length}B)")
                            }
                        }
                    }
                }
            }
        }

        Integer days = Math.min(Math.max((settings?.retentionDays != null ? settings?.retentionDays : 365) as Integer, 1), 3650)
        long cutoffEpoch = nowTime - (days * 24L * 60L * 60L * 1000L)
        String cutoffDateStr = new Date(cutoffEpoch).format("yyyy-MM-dd", tz)

        List<String> storedDates = new ArrayList<String>(getStoredDates(true))
        storedDates.each { String d ->
            if (d < cutoffDateStr) {
                deleteHubFileDirect("rc_hub_metrics_${d}.json")
                deleteHubFileDirect("rc_hub_metrics_${d}.json.gz")
                debugLog("Retention policy purged data files for ${d}")
            }
        }
        state.knownDates = []
        getStoredDates(true)
        recalculateWeeklyStorageKb()
    } catch (Exception e) {
        log.error("[Hub Metric Graphing] nightlyGzipCleanup exception: ${e.message}")
    }
}

void clearAllDataFiles() {
    debugLog("UI Action: Clearing all stored metric files...")
    WRITE_BUFFER.clear()
    List<String> dates = getStoredDates(true)
    int deletedCount = 0
    dates.each { String d ->
        deleteHubFileDirect("rc_hub_metrics_${d}.json")
        deleteHubFileDirect("rc_hub_metrics_${d}.json.gz")
        deletedCount++
    }
    state.knownDates = []
    state.cachedHubFiles = []
    state.pendingAnnotations = []
    MEMORY_CACHE.clear()
    bumpDataRevision()
    state.lastStorageSizeMb = 0.0
    state.avgWeeklyStorageKb = null
    state.weeklyStorageCalculatedOnce = true
    debugLog("Storage reset complete: Purged files for ${deletedCount} date(s).")
    if (!isAppDisabled()) {
        takeMeasurement()
    }
}

def handleApiClear() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    clearAllDataFiles()
    return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: true, dataRevision: getDataRevision()]))
}

String readMetricFileTextForDate(String dateStr) {
    if (!dateStr || !(dateStr ==~ ISO_DATE_ONLY_PATTERN)) {
        return ""
    }
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
    Boolean isPastDay = (dateStr < todayStr)
    if (isPastDay) {
        Map cachedHist = MEMORY_CACHE.get("histDayText_${dateStr}")
        if (cachedHist?.data instanceof String && ((String) cachedHist.data).length() > 0) {
            cachedHist.time = now()
            return (String) cachedHist.data
        }
    }
    String rawName = "rc_hub_metrics_${dateStr}.json"
    String gzName = "rc_hub_metrics_${dateStr}.json.gz"
    String content = ""

    try {
        Map cachedDay = MEMORY_CACHE.get("activeDayFileBytes")
        if (cachedDay != null && cachedDay.fileName == rawName && cachedDay.bytes instanceof byte[]) {
            content = new String((byte[]) cachedDay.bytes, "UTF-8")
        } else {
            byte[] rawBytes = null
            try {
                rawBytes = downloadHubFile(rawName)
            } catch (Exception ignored) {}
            if (rawBytes != null && rawBytes.length > 0) {
                content = new String(rawBytes, "UTF-8")
            } else {
                byte[] gzBytes = null
                try {
                    gzBytes = downloadHubFile(gzName)
                } catch (Exception ignored) {}
                if (gzBytes != null && gzBytes.length > 0) {
                    byte[] decompressed = gzipDecompressBytes(gzBytes)
                    if (decompressed != null && decompressed.length > 0) {
                        content = new String(decompressed, "UTF-8")
                    }
                }
            }
        }
    } catch (Exception e) {
        debugLog("readMetricFileTextForDate error for ${dateStr}: ${e.message}")
    }

    if (isPastDay && content) {
        cacheHistoricalDayText(dateStr, content)
    }

    if (dateStr == todayStr) {
        List<String> buffered = getBufferedLinesForToday()
        if (buffered && !buffered.isEmpty()) {
            String bufText = buffered.join("")
            if (content && !content.endsWith("\n")) {
                content += "\n"
            }
            content = (content ?: "") + bufText
        }
    }
    return content ?: ""
}

Map getLiveMetricSnapshotMap() {
    return [
        success    : true,
        liveMetrics: fetchCurrentMetricValues()
    ]
}

def handleApiGetMetricFile() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    String dateStr = (params.date ?: "").toString().trim()
    if (!dateStr && params.name) {
        java.util.regex.Matcher m = (params.name.toString() =~ METRIC_FILE_PATTERN)
        if (m.matches()) dateStr = m.group(1)
    }
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
    Boolean isImmutablePast = Boolean.valueOf(dateStr && (dateStr ==~ ISO_DATE_ONLY_PATTERN) && dateStr < todayStr)
    String text = readMetricFileTextForDate(dateStr)
    Map<String, String> hdrs = (isImmutablePast && text)
        ? ["Cache-Control": "private, max-age=604800, immutable"]
        : ["Cache-Control": "no-store"]
    return render(contentType: "text/plain; charset=utf-8", headers: hdrs, data: text)
}

Map buildMetricFilesBatchPayload(def rawFrom, def rawTo, def rawDates) {
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
    List<String> targetDates = []
    String datesCsv = (rawDates ?: "").toString().trim()
    if (datesCsv) {
        datesCsv.split(",").each { String tok ->
            String d = tok.trim()
            if ((d ==~ ISO_DATE_ONLY_PATTERN) && !targetDates.contains(d)) {
                targetDates << d
            }
        }
    } else {
        String fromStr = (rawFrom ?: "").toString().trim()
        String toStr = (rawTo ?: "").toString().trim()
        List<String> stored = getStoredDates(false)
        stored.each { String d ->
            if ((!fromStr || d >= fromStr) && (!toStr || d <= toStr)) {
                targetDates << d
            }
        }
    }
    if (targetDates.size() > 90) {
        targetDates = targetDates.takeRight(90)
    }
    Map<String, String> filesMap = new LinkedHashMap<String, String>()
    targetDates.each { String d ->
        String txt = readMetricFileTextForDate(d)
        if (txt) {
            filesMap[d] = txt
        }
    }
    Boolean allImmutable = (!targetDates.isEmpty() && targetDates.every { String d -> d < todayStr })
    return [
        success  : true,
        rev      : getDataRevision(),
        immutable: allImmutable,
        files    : filesMap
    ]
}

def handleApiGetMetricFilesBatch() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    Map payload = buildMetricFilesBatchPayload(params.from, params.to, params.dates)
    Boolean isImm = (payload.immutable == true)
    Map<String, String> hdrs = isImm
        ? ["Cache-Control": "private, max-age=604800, immutable"]
        : ["Cache-Control": "no-store"]
    return render(contentType: "application/json; charset=utf-8", headers: hdrs, data: groovy.json.JsonOutput.toJson(payload))
}

def handleApiStaticAsset() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    String k = (params.k ?: "").toString().trim()
    Map<String, String> immHeaders = ["Cache-Control": "private, max-age=31536000, immutable"]
    if (k == "parent_css") {
        return render(contentType: "text/css; charset=utf-8", headers: immHeaders, data: getCombinedParentCssBlock())
    }
    if (k == "parent_js") {
        return render(contentType: "application/javascript; charset=utf-8", headers: immHeaders, data: getParentDashboardBundleJs())
    }
    if (k == "config_css") {
        return render(contentType: "text/css; charset=utf-8", headers: immHeaders, data: getConfigPageCssBlock())
    }
    if (k == "config_js") {
        return render(contentType: "application/javascript; charset=utf-8", headers: immHeaders, data: getConfigPageBundleJs())
    }
    return render(status: 404, text: "Not found")
}

def handleApiGetLiveMetrics() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson(getLiveMetricSnapshotMap()))
}

Number compactMetricNum(def rawVal, int decimals) {
    if (rawVal == null) return 0
    double d = 0.0d
    try {
        d = (rawVal as Double).round(decimals)
    } catch (Exception ignored) {
        return 0
    }
    if (d == 0.0d) return 0
    if (d == Math.rint(d)) return (long) d
    return d
}

Map buildSparseMetricRecord(Map obj, Boolean filterDisabled = false) {
    long epochVal = (obj.e != null ? obj.e : (obj.epoch ?: 0)) as Long
    Map rec = new LinkedHashMap()
    rec.e = epochVal

    if (!filterDisabled || settings?.trackUptime != false) {
        long uVal = (obj.u != null ? obj.u : (obj.uptime ?: 0)) as Long
        if (uVal > 0L) rec.u = uVal
    }
    if (!filterDisabled || settings?.trackFreeOs != false) {
        Number v = compactMetricNum(obj.fo != null ? obj.fo : obj.freeOs, 2)
        if (v != 0) rec.fo = v
    }
    if (!filterDisabled || settings?.trackCpuAvg != false) {
        Number v = compactMetricNum(obj.ca != null ? obj.ca : obj.cpuAvg, 2)
        if (v != 0) rec.ca = v
    }
    if (!filterDisabled || settings?.trackTotalJava != false) {
        Number v = compactMetricNum(obj.tj != null ? obj.tj : obj.totalJava, 2)
        if (v != 0) rec.tj = v
    }
    if (!filterDisabled || settings?.trackFreeJava != false) {
        Number v = compactMetricNum(obj.fj != null ? obj.fj : obj.freeJava, 2)
        if (v != 0) rec.fj = v
    }
    if (!filterDisabled || settings?.trackDirectJava != false) {
        Number v = compactMetricNum(obj.dj != null ? obj.dj : obj.directJava, 2)
        if (v != 0) rec.dj = v
    }
    if (!filterDisabled || settings?.trackDatabaseSize != false) {
        Number v = compactMetricNum(obj.db != null ? obj.db : obj.dbSize, 2)
        if (v != 0) rec.db = v
    }
    if (!filterDisabled || settings?.trackStorageSize != false) {
        Number v = compactMetricNum(obj.ls != null ? obj.ls : obj.storageSize, 2)
        if (v != 0) rec.ls = v
    }
    if (!filterDisabled || settings?.trackGatewayPing != false) {
        Number v = compactMetricNum(obj.gp != null ? obj.gp : obj.gatewayPing, 2)
        if (v != 0) rec.gp = v
    }
    if (!filterDisabled || settings?.trackPacketLoss != false) {
        Number v = compactMetricNum(obj.pl != null ? obj.pl : obj.packetLoss, 1)
        if (v != 0) rec.pl = v
    }
    if (!filterDisabled || settings?.trackPingJitter != false) {
        Number v = compactMetricNum(obj.pj != null ? obj.pj : obj.pingJitter, 2)
        if (v != 0) rec.pj = v
    }
    if (!filterDisabled || settings?.trackTemperature != false) {
        Number v = compactMetricNum(obj.tp != null ? obj.tp : obj.temp, 1)
        if (v != 0) rec.tp = v
    }
    String annStr = (obj.a ?: obj.annotation ?: "").toString().replaceAll(/[\r\n<>]/, "").take(160)
    if (annStr) {
        rec.a = annStr
    }
    return rec
}

List<Map> expandColumnarRecordMap(Map colObj, Boolean filterDisabled = false) {
    if (colObj == null || colObj.v != 2 || !(colObj.e instanceof List)) return []
    List eArr = (List) colObj.e
    int n = eArr.size()
    if (n == 0) return []
    Map annMap = (colObj.a instanceof Map) ? (Map) colObj.a : null
    Map<String, Long> curVals = [:]
    COLUMNAR_METRIC_SCALES.keySet().each { String k -> curVals[k] = 0L }
    long curE = 0L
    List<Map> out = new ArrayList<Map>(n)
    for (int i = 0; i < n; i++) {
        curE += ((eArr[i] ?: 0) as Long)
        Map row = new LinkedHashMap()
        row.e = curE
        COLUMNAR_METRIC_SCALES.each { String k, Integer scale ->
            List mArr = (colObj[k] instanceof List) ? (List) colObj[k] : null
            if (mArr != null && i < mArr.size()) {
                long nextVal = curVals[k] + ((mArr[i] ?: 0) as Long)
                curVals[k] = nextVal
                if (nextVal != 0L) {
                    if (scale == 1) {
                        row[k] = nextVal
                    } else {
                        double d = ((double) nextVal) / ((double) scale)
                        row[k] = (d == Math.rint(d)) ? (long) d : d
                    }
                }
            }
        }
        if (annMap != null) {
            def annVal = annMap[Integer.toString(i)]
            if (annVal) row.a = annVal.toString()
        }
        out.add(filterDisabled ? buildSparseMetricRecord(row, true) : row)
    }
    return out
}

List<Map> parseMetricRecordsFromText(String text, Boolean filterDisabled = false) {
    if (!text) return []
    String trimmed = text.trim()
    if (!trimmed) return []
    groovy.json.JsonSlurper slurper = new groovy.json.JsonSlurper()
    List<Map> records = new ArrayList<Map>()
    if (trimmed.startsWith("[")) {
        try {
            def parsedArr = slurper.parseText(trimmed)
            if (parsedArr instanceof List) {
                parsedArr.each { item ->
                    if (item instanceof Map && (item.e != null || item.epoch != null)) {
                        records.add(buildSparseMetricRecord((Map) item, filterDisabled))
                    }
                }
                return records
            }
        } catch (Exception ignored) {}
    }
    trimmed.readLines().each { String line ->
        String l = line.trim()
        if (l.endsWith(",")) l = l.substring(0, l.length() - 1).trim()
        if (l.startsWith("{") && l.endsWith("}")) {
            try {
                def obj = slurper.parseText(l)
                if (obj instanceof Map) {
                    Map m = (Map) obj
                    if (m.v == 2 && m.e instanceof List) {
                        records.addAll(expandColumnarRecordMap(m, filterDisabled))
                    } else if (m.e != null || m.epoch != null) {
                        records.add(buildSparseMetricRecord(m, filterDisabled))
                    }
                }
            } catch (Exception ignored) {}
        }
    }
    return records
}

String buildColumnarDeltaJson(List<Map> records) {
    if (!records || records.isEmpty()) return ""
    Map<Long, Map> byEpoch = new TreeMap<Long, Map>()
    records.each { Map r ->
        Long ep = (r?.e != null ? r.e : r?.epoch) as Long
        if (ep != null && ep > 0L) {
            byEpoch.put(ep, r)
        }
    }
    List<Map> sorted = new ArrayList<Map>(byEpoch.values())
    int n = sorted.size()
    if (n == 0) return ""

    List<Long> eDeltas = new ArrayList<Long>(n)
    long prevE = 0L
    for (int i = 0; i < n; i++) {
        long curE = sorted[i].e as Long
        eDeltas.add(i == 0 ? curE : (curE - prevE))
        prevE = curE
    }

    Map colObj = new LinkedHashMap()
    colObj.v = 2
    colObj.n = n
    colObj.e = eDeltas

    COLUMNAR_METRIC_SCALES.each { String k, Integer scale ->
        boolean hasNonZero = false
        long[] scaledVals = new long[n]
        for (int i = 0; i < n; i++) {
            def rawV = sorted[i][k]
            if (rawV != null) {
                long sv = Math.round((rawV as Double) * scale)
                scaledVals[i] = sv
                if (sv != 0L) hasNonZero = true
            }
        }
        if (hasNonZero) {
            List<Long> deltas = new ArrayList<Long>(n)
            long prevV = 0L
            for (int i = 0; i < n; i++) {
                long curV = scaledVals[i]
                deltas.add(i == 0 ? curV : (curV - prevV))
                prevV = curV
            }
            colObj[k] = deltas
        }
    }

    Map<String, String> annMap = new LinkedHashMap<String, String>()
    for (int i = 0; i < n; i++) {
        String ann = (sorted[i].a ?: "").toString()
        if (ann) {
            annMap.put(Integer.toString(i), ann)
        }
    }
    if (!annMap.isEmpty()) {
        colObj.a = annMap
    }

    return groovy.json.JsonOutput.toJson(colObj)
}

def handleApiUploadMetricFile() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    try {
        flushWriteBuffer()
        def reqData = request.JSON
        String fName = reqData?.name as String
        String fContent = reqData?.content as String

        if (!isMetricFilename(fName) || fContent == null || fContent.length() > 10485760) {
            log.warn("[Hub Metric Graphing] Rejected upload for invalid filename or oversized payload: ${fName}")
            return render(status: 400, contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: false, error: "Invalid metric file or size limit exceeded"]))
        }

        List<Map> records = parseMetricRecordsFromText(fContent, false)
        if (!records || records.isEmpty()) {
            return render(status: 400, contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: false, error: "No valid metric records in payload"]))
        }

        Boolean ok = false
        java.util.regex.Matcher m = (fName =~ METRIC_FILE_PATTERN)
        if (m.matches()) {
            String dateStr = m.group(1)
            TimeZone tz = location.timeZone ?: TimeZone.getDefault()
            String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
            String rawName = "rc_hub_metrics_${dateStr}.json"
            String gzName = "rc_hub_metrics_${dateStr}.json.gz"

            if (dateStr < todayStr) {
                String columnarJson = buildColumnarDeltaJson(records)
                byte[] rawBytes = columnarJson.getBytes("UTF-8")
                byte[] compressed = gzipCompressBytes(rawBytes)
                if (compressed && compressed.length > 0) {
                    ok = writeHubFileDirect(gzName, compressed)
                    if (ok) {
                        deleteHubFileDirect(rawName)
                    }
                } else {
                    ok = writeHubFileDirect(rawName, rawBytes)
                    if (ok) {
                        deleteHubFileDirect(gzName)
                    }
                }
            } else {
                Map<Long, Map> byEpoch = new TreeMap<Long, Map>()
                records.each { Map r ->
                    Long ep = r.e as Long
                    if (ep != null && ep > 0L) byEpoch.put(ep, r)
                }
                StringBuilder sb = new StringBuilder(byEpoch.size() * 96)
                byEpoch.values().each { Map r ->
                    sb.append(groovy.json.JsonOutput.toJson(r)).append("\n")
                }
                ok = writeHubFileDirect(rawName, sb.toString())
                if (ok) {
                    deleteHubFileDirect(gzName)
                }
            }
            if (state.knownDates == null) state.knownDates = []
            if (!state.knownDates.contains(dateStr)) {
                state.knownDates << dateStr
                state.knownDates.sort()
            }
            if (ok && dateStr < todayStr) {
                state.weeklyStorageCalculatedOnce = false
                bumpDataRevision()
            } else if (ok) {
                evictHistoricalDayCache(dateStr)
            }
            debugLog("handleApiUploadMetricFile: Imported ${records.size()} record(s) for ${dateStr} (success: ${ok})")
        }
        return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: ok, dataRevision: getDataRevision()]))
    } catch (Exception e) {
        log.error("handleApiUploadMetricFile exception: ${e.message}")
    }
    return render(status: 400, contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: false]))
}

Boolean saveMetricRecordsForDate(String dateStr, List<Map> records, String todayStr) {
    if (!dateStr || !records || records.isEmpty()) return false
    evictHistoricalDayCache(dateStr)
    String rawName = "rc_hub_metrics_${dateStr}.json"
    String gzName = "rc_hub_metrics_${dateStr}.json.gz"
    if (dateStr < todayStr) {
        String columnarJson = buildColumnarDeltaJson(records)
        if (!columnarJson) return false
        byte[] rawBytes = columnarJson.getBytes("UTF-8")
        byte[] compressed = gzipCompressBytes(rawBytes)
        if (compressed && compressed.length > 0) {
            Boolean ok = writeHubFileDirect(gzName, compressed)
            if (ok) deleteHubFileDirect(rawName)
            return ok
        } else {
            Boolean ok = writeHubFileDirect(rawName, rawBytes)
            if (ok) deleteHubFileDirect(gzName)
            return ok
        }
    } else {
        Map<Long, Map> byEpoch = new TreeMap<Long, Map>()
        records.each { Map r ->
            Long ep = r.e as Long
            if (ep != null && ep > 0L) byEpoch.put(ep, r)
        }
        StringBuilder sb = new StringBuilder(byEpoch.size() * 96)
        byEpoch.values().each { Map r ->
            sb.append(groovy.json.JsonOutput.toJson(r)).append("\n")
        }
        Boolean ok = writeHubFileDirect(rawName, sb.toString())
        if (ok) deleteHubFileDirect(gzName)
        return ok
    }
}

Long parseIsoTimestampToEpoch(String tsStr) {
    if (!tsStr) return null
    String s = tsStr.trim()
    if (!s) return null
    try {
        String norm = s
        if (norm ==~ /^\d{4}-\d{2}-\d{2}$/) {
            norm = "${norm}T00:00:00.000+0000"
        } else if (norm ==~ /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}([+-]\d{4}|Z)$/) {
            norm = norm.replaceFirst(/^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})([+-]\d{4}|Z)$/, '$1.000$2')
        }
        Date d = toDateTime(norm)
        if (d != null && d.time > 0L) return d.time
    } catch (Exception ignored) {}
    try {
        java.util.regex.Matcher m = (s =~ /^(\d{4})-(\d{2})-(\d{2})(?:[T\s](\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,3}))?(Z|[+-]\d{2}:?\d{2})?)?$/)
        if (m.matches()) {
            int y = m.group(1) as Integer
            int mo = m.group(2) as Integer
            int d = m.group(3) as Integer
            int hh = m.group(4) ? (m.group(4) as Integer) : 0
            int mm = m.group(5) ? (m.group(5) as Integer) : 0
            int ss = m.group(6) ? (m.group(6) as Integer) : 0
            int ms = m.group(7) ? (m.group(7).padRight(3, '0') as Integer) : 0
            int a = (int)((14 - mo) / 12)
            int yAdj = y + 4800 - a
            int mAdj = mo + 12 * a - 3
            long jdn = d + (int)((153 * mAdj + 2) / 5) + 365L * yAdj + (int)(yAdj / 4) - (int)(yAdj / 100) + (int)(yAdj / 400) - 32045L
            long daysSince1970 = jdn - 2440588L
            long ep = (daysSince1970 * 86400000L) + (hh * 3600000L) + (mm * 60000L) + (ss * 1000L) + ms
            String tzPart = m.group(8)
            if (tzPart && tzPart != "Z") {
                String cleanTz = tzPart.replace(":", "")
                int sign = cleanTz.startsWith("-") ? -1 : 1
                int tzH = cleanTz.substring(1, 3) as Integer
                int tzM = cleanTz.substring(3, 5) as Integer
                long tzOffsetMs = sign * ((tzH * 3600000L) + (tzM * 60000L))
                ep -= tzOffsetMs
            }
            return ep
        }
    } catch (Exception ignored) {}
    return null
}

void updateBackfillStatus(Map patch) {
    String k = (app?.id ?: 0).toString()
    Map prev = BACKFILL_STATUS.get(k) ?: [:]
    Map next = new LinkedHashMap(prev)
    if (patch != null) next.putAll(patch)
    next.updatedAt = now()
    BACKFILL_STATUS.put(k, next)
}

Map importHistoricalEventsRetroactively() {
    long tStart = now()
    updateBackfillStatus([
        running      : true,
        phase        : "starting",
        message      : "Preparing backfill...",
        current      : 0,
        total        : 0,
        importedCount: 0,
        daysUpdated  : 0
    ])
    try {
        flushWriteBuffer()
        List<String> storedDatesList = getStoredDates(true)
        if (!storedDatesList || storedDatesList.isEmpty()) {
            updateBackfillStatus([
                running      : false,
                phase        : "done",
                message      : "No metric files yet",
                importedCount: 0,
                daysUpdated  : 0
            ])
            return [
                importedCount      : 0,
                daysUpdated        : 0,
                noMetricFiles      : true,
                weeklyStorage      : formatWeeklyStorageConsumption(),
                clientPendingByDate: [:]
            ]
        }
        Set<String> storedDates = new HashSet<String>(storedDatesList)

        TimeZone tz = location.timeZone ?: TimeZone.getDefault()
        String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
        List<Map> candidateEvents = []
        List<String> attrNames = ["systemStart", "cloudBackup", "mode", "zigbeeOn", "zigbeeOff", "zigbeeStatus"]
        int totalSources = 1 + attrNames.size()

        // Determine earliest stored metric date (minus 2 days buffer) for querying location events
        Date queryStartDate = new Date(now() - (365L * 86400000L))
        try {
            String earliestDateStr = storedDatesList.sort()[0]
            Long earliestEpoch = parseIsoTimestampToEpoch(earliestDateStr)
            if (earliestEpoch != null && earliestEpoch > 0L) {
                queryStartDate = new Date(earliestEpoch - (2L * 86400000L))
            }
        } catch (Exception ignored) {}

        // 1. Local backups from /hub2/localBackups
        updateBackfillStatus([
            running      : true,
            phase        : "scanning",
            message      : "Scanning sources (1/${totalSources})...",
            current      : 1,
            total        : totalSources,
            importedCount: 0,
            daysUpdated  : 0
        ])
        try {
            String lbText = fetchEndpoint("/hub2/localBackups", 1000)
            if (lbText && lbText.trim().startsWith("[")) {
                def parsedLb = new groovy.json.JsonSlurper().parseText(lbText)
                if (parsedLb instanceof List) {
                    parsedLb.each { item ->
                        if (item instanceof Map) {
                            String tsStr = (item.createTimeOrig ?: "").toString().trim()
                            if (tsStr) {
                                Long ep = parseIsoTimestampToEpoch(tsStr)
                                if (ep != null && ep > 0L) {
                                    candidateEvents << [epoch: ep, label: "local backup", category: "local_backup"]
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            debugLog("importHistoricalEventsRetroactively localBackups error: ${e.message}")
        }

        // 2. Location event history via Hubitat's getLocationEventsSince()
        try {
            List sysStartEvents = []
            attrNames.eachWithIndex { String attrName, int idx ->
                updateBackfillStatus([
                    running      : true,
                    phase        : "scanning",
                    message      : "Scanning sources (${idx + 2}/${totalSources})...",
                    current      : idx + 2,
                    total        : totalSources,
                    importedCount: 0,
                    daysUpdated  : 0
                ])
                def attrEvents = null
                try {
                    attrEvents = getLocationEventsSince(attrName, queryStartDate, [max: 2000])
                } catch (Exception ignored) {
                    try { attrEvents = getLocationEventsSince(attrName, queryStartDate) } catch (Exception ignored2) {}
                }
                if (attrEvents) {
                    attrEvents.each { evt ->
                        long ep = (evt?.unixTime ?: evt?.date?.time ?: 0L) as Long
                        String eName = (evt?.name ?: attrName).toString().trim()
                        String eVal = (evt?.value ?: "").toString().trim()
                        if (ep <= 0L || !eName) return

                        if (eName == "systemStart") {
                            sysStartEvents << [epoch: ep, version: eVal]
                        } else if (eName == "cloudBackup") {
                            String valLower = eVal.toLowerCase()
                            boolean isFail = valLower.contains("fail") || valLower.contains("error") || valLower == "false"
                            candidateEvents << [epoch: ep, label: (isFail ? "cloud backup failed" : "cloud backup"), category: "cloud_backup"]
                        } else if (eName == "mode") {
                            String cleanMode = eVal.replaceAll(/[\r\n<>|;]/, "").take(40)
                            if (cleanMode) {
                                candidateEvents << [epoch: ep, label: "mode = ${cleanMode}", category: "mode"]
                            }
                        } else if (eName == "zigbeeOn" || eName == "zigbeeOff" || eName == "zigbeeStatus") {
                            String nameLower = eName.toLowerCase()
                            String valLower = eVal.toLowerCase()
                            if (nameLower == "zigbeeoff" || valLower == "off" || valLower == "disabled") {
                                candidateEvents << [epoch: ep, label: "zigbee = off", category: "zigbee"]
                            } else if (nameLower == "zigbeeon" || valLower == "on" || valLower == "enabled") {
                                candidateEvents << [epoch: ep, label: "zigbee = on", category: "zigbee"]
                            }
                        }
                    }
                }
            }

            if (!sysStartEvents.isEmpty()) {
                sysStartEvents.sort { a, b -> (a.epoch as Long) <=> (b.epoch as Long) }
                String prevVer = null
                sysStartEvents.each { Map se ->
                    String ver = (se.version ?: "").toString().trim()
                    String lbl = "reboot"
                    if (prevVer != null && ver && ver != prevVer && (ver ==~ /^\d+\.\d+\.\d+(?:\.\d+)?$/)) {
                        lbl = ver
                    }
                    if (ver) prevVer = ver
                    candidateEvents << [epoch: (se.epoch as Long), label: lbl, category: "systemStart"]
                }
            }
        } catch (Exception e) {
            debugLog("importHistoricalEventsRetroactively getLocationEventsSince error: ${e.message}")
        }

        Map<String, List<Map>> eventsByDate = new TreeMap<String, List<Map>>()
        candidateEvents.each { Map ev ->
            String dStr = new Date(ev.epoch as Long).format("yyyy-MM-dd", tz)
            if (storedDates.contains(dStr)) {
                if (eventsByDate[dStr] == null) {
                    eventsByDate[dStr] = []
                }
                eventsByDate[dStr] << ev
            }
        }

        if (eventsByDate.isEmpty()) {
            updateBackfillStatus([
                running      : false,
                phase        : "done",
                message      : "✓ Up to date (0 events added)",
                importedCount: 0,
                daysUpdated  : 0
            ])
            return [
                importedCount      : 0,
                daysUpdated        : 0,
                noMetricFiles      : false,
                weeklyStorage      : formatWeeklyStorageConsumption(),
                clientPendingByDate: [:]
            ]
        }

        int importedCount = 0
        int daysUpdated = 0
        int totalDays = eventsByDate.size()
        int dayIdx = 0
        Map<String, List<Map>> clientPendingByDate = [:]
        Pattern fwVerPattern = ~/^\d+\.\d+\.\d+(?:\.\d+)?$/

        eventsByDate.each { String dateStr, List<Map> dayEvents ->
            dayIdx++
            updateBackfillStatus([
                running      : true,
                phase        : "saving",
                message      : "Merging day ${dayIdx}/${totalDays} (${importedCount} added)...",
                current      : dayIdx,
                total        : totalDays,
                importedCount: importedCount,
                daysUpdated  : daysUpdated
            ])

            dayEvents.sort { a, b -> (a.epoch as Long) <=> (b.epoch as Long) }
            String rawText = readMetricFileTextForDate(dateStr)
            if (!rawText) {
                clientPendingByDate[dateStr] = dayEvents
                return
            }
            List<Map> records = parseMetricRecordsFromText(rawText, false)
            if (!records || records.isEmpty()) {
                clientPendingByDate[dateStr] = dayEvents
                return
            }

            records.sort { a, b -> ((a.e ?: 0L) as Long) <=> ((b.e ?: 0L) as Long) }

            boolean fileModified = false
            dayEvents.each { Map ev ->
                long evEpoch = ev.epoch as Long
                String evLabel = ev.label as String
                String evCat = ev.category as String

                Map closestRec = null
                long minDiff = Long.MAX_VALUE
                for (int i = 0; i < records.size(); i++) {
                    Map r = records[i]
                    long rEpoch = (r.e ?: 0L) as Long
                    if (rEpoch <= 0L) continue
                    long diff = Math.abs(rEpoch - evEpoch)
                    if (diff < minDiff) {
                        minDiff = diff
                        closestRec = r
                    }
                }

                // Require closest data point within 15 minutes (900,000 ms) so events outside recorded periods are ignored
                if (closestRec == null || minDiff > 900000L) return
                long closestEpoch = (closestRec.e ?: 0L) as Long

                // Check if an equivalent annotation already exists within +-10 minutes (600,000 ms)
                boolean alreadyExists = false
                for (int i = 0; i < records.size(); i++) {
                    Map r = records[i]
                    long rEpoch = (r.e ?: 0L) as Long
                    if (Math.abs(rEpoch - evEpoch) <= 600000L || rEpoch == closestEpoch) {
                        String existingA = (r.a ?: "").toString().trim()
                        if (existingA) {
                            String[] tokens = existingA.split(";")
                            for (int t = 0; t < tokens.length; t++) {
                                String tok = tokens[t].trim()
                                if (!tok) continue
                                if (evCat == "systemStart") {
                                    if (tok.equalsIgnoreCase("reboot") || (tok ==~ fwVerPattern)) {
                                        alreadyExists = true
                                        break
                                    }
                                } else if (tok.equalsIgnoreCase(evLabel)) {
                                    alreadyExists = true
                                    break
                                }
                            }
                        }
                    }
                    if (alreadyExists) break
                }

                if (!alreadyExists) {
                    String curA = (closestRec.a ?: "").toString().trim()
                    String nextA = curA ? "${curA}; ${evLabel}" : evLabel
                    closestRec.a = nextA.replaceAll(/[\r\n<>]/, "").take(160)
                    fileModified = true
                    importedCount++
                }
            }

            if (fileModified) {
                updateBackfillStatus([
                    running      : true,
                    phase        : "saving",
                    message      : "Saving day ${dayIdx}/${totalDays} (${importedCount} added)...",
                    current      : dayIdx,
                    total        : totalDays,
                    importedCount: importedCount,
                    daysUpdated  : daysUpdated
                ])
                Boolean saved = saveMetricRecordsForDate(dateStr, records, todayStr)
                if (saved) {
                    daysUpdated++
                }
            }
        }

        if (daysUpdated > 0) {
            bumpDataRevision()
            recalculateWeeklyStorageKb()
        }
        String doneMsg = (importedCount > 0)
            ? "✓ Backfilled ${importedCount} ${importedCount == 1 ? 'event' : 'events'} (${daysUpdated} ${daysUpdated == 1 ? 'day' : 'days'})"
            : "✓ Up to date (0 events added)"
        updateBackfillStatus([
            running      : false,
            phase        : "done",
            message      : doneMsg,
            importedCount: importedCount,
            daysUpdated  : daysUpdated
        ])
        debugLog("importHistoricalEventsRetroactively: Scanned ${candidateEvents.size()} candidate event(s), backfilled ${importedCount} annotation(s) across ${daysUpdated} day(s) in ${now() - tStart}ms.")
        return [
            importedCount      : importedCount,
            daysUpdated        : daysUpdated,
            noMetricFiles      : false,
            dataRevision       : getDataRevision(),
            weeklyStorage      : formatWeeklyStorageConsumption(),
            clientPendingByDate: clientPendingByDate
        ]
    } finally {
        String k = (app?.id ?: 0).toString()
        Map cur = BACKFILL_STATUS.get(k)
        if (cur?.running == true) {
            updateBackfillStatus([running: false])
        }
    }
}

def handleApiImportHistoricalEvents() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        log.warn("[Hub Metric Graphing] Rejected unauthorized request to /api/importHistoricalEvents.")
        return render(status: 401, contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: false, error: "Unauthorized (invalid access token)."]))
    }
    try {
        Map res = importHistoricalEventsRetroactively()
        return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson([
            success            : true,
            importedCount      : (res.importedCount ?: 0),
            daysUpdated        : (res.daysUpdated ?: 0),
            noMetricFiles      : (res.noMetricFiles == true),
            dataRevision       : (res.dataRevision ?: getDataRevision()),
            weeklyStorage      : (res.weeklyStorage ?: "--"),
            clientPendingByDate: (res.clientPendingByDate ?: [:])
        ]))
    } catch (Exception e) {
        String errMsg = "${e.class?.simpleName ?: 'Exception'}: ${e.message ?: e.toString()}"
        log.error("[Hub Metric Graphing] handleApiImportHistoricalEvents error: ${errMsg}")
        return render(status: 500, contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: false, error: "Failed to backfill historical events. Check Hubitat Logs for details."]))
    }
}

def handleApiImportHistoricalEventsStatus() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        log.warn("[Hub Metric Graphing] Rejected unauthorized request to /api/importHistoricalEventsStatus.")
        return render(status: 401, contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: false, error: "Unauthorized"]))
    }
    Map st = BACKFILL_STATUS.get((app?.id ?: 0).toString()) ?: [running: false, phase: "idle", message: "", importedCount: 0, daysUpdated: 0]
    Map resp = new LinkedHashMap(st)
    resp.success = true
    return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson(resp))
}

def handleApiListViews() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson([
        success: true,
        savedViews: reconcileChildViewsSummary()
    ]))
}

def handleApiSaveView() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    try {
        if (state.nextViewId == null) state.nextViewId = 1
        int viewNum = (state.nextViewId as Integer)
        state.nextViewId = viewNum + 1

        def childApp = addChildApp("rcHubMetricGraph", "Hub Metric Graphing View", "Graph View #${viewNum}", [:])
        Map viewConfig = childApp.saveViewConfigFromParent(request.JSON, viewNum)
        updateCachedChildViewEntry(childApp.id as Long, viewConfig)

        debugLog("Created Child Sub-App '${viewConfig.label}' with Hubitat App ID #${childApp.id}")
        return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson([
            success: true,
            id: childApp.id,
            savedViews: getChildViewsSummaryMap(false)
        ]))
    } catch (Exception e) {
        log.error("[Hub Metric Graphing] handleApiSaveView exception: ${e.message}")
        return render(status: 400, contentType: "application/json", data: groovy.json.JsonOutput.toJson([
            success: false,
            error: "Failed to create Graph View. Please verify 'Hub Metric Graphing View' is installed and OAuth-enabled in Apps Code."
        ]))
    }
}

def handleApiDeleteView() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    try {
        def reqData = request.JSON
        String viewIdStr = (reqData?.id ?: params.id ?: "").toString().trim()
        if (viewIdStr && viewIdStr.isNumber()) {
            Long childAppId = viewIdStr.toLong()
            def existingChild = getChildApps()?.find { it.id == childAppId }
            if (existingChild) {
                deleteChildApp(childAppId)
                removeCachedChildViewEntry(childAppId)
                debugLog("Deleted Child Sub-App ID #${childAppId}")
            }
        }
        return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson([
            success: true,
            savedViews: getChildViewsSummaryMap(false)
        ]))
    } catch (Exception e) {
        log.error("[Hub Metric Graphing] handleApiDeleteView exception: ${e.message}")
        return render(status: 400, contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: false]))
    }
}

Map fetchCurrentMetricValues() {
    Map metrics = [
        freeOs: 0.0, cpuAvg: 0.0, totalJava: 0.0, freeJava: 0.0,
        directJava: 0.0, dbSize: 0.0, storageSize: 0.0,
        gatewayPing: 0.0, packetLoss: 0.0, pingJitter: 0.0,
        uptime: 0, temp: 0.0, annotation: "", epoch: 0L, lastRead: "--"
    ]

    Map cachedLatest = MEMORY_CACHE.get("latestMetrics")
    if (cachedLatest?.data instanceof Map) {
        metrics.putAll((Map) cachedLatest.data)
    } else if (state.latestMetrics instanceof Map) {
        metrics.putAll((Map) state.latestMetrics)
        MEMORY_CACHE.put("latestMetrics", [time: now(), data: new LinkedHashMap(state.latestMetrics as Map)])
    }

    try {
        metrics.uptime = (location.hub?.uptime != null) ? location.hub.uptime : (metrics.uptime ?: 0)
    } catch (Exception ignored) {}

    Map pingCache = MEMORY_CACHE.get("gatewayPingAvg")
    if (pingCache != null && (now() - (pingCache.time as Long)) < 120000L) {
        metrics.gatewayPing = (pingCache.data as Double) ?: 0.0
    }
    Map lossCache = MEMORY_CACHE.get("gatewayPacketLoss")
    if (lossCache != null && (now() - (lossCache.time as Long)) < 120000L) {
        metrics.packetLoss = (lossCache.data as Double) ?: 0.0
    }
    Map jitterCache = MEMORY_CACHE.get("gatewayPingJitter")
    if (jitterCache != null && (now() - (jitterCache.time as Long)) < 120000L) {
        metrics.pingJitter = (jitterCache.data as Double) ?: 0.0
    }
    Map storageCache = MEMORY_CACHE.get("storageSizeMb")
    if (storageCache != null && storageCache.data != null) {
        metrics.storageSize = (storageCache.data as Double) ?: 0.0
    } else if (state.lastStorageSizeMb != null) {
        metrics.storageSize = (state.lastStorageSizeMb as Double) ?: 0.0
    }

    return metrics
}

void takeMeasurement() {
    if (isAppDisabled()) return

    long nowTime = now()
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    Date nowDate = new Date(nowTime)
    String dateKey = nowDate.format("yyyy-MM-dd", tz)
    String timestamp = nowDate.format("MM/dd HH:mm", tz)

    Map lastMetaCheck = MEMORY_CACHE.get("lastMetaAnnotationCheck")
    Boolean needMetaCheck = (lastMetaCheck == null || (nowTime - ((lastMetaCheck.time ?: 0L) as Long)) >= 290000L)
    if (needMetaCheck) {
        MEMORY_CACHE.put("lastMetaAnnotationCheck", [time: nowTime, data: true])
    }

    Boolean needMemory = (settings?.trackFreeOs != false || settings?.trackCpuAvg != false || settings?.trackTotalJava != false || settings?.trackFreeJava != false || settings?.trackDirectJava != false)
    Boolean needDb = (settings?.trackDatabaseSize != false)
    Boolean needTemp = (settings?.trackTemperature != false)
    Boolean needPing = (settings?.trackGatewayPing != false || settings?.trackPacketLoss != false || settings?.trackPingJitter != false)
    Boolean needNetConfig = needMetaCheck
    Boolean needHubData = needMetaCheck
    Boolean needLocalBackups = needMetaCheck

    int expectedCount = (needMemory ? 1 : 0) + (needDb ? 1 : 0) + (needTemp ? 1 : 0) + (needPing ? 1 : 0) + (needNetConfig ? 1 : 0) + (needHubData ? 1 : 0) + (needLocalBackups ? 1 : 0)

    Map context = [
        nowTime: nowTime,
        dateKey: dateKey,
        timestamp: timestamp,
        memoryText: null,
        dbText: null,
        tempText: null,
        pingText: null,
        networkConfigText: null,
        hubDataText: null,
        localBackupsText: null,
        needMemory: needMemory,
        needDb: needDb,
        needTemp: needTemp,
        needMetaCheck: needMetaCheck,
        completed: 0,
        expected: expectedCount
    ]

    if (expectedCount == 0) {
        persistMeasurementRecord(context)
        return
    }

    try {
        if (needMemory) asynchttpGet("handleAsyncMemoryResponse", [uri: "http://127.0.0.1:8080/hub/advanced/freeOSMemoryLast", timeout: 4], context)
        if (needDb) asynchttpGet("handleAsyncDbResponse", [uri: "http://127.0.0.1:8080/hub/advanced/databaseSize", timeout: 4], context)
        if (needTemp) asynchttpGet("handleAsyncTempResponse", [uri: "http://127.0.0.1:8080/hub/advanced/internalTempCelsius", timeout: 4], context)
        if (needPing) asynchttpGet("handleAsyncPingResponse", [uri: "http://127.0.0.1:8080/hub/networkTest/ping/gateway", timeout: 5], context)
        if (needNetConfig) asynchttpGet("handleAsyncNetworkConfigResponse", [uri: "http://127.0.0.1:8080/hub2/networkConfiguration", timeout: 4, textParser: true], context)
        if (needHubData) asynchttpGet("handleAsyncHubDataResponse", [uri: "http://127.0.0.1:8080/hub2/hubData", timeout: 4, textParser: true], context)
        if (needLocalBackups) asynchttpGet("handleAsyncLocalBackupsResponse", [uri: "http://127.0.0.1:8080/hub2/localBackups", timeout: 4, textParser: true], context)
    } catch (Exception e) {
        debugLog("takeMeasurement: Async dispatch error: ${e.message}")
        finalizeMeasurementSync(context)
    }
}

void handleAsyncMemoryResponse(response, Map context) {
    if (response && response.status == 200 && response.data) {
        context.memoryText = response.data.toString().trim()
    } else {
        debugLog("Async memory endpoint returned status ${response?.status}")
    }
    checkAsyncCompletion(context)
}

void handleAsyncDbResponse(response, Map context) {
    if (response && response.status == 200 && response.data) {
        context.dbText = response.data.toString().trim()
    } else {
        debugLog("Async dbSize endpoint returned status ${response?.status}")
    }
    checkAsyncCompletion(context)
}

void handleAsyncTempResponse(response, Map context) {
    if (response && response.status == 200 && response.data) {
        context.tempText = response.data.toString().trim()
    } else {
        debugLog("Async internalTempCelsius endpoint returned status ${response?.status}")
    }
    checkAsyncCompletion(context)
}

void handleAsyncPingResponse(response, Map context) {
    if (response && response.status == 200 && response.data) {
        context.pingText = response.data.toString().trim()
    } else {
        debugLog("Async gateway ping endpoint returned status ${response?.status}")
    }
    checkAsyncCompletion(context)
}

void handleAsyncNetworkConfigResponse(response, Map context) {
    if (response && response.status == 200 && response.data) {
        context.networkConfigText = response.data.toString().trim()
    } else {
        debugLog("Async networkConfiguration endpoint returned status ${response?.status}")
    }
    checkAsyncCompletion(context)
}

void handleAsyncHubDataResponse(response, Map context) {
    if (response && response.status == 200 && response.data) {
        context.hubDataText = response.data.toString().trim()
    } else {
        debugLog("Async hubData endpoint returned status ${response?.status}")
    }
    checkAsyncCompletion(context)
}

void handleAsyncLocalBackupsResponse(response, Map context) {
    if (response && response.status == 200 && response.data) {
        context.localBackupsText = response.data.toString().trim()
    } else {
        debugLog("Async localBackups endpoint returned status ${response?.status}")
    }
    checkAsyncCompletion(context)
}

synchronized void checkAsyncCompletion(Map context) {
    context.completed = (context.completed ?: 0) + 1
    if (context.completed >= (context.expected ?: 0)) {
        persistMeasurementRecord(context)
    }
}

void finalizeMeasurementSync(Map context) {
    debugLog("Finalizing measurements synchronously...")
    if (context.needMemory != false) context.memoryText = fetchEndpoint("/hub/advanced/freeOSMemoryLast", 3000)
    if (context.needDb != false) context.dbText = fetchEndpoint("/hub/advanced/databaseSize", 3000)
    if (context.needTemp != false) context.tempText = fetchEndpoint("/hub/advanced/internalTempCelsius", 3000)
    if (context.needMetaCheck != false) {
        context.networkConfigText = fetchEndpoint("/hub2/networkConfiguration", 5000)
        context.hubDataText = fetchEndpoint("/hub2/hubData", 5000)
        context.localBackupsText = fetchEndpoint("/hub2/localBackups", 5000)
    }
    persistMeasurementRecord(context)
}

void persistMeasurementRecord(Map context) {
    try {
        long nowTime = context.nowTime as Long
        String timestamp = context.timestamp as String
        String dateKey = context.dateKey as String

        if (context.networkConfigText) {
            evaluateNetworkConfigAnnotations(context.networkConfigText as String, nowTime, timestamp)
        }
        if (context.hubDataText) {
            evaluateHubDataAnnotations(context.hubDataText as String, nowTime, timestamp)
        }
        if (context.localBackupsText) {
            evaluateLocalBackupsAnnotations(context.localBackupsText as String, nowTime, timestamp)
        }

        Map compactEntry = [
            e: nowTime, t: timestamp, u: 0, fo: 0.0, ca: 0.0, tj: 0.0,
            fj: 0.0, dj: 0.0, db: 0.0, ls: 0.0, gp: 0.0, pl: 0.0, pj: 0.0, tp: 0.0, a: ""
        ]

        try {
            if (settings?.trackUptime != false) {
                compactEntry.u = (location.hub?.uptime != null) ? location.hub.uptime : 0
            }
        } catch (Exception ignored) {
            compactEntry.u = 0
        }

        if (context.memoryText) {
            List<String> lines = (context.memoryText as String).readLines()
            if (lines.size() > 1) {
                List<String> cols = lines[1].tokenize(',')
                if (settings?.trackFreeOs != false) compactEntry.fo = (cols.size() > 1 && cols[1]?.isNumber()) ? (cols[1].toDouble() / 1024.0).round(2) : 0.0
                if (settings?.trackCpuAvg != false) compactEntry.ca = (cols.size() > 2 && cols[2]?.isNumber()) ? cols[2].toDouble().round(2) : 0.0
                if (settings?.trackTotalJava != false) compactEntry.tj = (cols.size() > 3 && cols[3]?.isNumber()) ? (cols[3].toDouble() / 1024.0).round(2) : 0.0
                if (settings?.trackFreeJava != false) compactEntry.fj = (cols.size() > 4 && cols[4]?.isNumber()) ? (cols[4].toDouble() / 1024.0).round(2) : 0.0
                if (settings?.trackDirectJava != false) compactEntry.dj = (cols.size() > 5 && cols[5]?.isNumber()) ? (cols[5].toDouble() / 1024.0).round(2) : 0.0
            }
        }

        if (settings?.trackDatabaseSize != false && context.dbText && (context.dbText as String).isNumber()) {
            compactEntry.db = (context.dbText as String).toDouble().round(2)
        }

        if (settings?.trackTemperature != false && context.tempText && (context.tempText as String).isNumber()) {
            compactEntry.tp = (context.tempText as String).toDouble().round(1)
        }

        String pingRawStr = context.pingText as String
        if (settings?.trackGatewayPing != false) {
            Double ping = parsePingOutput(pingRawStr)
            compactEntry.gp = ping
            MEMORY_CACHE.put("gatewayPingAvg", [time: nowTime, data: ping])
        }
        if (settings?.trackPacketLoss != false) {
            Double loss = parsePingLossOutput(pingRawStr)
            compactEntry.pl = loss
            MEMORY_CACHE.put("gatewayPacketLoss", [time: nowTime, data: loss])
        }
        if (settings?.trackPingJitter != false) {
            Double jitter = parsePingJitterOutput(pingRawStr)
            compactEntry.pj = jitter
            MEMORY_CACHE.put("gatewayPingJitter", [time: nowTime, data: jitter])
        }

        if (settings?.trackStorageSize != false) {
            compactEntry.ls = calculateStorageSizeMb()
        }

        Boolean hasAnnotation = false
        if (state.pendingAnnotations && !state.pendingAnnotations.isEmpty()) {
            compactEntry.a = state.pendingAnnotations.collect { it.label }.join("; ")
            state.pendingAnnotations = []
            hasAnnotation = true
        }

        Map latestMap = [
            freeOs     : compactEntry.fo,
            cpuAvg     : compactEntry.ca,
            totalJava  : compactEntry.tj,
            freeJava   : compactEntry.fj,
            directJava : compactEntry.dj,
            dbSize     : compactEntry.db,
            storageSize: compactEntry.ls,
            gatewayPing: compactEntry.gp,
            packetLoss : compactEntry.pl,
            pingJitter : compactEntry.pj,
            uptime     : compactEntry.u,
            temp       : compactEntry.tp,
            annotation : compactEntry.a ?: "",
            epoch      : nowTime,
            lastRead   : timestamp
        ]
        MEMORY_CACHE.put("latestMetrics", [
            time: nowTime,
            data: latestMap
        ])

        String fileName = "rc_hub_metrics_${dateKey}.json"
        Map sparseEntry = buildSparseMetricRecord(compactEntry, true)
        String entryJsonLine = groovy.json.JsonOutput.toJson(sparseEntry) + "\n"

        Boolean isNewDay = (state.knownDates == null || !state.knownDates.contains(dateKey))
        Boolean flushed = bufferOrFlushMetricLine(fileName, entryJsonLine, (hasAnnotation || isNewDay))
        if (flushed) {
            state.latestMetrics = latestMap
        }

        if (state.knownDates == null) state.knownDates = []
        if (!state.knownDates.contains(dateKey)) {
            state.knownDates << dateKey
            state.knownDates.sort()
        }

        int bufCount = WRITE_BUFFER.get(fileName)?.size() ?: 0
        debugLog("persistMeasurementRecord: Sampled ${timestamp} -> ${flushed ? 'flushed to ' + fileName : 'buffered in RAM (' + bufCount + '/5)'}")
    } catch (Exception e) {
        log.error("[Hub Metric Graphing] persistMeasurementRecord exception: ${e.message}")
    }
}

String getSharedUi2HeadLinks() {
    return """<meta name="referrer" content="same-origin"><link rel="stylesheet" href="/ui2/css/vue-hub2.min.css">"""
}

String getSharedJsPrelude() {
    String tzId = ((location.timeZone ?: TimeZone.getDefault()).ID ?: "UTC").toString().replace("'", "")
    return """window._rcHubTimeZone = '${tzId}';
function escapeHtml(str) { if (!str) return ''; return String(str).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;').replace(/'/g, '&#039;'); }
window.initHubitatPrimeSwitches = function(rootEl) {
var root = rootEl || document;
root.querySelectorAll('label.mdl-switch').forEach(function(swLabel) {
if (swLabel.closest && swLabel.closest('#rcModernMetricSelector')) return;
var cb = swLabel.querySelector('input[type="checkbox"]'); if (!cb) return;
var txtEl = swLabel.querySelector('.mdl-switch__label'), labelHtml = txtEl ? txtEl.innerHTML : '';
var rowWrap = document.createElement('div'); rowWrap.className = 'flex align-items-center py-1';
var pvSwitch = document.createElement('div'), isChecked = Boolean(cb.checked);
pvSwitch.className = 'p-inputswitch p-component p-inputswitch-fixed-width mr-3' + (isChecked ? ' p-highlight' : '');
pvSwitch.setAttribute('data-pc-name', 'inputswitch'); pvSwitch.setAttribute('data-pc-section', 'root');
pvSwitch.setAttribute('data-p-highlight', isChecked ? 'true' : 'false'); pvSwitch.setAttribute('data-p-disabled', cb.disabled ? 'true' : 'false');
pvSwitch.style.position = 'relative';
cb.classList.remove('mdl-switch__input'); cb.classList.add('p-inputswitch-input');
cb.setAttribute('role', 'switch'); cb.setAttribute('aria-checked', isChecked ? 'true' : 'false'); cb.setAttribute('data-pc-section', 'input');
var slider = document.createElement('span'); slider.className = 'p-inputswitch-slider'; slider.setAttribute('data-pc-section', 'slider');
swLabel.parentNode.insertBefore(rowWrap, swLabel); pvSwitch.appendChild(cb); pvSwitch.appendChild(slider); rowWrap.appendChild(pvSwitch);
if (labelHtml) {
var newLbl = document.createElement('label'); if (cb.id) newLbl.setAttribute('for', cb.id);
newLbl.className = 'ml-1 cursor-pointer pl-2 rc-pv-switch-label'; newLbl.innerHTML = labelHtml; rowWrap.appendChild(newLbl);
}
swLabel.remove();
});
root.querySelectorAll('.p-inputswitch').forEach(function(pvSwitch) {
if (pvSwitch._pvSwitchBound || (pvSwitch.closest && pvSwitch.closest('#rcModernMetricSelector'))) return;
pvSwitch._pvSwitchBound = true;
var cb = pvSwitch.querySelector('input[type="checkbox"]'); if (!cb) return;
function syncSwitchState() {
var checked = Boolean(cb.checked);
pvSwitch.classList.toggle('p-highlight', checked); pvSwitch.setAttribute('data-p-highlight', checked ? 'true' : 'false'); cb.setAttribute('aria-checked', checked ? 'true' : 'false');
}
cb.addEventListener('change', syncSwitchState); syncSwitchState();
});
};
window.initHubitatPrimeDropdowns = function(rootEl) {
var root = rootEl || document;
if (!window._pvDropdownOutsideBound) {
window._pvDropdownOutsideBound = true;
document.addEventListener('click', function(e) {
document.querySelectorAll('.p-dropdown.p-overlay-open').forEach(function(dd) {
if (!dd.contains(e.target) && (!dd._pvPanel || !dd._pvPanel.contains(e.target))) { if (dd._pvClose) dd._pvClose(); }
});
});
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
var isCompact = Boolean(sel.closest('.rc-export-date-range'));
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
sel._pvDropdown = dd; dd._pvPanel = panel;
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
var rect = dd.getBoundingClientRect(); panel.style.minWidth = rect.width + 'px';
var spaceBelow = window.innerHeight - rect.bottom - 12, spaceAbove = rect.top - 12;
panel.style.left = rect.left + 'px';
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
bodyParams.set('formAction', 'update');
if (!bodyParams.get('_action_update')) bodyParams.set('_action_update', 'Done');
fetch('/installedapp/update/json', {
method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8', 'X-Requested-With': 'XMLHttpRequest' }, body: bodyParams.toString()
}).then(function(resp) { if (resp && resp.ok) { try { localStorage.setItem(storageFlag, 'true'); sessionStorage.setItem(storageFlag, 'true'); } catch (eS) {} } }).catch(function() {});
} catch (eCommit) {}
}, 150);
};"""
}

String getSharedCssBlock() {
    return getCachedStaticString("sharedCssBlock") {
        """
        :root, [data-theme="light"], [data-hubitat-theme="light"] { --bg-primary: var(--surface-card, #ffffff); --text-primary: var(--text-color, #212529); --text-secondary: var(--text-color-secondary, #6c757d); --border-color: var(--surface-border, #dee2e6); }
        [data-theme="dark"], [data-hubitat-theme="dark"] { --bg-primary: var(--surface-card, #1e1e24); --text-primary: var(--text-color, #dedede); --text-secondary: var(--text-color-secondary, #9ca3af); --border-color: var(--surface-border, #383842); }
        .mdl-card { min-height: unset !important; height: auto !important; background: transparent !important; border: none !important; box-shadow: none !important; padding: 0 !important; margin: 0 !important; width: 100% !important; max-width: 100% !important; overflow: visible !important; }
        .mdl-card__supporting-text, .mdl-grid:not(.rc-config-section-card) { padding: 0 !important; margin: 0 !important; width: 100% !important; max-width: 100% !important; box-sizing: border-box !important; overflow: visible !important; }
        .page-content, .content, .mdl-layout__content { padding-top: 0 !important; margin-top: 0 !important; }
        .mdl-cell, [class*="mdl-cell--"] { padding-left: 0 !important; padding-right: 0 !important; margin: 0 !important; width: 100% !important; max-width: 100% !important; box-sizing: border-box !important; overflow: visible !important; }
        div[style*="pre-wrap"] { white-space: normal !important; }
        .native-config-hidden { display: none !important; visibility: hidden !important; height: 0 !important; margin: 0 !important; padding: 0 !important; }
        a.p-button, a.p-button:hover, a.p-button:visited, .mdl-card a.p-button, .mdl-card a.p-button:hover, .mdl-card a.p-button:visited { text-decoration: none !important; }
        .p-inputtext, .p-dropdown-label, .p-dropdown-item, .p-button, .p-component { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 1rem; }
        input.p-inputtext { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif) !important; font-size: 1rem !important; }
        .p-dropdown { cursor: pointer; user-select: none; display: inline-flex; align-items: center; position: relative; }
        .p-dropdown .p-dropdown-label { flex: 1 1 auto; width: 1%; padding-right: 0 !important; border: 0 none !important; background: transparent !important; outline: none !important; box-shadow: none !important; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; cursor: pointer; }
        .p-dropdown .p-dropdown-trigger { display: flex; align-items: center; justify-content: center; flex-shrink: 0; width: 2.5rem; color: var(--text-secondary); }
        .p-dropdown-panel .p-dropdown-items { margin: 0 !important; padding: 0.25rem 0 !important; list-style-type: none !important; }
        .p-dropdown-panel .p-dropdown-item { cursor: pointer; padding: 0.65rem 1rem; margin: 0; border: 0 none; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
        .rc-pv-dropdown-compact { width: auto !important; min-width: 150px !important; max-width: 195px !important; }
        .p-inputswitch.p-inputswitch-fixed-width { flex-shrink: 0; }
        .p-inputswitch .p-inputswitch-input { position: absolute; top: 0; left: 0; width: 100%; height: 100%; opacity: 0; z-index: 2; margin: 0; padding: 0; cursor: pointer; }
        .rc-pv-switch-label { font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); font-size: 1rem; font-weight: 400; color: var(--text-primary); line-height: 1.4; }
        .rc-help-trigger { position: relative; display: inline-flex; align-items: center; justify-content: center; color: var(--text-secondary); cursor: pointer; line-height: 1; outline: none; overflow: visible !important; margin-left: 0.35rem; }
        .rc-help-trigger.p-button { margin-left: 0; }
        .rc-help-popup { visibility: hidden; opacity: 0; position: absolute; left: 0; bottom: calc(100% + 8px); width: 320px; max-width: 82vw; background-color: var(--bg-primary); color: var(--text-primary); border: 1px solid var(--border-color); border-radius: 0.5rem; padding: 0.65rem 0.85rem; font-size: 0.85rem; font-weight: 400; line-height: 1.45; box-shadow: 0 0.35rem 1rem rgba(0, 0, 0, 0.22); z-index: 99999; pointer-events: none; transition: opacity 0.15s ease, visibility 0.15s ease; white-space: normal; text-align: left; }
        .rc-topbar-help-popup { left: auto !important; right: 0 !important; bottom: auto !important; top: calc(100% + 8px) !important; width: 460px !important; max-width: 90vw !important; }
        .rc-help-trigger:hover .rc-help-popup, .rc-help-trigger:focus .rc-help-popup, .rc-help-trigger.rc-help-open .rc-help-popup { visibility: visible !important; opacity: 1 !important; pointer-events: auto !important; }
        details.hubitat-accordion { overflow: visible; }
        details.hubitat-accordion > summary { cursor: pointer; padding: 1.25rem; user-select: none; outline: none; display: flex; justify-content: space-between; align-items: center; list-style: none !important; font-size: 1.25rem; font-weight: 700; color: var(--text-primary); }
        details.hubitat-accordion > summary::-webkit-details-marker, details.hubitat-accordion > summary::marker { display: none !important; content: "" !important; }
        details.hubitat-accordion[open] > summary { padding-bottom: 0.75rem; }
        .rc-accordion-body { padding: 0 1.25rem 1.25rem 1.25rem; display: flex; flex-direction: column; gap: 0.75rem; width: 100%; box-sizing: border-box; }
        .hubitat-summary-right { display: flex; align-items: center; gap: 0.75rem; margin-left: auto; }
        .hubitat-accordion-icon { font-size: 0.875rem; color: var(--text-secondary); width: 1rem; text-align: center; display: inline-flex; align-items: center; justify-content: center; flex-shrink: 0; transition: transform 0.18s ease; }
        details.hubitat-accordion[open] > summary > .hubitat-accordion-icon, details.hubitat-accordion[open] > summary > .hubitat-summary-right > .hubitat-accordion-icon { transform: rotate(180deg); }
        #subAppMgmtAccordion > .p-card-body { padding: 1.25rem !important; }
        .reliability-healthy-icon { background-color: rgba(25, 135, 84, 0.14); color: #198754; }
        [data-theme="dark"] .reliability-healthy-icon, [data-hubitat-theme="dark"] .reliability-healthy-icon { background-color: rgba(34, 197, 94, 0.2); color: #4ade80; }
        .reliability-attention-icon { background-color: rgba(220, 53, 69, 0.14); color: #dc3545; }
        [data-theme="dark"] .reliability-attention-icon, [data-hubitat-theme="dark"] .reliability-attention-icon { background-color: rgba(248, 113, 113, 0.2); color: #f87171; }
        .rc-modal-overlay { position: fixed; inset: 0; height: 100%; width: 100%; left: 0; top: 0; display: none; align-items: center; justify-content: center; z-index: 100000; pointer-events: auto; }
        .rc-modal-overlay.rc-modal-open { display: flex !important; }
        @keyframes rcSpin { to { transform: rotate(360deg); } }
        .rc-icon-spin { display: inline-block; animation: rcSpin 0.85s linear infinite; }
        """
    }
}

String getParentAppCssBlock() {
    return getCachedStaticString("parentAppCssBlock") {
        """
        .rc-export-date-range { display: flex; flex-wrap: wrap; align-items: center; gap: 0.5rem; margin-top: 0.65rem; }
        .rc-export-date-label { font-weight: 700; font-size: 0.875rem; color: var(--text-primary); padding-left: 0.25rem; }
        """
    }
}

String renderSubAppManagementAccordionHtml(Integer subAppCount = 0, Boolean viewsLoaded = true) {
    String totalText = (viewsLoaded == false) ? "Loading..." : "${subAppCount} total"
    return """<div id="subAppMgmtAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3" data-pc-name="card" data-pc-section="root"><div class="p-card-body" data-pc-section="body"><div class="p-card-caption" data-pc-section="caption"><div class="p-card-title" data-pc-section="title"><div class="flex align-items-center justify-content-between gap-2"><span>Graph View Management</span><div class="hubitat-summary-right"><span id="subAppTotalCount" class="text-sm text-500 font-normal">${totalText}</span></div></div></div></div><div class="p-card-content" data-pc-section="content"><div class="mb-3"><label class="font-bold pl-2 flex align-items-center mb-2"><span>Existing Graph Views</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Manage your saved Graph Views. Click a Graph View to configure graphs, preview live data, or copy fullscreen and SVG URLs.</span></span></label><div id="subAppListContainer" class="flex flex-column gap-2 w-full"></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-plus text-xl"></i></div><div class="flex-1 min-w-0"><label for="newSubAppNameInput" class="font-bold pl-2 flex align-items-center mb-1"><span>Create New Graph View</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Enter a name for the new Graph View (or leave blank to auto-name), then click Save or Save and Open View.</span></span></label><input type="text" id="newSubAppNameInput" class="p-inputtext p-component w-full border-round-3xl" placeholder="Enter Graph View name..." aria-label="Enter Graph View name..." data-pc-name="inputtext" data-pc-section="root"></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button type="button" id="saveNewSubAppBtn" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-plus"></span><span class="p-button-label">Save</span></button><button type="button" id="saveAndOpenNewSubAppBtn" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-arrow-up-right-from-square"></span><span class="p-button-label">Save and Open View</span></button></div></div></div></div></div>"""
}

String getStaticBottomAccordionsAndModalHtml() {
    return getCachedStaticString("staticBottomAccordionsAndModalHtml") {
        """<details id="advancedAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root"><summary><div class="hubitat-summary-left"><span>Live Values</span></div><div class="hubitat-summary-right"><span class="text-sm text-500 font-normal">Last Read: <span id="lastReadVal">--</span></span><span id="accordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></div></summary><div class="rc-accordion-body"><div id="advancedContent"></div></div></details><details id="mgmtAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root"><summary><div class="hubitat-summary-left"><span>File Management</span></div><span id="mgmtAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></summary><div class="rc-accordion-body flex flex-column gap-3"><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-download text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Export Metric Data</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Download recorded metric data points and event annotations.</p><div id="exportDateRangeGroup" class="rc-export-date-range" style="display:none;"><span class="rc-export-date-label">From</span><select id="exportDateFrom" class="p-inputtext p-component border-round-3xl" data-pc-name="inputtext" data-pc-section="root"></select><span class="rc-export-date-label">To</span><select id="exportDateTo" class="p-inputtext p-component border-round-3xl" data-pc-name="inputtext" data-pc-section="root"></select></div></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button id="exportJsonBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0" style="display:none;"><span class="p-button-icon p-button-icon-left fa-regular fa-file-code"></span><span class="p-button-label">Export to JSON</span></button><button id="exportCsvBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0" style="display:none;"><span class="p-button-icon p-button-icon-left fa-regular fa-file-csv"></span><span class="p-button-label">Export to CSV</span></button></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-upload text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Import Metric Data</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Upload external JSON or CSV metrics files. Note: If duplicate entries exist, existing entries on Hubitat will be overwritten with the entries from the imported file.</p></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button id="importJsonBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-file-code"></span><span class="p-button-label">Import from JSON</span></button><button id="importCsvBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span class="p-button-icon p-button-icon-left fa-regular fa-file-csv"></span><span class="p-button-label">Import from CSV</span></button><input type="file" id="importJsonFileInput" accept=".json" style="display:none;"><input type="file" id="importCsvFileInput" accept=".csv" style="display:none;"></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-clock-rotate-left text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Import Events Retroactively</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Scan Hubitat's Location Event history and local backup records to backfill missing event annotations into your existing daily metric files.<br><strong>Imported events:</strong> Hub reboots, firmware updates, cloud backups &amp; failures, local backups, mode changes, and Zigbee radio on/off events.<br><strong>Not imported:</strong> Wi-Fi on/off, Ethernet on/off, Z-Wave on/off, and Matter on/off (Hubitat does not store historical timestamps for these).</p><div id="importRetroEventsError" class="text-sm mt-2 font-semibold" style="display:none; color: var(--red-500, #dc3545);"></div></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button id="importRetroEventsBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0"><span id="importRetroEventsBtnIcon" class="p-button-icon p-button-icon-left fa-regular fa-clock-rotate-left"></span><span id="importRetroEventsBtnLabel" class="p-button-label">Import events retroactively</span></button></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem reliability-healthy-icon"><i class="fa-regular fa-folder-open text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Hubitat File Manager</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Browse and manage stored metric files.</p></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><a href="/hub/fileManager" target="_blank" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 no-underline"><span class="p-button-icon p-button-icon-left fa-regular fa-folder-open"></span><span class="p-button-label">View File Manager</span></a></div></div><div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-danger"><i class="fa-regular fa-triangle-exclamation text-xl"></i></div><div class="flex-1 min-w-0"><div class="font-semibold text-900 text-base">Reset Storage</div><p class="text-sm text-600 m-0 mt-1 line-height-3">Permanently delete all historical metric files and reset active log caches.</p></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button id="clearDataBtn" type="button" class="p-button p-component reliability-action-button p-button-rounded p-button-danger px-3 white-space-nowrap flex-shrink-0" style="display:none;"><span class="p-button-icon p-button-icon-left fa-regular fa-trash-can"></span><span class="p-button-label">Clear All Data</span></button></div></div></div></details><div id="rcConfirmModal" class="p-dialog-mask p-component-overlay p-component-overlay-enter rc-modal-overlay" data-pc-section="mask"><div class="p-dialog p-component p-confirm-dialog hubitat-confirm-dialog" role="alertdialog" aria-labelledby="rcConfirmModalTitleText" aria-modal="true" data-pc-name="dialog" data-pc-section="root" style="display: flex; flex-direction: column; pointer-events: auto;" data-pd-focustrap="true"><span class="p-hidden-accessible p-hidden-focusable" tabindex="0" role="presentation" aria-hidden="true" data-p-hidden-accessible="true" data-p-hidden-focusable="true" data-pc-section="firstfocusableelement"></span><div class="p-dialog-header" data-pc-section="header"><span id="rcConfirmModalTitleText" class="p-dialog-title" data-pc-section="title">Confirmation</span><div class="p-dialog-header-icons" data-pc-section="icons"><button id="rcConfirmModalCloseBtn" class="p-dialog-header-icon p-dialog-header-close p-link" aria-label="Close" type="button" data-pc-section="closebutton" data-pc-group-section="headericon" data-pd-ripple="true"><svg width="14" height="14" viewBox="0 0 14 14" fill="none" xmlns="http://www.w3.org/2000/svg" class="p-icon p-dialog-header-close-icon" aria-hidden="true" data-pc-section="closebuttonicon"><path d="M8.01186 7.00933L12.27 2.75116C12.341 2.68501 12.398 2.60524 12.4375 2.51661C12.4769 2.42798 12.4982 2.3323 12.4999 2.23529C12.5016 2.13827 12.4838 2.0419 12.4474 1.95194C12.4111 1.86197 12.357 1.78024 12.2884 1.71163C12.2198 1.64302 12.138 1.58893 12.0481 1.55259C11.9581 1.51625 11.8617 1.4984 11.7647 1.50011C11.6677 1.50182 11.572 1.52306 11.4834 1.56255C11.3948 1.60204 11.315 1.65898 11.2488 1.72997L6.99067 5.98814L2.7325 1.72997C2.59553 1.60234 2.41437 1.53286 2.22718 1.53616C2.03999 1.53946 1.8614 1.61529 1.72901 1.74767C1.59663 1.88006 1.5208 2.05865 1.5175 2.24584C1.5142 2.43303 1.58368 2.61419 1.71131 2.75116L5.96948 7.00933L1.71131 11.2675C1.576 11.403 1.5 11.5866 1.5 11.7781C1.5 11.9696 1.576 12.1532 1.71131 12.2887C1.84679 12.424 2.03043 12.5 2.2219 12.5C2.41338 12.5 2.59702 12.424 2.7325 12.2887L6.99067 8.03052L11.2488 12.2887C11.3843 12.424 11.568 12.5 11.7594 12.5C11.9509 12.5 12.1346 12.424 12.27 12.2887C12.4053 12.1532 12.4813 11.9696 12.4813 11.7781C12.4813 11.5866 12.4053 11.403 12.27 11.2675L8.01186 7.00933Z" fill="currentColor"></path></svg><span role="presentation" aria-hidden="true" data-p-ink="true" data-p-ink-active="false" class="p-ink" data-pc-name="ripple" data-pc-section="root"></span></button></div></div><div class="p-dialog-content" data-pc-section="content"><span id="rcConfirmModalIcon" class="fa-regular fa-triangle-exclamation p-confirm-dialog-icon"></span><span id="rcConfirmModalBody" class="p-confirm-dialog-message">Are you sure?</span></div><div class="p-dialog-footer" data-pc-section="footer"><button id="rcConfirmModalCancelBtn" class="p-button p-component p-confirm-dialog-reject p-button-primary" type="button" aria-label="No" autofocus="" data-pc-name="rejectbutton" data-pc-extend="button" data-pc-section="root" data-pd-ripple="true"><span class="p-button-label" data-pc-section="label">No</span><span role="presentation" aria-hidden="true" data-p-ink="true" data-p-ink-active="false" class="p-ink" data-pc-name="ripple" data-pc-section="root"></span></button><button id="rcConfirmModalConfirmBtn" class="p-button p-component p-confirm-dialog-accept p-button-text" type="button" aria-label="Yes" data-pc-name="acceptbutton" data-pc-extend="button" data-pc-section="root" data-pd-ripple="true"><span id="rcConfirmModalConfirmText" class="p-button-label" data-pc-section="label">Yes</span><span role="presentation" aria-hidden="true" data-p-ink="true" data-p-ink-active="false" class="p-ink" data-pc-name="ripple" data-pc-section="root"></span></button></div><span class="p-hidden-accessible p-hidden-focusable" tabindex="0" role="presentation" aria-hidden="true" data-p-hidden-accessible="true" data-p-hidden-focusable="true" data-pc-section="lastfocusableelement"></span></div></div>"""
    }
}

String getParentDashboardBundleJs() {
    String modeSuffix = getModeAnnotationCatalogEntries().keySet().join("_")
    return getCachedStaticString("parentDashboardBundleJs_${modeSuffix}") {
        StringBuilder b = new StringBuilder(32768)
        b.append(getSharedJsPrelude())
        b.append("\nwindow._rcMountParentDashboard_${STATIC_BUNDLE_VERSION} = function(boot) {\n")
        b.append("if (boot && boot.hubTimeZone) window._rcHubTimeZone = boot.hubTimeZone;\n")
        b.append("""
        var DashboardApp = Object.assign({
            appId: '0',
            isParentMainPage: true,
            installCommitted: false,
            dataRevision: 1,
            loadedDataPoints: [],
            currentPreset: 'custom',
            currentFromDate: '',
            currentToDate: '',
            storageKey: function(key) { return 'rc_' + this.appId + '_' + key; },
            init: function() {
                var self = this;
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
        """)
        b.append(getSharedDataAndLiveJs())
        b.append(getParentManagementJs())
        b.append(getDashboardActionJs())
        b.append("}, boot || {});\nwindow.DashboardApp = DashboardApp;\nDashboardApp.init();\n};")
        b.toString()
    }
}

String renderBottomAccordionsHtml(Map<String, String> metricOptions, List<String> availableDates, Map liveMetrics, List<String> fileList, Map preloadedViews = null, Boolean viewsLoaded = true) {
    String rawTok = (state.accessToken ?: "").toString()
    String tokenEnc = URLEncoder.encode(rawTok, "UTF-8")
    String apiClearPath = "/apps/api/${app.id}/api/clear?access_token=${tokenEnc}"
    String apiUploadPath = "/apps/api/${app.id}/api/uploadMetricFile?access_token=${tokenEnc}"
    String apiImportEventsPath = "/apps/api/${app.id}/api/importHistoricalEvents?access_token=${tokenEnc}"
    String apiImportEventsStatusPath = "/apps/api/${app.id}/api/importHistoricalEventsStatus?access_token=${tokenEnc}"
    String apiFilePath = "/apps/api/${app.id}/api/file?access_token=${tokenEnc}"
    String apiFilesBatchPath = "/apps/api/${app.id}/api/filesBatch?access_token=${tokenEnc}"
    String apiLivePath = "/apps/api/${app.id}/api/live?access_token=${tokenEnc}"
    String apiListViewsPath = "/apps/api/${app.id}/api/views/list?access_token=${tokenEnc}"
    String apiSaveViewPath = "/apps/api/${app.id}/api/views/save?access_token=${tokenEnc}"
    String apiDeleteViewPath = "/apps/api/${app.id}/api/views/delete?access_token=${tokenEnc}"

    Boolean collectionDisabled = isAppDisabled()
    String appIdStr = app.id.toString()
    String tzId = ((location.timeZone ?: TimeZone.getDefault()).ID ?: "UTC").toString().replace("'", "")
    Map savedViews = (preloadedViews != null) ? preloadedViews : (hasCachedChildViewsSummary() ? (getChildViewsSummaryMap(false) ?: [:]) : [:])
    Boolean initialViewsLoaded = (viewsLoaded != false)
    List<String> pendingLines = getBufferedLinesForToday()
    Integer dataRev = getDataRevision()

    String bootJson = groovy.json.JsonOutput.toJson([
        appId                     : appIdStr,
        parentId                  : appIdStr,
        hubTimeZone               : tzId,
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
        metricOptions             : metricOptions,
        availableDates            : availableDates,
        liveMetrics               : liveMetrics,
        fileList                  : fileList,
        savedViews                : savedViews,
        viewsLoaded               : initialViewsLoaded,
        pendingLines              : pendingLines,
        collectionDisabled        : collectionDisabled
    ]).replace("</script>", "<\\/script>")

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
            String safeLbl = v.label.toString().replace("\\", "\\\\").replace("'", "\\'")
            "${k}: { label: '${safeLbl}', color: '${v.color}', icon: '${v.icon}' }"
        }.join(",\n")
        String modeCatalogSuffix = modeCatalogLines ? ",\n${modeCatalogLines}" : ""
        """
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
formatEpochToHubTime: function(epochMs) {
if (!epochMs) return '';
var adj = new Date(epochMs + this.getHubTzOffsetMs(epochMs));
var m = adj.getUTCMonth() + 1, d = adj.getUTCDate(), hh = adj.getUTCHours(), mm = adj.getUTCMinutes();
return (m < 10 ? '0' + m : m) + '/' + (d < 10 ? '0' + d : d) + ' ' + (hh < 10 ? '0' + hh : hh) + ':' + (mm < 10 ? '0' + mm : mm);
},
formatNumber: function(num) {
if (num === undefined || num === null || isNaN(num)) return '0';
return Number(num).toLocaleString(undefined, { minimumFractionDigits: 0, maximumFractionDigits: 2 });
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
return resolved;
},
setupAccordionToggles: function(accList) {
accList.forEach(function(item) {
var el = document.getElementById(item.id), icon = document.getElementById(item.icon);
if (!el) return;
if (icon && !icon.querySelector('i')) icon.innerHTML = '<i class="fa-regular fa-chevron-down"></i>';
});
if (!window._rcHelpTriggersBound) {
window._rcHelpTriggersBound = true;
document.addEventListener('click', function(e) {
var trig = e.target && e.target.closest ? e.target.closest('.rc-help-trigger') : null;
var inPopup = e.target && e.target.closest ? e.target.closest('.rc-help-popup') : null;
if (inPopup) return;
var allTrigs = document.querySelectorAll('.rc-help-trigger.rc-help-open');
if (trig) {
e.preventDefault(); e.stopPropagation();
var wasOpen = trig.classList.contains('rc-help-open');
allTrigs.forEach(function(t) { t.classList.remove('rc-help-open'); });
if (wasOpen) { if (typeof trig.blur === 'function') trig.blur(); }
else trig.classList.add('rc-help-open');
} else {
allTrigs.forEach(function(t) { t.classList.remove('rc-help-open'); });
}
});
document.addEventListener('keydown', function(e) {
if (e.key === 'Escape') {
document.querySelectorAll('.rc-help-trigger.rc-help-open').forEach(function(t) {
t.classList.remove('rc-help-open');
if (typeof t.blur === 'function') t.blur();
});
}
});
}
},
isHtmlResponseText: function(txt) {
if (!txt) return false;
var s = String(txt).trim().slice(0, 120).toLowerCase();
return s.indexOf('<!doctype') !== -1 || s.indexOf('<html') !== -1 || s.indexOf('<head') !== -1 || s.indexOf('<body') !== -1;
},
fetchDateMetricText: async function(d, bustCache) {
var self = this, gzName = 'rc_hub_metrics_' + d + '.json.gz', rawName = 'rc_hub_metrics_' + d + '.json';
var hasGz = self.fileList && (self.fileList.indexOf(gzName) !== -1);
var hasRaw = self.fileList && (self.fileList.indexOf(rawName) !== -1);
if (!hasGz && !hasRaw && !self.apiFilePath) return '';
if (window._rcUseApiFileFallback === undefined) {
try { window._rcUseApiFileFallback = (sessionStorage.getItem('rc_use_api_file_fallback') === '1'); } catch (eSs) { window._rcUseApiFileFallback = false; }
}
if (!window._rcUseApiFileFallback && (hasGz || hasRaw)) {
var url = hasGz ? ('/local/' + gzName) : ('/local/' + rawName);
var fetchUrl = bustCache ? (url + '?t=' + Date.now()) : (url + '?rev=' + encodeURIComponent(self.dataRevision || 1));
try {
var resp = await fetch(fetchUrl);
var cType = (resp.headers && resp.headers.get) ? (resp.headers.get('content-type') || '').toLowerCase() : '';
if (resp.ok && !resp.redirected && cType.indexOf('text/html') === -1) {
var text = url.endsWith('.gz') ? await new Response(resp.body.pipeThrough(new DecompressionStream('gzip'))).text() : await resp.text();
if (text && !self.isHtmlResponseText(text)) return text;
}
window._rcUseApiFileFallback = true;
try { sessionStorage.setItem('rc_use_api_file_fallback', '1'); } catch (eS1) {}
} catch (eLocal) {
window._rcUseApiFileFallback = true;
try { sessionStorage.setItem('rc_use_api_file_fallback', '1'); } catch (eS2) {}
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
} catch (eApi) {}
}
return '';
},
fetchBatchDateMetrics: async function(datesArr, rawOutMap) {
var self = this;
if (!self.apiFilesBatchPath || !Array.isArray(datesArr) || datesArr.length === 0) return false;
try {
var sep = self.apiFilesBatchPath.indexOf('?') !== -1 ? '&' : '?';
var batchUrl = self.apiFilesBatchPath + sep + 'dates=' + encodeURIComponent(datesArr.join(',')) + '&rev=' + encodeURIComponent(self.dataRevision || 1);
var resp = await fetch(batchUrl);
if (!resp.ok || resp.redirected) return false;
var rawTxt = await resp.text();
if (!rawTxt || self.isHtmlResponseText(rawTxt)) return false;
var payload = JSON.parse(rawTxt);
if (!payload || !payload.success || !payload.files || typeof payload.files !== 'object') return false;
if (payload.rev) self.dataRevision = payload.rev;
var appNs = 'met_' + String(self.parentId || self.appId || '0') + '_r', revPrefix = appNs + String(self.dataRevision || 1) + '_', pk = self.getAllowedParseKeys(), fCachePrefix = revPrefix + pk.sig + '_';
window._rcDateRawCache = window._rcDateRawCache || {};
window._rcDateFileCache = window._rcDateFileCache || {};
for (var i = 0; i < datesArr.length; i++) {
var d = datesArr[i];
var fTxt = typeof payload.files[d] === 'string' ? payload.files[d] : '';
window._rcDateRawCache[revPrefix + d] = fTxt;
window._rcDateFileCache[fCachePrefix + d] = fTxt ? self.parseMetricContent(fTxt) : [];
if (rawOutMap) rawOutMap[revPrefix + d] = fTxt;
}
return true;
} catch (eBatch) {
return false;
}
},
_idbOpen: function() {
if (window._rcGraphIdbPromise !== undefined) return window._rcGraphIdbPromise;
if (typeof indexedDB === 'undefined' || !indexedDB) {
window._rcGraphIdbPromise = Promise.resolve(null);
return window._rcGraphIdbPromise;
}
window._rcGraphIdbPromise = new Promise(function(resolve) {
var settled = false, timer = setTimeout(function() { if (!settled) { settled = true; resolve(null); } }, 450);
try {
var req = indexedDB.open('rc_graph_day_cache_v1', 1);
req.onupgradeneeded = function(ev) {
try { var db = ev.target.result; if (!db.objectStoreNames.contains('days')) db.createObjectStore('days'); } catch (eU) {}
};
req.onsuccess = function(ev) { if (!settled) { settled = true; clearTimeout(timer); resolve(ev.target.result || null); } };
req.onerror = function() { if (!settled) { settled = true; clearTimeout(timer); resolve(null); } };
req.onblocked = function() { if (!settled) { settled = true; clearTimeout(timer); resolve(null); } };
} catch (eO) { if (!settled) { settled = true; clearTimeout(timer); resolve(null); } }
});
return window._rcGraphIdbPromise;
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
if (appPrefix && keepPrefix && !window['_rcIdbPruned_' + keepPrefix] && typeof IDBKeyRange !== 'undefined') {
window['_rcIdbPruned_' + keepPrefix] = true;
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
set: function(v) { this._t = v; },
enumerable: true,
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
if (self.apiLivePath) {
try {
var sep = self.apiLivePath.indexOf('?') !== -1 ? '&' : '?';
var apiResp = await fetch(self.apiLivePath + sep + '_t=' + Date.now());
if (apiResp.ok) {
var snap = await apiResp.json();
if (snap && snap.success && snap.liveMetrics) {
Object.assign(self.liveMetrics, snap.liveMetrics);
if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
if (!self.isParentMainPage && self.onLivePointPolled) await self.onLivePointPolled(self.liveMetrics.lastRead || '--');
return;
}
}
} catch (eApiLive) {}
}
try {
var resp = await fetch('/hub/advanced/freeOSMemoryLast?t=' + Date.now());
var cType = (resp.headers && resp.headers.get) ? (resp.headers.get('content-type') || '').toLowerCase() : '';
if (resp.ok && !resp.redirected && cType.indexOf('text/html') === -1) {
var text = await resp.text();
if (text && !self.isHtmlResponseText(text)) {
var lines = text.trim().split('\\n');
if (lines.length > 1) {
var cols = lines[1].split(',');
var rawReadStr = cols.length > 0 ? cols[0].trim() : self.liveMetrics.lastRead;
var lastReadStr = rawReadStr ? rawReadStr.replace(/-/g, '/').replace(/^(\\d{2}\\/\\d{2}\\s+\\d{2}:\\d{2}):\\d{2}\$/, '\$1') : '--';
if (cols.length > 0) self.liveMetrics.lastRead = lastReadStr;
if (cols.length > 1 && !isNaN(cols[1])) self.liveMetrics.freeOs = Number((Number(cols[1])/1024.0).toFixed(2));
if (cols.length > 2 && !isNaN(cols[2])) self.liveMetrics.cpuAvg = Number(Number(cols[2]).toFixed(2));
if (cols.length > 3 && !isNaN(cols[3])) self.liveMetrics.totalJava = Number((Number(cols[3])/1024.0).toFixed(2));
if (cols.length > 4 && !isNaN(cols[4])) self.liveMetrics.freeJava = Number((Number(cols[4])/1024.0).toFixed(2));
if (cols.length > 5 && !isNaN(cols[5])) self.liveMetrics.directJava = Number((Number(cols[5])/1024.0).toFixed(2));
if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
if (!self.isParentMainPage && self.onLivePointPolled) await self.onLivePointPolled(lastReadStr);
}
}
}
} catch (e) {}
},
startLivePolling: function() {
var self = this;
if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
if (self.collectionDisabled) return;
var liveAcc = document.getElementById('advancedAccordion');
if (liveAcc && liveAcc.open) setTimeout(function() { self.fetchLivePoint(); }, 50);
if (window._rcPollingTimer) clearInterval(window._rcPollingTimer);
window._rcPollingTimer = setInterval(function() { if (!document.hidden) self.fetchLivePoint(); }, 60000);
},
setupVisibilityListener: function() {
var self = this;
if (window._rcVisibilityHandler) document.removeEventListener('visibilitychange', window._rcVisibilityHandler);
window._rcVisibilityHandler = function() { if (!document.hidden) self.fetchLivePoint(); };
document.addEventListener('visibilitychange', window._rcVisibilityHandler);
},
normalizePoint: function(raw) {
if (!raw) return null;
var epoch = raw.epoch !== undefined ? Number(raw.epoch) : (raw.e !== undefined ? Number(raw.e) : 0);
if (!epoch) return null;
var pt = Object.create(this.getPointProto());
pt.epoch = epoch;
if (raw.time || raw.t) pt._t = String(raw.time || raw.t);
var allow = this._activeAllowMap || null;
if (!allow || allow.uptime) pt.uptime = raw.uptime !== undefined ? Number(raw.uptime) : (raw.u !== undefined ? Number(raw.u) : 0);
if (!allow || allow.freeOs) pt.freeOs = raw.freeOs !== undefined ? Number(raw.freeOs) : (raw.fo !== undefined ? Number(raw.fo) : 0.0);
if (!allow || allow.cpuAvg) pt.cpuAvg = raw.cpuAvg !== undefined ? Number(raw.cpuAvg) : (raw.ca !== undefined ? Number(raw.ca) : 0.0);
if (!allow || allow.totalJava) pt.totalJava = raw.totalJava !== undefined ? Number(raw.totalJava) : (raw.tj !== undefined ? Number(raw.tj) : 0.0);
if (!allow || allow.freeJava) pt.freeJava = raw.freeJava !== undefined ? Number(raw.freeJava) : (raw.fj !== undefined ? Number(raw.fj) : 0.0);
if (!allow || allow.directJava) pt.directJava = raw.directJava !== undefined ? Number(raw.directJava) : (raw.dj !== undefined ? Number(raw.dj) : 0.0);
if (!allow || allow.dbSize) pt.dbSize = raw.dbSize !== undefined ? Number(raw.dbSize) : (raw.db !== undefined ? Number(raw.db) : 0.0);
if (!allow || allow.storageSize) pt.storageSize = raw.storageSize !== undefined ? Number(raw.storageSize) : (raw.ls !== undefined ? Number(raw.ls) : 0.0);
if (!allow || allow.gatewayPing) pt.gatewayPing = raw.gatewayPing !== undefined ? Number(raw.gatewayPing) : (raw.gp !== undefined ? Number(raw.gp) : 0.0);
if (!allow || allow.packetLoss) pt.packetLoss = raw.packetLoss !== undefined ? Number(raw.packetLoss) : (raw.pl !== undefined ? Number(raw.pl) : 0.0);
if (!allow || allow.pingJitter) pt.pingJitter = raw.pingJitter !== undefined ? Number(raw.pingJitter) : (raw.pj !== undefined ? Number(raw.pj) : 0.0);
if (!allow || allow.temp) pt.temp = raw.temp !== undefined ? Number(raw.temp) : (raw.tp !== undefined ? Number(raw.tp) : 0.0);
if (!allow || allow.annotation) pt.annotation = raw.annotation || raw.a || '';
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
if (trimmed.startsWith('[')) {
try {
var parsedArr = JSON.parse(trimmed);
if (Array.isArray(parsedArr)) {
for (var i = 0; i < parsedArr.length; i++) { var normArr = self.normalizePoint(parsedArr[i]); if (normArr) jsonList.push(normArr); }
return jsonList;
}
} catch (eArr) {}
}
var lines = trimmed.split(/\\r?\\n/);
for (var j = 0; j < lines.length; j++) {
var l = lines[j].trim();
if (l.endsWith(',')) l = l.slice(0, -1).trim();
if (l.length > 0 && l.startsWith('{') && l.endsWith('}')) {
try {
var obj = JSON.parse(l);
if (obj && obj.v === 2 && Array.isArray(obj.e)) {
var expanded = self.parseColumnarMetricObj(obj);
for (var k = 0; k < expanded.length; k++) jsonList.push(expanded[k]);
} else {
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
var appNs = 'met_' + String(self.parentId || self.appId || '0') + '_r', revPrefix = appNs + String(self.dataRevision || 1) + '_', pk = self.getAllowedParseKeys(), fCachePrefix = revPrefix + pk.sig + '_';
window._rcDateRawCache = window._rcDateRawCache || {};
window._rcDateFileCache = window._rcDateFileCache || {};
var idbCandidates = [];
for (var ic = 0; ic < selectedDates.length; ic++) {
var cd = selectedDates[ic];
if (cd < todayStr && window._rcDateFileCache[fCachePrefix + cd] === undefined) {
if (window._rcDateRawCache[revPrefix + cd] !== undefined) {
var ramTxt = window._rcDateRawCache[revPrefix + cd];
window._rcDateFileCache[fCachePrefix + cd] = ramTxt ? self.parseMetricContent(ramTxt) : [];
} else {
idbCandidates.push(revPrefix + cd);
}
}
}
if (idbCandidates.length > 0) {
var idbHits = await self._idbGetMany(idbCandidates);
for (var ih = 0; ih < idbCandidates.length; ih++) {
var hk = idbCandidates[ih];
if (idbHits[hk] !== undefined) {
var hd = hk.slice(revPrefix.length), ht = idbHits[hk];
window._rcDateRawCache[hk] = ht;
window._rcDateFileCache[fCachePrefix + hd] = ht ? self.parseMetricContent(ht) : [];
}
}
}
var newIdbEntries = {};
async function fetchSingleDate(d) {
var isToday = (d === todayStr), fKey = fCachePrefix + d;
if (!isToday && window._rcDateFileCache[fKey] !== undefined) return window._rcDateFileCache[fKey];
var text = await self.fetchDateMetricText(d, isToday);
if (text) {
var parsed = self.parseMetricContent(text);
if (!isToday) {
var nextFp = appNs + String(self.dataRevision || 1) + '_' + pk.sig + '_' + d, nextRk = appNs + String(self.dataRevision || 1) + '_' + d;
window._rcDateRawCache[nextRk] = text;
window._rcDateFileCache[nextFp] = parsed;
if (d < todayStr) newIdbEntries[nextRk] = text;
}
return parsed;
}
if (!isToday) {
window._rcDateRawCache[revPrefix + d] = '';
window._rcDateFileCache[fKey] = [];
if (d < todayStr) newIdbEntries[revPrefix + d] = '';
}
return [];
}
var uncachedPast = selectedDates.filter(function(d) { return d !== todayStr && window._rcDateFileCache[fCachePrefix + d] === undefined; });
if (self.apiFilesBatchPath && uncachedPast.length >= 2) {
var chunks = [];
for (var cStart = 0; cStart < uncachedPast.length; cStart += 45) {
chunks.push(uncachedPast.slice(cStart, cStart + 45));
}
var chunkIdx = 0;
var chunkConcurrency = Math.min(3, chunks.length);
var chunkWorkers = [];
for (var cw = 0; cw < chunkConcurrency; cw++) {
chunkWorkers.push((async function() {
while (chunkIdx < chunks.length) {
var myChunk = chunks[chunkIdx++];
await self.fetchBatchDateMetrics(myChunk, newIdbEntries);
}
})());
}
if (selectedDates.indexOf(todayStr) !== -1) {
chunkWorkers.push(fetchSingleDate(todayStr));
}
await Promise.all(chunkWorkers);
}
fCachePrefix = appNs + String(self.dataRevision || 1) + '_' + pk.sig + '_';
revPrefix = appNs + String(self.dataRevision || 1) + '_';
var batchResults = new Array(selectedDates.length), nextDateIdx = 0, maxConcurrent = Math.min(8, selectedDates.length);
var workers = [];
for (var w = 0; w < maxConcurrent; w++) {
workers.push((async function() {
while (nextDateIdx < selectedDates.length) {
var idx = nextDateIdx++;
var dt = selectedDates[idx];
if (dt !== todayStr && window._rcDateFileCache[fCachePrefix + dt] !== undefined) {
batchResults[idx] = window._rcDateFileCache[fCachePrefix + dt];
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
if (combined[cIdx].epoch === pPt.epoch || (combined[cIdx]._t && pPt._t && combined[cIdx]._t === pPt._t)) { dup = true; break; }
}
if (!dup) combined.push(pPt);
}
}
self.loadedDataPoints = combined.filter(function(item) { return item && Number(item.epoch) > 0; }).sort(function(a, b) { return (a.epoch || 0) - (b.epoch || 0); });
if (self.loadedDataPoints.length > 0 && self.liveMetrics && self.liveMetrics.lastRead === '--') {
var latestPt = self.loadedDataPoints[self.loadedDataPoints.length - 1];
self.liveMetrics.lastRead = latestPt.time || '--';
['freeOs','cpuAvg','totalJava','freeJava','directJava','dbSize','storageSize','gatewayPing','packetLoss','pingJitter','uptime','temp'].forEach(function(k) {
if (latestPt[k] !== undefined) self.liveMetrics[k] = latestPt[k];
});
if (self.renderAdvancedContent) self.renderAdvancedContent(self.liveMetrics);
}
self._isLoadingFiles = false;
if (self.updateVisibilityAndRender) self.updateVisibilityAndRender();
else if (self.renderAllCharts) self.renderAllCharts();
},
"""
    }
}

String getParentManagementJs() {
    return getCachedStaticString("parentManagementJs") {
        """
setupHubitatThemeObserver: function() {
var self = this, refreshTheme = function() { self.applyThemeAttribute('auto'); };
if (typeof MutationObserver !== 'undefined') {
var obs = new MutationObserver(refreshTheme);
if (document.documentElement) obs.observe(document.documentElement, { attributes: true, attributeFilter: ['class', 'data-hubitat-theme'] });
if (document.body) obs.observe(document.body, { attributes: true, attributeFilter: ['class', 'data-hubitat-theme'] });
}
if (window.matchMedia) window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', refreshTheme);
},
setupSyntheticProxy: function() {
function findNativeElement() {
var all = document.querySelectorAll('a, button, input[type="submit"], input[type="button"]');
for (var i = 0; i < all.length; i++) {
var el = all[i];
if (el.id === 'dataCollectionProxyCard' || el.closest('#dataCollectionProxyCard') || el.id === 'topGearConfigBtn') continue;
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
hideNativeRow(); setTimeout(hideNativeRow, 50); setTimeout(hideNativeRow, 250);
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
var proxyCard = document.getElementById('dataCollectionProxyCard');
if (proxyCard) proxyCard.addEventListener('click', openConfigPage);
var topGearBtn = document.getElementById('topGearConfigBtn');
if (topGearBtn) topGearBtn.addEventListener('click', openConfigPage);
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
container.innerHTML = '<div class="surface-ground border-1 surface-border border-round-lg p-3 text-center text-600 text-sm flex align-items-center justify-content-center gap-2"><i class="fa-regular fa-arrows-rotate rc-icon-spin"></i><span>Loading Graph Views...</span></div>';
return;
}
var viewsMap = self.savedViews || {};
var ids = Object.keys(viewsMap).sort(function(a, b) {
var la = String((viewsMap[a] && viewsMap[a].label) || ('Graph View #' + a));
var lb = String((viewsMap[b] && viewsMap[b].label) || ('Graph View #' + b));
return la.localeCompare(lb, undefined, { numeric: true, sensitivity: 'base' });
});
if (kpiCountEl) kpiCountEl.textContent = String(ids.length);
if (totalCountEl) totalCountEl.textContent = ids.length + ' total';
if (ids.length === 0) {
container.innerHTML = '<div class="surface-ground border-1 surface-border border-round-lg p-3 text-center text-600 text-sm">No Graph Views created yet. Enter a name below and click Save to create one.</div>';
return;
}
var presetLabels = { day: 'Latest Day', week: 'Latest Week', month: 'Latest Month', year: 'Latest Year', custom: 'Specific Date Range' };
var granLabels = { '1': 'Raw (1m)', '5': '5-Minute Average', '15': '15-Minute Average', '60': '1-Hour Average' };
var themeLabels = { auto: 'Auto', light: 'Light', dark: 'Dark' };
var defaultAnnCatalog = self.annotationCatalog || {}, defaultAnnOrder = Object.keys(defaultAnnCatalog);
var html = '', tagCls = 'inline-block border-round text-xs font-semibold px-2 py-1 surface-ground border-1 surface-border text-900';
ids.forEach(function(id) {
var v = viewsMap[id] || {}, childId = v.id || id, label = v.label || ('Graph View #' + childId);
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
annStr = enabledAnns.length > 0 ? enabledAnns.join(', ') : 'None';
}
var configUrl = '/installedapp/configure/' + encodeURIComponent(childId);
html += '<div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-column lg:flex-row align-items-stretch lg:align-items-center justify-content-between gap-3 cursor-pointer subapp-card-row" data-href="' + configUrl + '"><div class="flex align-items-start gap-3 flex-1 min-w-0"><div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info"><i class="fa-regular fa-chart-line text-xl"></i></div><div class="flex-1 min-w-0"><a href="' + configUrl + '" class="font-semibold text-900 text-base no-underline hover:underline">' + escapeHtml(label) + '</a><div class="flex flex-wrap gap-1 mt-2">' +
'<span class="' + tagCls + '">' + escapeHtml(dateRangeStr) + '</span><span class="' + tagCls + '">' + escapeHtml(granStr) + '</span><span class="' + tagCls + '">' + escapeHtml(layoutStr) + '</span><span class="' + tagCls + '">' + escapeHtml(heightStr) + '</span><span class="' + tagCls + '">' + escapeHtml(yScaleStr) + '</span><span class="' + tagCls + '">' + escapeHtml(themeStr) + '</span><span class="' + tagCls + '">' + escapeHtml(titlesStr) + '</span><span class="' + tagCls + '">' + escapeHtml(statsStr) + '</span><span class="' + tagCls + '">' + escapeHtml(syncScrubStr) + '</span><span class="' + tagCls + '">' + escapeHtml(zoomStr) + '</span></div>' +
'<div class="text-sm text-600 line-height-3 mt-1"><strong class="text-900 font-semibold">Visible Graphs:</strong> ' + escapeHtml(metricNames) + '</div><div class="text-sm text-600 line-height-3 mt-1"><strong class="text-900 font-semibold">Event Annotations:</strong> ' + escapeHtml(annStr) + '</div></div></div><div class="flex flex-wrap align-items-center gap-2 flex-shrink-0"><button type="button" class="p-button p-component reliability-action-button p-button-rounded p-button-danger px-3 white-space-nowrap flex-shrink-0 btn-delete-subapp" data-id="' + escapeHtml(childId) + '" data-label="' + escapeHtml(label) + '"><span class="p-button-icon p-button-icon-left fa-regular fa-trash-can"></span><span class="p-button-label">Delete</span></button></div></div>';
});
container.innerHTML = html;
container.querySelectorAll('.subapp-card-row').forEach(function(card) {
card.addEventListener('click', function(e) {
if (e.target && e.target.closest && e.target.closest('a, button')) return;
if (window.getSelection && String(window.getSelection()).length > 0) return;
var href = card.getAttribute('data-href');
if (href) window.location.href = href;
});
});
container.querySelectorAll('.btn-delete-subapp').forEach(function(btn) {
btn.addEventListener('click', function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
var targetId = btn.getAttribute('data-id'), targetLabel = btn.getAttribute('data-label') || ('Graph View #' + targetId);
self.showConfirmModal({
title: 'Delete Graph View', htmlMessage: 'This will permanently remove <strong>' + escapeHtml(targetLabel) + '</strong>. Are you sure?', confirmText: 'Delete',
onConfirm: async function() {
btn.disabled = true; btn.innerHTML = '<span class="p-button-label">Deleting...</span>';
try {
var resp = await fetch(self.apiDeleteViewPath, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ id: targetId }) });
var data = await resp.json();
if (resp.ok && data && data.success) { self.savedViews = data.savedViews || {}; self.renderSubAppList(); }
else { btn.disabled = false; btn.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-trash-can"></span><span class="p-button-label">Delete</span>'; }
} catch (err) { btn.disabled = false; btn.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-trash-can"></span><span class="p-button-label">Delete</span>'; }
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
window.addEventListener('pageshow', function() { setTimeout(function() { self.lazyRefreshSubAppList(); }, 50); });
document.addEventListener('visibilitychange', function() { if (!document.hidden) self.lazyRefreshSubAppList(); });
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
if (openAfterSave && data.id) { window.location.href = '/installedapp/configure/' + encodeURIComponent(data.id); return; }
self.savedViews = data.savedViews || {};
self.renderSubAppList();
if (nameInput) nameInput.value = '';
triggerBtn.innerHTML = '<span class="p-button-icon p-button-icon-left fa-regular fa-check"></span><span class="p-button-label">Saved!</span>';
setTimeout(function() { triggerBtn.innerHTML = origHtml; if (saveBtn) saveBtn.disabled = false; if (saveOpenBtn) saveOpenBtn.disabled = false; }, 1500);
} else {
self.showNoticeModal('Could Not Create Graph View', data && data.error ? data.error : 'Failed to create Graph View. Ensure Hub Metric Graphing View is installed and OAuth-enabled in Apps Code.', true);
triggerBtn.innerHTML = origHtml; if (saveBtn) saveBtn.disabled = false; if (saveOpenBtn) saveOpenBtn.disabled = false;
}
} catch (err) {
self.showNoticeModal('Could Not Create Graph View', err && err.message ? err.message : 'Unexpected network error.', true);
triggerBtn.innerHTML = origHtml; if (saveBtn) saveBtn.disabled = false; if (saveOpenBtn) saveOpenBtn.disabled = false;
}
}
if (saveBtn) saveBtn.addEventListener('click', function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } createSubApp(false, saveBtn); });
if (saveOpenBtn) saveOpenBtn.addEventListener('click', function(e) { if (e) { e.preventDefault(); e.stopPropagation(); } createSubApp(true, saveOpenBtn); });
},
renderAdvancedContent: function(metrics) {
var self = this;
var lastReadText = metrics.lastRead || '--';
var lastReadSpan = document.getElementById('lastReadVal');
if (lastReadSpan) lastReadSpan.textContent = lastReadText;
var headerLastReadSpan = document.getElementById('headerLastReadVal');
if (headerLastReadSpan) headerLastReadSpan.textContent = lastReadText;
var liveAccEl = document.getElementById('advancedAccordion');
if (liveAccEl && !liveAccEl.open) return;
var contentEl = document.getElementById('advancedContent');
if (!contentEl) return;
var html = '<table class="w-full table-spacing-normal">';
var labels = { cpuAvg: '5m CPU avg', dbSize: 'Database Size', directJava: 'Direct Java', freeJava: 'Free Java', freeOs: 'Free OS', gatewayPing: 'Gateway Ping', uptime: 'Hub Uptime', storageSize: 'Local Storage', packetLoss: 'Packet Loss', pingJitter: 'Ping Jitter', temp: 'Temperature', totalJava: 'Total Java' };
var sortedKeys = Object.keys(labels).filter(function(k) { return metrics[k] !== undefined; }).sort(function(a, b) {
return labels[a].localeCompare(labels[b], undefined, { numeric: true, sensitivity: 'base' });
});
sortedKeys.forEach(function(k) {
var val = metrics[k], displayVal = val;
if (k === 'freeOs' || k === 'totalJava' || k === 'freeJava' || k === 'directJava' || k === 'dbSize' || k === 'storageSize') displayVal = self.formatNumber(val) + ' MB';
else if (k === 'gatewayPing' || k === 'pingJitter') displayVal = self.formatNumber(val) + ' ms';
else if (k === 'packetLoss') displayVal = self.formatNumber(val) + ' %';
else if (k === 'uptime') displayVal = self.formatNumber(val) + ' s (' + (val / 86400).toFixed(1) + ' days)';
else if (k === 'temp') displayVal = val + ' °C';
html += '<tr class="py-1"><td class="py-1 px-3 border-round-xl bg-hubitat-neutral-10" style="overflow-wrap: anywhere;"><div class="flex align-items-center justify-content-between gap-3"><span class="font-semibold flex align-items-center gap-2 text-900"><i class="fa-regular ' + self.getDefaultIcon(k) + ' text-600 fa-fw"></i><span>' + escapeHtml(labels[k]) + '</span></span><span class="text-right">' + escapeHtml(displayVal) + '</span></div></td></tr>';
});
contentEl.innerHTML = html + '</table>';
},
"""
    }
}

String getDashboardActionJs() {
    return getCachedStaticString("dashboardActionJs") {
        """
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
btnEl.textContent = '⚠ No Data Found';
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
btnEl.textContent = '✓ Imported (' + importedPoints.length + ')';
setTimeout(function() { btnEl.innerHTML = btnEl.getAttribute('data-original-html') || btnEl.getAttribute('data-original-text'); btnEl.disabled = false; window.location.reload(); }, 1500);
}
},
parseCsvMetricFile: function(csvText) {
var self = this, lines = csvText.split(/\\r?\\n/).filter(function(l) { return l.trim().length > 0; });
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
var headers = parseCsvLine(lines[0]).map(function(h) { return h.toLowerCase().replace(/[^a-z0-9]/g, ''); });
var records = [];
for (var i = 1; i < lines.length; i++) {
var cols = parseCsvLine(lines[i]);
if (cols.length < 2) continue;
var row = {};
for (var c = 0; c < headers.length; c++) {
var colName = headers[c], colVal = cols[c] !== undefined ? cols[c] : '';
if (colName === 'epoch' || colName === 'e') row.epoch = Number(colVal);
else if (colName === 'timestamp' || colName === 'time' || colName === 't') row.time = colVal;
else if (colName === 'annotation' || colName === 'a') row.annotation = colVal ? colVal.trim() : '';
else {
var matchedKey = null;
Object.keys(self.metricOptions).forEach(function(k) {
var titleClean = (self.metricOptions[k] || k).toLowerCase().replace(/[^a-z0-9]/g, '');
if (colName === k.toLowerCase() || colName === titleClean) matchedKey = k;
});
if (matchedKey) row[matchedKey] = colVal !== '' && !isNaN(colVal) ? Number(colVal) : colVal;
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
var blob = new Blob([JSON.stringify(self.loadedDataPoints, null, 2)], { type: 'application/json;charset=utf-8;' });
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
var val = row[k] !== undefined && row[k] !== null ? Number(row[k]) : '';
line += ',' + (isNaN(val) ? '' : val);
});
line += ',' + quoteCsvCell((row.annotation && typeof row.annotation === 'string') ? row.annotation : '');
csvContent += line + '\\n';
}
var blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' });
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
reader.onload = function(evt) { self.processImportedPoints(self.parseMetricContent(evt.target.result), importJsonBtn, e); };
reader.readAsText(file);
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
reader.readAsText(file);
});
}
var importRetroBtn = document.getElementById('importRetroEventsBtn'), importRetroIcon = document.getElementById('importRetroEventsBtnIcon'), importRetroLabel = document.getElementById('importRetroEventsBtnLabel'), importRetroErr = document.getElementById('importRetroEventsError');
if (importRetroBtn && self.apiImportEventsPath) {
importRetroBtn.addEventListener('click', async function(e) {
if (e) { e.preventDefault(); e.stopPropagation(); }
importRetroBtn.disabled = true;
if (importRetroErr) { importRetroErr.style.display = 'none'; importRetroErr.textContent = ''; }
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-arrows-rotate rc-icon-spin';
(importRetroLabel || importRetroBtn).textContent = 'Starting backfill...';
var pollStopped = false, pollBusy = false, pollTimer = null;
if (self.apiImportEventsStatusPath) {
pollTimer = setInterval(async function() {
if (pollStopped || pollBusy) return;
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
} catch (ep) {} finally {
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
window._rcDateFileCache = {};
if (data.dataRevision) self.dataRevision = Number(data.dataRevision) || ((self.dataRevision || 1) + 1);
else if (daysUpdated > 0) self.dataRevision = (Number(self.dataRevision) || 1) + 1;
var kw = document.getElementById('headerWeeklyStorageVal');
if (kw && data.weeklyStorage) kw.textContent = String(data.weeklyStorage);
var countFmt = self.formatNumber ? self.formatNumber(count) : String(count);
if (data.noMetricFiles && (!self.availableDates || self.availableDates.length === 0)) {
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-circle-info';
(importRetroLabel || importRetroBtn).textContent = 'No metric files yet';
} else {
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-check';
(importRetroLabel || importRetroBtn).textContent = count > 0
? ('✓ Backfilled ' + countFmt + ' ' + (count === 1 ? 'event' : 'events') + ' (' + daysUpdated + ' ' + (daysUpdated === 1 ? 'day' : 'days') + ')')
: '✓ Up to date (0 events added)';
}
} else {
var errDetail = (data && data.error) ? data.error : ('HTTP ' + resp.status);
if (importRetroIcon) importRetroIcon.className = 'p-button-icon p-button-icon-left fa-regular fa-triangle-exclamation';
(importRetroLabel || importRetroBtn).textContent = 'Backfill failed';
if (importRetroErr) { importRetroErr.textContent = 'Error: ' + errDetail; importRetroErr.style.display = 'block'; }
}
} catch (err) {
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
try { await fetch(self.apiClearPath, { method: 'POST' }); } catch (err) {}
window.location.reload();
}
});
});
}
}
"""
    }
}