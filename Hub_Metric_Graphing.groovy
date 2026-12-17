import groovy.transform.Field
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Field static ConcurrentHashMap<String, Map> MEMORY_CACHE = new ConcurrentHashMap<String, Map>()
@Field static ConcurrentHashMap<String, List<String>> WRITE_BUFFER = new ConcurrentHashMap<String, List<String>>()
@Field static ConcurrentHashMap<String, Map> BACKFILL_STATUS = new ConcurrentHashMap<String, Map>()
@Field static final String STATIC_BUNDLE_VERSION = "v84"
@Field static final Pattern LIB_MARKER_PATTERN = ~/ \/\/ library marker [A-Za-z0-9_.:-]+, line \d+/
@Field static final Pattern LINE_EDGE_WS_PATTERN = ~/(?m)^[ \t]+|[ \t]+$/
@Field static final Pattern BLANK_LINES_PATTERN = ~/\r?\n(?:\r?\n)+/
@Field static final Pattern METRIC_FILE_PATTERN = ~/^rc_hub_metrics_(\d{4}-\d{2}-\d{2})\.json(?:\.gz)?$/
@Field static final Pattern ISO_DATE_ONLY_PATTERN = ~/^\d{4}-\d{2}-\d{2}$/
@Field static final Pattern ISO_SEC_TZ_PATTERN = ~/^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})([+-]\d{4}|Z)$/
@Field static final Pattern ISO_FULL_PARSE_PATTERN = ~/^(\d{4})-(\d{2})-(\d{2})(?:[T\s](\d{2}):(\d{2}):(\d{2})(?:\.(\d{1,3}))?(Z|[+-]\d{2}:?\d{2})?)?$/
@Field static final Pattern SAFE_FILE_NAME_PATTERN = ~/^[a-zA-Z0-9_\-\.]+\.(json|csv)(?:\.gz)?$/
@Field static final Pattern UNSAFE_LABEL_CHARS_PATTERN = ~/[\r\n<>]/
@Field static final Pattern FW_VERSION_PATTERN = ~/^\d+\.\d+\.\d+(?:\.\d+)?$/
@Field static final Pattern MODE_NON_ALNUM_PATTERN = ~/[^a-z0-9\u00C0-\u024F]+/
@Field static final Pattern MODE_EDGE_UNDERSCORE_PATTERN = ~/^_+|_+$/
@Field static final Pattern LOG_TOKEN_REDACT_PATTERN = Pattern.compile('(?i)(access_token|editor_key|token|api_key|apikey|secret|password|authorization)=([^\\s&",;\']+)')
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
    description: "Diagnostic monitor with Dark/Light Theme Auto-Toggle, resilient Chart.js rendering, Metric-Embedded Event Annotations, native File Manager GZIP rollover, hardened endpoints, native Hubitat UI2 styling, and Child Graph Sub-Apps.",
    category: "Utility",
    version: "1.4.0",
    iconUrl: "",
    iconX2Url: "",
    installOnOpen: true,
    singleInstance: true,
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
    path("/api/toggleEnabled") { action: [POST: "handleApiToggleEnabled"] }
}

Boolean isDebugEnabled() {
    return (settings?.enableDebug == true)
}

String sanitizeLogMessage(String msg) {
    if (!msg) return ""
    String clean = LOG_TOKEN_REDACT_PATTERN.matcher(msg).replaceAll('$1=[REDACTED]')
    String curTok = state?.accessToken as String
    if (curTok && clean.contains(curTok)) {
        clean = clean.replace(curTok, "[REDACTED]")
    }
    String curEdKey = state?.editorKey as String
    if (curEdKey && clean.contains(curEdKey)) {
        clean = clean.replace(curEdKey, "[REDACTED]")
    }
    return clean
}

void debugLog(String msg) {
    if (isDebugEnabled()) {
        log.debug("[Hub Metric Graphing #${app.id}] ${sanitizeLogMessage(msg)}")
    }
}

void warnLog(String msg) {
    log.warn("[Hub Metric Graphing #${app.id}] ${sanitizeLogMessage(msg)}")
}

void errorLog(String msg) {
    log.error("[Hub Metric Graphing #${app.id}] ${sanitizeLogMessage(msg)}")
}

void logsOff() {
    log.info("[Hub Metric Graphing #${app.id}] Debug logging automatically disabled after 30 minutes.")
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

void ensureParentTokens() {
    if (!state.accessToken) {
        try {
            createAccessToken()
        } catch (Exception e) {
            warnLog("Failed to generate OAuth token (verify OAuth is enabled in Apps Code): ${e.message}")
        }
    }
    if (!state.editorKey) {
        state.editorKey = UUID.randomUUID().toString().replace("-", "")
    }
}

Boolean isParentEditorKeyValid(String providedKey) {
    ensureParentTokens()
    return isTokenMatch(state.editorKey as String, providedKey)
}

Boolean isSafeFilename(String fileName) {
    return (fileName != null && !fileName.contains("..") && (fileName ==~ SAFE_FILE_NAME_PATTERN))
}

Boolean isMetricFilename(String fileName) {
    return (fileName != null && (fileName ==~ METRIC_FILE_PATTERN))
}

void appButtonHandler(String btn) {
    if (btn == "regenerateTokenBtn") {
        try {
            state.accessToken = null
            state.editorKey = UUID.randomUUID().toString().replace("-", "")
            createAccessToken()
            getChildApps()?.each { child ->
                try {
                    child.regenerateChildToken()
                } catch (Exception ce) {
                    warnLog("Failed to regenerate token on child Graph #${child?.id}: ${ce.message}")
                }
            }
            MEMORY_CACHE.remove("childViewsSummary")
            getChildViewsSummaryMap(true)
            debugLog("OAuth token revoked and regenerated for parent and all child sub-apps.")
        } catch (Exception e) {
            errorLog("Failed to regenerate token: ${e.message}")
        }
    }
}

@Field static final List<Map> METRIC_COLLECTION_CATALOG = [
    [key: "cpuAvg",      setting: "trackCpuAvg",       title: "5 min. CPU Average (%)",            icon: "fa-microchip"],
    [key: "dbSize",      setting: "trackDatabaseSize", title: "Database Size (MB)",                icon: "fa-database"],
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

String getHubTempScale() {
    String s = (location?.temperatureScale ?: "C").toString().trim().toUpperCase()
    return (s == "F") ? "F" : "C"
}

String getHubTimeFormat() {
    String tf = ""
    try {
        tf = (location?.getTimeFormat() ?: "24").toString().trim()
    } catch (Exception ignored) {
        tf = "24"
    }
    return (tf == "12" || tf.contains("12") || tf.toLowerCase().contains("a")) ? "12" : "24"
}

String formatHubTimestamp(long epochMs) {
    TimeZone tz = location?.timeZone ?: TimeZone.getDefault()
    String pattern = (getHubTimeFormat() == "12") ? "yyyy-MM-dd h:mm a" : "yyyy-MM-dd HH:mm"
    return new Date(epochMs).format(pattern, tz)
}

List<Map> getLocalizedMetricCollectionCatalog() {
    String scale = getHubTempScale()
    return METRIC_COLLECTION_CATALOG.collect { Map m ->
        if (m.key == "temp") {
            Map copy = new LinkedHashMap(m)
            copy.title = "Hub Temperature (°${scale})"
            return copy
        }
        return m
    }
}

Map<String, String> buildActiveMetricOptions() {
    String tempScale = getHubTempScale()
    Map<String, String> metricOptions = new LinkedHashMap<String, String>()
    if (settings?.trackCpuAvg != false)        metricOptions["cpuAvg"]        = "5 min. CPU Average (%)"
    if (settings?.trackDatabaseSize != false)  metricOptions["dbSize"]        = "Database Size (MB)"
    if (settings?.trackDirectJava != false)    metricOptions["directJava"]    = "Direct Java (MB)"
    if (settings?.trackFreeJava != false)      metricOptions["freeJava"]      = "Free Java (MB)"
    if (settings?.trackFreeOs != false)        metricOptions["freeOs"]        = "Free OS (MB)"
    if (settings?.trackPacketLoss != false)    metricOptions["packetLoss"]    = "Gateway Packet Loss (%)"
    if (settings?.trackPingJitter != false)    metricOptions["pingJitter"]    = "Gateway Ping Jitter (ms)"
    if (settings?.trackGatewayPing != false)   metricOptions["gatewayPing"]   = "Gateway Ping Latency (ms)"
    if (settings?.trackTemperature != false)   metricOptions["temp"]          = "Hub Temperature (°${tempScale})"
    if (settings?.trackUptime != false)        metricOptions["uptime"]        = "Hub Uptime (Seconds)"
    if (settings?.trackStorageSize != false)   metricOptions["storageSize"]   = "Local Storage Utilization (MB)"
    if (settings?.trackTotalJava != false)     metricOptions["totalJava"]     = "Total Java (MB)"
    ensureStaticPrewarmScheduled(1)
    return metricOptions
}

String stripLibraryMarkers(String s) {
    return s ? LIB_MARKER_PATTERN.matcher(s).replaceAll("") : ""
}

String safeInlineJson(def obj) {
    return groovy.json.JsonOutput.toJson(obj)
        .replace("</", "<\\/")
        .replace("\u2028", "\\u2028")
        .replace("\u2029", "\\u2029")
}

String compactStaticAsset(String raw) {
    if (!raw) return ""
    String s = stripLibraryMarkers(raw)
    s = LINE_EDGE_WS_PATTERN.matcher(s).replaceAll("")
    s = BLANK_LINES_PATTERN.matcher(s).replaceAll("\n")
    return s.trim()
}

String getCachedStaticString(String cacheKey, Closure<String> generator) {
    String versionedKey = "${cacheKey}_${STATIC_BUNDLE_VERSION}"
    Map cached = MEMORY_CACHE.get(versionedKey)
    if (cached?.data instanceof String) {
        return (String) cached.data
    }
    String compacted = compactStaticAsset(generator.call() ?: "")
    int usIdx = cacheKey.indexOf("_")
    String prefix = (usIdx > 0) ? cacheKey.substring(0, usIdx + 1) : "${cacheKey}_"
    MEMORY_CACHE.keySet().removeIf { String k -> k != null && k.startsWith(prefix) && k != versionedKey }
    MEMORY_CACHE.put(versionedKey, [time: now(), data: compacted])
    return compacted
}

Boolean isStaticCacheWarm() {
    String modeSuffix = getModeAnnotationCatalogEntries().keySet().join("_")
    return MEMORY_CACHE.containsKey("criticalAntiFoucCss_${STATIC_BUNDLE_VERSION}") &&
           MEMORY_CACHE.containsKey("configPageBundleJs_${STATIC_BUNDLE_VERSION}") &&
           MEMORY_CACHE.containsKey("combinedParentCssBlock_${STATIC_BUNDLE_VERSION}") &&
           MEMORY_CACHE.containsKey("parentDashboardBundleJs_${modeSuffix}_${STATIC_BUNDLE_VERSION}")
}

void scheduleStaticPrewarm(int delaySec = 1) {
    MEMORY_CACHE.put("__prewarm_queued_${STATIC_BUNDLE_VERSION}", [time: now(), data: true])
    runIn(Math.max(delaySec, 1), "prewarmStaticCaches", [overwrite: true])
}

void ensureStaticPrewarmScheduled(int delaySec = 1) {
    if (!isStaticCacheWarm() && MEMORY_CACHE.putIfAbsent("__prewarm_queued_${STATIC_BUNDLE_VERSION}", [time: now(), data: true]) == null) {
        try {
            runIn(Math.max(delaySec, 1), "prewarmStaticCaches", [overwrite: true])
        } catch (Exception ignored) {
            MEMORY_CACHE.remove("__prewarm_queued_${STATIC_BUNDLE_VERSION}")
        }
    }
}

void prewarmStaticCaches() {
    try {
        getCriticalAntiFoucCss()
        getAppTopbarHtml()
        getCombinedParentCssBlock()
        getSharedDataAndLiveJs()
        getStaticBottomAccordionsAndModalHtml()
        getParentDashboardBundleJs()
        getConfigPageCssBlock()
        getConfigPageBundleJs()
        renderInlineRetentionValidation()
        reconcileChildViewsSummary()
        def children = getChildApps()
        if (children) {
            children[0]?.prewarmChildStaticCaches()
        }
        debugLog("Background static cache & Child View class prewarm completed.")
    } catch (Exception e) {
        MEMORY_CACHE.remove("__prewarm_queued_${STATIC_BUNDLE_VERSION}")
        debugLog("Static cache prewarm skipped: ${e.message}")
    }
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
        MEMORY_CACHE.remove("histDayGran_5_${dateStr}")
        MEMORY_CACHE.remove("histDayGran_15_${dateStr}")
        MEMORY_CACHE.remove("histDayGran_60_${dateStr}")
        return
    }
    List<String> keys = new ArrayList<String>(MEMORY_CACHE.keySet())
    keys.each { String k ->
        if (k != null && (k.startsWith("histDayText_") || k.startsWith("histDayGran_"))) {
            MEMORY_CACHE.remove(k)
        }
    }
}

void cacheHistoricalDownsampledText(String cacheKey, String content) {
    if (!cacheKey || !content) return
    long nowTime = now()
    MEMORY_CACHE.put(cacheKey, [time: nowTime, data: content])
    List<Map.Entry<String, Map>> granEntries = []
    MEMORY_CACHE.entrySet().each { entry ->
        if (entry.key != null && entry.key.startsWith("histDayGran_")) {
            granEntries << entry
        }
    }
    if (granEntries.size() > 90) {
        granEntries.sort { a, b -> ((a.value?.time ?: 0L) as Long) <=> ((b.value?.time ?: 0L) as Long) }
        int toRemove = granEntries.size() - 90
        for (int i = 0; i < toRemove; i++) {
            MEMORY_CACHE.remove(granEntries[i].key)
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
    return getCachedStaticString("criticalAntiFoucCss") {
        '''
:root, [data-theme="light"], [data-hubitat-theme="light"] {
  --bg-primary: var(--surface-card, #ffffff);
  --surface-overlay-fb: var(--surface-overlay, var(--surface-card, #ffffff));
  --text-primary: var(--text-color, #212529);
  --text-secondary: var(--text-color-secondary, #6c757d);
  --border-color: var(--surface-border, #dee2e6);
  --th-sticky-bg: #f8f9fa;
  --th-sticky-hover-bg: #eef0f4;
  --th-sticky-sorted-bg: color-mix(in srgb, var(--primary-color, #3f51b5) 12%, #ffffff);
}
[data-theme="dark"], [data-hubitat-theme="dark"] {
  --bg-primary: var(--surface-card, #1e1e24);
  --surface-overlay-fb: var(--surface-overlay, var(--surface-card, #1e1e24));
  --text-primary: var(--text-color, #dedede);
  --text-secondary: var(--text-color-secondary, #9ca3af);
  --border-color: var(--surface-border, #383842);
  --th-sticky-bg: #26262e;
  --th-sticky-hover-bg: #2f2f3a;
  --th-sticky-sorted-bg: color-mix(in srgb, var(--primary-color, #818cf8) 20%, #1e1e24);
}
.mdl-card { min-height: unset !important; height: auto !important; background: transparent !important; border: none !important; box-shadow: none !important; padding: 0 !important; margin: 0 !important; width: 100% !important; max-width: 100% !important; overflow: visible !important; }
.mdl-card__supporting-text, .mdl-grid:not(.rc-config-section-card) { padding: 0 !important; margin: 0 !important; width: 100% !important; max-width: 100% !important; box-sizing: border-box !important; overflow: visible !important; }
.page-content, .content, .mdl-layout__content { padding-top: 0 !important; margin-top: 0 !important; }
.mdl-cell, [class*="mdl-cell--"] { padding-left: 0 !important; padding-right: 0 !important; margin: 0 !important; width: 100% !important; max-width: 100% !important; box-sizing: border-box !important; overflow: visible !important; }
div[style*="pre-wrap"] { white-space: normal !important; }
.native-config-hidden, a[href*="configPage"]:not(#topGearConfigBtn):not(#openConfigPageBtn), button[name*="toConfigPage"], button[name*="configPage"]:not(#topGearConfigBtn):not(#openConfigPageBtn), input[name*="toConfigPage"], .mdl-cell:has(a[href*="configPage"]:not(#topGearConfigBtn):not(#openConfigPageBtn)):not(:has(#dataCollectionProxyCard)), .mdl-cell:has([name*="toConfigPage"]):not(:has(#dataCollectionProxyCard)) { display: none !important; visibility: hidden !important; height: 0 !important; margin: 0 !important; padding: 0 !important; }
.rc-help-popup { visibility: hidden; opacity: 0; pointer-events: none; position: absolute; }
.rc-modal-overlay:not(.rc-modal-open) { display: none !important; }
'''
    }
}

Map buildSlimChildViewSummaryEntry(Long childId, String fallbackLabel, Map cfg) {
    Map src = cfg ?: [:]
    Map entry = [
        id              : childId,
        label           : (src.label ?: fallbackLabel ?: "Graph #${childId}").toString(),
        installCommitted: (src.installCommitted == true),
        metrics         : (src.metrics instanceof List) ? new ArrayList((List) src.metrics) : [],
        preset          : (src.preset ?: "month").toString(),
        granularity     : (src.granularity ?: "60").toString(),
        smoothing       : (src.smoothing ?: "off").toString(),
        yScale          : (src.yScale ?: "adjusted").toString(),
        annotation      : (src.annotation ?: "true").toString(),
        showTitles      : (src.showTitles ?: "true").toString(),
        showStats       : (src.showStats ?: "true").toString(),
        theme           : (src.theme ?: "auto").toString(),
        cols            : (src.cols ?: "1").toString(),
        height          : (src.height ?: "320px").toString(),
        zoom            : (src.zoom ?: "false").toString(),
        syncScrub       : (src.syncScrub ?: "true").toString()
    ]
    if (entry.preset == "custom") {
        if (src.fromDate) entry.fromDate = src.fromDate.toString()
        if (src.toDate) entry.toDate = src.toDate.toString()
    }
    if (src.labels instanceof Map && !((Map) src.labels).isEmpty()) {
        entry.labels = new LinkedHashMap((Map) src.labels)
    }
    if (src.annVis instanceof Map) {
        Map hiddenAnns = new LinkedHashMap()
        ((Map) src.annVis).each { k, v ->
            if (v == false || v?.toString() == "false") hiddenAnns[k.toString()] = false
        }
        if (!hiddenAnns.isEmpty()) entry.annVis = hiddenAnns
    }
    if (src.annLabels instanceof Map && !((Map) src.annLabels).isEmpty()) {
        entry.annLabels = new LinkedHashMap((Map) src.annLabels)
    }
    return entry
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
            Map restored = new LinkedHashMap()
            ((Map) state.childViewsSummary).each { k, v ->
                if (v instanceof Map) {
                    Long cid = null
                    try { cid = (v.id != null ? v.id.toString() : k.toString()).toLong() } catch (Exception ignored) {}
                    restored[k.toString()] = (cid != null) ? buildSlimChildViewSummaryEntry(cid, v.label?.toString(), (Map) v) : new LinkedHashMap((Map) v)
                }
            }
            MEMORY_CACHE.put("childViewsSummary", [time: now(), data: restored])
            return restored
        }
    }
    Map result = [:]
    try {
        getChildApps()?.each { child ->
            Map cfg = child.getEffectiveConfig() ?: [:]
            result[child.id.toString()] = buildSlimChildViewSummaryEntry(child.id as Long, child.label, cfg)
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
    Map entry = buildSlimChildViewSummaryEntry(childId, cfg.label?.toString(), cfg)
    if (summary[idStr] == entry) {
        return
    }
    summary[idStr] = entry
    state.childViewsSummary = summary
    MEMORY_CACHE.put("childViewsSummary", [time: now(), data: summary])
}

Boolean isParentUninstalling() {
    return state?.parentUninstalling == true
}

void removeCachedChildViewEntry(Long childId) {
    if (childId == null || isParentUninstalling()) return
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
                Map existing = (cachedMap[idStr] instanceof Map) ? (Map) cachedMap[idStr] : null
                if (existing != null) {
                    String liveLabel = child.label ?: (existing.label ?: "Graph #${child.id}").toString()
                    Map slimExisting = buildSlimChildViewSummaryEntry(child.id as Long, liveLabel, existing + [label: liveLabel])
                    if (slimExisting != existing) {
                        changed = true
                    }
                    reconciled[idStr] = slimExisting
                } else {
                    Map cfg = child.getEffectiveConfig() ?: [:]
                    reconciled[idStr] = buildSlimChildViewSummaryEntry(child.id as Long, child.label, cfg)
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

Map getChildSharedJsBlocks() {
    return [
        jsPrelude    : getSharedJsPrelude(),
        dataAndLiveJs: getSharedDataAndLiveJs()
    ]
}

Map getSubAppBootstrapData(Long childId = null, Map cfg = null, Boolean includeFallbackBundles = false) {
    if (childId != null && cfg != null && !hasCachedChildViewsSummary()) {
        updateCachedChildViewEntry(childId, cfg)
    }
    if (!isStaticCacheWarm()) {
        ensureStaticPrewarmScheduled(1)
    }
    List<String> fileList = getActualHubFiles()
    Map<String, Map> modeCat = getModeAnnotationCatalogEntries()
    return [
        parentId               : app.id.toString(),
        dataRevision           : getDataRevision(),
        staticVersion          : STATIC_BUNDLE_VERSION,
        hubTimeZone            : ((location.timeZone ?: TimeZone.getDefault()).ID ?: "UTC").toString().replace("'", ""),
        hubTempScale           : getHubTempScale(),
        hubTimeFormat          : getHubTimeFormat(),
        metricOptions          : buildActiveMetricOptions(),
        fileList               : fileList,
        availableDates         : getStoredDates(false, fileList),
        liveMetrics            : fetchCurrentMetricValues(),
        pendingLines           : getBufferedLinesForToday(),
        collectionDisabled     : isAppDisabled(),
        rememberChildAccordions: isRememberChildAccordionsEnabled(),
        headLinks              : getSharedUi2HeadLinks(),
        criticalCss            : getCriticalAntiFoucCss(),
        cssBlock               : includeFallbackBundles ? getCombinedParentCssBlock() : "",
        jsPrelude              : includeFallbackBundles ? getSharedJsPrelude() : "",
        dataAndLiveJs          : includeFallbackBundles ? getSharedDataAndLiveJs() : "",
        modeCacheSuffix        : modeCat.keySet().join("_")
    ]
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
            def childApp = addChildApp("rcHubMetricGraph", "Hub Metric Graphing Graph", "All metrics", [:])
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
        warnLog("Failed to auto-create initial 'All metrics' Child Sub-App: ${e.message}")
    }
}

void installed() {
    debugLog("installed() called.")
    state.installCommitted = true
    ensureParentTokens()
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
    ensureParentTokens()
    unschedule()
    unsubscribe()
    initialize()
}

void uninstalled() {
    debugLog("uninstalled() called.")
    try { state.parentUninstalling = true } catch (Exception e) { debugLog("Uninstall flag note: ${e.message ?: e.class.simpleName}") }
    try { unschedule() } catch (Exception e) { debugLog("Uninstall unschedule note: ${e.message ?: e.class.simpleName}") }
    try { unsubscribe() } catch (Exception e) { debugLog("Uninstall unsubscribe note: ${e.message ?: e.class.simpleName}") }
    try { flushWriteBuffer() } catch (Exception e) { debugLog("Uninstall flushWriteBuffer note: ${e.message ?: e.class.simpleName}") }
    try { removeAllInUseGlobalVar() } catch (Exception e) { debugLog("Uninstall globalVar note: ${e.message ?: e.class.simpleName}") }
    try {
        new ArrayList(getChildApps() ?: []).each { def ch ->
            if (ch?.id != null) deleteChildApp(ch.id as Long)
        }
    } catch (Exception e) { debugLog("Uninstall childApps note: ${e.message ?: e.class.simpleName}") }
    try {
        new ArrayList(getChildDevices() ?: []).each { def dev ->
            if (dev?.deviceNetworkId) deleteChildDevice(dev.deviceNetworkId.toString())
        }
    } catch (Exception e) { debugLog("Uninstall childDevices note: ${e.message ?: e.class.simpleName}") }
    unschedule()
    MEMORY_CACHE.clear()
    WRITE_BUFFER.clear()
    BACKFILL_STATUS.clear()
    try { state.clear() } catch (Exception e) { debugLog("Uninstall state note: ${e.message ?: e.class.simpleName}") }
}

void initialize() {
    debugLog("initialize() started.")
    ensureParentTokens()
    flushWriteBuffer()
    MEMORY_CACHE.clear()
    if (state.knownDates == null) state.knownDates = []
    if (state.pendingAnnotations == null) state.pendingAnnotations = []
    if (state.nextViewId == null) state.nextViewId = 1

    subscribe(location, "systemStart", "handleSystemStart")
    scheduleStaticPrewarm(1)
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
    String timeLabel = formatHubTimestamp(nowTime)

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
    MEMORY_CACHE.remove("__prewarm_queued_${STATIC_BUNDLE_VERSION}")
    MEMORY_CACHE.remove("lastMetaAnnotationCheck")
    scheduleStaticPrewarm(10)
    runIn(30, "nightlyGzipCleanup")
}

void handleCloudBackup(evt) {
    long nowTime = now()
    String timeLabel = formatHubTimestamp(nowTime)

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
    names.sort { a, b -> nordicSortKey(a) <=> nordicSortKey(b) }
    return names
}

String nordicSortKey(def raw) {
    String s = (raw ?: "").toString().toLowerCase()
    if (s.indexOf((int) 0x00E6) < 0 && s.indexOf((int) 0x00F8) < 0 && s.indexOf((int) 0x00E5) < 0) return s
    return s.replace("\u00E6", "\uE001").replace("\u00F8", "\uE002").replace("\u00E5", "\uE003")
}

String toModeAnnotationKey(String modeName) {
    String slug = MODE_NON_ALNUM_PATTERN.matcher((modeName ?: "").toString().trim().toLowerCase()).replaceAll("_")
    slug = MODE_EDGE_UNDERSCORE_PATTERN.matcher(slug).replaceAll("")
    return "mode_${slug ?: 'default'}"
}

Map<String, Map> getModeAnnotationCatalogEntries() {
    long nowTime = now()
    Map cached = MEMORY_CACHE.get("modeAnnotationCatalog")
    if (cached?.data instanceof Map && (nowTime - ((cached.time ?: 0L) as Long)) < 60000L) {
        return (Map<String, Map>) cached.data
    }
    Map<String, Map> entries = new LinkedHashMap<String, Map>()
    List<String> modes = getHubModeNames()
    List<String> fallbackPalette = ["#0dcaf0", "#fd7e14", "#6f42c1", "#20c997", "#0d6efd", "#e83e8c"]
    int idx = 0
    modes.each { String mName ->
        String key = toModeAnnotationKey(mName)
        String lower = mName.toLowerCase()
        String color = fallbackPalette[idx % fallbackPalette.size()]
        String icon = "fa-house-night"
        if (lower.contains("day")) { color = "#0dcaf0"; icon = "fa-sun" }
        else if (lower.contains("evening") || lower.contains("dusk") || lower.contains("sunset")) { color = "#fd7e14"; icon = "fa-clock" }
        else if (lower.contains("night") || lower.contains("sleep")) { color = "#6f42c1"; icon = "fa-moon" }
        else if (lower.contains("away") || lower.contains("vacation")) { color = "#20c997"; icon = "fa-location-dot" }
        entries[key] = [label: "mode = ${mName}", color: color, icon: icon]
        idx++
    }
    MEMORY_CACHE.put("modeAnnotationCatalog", [time: nowTime, data: entries])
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
    String timeLabel = formatHubTimestamp(nowTime)
    String modeKey = toModeAnnotationKey(modeVal)
    Map<String, Map> modeCat = getModeAnnotationCatalogEntries()
    if (!modeCat.containsKey(modeKey)) {
        MEMORY_CACHE.remove("modeAnnotationCatalog")
        modeCat = getModeAnnotationCatalogEntries()
    }
    String modeColor = (modeCat[modeKey]?.color ?: "#0dcaf0").toString()
    debugLog("Location mode changed to '${modeVal}' at ${timeLabel}. Adding mode annotation (${modeKey}).")
    addHubAnnotation(nowTime, timeLabel, "mode = ${modeVal}", modeKey, modeColor)
}

void checkFirmwareUpdate() {
    String currentVersion = location.hub?.firmwareVersionString ?: ""
    if (currentVersion && state.lastFirmwareVersion && state.lastFirmwareVersion != currentVersion) {
        long nowTime = now()
        String timeLabel = formatHubTimestamp(nowTime)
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
        if (MEMORY_CACHE.get("lastEvalNetConfigJson")?.data == trimmed) return
        def parsed = new groovy.json.JsonSlurper().parseText(trimmed)
        if (!(parsed instanceof Map)) return

        if (parsed.containsKey("hasEthernet") && parsed.hasEthernet != null) {
            Boolean currentEth = Boolean.parseBoolean(parsed.hasEthernet.toString())
            if (state.lastHasEthernet != null && (state.lastHasEthernet as Boolean) != currentEth) {
                String ethLabel = currentEth ? "ethernet = on" : "ethernet = off"
                String ethColor = currentEth ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, ethLabel, "network", ethColor)
            }
            if (state.lastHasEthernet != currentEth) state.lastHasEthernet = currentEth
        }

        if (parsed.containsKey("hasWifi") && parsed.hasWifi != null) {
            Boolean currentWifi = Boolean.parseBoolean(parsed.hasWifi.toString())
            if (state.lastHasWifi != null && (state.lastHasWifi as Boolean) != currentWifi) {
                String wifiLabel = currentWifi ? "wifi = on" : "wifi = off"
                String wifiColor = currentWifi ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, wifiLabel, "network", wifiColor)
            }
            if (state.lastHasWifi != currentWifi) state.lastHasWifi = currentWifi
        }
        MEMORY_CACHE.put("lastEvalNetConfigJson", [time: nowTime, data: trimmed])
    } catch (Exception e) {
        debugLog("evaluateNetworkConfigAnnotations error: ${e.message}")
    }
}

void evaluateHubDataAnnotations(String hubDataJson, long nowTime, String timeLabel) {
    if (!hubDataJson) return
    try {
        String trimmed = hubDataJson.trim()
        if (!trimmed.startsWith("{")) return
        if (MEMORY_CACHE.get("lastEvalHubDataJson")?.data == trimmed) return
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
            if (state.lastZigbeeOn != currentZigbeeOn) state.lastZigbeeOn = currentZigbeeOn
        }

        if (baseModel.containsKey("zwaveStatus") && baseModel.zwaveStatus != null) {
            Boolean currentZwaveOn = !Boolean.parseBoolean(baseModel.zwaveStatus.toString())
            if (state.lastZwaveOn != null && (state.lastZwaveOn as Boolean) != currentZwaveOn) {
                String zwLabel = currentZwaveOn ? "zwave = on" : "zwave = off"
                String zwColor = currentZwaveOn ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, zwLabel, "radio", zwColor)
            }
            if (state.lastZwaveOn != currentZwaveOn) state.lastZwaveOn = currentZwaveOn
        }

        // In /hub2/hubData baseModel, matterOnline is "true" when Matter is online/on and "false" when offline/off
        if (baseModel.containsKey("matterOnline") && baseModel.matterOnline != null) {
            Boolean currentMatterOn = Boolean.parseBoolean(baseModel.matterOnline.toString())
            if (state.lastMatterOn != null && (state.lastMatterOn as Boolean) != currentMatterOn) {
                String mtLabel = currentMatterOn ? "matter = on" : "matter = off"
                String mtColor = currentMatterOn ? "#198754" : "#fd7e14"
                addHubAnnotation(nowTime, timeLabel, mtLabel, "radio", mtColor)
            }
            if (state.lastMatterOn != currentMatterOn) state.lastMatterOn = currentMatterOn
        }
        MEMORY_CACHE.put("lastEvalHubDataJson", [time: nowTime, data: trimmed])
    } catch (Exception e) {
        debugLog("evaluateHubDataAnnotations error: ${e.message}")
    }
}

void evaluateLocalBackupsAnnotations(String localBackupsJson, long nowTime, String timeLabel) {
    if (!localBackupsJson) return
    try {
        String trimmed = localBackupsJson.trim()
        if (!trimmed.startsWith("[")) return
        if (MEMORY_CACHE.get("lastEvalLocalBackupsJson")?.data == trimmed) return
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
            if (state.lastLocalBackupKey != latestKey) state.lastLocalBackupKey = latestKey
        }
        MEMORY_CACHE.put("lastEvalLocalBackupsJson", [time: nowTime, data: trimmed])
    } catch (Exception e) {
        debugLog("evaluateLocalBackupsAnnotations error: ${e.message}")
    }
}

void addHubAnnotation(long epoch, String timeLabel, String label, String type, String color) {
    if (isAppDisabled()) return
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

Boolean isLoopbackHtmlOrLoginBody(String str) {
    if (!str) return false
    String lower = str.take(256).toLowerCase()
    return lower.contains("<!doctype html") || lower.contains("<html") || lower.contains("action=\"/login\"") || lower.contains("action='/login'")
}

void warnLoopbackAuthBlockedOnce(String endpointLabel, def statusCode) {
    long nowTime = now()
    Map prev = MEMORY_CACHE.get("lastLoopbackAuthWarn")
    if (prev == null || (nowTime - ((prev.time ?: 0L) as Long)) >= 3600000L) {
        MEMORY_CACHE.put("lastLoopbackAuthWarn", [time: nowTime, data: true])
        warnLog("Loopback diagnostic endpoint '${endpointLabel}' returned login/auth response (HTTP ${statusCode ?: '200 HTML'}); check Hub Login Security settings if hub metrics stop updating.")
    }
}

String fetchEndpoint(String path, long ttlMs = 15000) {
    long nowTime = now()
    Map cached = MEMORY_CACHE.get(path)
    if (cached != null && (nowTime - (cached.time as Long)) < ttlMs) {
        return cached.data as String
    }

    try {
        Map reqParams = [uri: "http://127.0.0.1:8080${path}", timeout: 3, textParser: true, ignoreSSLIssues: true]
        String result = null
        httpGet(reqParams) { resp ->
            if (resp && resp.data) {
                String str = resp.data.toString().trim()
                if (!isLoopbackHtmlOrLoginBody(str)) {
                    result = str
                } else {
                    warnLoopbackAuthBlockedOnce(path, resp.status)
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

def handleApiListViews() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([
        success: true,
        savedViews: reconcileChildViewsSummary()
    ]))
}

def handleApiSaveView() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    Map reqData = null
    Boolean jsonMalformed = false
    try {
        def parsed = request?.JSON
        if (parsed instanceof Map) reqData = (Map) parsed
    } catch (Exception ex) {
        jsonMalformed = true
        debugLog("Malformed JSON on /api/views/save: ${ex.message}")
    }
    String edKey = (params.editor_key ?: reqData?.editor_key) as String
    if (!isParentEditorKeyValid(edKey)) {
        warnLog("Rejected forbidden /api/views/save request (invalid or missing editor_key).")
        return render(status: 403, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Forbidden"}')
    }
    if (jsonMalformed) {
        return render(status: 400, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Malformed JSON request body."}')
    }
    try {
        if (state.nextViewId == null) state.nextViewId = 1
        int viewNum = (state.nextViewId as Integer)
        state.nextViewId = viewNum + 1

        def childApp = addChildApp("rcHubMetricGraph", "Hub Metric Graphing Graph", "Graph #${viewNum}", [:])
        Map viewConfig = childApp.saveViewConfigFromParent(reqData, viewNum)
        updateCachedChildViewEntry(childApp.id as Long, viewConfig)

        debugLog("Created Child Sub-App '${viewConfig.label}' with Hubitat App ID #${childApp.id}")
        return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([
            success: true,
            id: childApp.id,
            savedViews: getChildViewsSummaryMap(false)
        ]))
    } catch (Exception e) {
        errorLog("handleApiSaveView exception: ${e.message}")
        return render(status: 400, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([
            success: false,
            error: "Failed to create Graph. Please verify 'Hub Metric Graphing Graph' is installed and OAuth-enabled in Apps Code."
        ]))
    }
}

def handleApiDeleteView() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    Map reqData = null
    Boolean jsonMalformed = false
    try {
        def parsed = request?.JSON
        if (parsed instanceof Map) reqData = (Map) parsed
    } catch (Exception ex) {
        jsonMalformed = true
        debugLog("Malformed JSON on /api/views/delete: ${ex.message}")
    }
    String edKey = (params.editor_key ?: reqData?.editor_key) as String
    if (!isParentEditorKeyValid(edKey)) {
        warnLog("Rejected forbidden /api/views/delete request (invalid or missing editor_key).")
        return render(status: 403, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Forbidden"}')
    }
    if (jsonMalformed) {
        return render(status: 400, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Malformed JSON request body."}')
    }
    try {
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
        return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([
            success: true,
            savedViews: getChildViewsSummaryMap(false)
        ]))
    } catch (Exception e) {
        errorLog("handleApiDeleteView exception: ${e.message}")
        return render(status: 400, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false]))
    }
}

def handleApiToggleEnabled() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Unauthorized"}')
    }
    Map reqData = [:]
    Boolean jsonMalformed = false
    try {
        def parsed = request?.JSON
        if (parsed instanceof Map) reqData = (Map) parsed
    } catch (Exception ex) {
        jsonMalformed = true
        debugLog("Malformed JSON on /api/toggleEnabled: ${ex.message}")
    }
    String edKey = (params.editor_key ?: reqData?.editor_key) as String
    if (!isParentEditorKeyValid(edKey)) {
        warnLog("Rejected forbidden /api/toggleEnabled request (invalid or missing editor_key).")
        return render(status: 403, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Forbidden"}')
    }
    if (jsonMalformed) {
        return render(status: 400, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Malformed JSON request body."}')
    }
    try {
        Boolean hubDisabled = (app.hasProperty("disabled") && app.disabled == true)
        Boolean curEnabled = (settings?.enableCollection != false) && !hubDisabled
        Boolean nextEnabled = (reqData.enabled != null) ? (reqData.enabled == true) : !curEnabled
        app.updateSetting("enableCollection", [value: nextEnabled ? "true" : "false", type: "bool"])
        Boolean effectiveEnabled = nextEnabled && !hubDisabled
        if (!effectiveEnabled) {
            flushWriteBuffer()
            unschedule("takeMeasurement")
            unschedule("nightlyGzipCleanup")
            log.info("[Hub Metric Graphing #${app.id}] Data collection disabled (via UI).")
        } else {
            schedule("0 * * ? * *", "takeMeasurement")
            schedule("0 2 0 * * ?", "nightlyGzipCleanup")
            runIn(1, "takeMeasurement")
            log.info("[Hub Metric Graphing #${app.id}] Data collection enabled (via UI).")
        }
        return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([
            success    : true,
            enabled    : effectiveEnabled,
            paused     : !effectiveEnabled,
            hubDisabled: hubDisabled
        ]))
    } catch (Exception e) {
        errorLog("handleApiToggleEnabled exception: ${e.message}")
        return render(status: 400, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false, error: "Failed to toggle data collection."]))
    }
}

Map fetchCurrentMetricValues() {
    Map metrics = [
        freeOs: 0.0, cpuAvg: 0.0, totalJava: 0.0, freeJava: 0.0,
        directJava: 0.0, dbSize: 0.0, storageSize: 0.0,
        gatewayPing: 0.0, packetLoss: 0.0, pingJitter: 0.0,
        uptime: 0, temp: 0.0, annotation: "", epoch: 0L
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
    ensureStaticPrewarmScheduled(2)
    if (isAppDisabled()) return

    long nowTime = now()
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    Date nowDate = new Date(nowTime)
    String dateKey = nowDate.format("yyyy-MM-dd", tz)
    String timestamp = formatHubTimestamp(nowTime)

    Map lastMetaCheck = MEMORY_CACHE.get("lastMetaAnnotationCheck")
    Boolean needMetaCheck = (lastMetaCheck == null || (nowTime - ((lastMetaCheck.time ?: 0L) as Long)) >= 290000L)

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
        expected: expectedCount,
        persisted: false
    ]

    if (expectedCount == 0) {
        persistMeasurementRecord(context)
        return
    }

    try {
        if (needMemory) asynchttpGet("handleAsyncMemoryResponse", [uri: "http://127.0.0.1:8080/hub/advanced/freeOSMemoryLast", timeout: 4, ignoreSSLIssues: true], context)
        if (needDb) asynchttpGet("handleAsyncDbResponse", [uri: "http://127.0.0.1:8080/hub/advanced/databaseSize", timeout: 4, ignoreSSLIssues: true], context)
        if (needTemp) asynchttpGet("handleAsyncTempResponse", [uri: "http://127.0.0.1:8080/hub/advanced/internalTempCelsius", timeout: 4, ignoreSSLIssues: true], context)
        if (needPing) asynchttpGet("handleAsyncPingResponse", [uri: "http://127.0.0.1:8080/hub/networkTest/ping/gateway", timeout: 5, ignoreSSLIssues: true], context)
        if (needNetConfig) asynchttpGet("handleAsyncNetworkConfigResponse", [uri: "http://127.0.0.1:8080/hub2/networkConfiguration", timeout: 4, textParser: true, ignoreSSLIssues: true], context)
        if (needHubData) asynchttpGet("handleAsyncHubDataResponse", [uri: "http://127.0.0.1:8080/hub2/hubData", timeout: 4, textParser: true, ignoreSSLIssues: true], context)
        if (needLocalBackups) asynchttpGet("handleAsyncLocalBackupsResponse", [uri: "http://127.0.0.1:8080/hub2/localBackups", timeout: 4, textParser: true, ignoreSSLIssues: true], context)
    } catch (Exception e) {
        debugLog("takeMeasurement: Async dispatch error: ${e.message}")
        finalizeMeasurementSync(context)
    }
}

String extractValidAsyncBody(response, String endpointLabel) {
    Integer st = response?.status as Integer
    if (st in [301, 302, 303, 307, 401, 403]) {
        warnLoopbackAuthBlockedOnce(endpointLabel, st)
        return null
    }
    if (response && st == 200 && response.data) {
        String txt = response.data.toString().trim()
        if (isLoopbackHtmlOrLoginBody(txt)) {
            warnLoopbackAuthBlockedOnce(endpointLabel, st)
            return null
        }
        return txt
    }
    debugLog("Async ${endpointLabel} endpoint returned status ${st}")
    return null
}

void handleAsyncMemoryResponse(response, Map context) {
    context.memoryText = extractValidAsyncBody(response, "/hub/advanced/freeOSMemoryLast")
    checkAsyncCompletion(context)
}

void handleAsyncDbResponse(response, Map context) {
    context.dbText = extractValidAsyncBody(response, "/hub/advanced/databaseSize")
    checkAsyncCompletion(context)
}

void handleAsyncTempResponse(response, Map context) {
    context.tempText = extractValidAsyncBody(response, "/hub/advanced/internalTempCelsius")
    checkAsyncCompletion(context)
}

void handleAsyncPingResponse(response, Map context) {
    context.pingText = extractValidAsyncBody(response, "/hub/networkTest/ping/gateway")
    checkAsyncCompletion(context)
}

void handleAsyncNetworkConfigResponse(response, Map context) {
    context.networkConfigText = extractValidAsyncBody(response, "/hub2/networkConfiguration")
    checkAsyncCompletion(context)
}

void handleAsyncHubDataResponse(response, Map context) {
    context.hubDataText = extractValidAsyncBody(response, "/hub2/hubData")
    checkAsyncCompletion(context)
}

void handleAsyncLocalBackupsResponse(response, Map context) {
    context.localBackupsText = extractValidAsyncBody(response, "/hub2/localBackups")
    checkAsyncCompletion(context)
}

synchronized Boolean claimMeasurementPersist(Map context) {
    if (context == null || context.persisted == true) return false
    context.persisted = true
    return true
}

synchronized Boolean isMeasurementAlreadyPersisted(Map context) {
    return (context == null || context.persisted == true)
}

synchronized void checkAsyncCompletion(Map context) {
    if (context == null || context.persisted == true) return
    context.completed = (context.completed ?: 0) + 1
    if (context.completed >= (context.expected ?: 0)) {
        persistMeasurementRecord(context)
    }
}

void finalizeMeasurementSync(Map context) {
    if (isMeasurementAlreadyPersisted(context)) return
    debugLog("Finalizing measurements synchronously...")
    if (context.needMemory != false && !context.memoryText) context.memoryText = fetchEndpoint("/hub/advanced/freeOSMemoryLast", 3000)
    if (context.needDb != false && !context.dbText) context.dbText = fetchEndpoint("/hub/advanced/databaseSize", 3000)
    if (context.needTemp != false && !context.tempText) context.tempText = fetchEndpoint("/hub/advanced/internalTempCelsius", 3000)
    if (context.needMetaCheck != false) {
        if (!context.networkConfigText) context.networkConfigText = fetchEndpoint("/hub2/networkConfiguration", 5000)
        if (!context.hubDataText) context.hubDataText = fetchEndpoint("/hub2/hubData", 5000)
        if (!context.localBackupsText) context.localBackupsText = fetchEndpoint("/hub2/localBackups", 5000)
    }
    persistMeasurementRecord(context)
}

void persistMeasurementRecord(Map context) {
    if (!claimMeasurementPersist(context)) return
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
        if (context.needMetaCheck && (context.networkConfigText || context.hubDataText || context.localBackupsText)) {
            MEMORY_CACHE.put("lastMetaAnnotationCheck", [time: nowTime, data: true])
        }

        Map prevLatest = (MEMORY_CACHE.get("latestMetrics")?.data instanceof Map)
            ? (Map) MEMORY_CACHE.get("latestMetrics").data
            : ((state.latestMetrics instanceof Map) ? (Map) state.latestMetrics : [:])

        Map compactEntry = [
            e: nowTime, u: 0,
            fo: ((prevLatest.freeOs ?: 0.0) as Double),
            ca: ((prevLatest.cpuAvg ?: 0.0) as Double),
            tj: ((prevLatest.totalJava ?: 0.0) as Double),
            fj: ((prevLatest.freeJava ?: 0.0) as Double),
            dj: ((prevLatest.directJava ?: 0.0) as Double),
            db: ((prevLatest.dbSize ?: 0.0) as Double),
            ls: ((prevLatest.storageSize ?: 0.0) as Double),
            gp: null, pl: null, pj: null,
            tp: ((prevLatest.temp ?: 0.0) as Double),
            a: ""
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

        String pingRawStr = (context.pingText != null) ? (context.pingText as String).trim() : null
        if (pingRawStr) {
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
            uptime     : compactEntry.u,
            temp       : compactEntry.tp,
            annotation : compactEntry.a ?: "",
            epoch      : nowTime
        ]
        if (compactEntry.gp != null) latestMap.gatewayPing = compactEntry.gp
        else if (prevLatest.gatewayPing != null) latestMap.gatewayPing = prevLatest.gatewayPing
        if (compactEntry.pl != null) latestMap.packetLoss = compactEntry.pl
        else if (prevLatest.packetLoss != null) latestMap.packetLoss = prevLatest.packetLoss
        if (compactEntry.pj != null) latestMap.pingJitter = compactEntry.pj
        else if (prevLatest.pingJitter != null) latestMap.pingJitter = prevLatest.pingJitter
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
        errorLog("persistMeasurementRecord exception: ${e.message}")
    }
}

#include rcHubMetricGraph.HubMetricGraphingDashboardUI
#include rcHubMetricGraph.HubMetricGraphingPageUI
#include rcHubMetricGraph.HubMetricGraphingStorage