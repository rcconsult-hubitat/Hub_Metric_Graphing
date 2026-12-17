import groovy.transform.Field
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.regex.Pattern

@Field static ConcurrentHashMap<String, String> CHILD_STATIC_CACHE = new ConcurrentHashMap<String, String>()
@Field static final String CHILD_STATIC_VERSION = "v63"
@Field static final Pattern LIB_MARKER_PATTERN = ~/ \/\/ library marker [A-Za-z0-9_.:-]+, line \d+/
@Field static final Pattern LINE_EDGE_WS_PATTERN = ~/(?m)^[ \t]+|[ \t]+$/
@Field static final Pattern BLANK_LINES_PATTERN = ~/\r?\n(?:\r?\n)+/
@Field static final Pattern HEIGHT_SETTING_PATTERN = ~/^(-?\d+(?:\.\d+)?)\s*(px|%|vh|rem|em)?$/
@Field static final Pattern HEX_COLOR_PATTERN = ~/^#[0-9a-fA-F]{6}$/
@Field static final Pattern MODE_KEY_PATTERN = ~/^mode_[a-z0-9_\u00C0-\u024F]+$/
@Field static final Pattern ISO_DATE_PATTERN = ~/^\d{4}-\d{2}-\d{2}$/
@Field static final Pattern UNSAFE_LABEL_CHARS_PATTERN = ~/[\r\n<>]/
@Field static final Pattern LOG_TOKEN_REDACT_PATTERN = Pattern.compile('(?i)(access_token|editor_key|token|api_key|apikey|secret|password|authorization)=([^\\s&",;\']+)')

definition(
    name: "Hub Metric Graphing Graph",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    parent: "rcHubMetricGraph:Hub Metric Graphing",
    description: "Child Graph sub-app for configuring, previewing, and rendering interactive Fullscreen and multi-graph SVG views for Hub Metric Graphing.",
    category: "Utility",
    version: "1.4.0",
    iconUrl: "",
    iconX2Url: "",
    installOnOpen: true,
    oauth: true
)

preferences {
    page(name: "childMainPage")
}

mappings {
    path("/fullscreen") { action: [GET: "renderCompactFullscreenEndpoint"] }
    path("/svg") { action: [GET: "renderCompactSvgEndpoint"] }
    path("/api/updateConfig") { action: [POST: "handleApiUpdateConfig"] }
    path("/api/file") { action: [GET: "handleApiGetMetricFile"] }
    path("/api/filesBatch") { action: [GET: "handleApiGetMetricFilesBatch"] }
    path("/api/asset") { action: [GET: "handleApiChildStaticAsset"] }
    path("/api/live") { action: [GET: "handleApiGetLiveMetrics"] }
}

String sanitizeLogMessage(String msg) {
    if (!msg) return ""
    String clean = LOG_TOKEN_REDACT_PATTERN.matcher(msg).replaceAll('$1=[REDACTED]')
    String curTok = state?.accessToken as String
    if (curTok && clean.contains(curTok)) clean = clean.replace(curTok, "[REDACTED]")
    String curEdKey = state?.editorKey as String
    if (curEdKey && clean.contains(curEdKey)) clean = clean.replace(curEdKey, "[REDACTED]")
    return clean
}

void debugLog(String msg) {
    try {
        if (parent?.isDebugEnabled()) {
            log.debug("[Hub Metric Graphing Graph #${app.id}] ${sanitizeLogMessage(msg)}")
        }
    } catch (Exception ignored) {}
}

void warnLog(String msg) {
    log.warn("[Hub Metric Graphing Graph #${app.id}] ${sanitizeLogMessage(msg)}")
}

void errorLog(String msg) {
    log.error("[Hub Metric Graphing Graph #${app.id}] ${sanitizeLogMessage(msg)}")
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

String getCachedChildStaticString(String cacheKey, Closure<String> generator) {
    String versionedKey = "${cacheKey}_${CHILD_STATIC_VERSION}"
    String cached = CHILD_STATIC_CACHE.get(versionedKey)
    if (cached != null) {
        return cached
    }
    String compacted = compactStaticAsset(generator.call() ?: "")
    int usIdx = cacheKey.indexOf("_")
    String prefix = (usIdx > 0 && !cacheKey.startsWith("dashboardChartJs_")) ? cacheKey.substring(0, usIdx + 1) : "${cacheKey}_"
    CHILD_STATIC_CACHE.keySet().removeIf { String k -> k != null && k.startsWith(prefix) && k != versionedKey }
    CHILD_STATIC_CACHE.put(versionedKey, compacted)
    return compacted
}

void prewarmChildStaticCaches() {
    try {
        getSubAppJsPrelude()
        getSubAppCssBlock()
        renderSharedGraphSettingsAccordionHtml()
        getSharedEditorMethodsJs()
        getSubAppInitJs()
        getSharedChartEndpointConfigJs()
        getDashboardChartJs(false)
        getDashboardChartJs(true)
        getChildEditorBundleJs()
        getChildStandaloneBundleJs()
        getChildSvgBundleJs()
    } catch (Exception e) {
        debugLog("prewarmChildStaticCaches skipped: ${e.message}")
    }
}

String normalizeHeightSetting(def rawInput, String fallback = "320px") {
    String trimmed = (rawInput != null ? rawInput.toString() : "").trim()
    if (!trimmed) return fallback
    def m = HEIGHT_SETTING_PATTERN.matcher(trimmed.toLowerCase())
    if (!m.matches()) return fallback
    double numVal = 320.0d
    try {
        numVal = Double.parseDouble(m.group(1))
    } catch (Exception ignored) {
        return fallback
    }
    String unit = (m.group(2) ?: "px").toLowerCase()
    if (unit == "%") {
        double clampedPct = Math.max(0.0d, Math.min(100.0d, numVal))
        long roundedInt = Math.round(clampedPct)
        if (Math.abs(clampedPct - roundedInt) < 0.001d) {
            return "${roundedInt}%"
        }
        return "${BigDecimal.valueOf(clampedPct).setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()}%"
    } else if (unit == "px") {
        long clampedPx = Math.max(100L, Math.min(10000L, Math.round(numVal)))
        return "${clampedPx}px"
    } else if (unit == "vh") {
        long clampedVh = Math.max(0L, Math.min(100L, Math.round(numVal)))
        return "${clampedVh}vh"
    }
    long clampedOther = Math.max(1L, Math.min(1000L, Math.round(numVal)))
    return "${clampedOther}${unit}"
}

Boolean isConstantTimeTokenValid(String providedToken) {
    String expectedToken = state.accessToken as String
    if (!expectedToken || !providedToken) return false
    try {
        return MessageDigest.isEqual(expectedToken.getBytes("UTF-8"), providedToken.getBytes("UTF-8"))
    } catch (Exception e) {
        return false
    }
}

Boolean isEditorKeyValid(String providedKey) {
    String expectedKey = state.editorKey as String
    if (!expectedKey || !providedKey) return false
    try {
        return MessageDigest.isEqual(expectedKey.getBytes("UTF-8"), providedKey.getBytes("UTF-8"))
    } catch (Exception e) {
        return false
    }
}

void installed() {
    debugLog("installed() called.")
    state.installCommitted = true
    ensureToken()
    initialize()
}

void updated() {
    debugLog("updated() called.")
    state.installCommitted = true
    ensureToken()
    initialize()
}

void uninstalled() {
    debugLog("uninstalled() called.")
    try { unschedule() } catch (Exception e) { debugLog("Uninstall unschedule note: ${e.message ?: e.class.simpleName}") }
    try { unsubscribe() } catch (Exception e) { debugLog("Uninstall unsubscribe note: ${e.message ?: e.class.simpleName}") }
    try { removeAllInUseGlobalVar() } catch (Exception e) { debugLog("Uninstall globalVar note: ${e.message ?: e.class.simpleName}") }
    try {
        if (parent == null || parent.isParentUninstalling() || (parent.getChildApps()?.size() ?: 0) <= 1) {
            CHILD_STATIC_CACHE.clear()
        }
    } catch (Exception e) {
        CHILD_STATIC_CACHE.clear()
        debugLog("Cleared CHILD_STATIC_CACHE during uninstall fallback: ${e.message ?: e.class.simpleName}")
    }
    try {
        if (app?.id != null && parent != null && !parent.isParentUninstalling()) {
            parent.removeCachedChildViewEntry(app.id as Long)
        }
    } catch (Exception e) {
        debugLog("Uninstall parent cache notify note: ${e.message ?: e.class.simpleName}")
    }
    try { state.clear() } catch (Exception e) { debugLog("Uninstall state note: ${e.message ?: e.class.simpleName}") }
}

void initialize() {
    Map cfg = getEffectiveConfig()
    if (cfg.label && app.label != cfg.label) {
        app.updateLabel(cfg.label.toString())
    }
    runIn(1, "prewarmChildStaticCaches", [overwrite: true])
}

void ensureToken() {
    if (!state.accessToken) {
        try {
            createAccessToken()
            debugLog("OAuth access token generated for Child Sub-App.")
        } catch (Exception e) {
            warnLog("Failed to generate OAuth token (verify OAuth is enabled on Hub Metric Graphing Graph in Apps Code): ${e.message}")
        }
    }
    if (!state.editorKey) {
        state.editorKey = UUID.randomUUID().toString().replace("-", "")
    }
}

void regenerateChildToken() {
    try {
        state.accessToken = null
        state.editorKey = UUID.randomUUID().toString().replace("-", "")
        createAccessToken()
        debugLog("Regenerated child OAuth token and editor key.")
    } catch (Exception e) {
        warnLog("Failed to regenerate child OAuth token: ${e.message}")
    }
}

Map saveViewConfigFromParent(def reqData, Integer viewNum) {
    ensureToken()
    state.viewNumber = viewNum
    Map cfg = sanitizeViewConfigPayload(reqData, null, viewNum)
    String initialLabel = (cfg.label ?: "Graph #${viewNum}").toString()
    cfg.label = initialLabel
    state.viewConfig = cfg
    app.updateLabel(initialLabel)
    state.childInitialized = true
    initialize()
    return cfg
}

Map sanitizeViewConfigPayload(def reqData, Map existingCfg = null, Integer viewNum = 1) {
    Map base = existingCfg ?: [:]
    Map<String, String> validMetricsMap = parent.buildActiveMetricOptions()
    Set<String> validMetricKeys = validMetricsMap.keySet()

    def rawMetrics = reqData?.metrics != null ? reqData.metrics : (base.metrics != null ? base.metrics : [])
    List<String> metricsList = (rawMetrics instanceof List)
        ? rawMetrics.collect { it.toString().trim() }.findAll { validMetricKeys.contains(it) }
        : rawMetrics.toString().split(",").collect { it.trim() }.findAll { validMetricKeys.contains(it) }

    def rawOrder = reqData?.metricOrder != null ? reqData.metricOrder : (base.metricOrder ?: [])
    List<String> orderList = (rawOrder instanceof List)
        ? rawOrder.collect { it.toString().trim() }.findAll { validMetricKeys.contains(it) }
        : []
    Set<String> seenOrder = new HashSet<String>(orderList)
    validMetricKeys.each { String k ->
        if (seenOrder.add(k)) orderList << k
    }

    Map<String, String> cleanColors = [:]
    def rawColors = (reqData?.colors instanceof Map) ? reqData.colors : (base.colors instanceof Map ? base.colors : [:])
    rawColors.each { k, v ->
        String keyStr = k.toString().trim()
        String valStr = v.toString().trim()
        if (validMetricKeys.contains(keyStr) && (valStr ==~ HEX_COLOR_PATTERN)) {
            cleanColors[keyStr] = valStr
        }
    }

    Map<String, String> cleanLabels = [:]
    def rawLabels = (reqData?.labels instanceof Map) ? reqData.labels : (base.labels instanceof Map ? base.labels : [:])
    rawLabels.each { k, v ->
        String keyStr = k.toString().trim()
        String valStr = v?.toString()?.replaceAll(UNSAFE_LABEL_CHARS_PATTERN, "")?.trim()?.take(60) ?: ""
        if (validMetricKeys.contains(keyStr) && valStr) {
            cleanLabels[keyStr] = valStr
        }
    }

    Set<String> validAnnKeys = ["reboot", "update", "backup", "backup_fail", "local_backup", "eth_on", "eth_off", "wifi_on", "wifi_off", "zigbee_on", "zigbee_off", "zwave_on", "zwave_off", "matter_on", "matter_off"] as Set
    try {
        Set<String> parentKeys = parent?.getAllValidAnnotationKeys()
        if (parentKeys) validAnnKeys.addAll(parentKeys)
    } catch (Exception ignored) {}
    Map<String, Boolean> cleanAnnVis = [:]
    def rawAnnVis = (reqData?.annVis instanceof Map) ? reqData.annVis : (base.annVis instanceof Map ? base.annVis : [:])
    rawAnnVis.each { k, v ->
        String keyStr = k.toString().trim()
        if (keyStr ==~ MODE_KEY_PATTERN) validAnnKeys.add(keyStr)
    }
    validAnnKeys.each { String ak ->
        cleanAnnVis[ak] = (rawAnnVis[ak] != null) ? (rawAnnVis[ak].toString() != "false" && rawAnnVis[ak] != false) : true
    }

    Map<String, String> cleanAnnColors = [:]
    def rawAnnColors = (reqData?.annColors instanceof Map) ? reqData.annColors : (base.annColors instanceof Map ? base.annColors : [:])
    rawAnnColors.each { k, v ->
        String keyStr = k.toString().trim()
        String valStr = v.toString().trim()
        if ((validAnnKeys.contains(keyStr) || (keyStr ==~ MODE_KEY_PATTERN)) && (valStr ==~ HEX_COLOR_PATTERN)) {
            cleanAnnColors[keyStr] = valStr
        }
    }

    Map<String, String> cleanAnnLabels = [:]
    def rawAnnLabels = (reqData?.annLabels instanceof Map) ? reqData.annLabels : (base.annLabels instanceof Map ? base.annLabels : [:])
    rawAnnLabels.each { k, v ->
        String keyStr = k.toString().trim()
        String valStr = v?.toString()?.replaceAll(UNSAFE_LABEL_CHARS_PATTERN, "")?.trim()?.take(60) ?: ""
        if ((validAnnKeys.contains(keyStr) || (keyStr ==~ MODE_KEY_PATTERN)) && valStr) {
            cleanAnnLabels[keyStr] = valStr
        }
    }

    String rawHeight = (reqData?.height != null ? reqData.height : (base.height ?: "320px")).toString().trim()
    String safeHeight = normalizeHeightSetting(rawHeight, "320px")

    int parsedCols = 1
    try {
        parsedCols = Integer.parseInt((reqData?.cols ?: base.cols ?: "1").toString().trim())
    } catch (Exception ignored) {}
    String safeCols = Math.min(Math.max(parsedCols, 1), 10).toString()

    String rawViewLabel = (reqData?.label != null ? reqData.label : base.label)?.toString()?.replaceAll(UNSAFE_LABEL_CHARS_PATTERN, "")?.trim()?.take(100)
    String finalLabel = rawViewLabel ?: "Graph #${viewNum}".take(100)

    String rawPreset = (reqData?.preset ?: base.preset ?: "month").toString().trim().toLowerCase()
    String safePreset = (rawPreset in ["day", "week", "month", "year", "custom"]) ? rawPreset : "month"

    String rawFrom = (reqData?.fromDate != null ? reqData.fromDate : (base.fromDate ?: "")).toString().trim()
    String safeFrom = (rawFrom ==~ ISO_DATE_PATTERN) ? rawFrom : ""

    String rawTo = (reqData?.toDate != null ? reqData.toDate : (base.toDate ?: "")).toString().trim()
    String safeTo = (rawTo ==~ ISO_DATE_PATTERN) ? rawTo : ""

    String rawGran = (reqData?.granularity ?: base.granularity ?: "60").toString().trim()
    String safeGran = (rawGran in ["1", "5", "15", "60"]) ? rawGran : "60"

    String rawSmoothing = (reqData?.smoothing ?: base.smoothing ?: "off").toString().trim().toLowerCase()
    String safeSmoothing = (rawSmoothing in ["off", "light", "medium", "high"]) ? rawSmoothing : "off"

    String rawYScale = (reqData?.yScale ?: base.yScale ?: "adjusted").toString().trim().toLowerCase()
    String safeYScale = (rawYScale in ["adjusted", "full"]) ? rawYScale : "adjusted"

    String rawTheme = (reqData?.theme ?: base.theme ?: "auto").toString().trim().toLowerCase()
    String safeTheme = (rawTheme in ["auto", "light", "dark"]) ? rawTheme : "auto"

    Closure<String> normBool = { def val, String defVal ->
        if (val == null) return defVal
        String s = val.toString().trim().toLowerCase()
        if (s == "true" || s == "1") return "true"
        if (s == "false" || s == "0") return "false"
        return defVal
    }

    return [
        viewNumber : viewNum,
        label      : finalLabel,
        metrics    : metricsList,
        metricOrder: orderList,
        preset     : safePreset,
        fromDate   : safeFrom,
        toDate     : safeTo,
        granularity: safeGran,
        smoothing  : safeSmoothing,
        yScale     : safeYScale,
        annotation : normBool(reqData?.annotation != null ? reqData.annotation : base.annotation, "true"),
        showTitles : normBool(reqData?.showTitles != null ? reqData.showTitles : base.showTitles, "true"),
        showStats  : normBool(reqData?.showStats != null ? reqData.showStats : base.showStats, "true"),
        theme      : safeTheme,
        cols       : safeCols,
        height     : safeHeight,
        zoom       : normBool(reqData?.zoom != null ? reqData.zoom : base.zoom, "false"),
        syncScrub  : normBool(reqData?.syncScrub != null ? reqData.syncScrub : base.syncScrub, "true"),
        colors     : cleanColors,
        labels     : cleanLabels,
        annVis     : cleanAnnVis,
        annColors  : cleanAnnColors,
        annLabels  : cleanAnnLabels,
        updatedAt  : now()
    ]
}

Map buildViewUrlsForChild(Long childId, String childToken, Map cfg) {
    String tokenEnc = URLEncoder.encode((childToken ?: "").toString(), "UTF-8")
    String tokenParam = "access_token=${tokenEnc}"
    String childIdEnc = URLEncoder.encode((childId != null ? childId.toString() : ""), "UTF-8")
    List<String> metrics = (cfg.metrics instanceof List) ? cfg.metrics : []
    String metricsEnc = URLEncoder.encode(metrics.join(","), "UTF-8")
    String presetEnc = URLEncoder.encode((cfg.preset ?: "month").toString(), "UTF-8")
    String fromDateEnc = URLEncoder.encode((cfg.fromDate ?: "").toString(), "UTF-8")
    String toDateEnc = URLEncoder.encode((cfg.toDate ?: "").toString(), "UTF-8")
    String granEnc = URLEncoder.encode((cfg.granularity ?: "60").toString(), "UTF-8")
    String smoothingEnc = URLEncoder.encode((cfg.smoothing ?: "off").toString(), "UTF-8")
    String yScaleEnc = URLEncoder.encode((cfg.yScale ?: "adjusted").toString(), "UTF-8")
    String annEnc = URLEncoder.encode((cfg.annotation ?: "true").toString(), "UTF-8")
    String showTitlesEnc = URLEncoder.encode((cfg.showTitles ?: "true").toString(), "UTF-8")
    String showStatsEnc = URLEncoder.encode((cfg.showStats ?: "true").toString(), "UTF-8")
    String themeEnc = URLEncoder.encode((cfg.theme ?: "auto").toString(), "UTF-8")
    String colsEnc = URLEncoder.encode((cfg.cols ?: "1").toString(), "UTF-8")
    String heightEnc = URLEncoder.encode((cfg.height ?: "320px").toString(), "UTF-8")
    String zoomEnc = URLEncoder.encode((cfg.zoom ?: "false").toString(), "UTF-8")
    String syncScrubEnc = URLEncoder.encode((cfg.syncScrub ?: "true").toString(), "UTF-8")
    String colorsEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.colors ?: [:]), "UTF-8")
    String labelsEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.labels ?: [:]), "UTF-8")
    String annVisEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.annVis ?: [:]), "UTF-8")
    String annColorsEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.annColors ?: [:]), "UTF-8")
    String annLabelsEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.annLabels ?: [:]), "UTF-8")

    String queryParams = "metrics=${metricsEnc}&preset=${presetEnc}&fromDate=${fromDateEnc}&toDate=${toDateEnc}&granularity=${granEnc}&smoothing=${smoothingEnc}&yScale=${yScaleEnc}&annotation=${annEnc}&showTitles=${showTitlesEnc}&showStats=${showStatsEnc}&theme=${themeEnc}&cols=${colsEnc}&height=${heightEnc}&zoom=${zoomEnc}&syncScrub=${syncScrubEnc}&colors=${colorsEnc}&labels=${labelsEnc}&annVis=${annVisEnc}&annColors=${annColorsEnc}&annLabels=${annLabelsEnc}&${tokenParam}"

    return [
        svgUrl              : "/apps/api/${childId}/svg?${queryParams}",
        compactSvgUrl       : "/apps/api/${childId}/svg?id=${childIdEnc}&${tokenParam}",
        fullscreenUrl       : "/apps/api/${childId}/fullscreen?${queryParams}",
        compactFullscreenUrl: "/apps/api/${childId}/fullscreen?id=${childIdEnc}&${tokenParam}"
    ]
}

Map getEffectiveConfig() {
    Map cfg = (state.viewConfig instanceof Map) ? new LinkedHashMap(state.viewConfig as Map) : [:]
    if (cfg.viewNumber == null) {
        cfg.viewNumber = state.viewNumber ?: (app.id as Integer)
    }
    if (!cfg.label) {
        cfg.label = app.label ?: "Graph #${cfg.viewNumber}"
    }
    cfg.installCommitted = (state.installCommitted == true)
    return cfg
}

def handleApiUpdateConfig() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    Map reqPayload = null
    Boolean jsonMalformed = false
    try {
        def parsed = request?.JSON
        if (parsed instanceof Map) reqPayload = (Map) parsed
    } catch (Exception ex) {
        jsonMalformed = true
        debugLog("Malformed JSON on /api/updateConfig: ${ex.message}")
    }
    String providedEditorKey = (params.editor_key ?: reqPayload?.editor_key) as String
    if (!isEditorKeyValid(providedEditorKey)) {
        warnLog("Rejected forbidden /api/updateConfig request (invalid or missing editor_key).")
        return render(status: 403, contentType: "text/plain; charset=utf-8", text: "Forbidden")
    }
    if (jsonMalformed) {
        return render(status: 400, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Malformed JSON request body."}')
    }
    try {
        ensureToken()
        Map existing = getEffectiveConfig()
        Integer viewNum = (existing.viewNumber ?: state.viewNumber ?: app.id) as Integer
        Long childId = app.id as Long
        String childToken = (state.accessToken ?: "") as String

        Map updatedConfig = sanitizeViewConfigPayload(reqPayload, existing, viewNum)
        updatedConfig.id = childId
        Map urls = buildViewUrlsForChild(childId, childToken, updatedConfig)

        state.viewConfig = updatedConfig
        if (updatedConfig.label && app.label != updatedConfig.label) {
            app.updateLabel(updatedConfig.label.toString())
        }
        parent.updateCachedChildViewEntry(childId, updatedConfig)
        debugLog("Updated config: preset=${updatedConfig.preset}, granularity=${updatedConfig.granularity}m, metrics=${updatedConfig.metrics?.size() ?: 0}")

        return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([
            success: true,
            config : updatedConfig,
            urls   : urls
        ]))
    } catch (Exception e) {
        errorLog("handleApiUpdateConfig error: ${e.message}")
        return render(status: 400, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false, error: "Failed to update Graph configuration."]))
    }
}

def handleApiGetMetricFile() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    String dateStr = (params.date ?: "").toString().trim()
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
    Boolean isImm = Boolean.valueOf(dateStr && (dateStr ==~ ISO_DATE_PATTERN) && dateStr < todayStr)
    String text = parent?.readMetricFileResponseText(dateStr, params.since, params.granularity) ?: ""
    Map<String, String> hdrs = (isImm && text)
        ? ["Cache-Control": "private, max-age=604800, immutable"]
        : ["Cache-Control": "no-store"]
    return render(contentType: "text/plain; charset=utf-8", headers: hdrs, data: text)
}

def handleApiGetMetricFilesBatch() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    Map payload = parent?.buildMetricFilesBatchPayload(params.from, params.to, params.dates, params.todaySinceEpoch, params.granularity) ?: [success: false, files: [:]]
    Boolean isImm = (payload.immutable == true)
    Map<String, String> hdrs = isImm
        ? ["Cache-Control": "private, max-age=604800, immutable"]
        : ["Cache-Control": "no-store"]
    return render(contentType: "application/json; charset=utf-8", headers: hdrs, data: groovy.json.JsonOutput.toJson(payload))
}

def handleApiChildStaticAsset() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    String k = (params.k ?: "").toString().trim()
    Map<String, String> immHeaders = ["Cache-Control": "private, max-age=31536000, immutable"]
    if (k == "child_css") {
        String parentCss = parent?.getCombinedParentCssBlock() ?: ""
        return render(contentType: "text/css; charset=utf-8", headers: immHeaders, data: parentCss + "\n" + getSubAppCssBlock())
    }
    if (k == "editor_js") {
        return render(contentType: "application/javascript; charset=utf-8", headers: immHeaders, data: getChildEditorBundleJs())
    }
    if (k == "standalone_js") {
        return render(contentType: "application/javascript; charset=utf-8", headers: immHeaders, data: getChildStandaloneBundleJs())
    }
    if (k == "svg_js") {
        return render(contentType: "application/javascript; charset=utf-8", headers: immHeaders, data: getChildSvgBundleJs())
    }
    return render(status: 404, contentType: "text/plain; charset=utf-8", text: "Not found")
}

def handleApiGetLiveMetrics() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    Map snap = parent?.getLiveMetricSnapshotMap() ?: [success: false]
    return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson(snap))
}

Map childMainPage() {
    debugLog("childMainPage opened.")
    ensureToken()
    if (!state.childInitialized) {
        state.childInitialized = true
        initialize()
    }
    String pageHtml = renderSubAppPageHtml(
        app.id as Long,
        (state.accessToken ?: "") as String,
        getEffectiveConfig()
    )
    dynamicPage(name: "childMainPage", title: "", install: true, uninstall: true) {
        section {
            paragraph pageHtml
        }
    }
}

def renderCompactFullscreenEndpoint() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "401 Unauthorized: Invalid or missing access token.")
    }
    debugLog("Rendering Fullscreen view endpoint.")
    Map cfg = (params.metrics && !params.id) ? null : (getEffectiveConfig() + [id: app.id])
    String html = generateStandaloneHtml(cfg)
    return render(contentType: "text/html; charset=utf-8", data: html)
}

def renderCompactSvgEndpoint() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "401 Unauthorized: Invalid or missing access token.")
    }
    debugLog("Rendering SVG view endpoint.")
    Map cfg = (params.metrics && !params.id) ? null : (getEffectiveConfig() + [id: app.id])
    String html = generateSvgHtml(cfg)
    return render(contentType: "text/html; charset=utf-8", data: html)
}

#include rcHubMetricGraph.HubMetricGraphingViewChartUI
#include rcHubMetricGraph.HubMetricGraphingViewEditorHTML
#include rcHubMetricGraph.HubMetricGraphingViewEditorInit