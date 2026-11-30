import groovy.transform.Field
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

@Field static ConcurrentHashMap<String, String> CHILD_STATIC_CACHE = new ConcurrentHashMap<String, String>()

definition(
    name: "Hub Metric Graphing View",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    parent: "rcHubMetricGraph:Hub Metric Graphing",
    description: "Child Graph View sub-app for configuring, previewing, and rendering interactive Fullscreen and multi-graph SVG views for Hub Metric Graphing.",
    category: "Utility",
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
    path("/api/live") { action: [GET: "handleApiGetLiveMetrics"] }
}

void debugLog(String msg) {
    try {
        if (parent?.isDebugEnabled()) {
            log.debug("[${app.label ?: 'Hub Metric Graphing View'}] ${msg}")
        }
    } catch (Exception ignored) {}
}

String getCachedChildStaticString(String cacheKey, Closure<String> generator) {
    String versionedKey = "${cacheKey}_v35"
    String cached = CHILD_STATIC_CACHE.get(versionedKey)
    if (cached != null) {
        return cached
    }
    String raw = generator.call() ?: ""
    String compacted = raw.readLines().collect { it.trim() }.findAll { it }.join("\n")
    CHILD_STATIC_CACHE.put(versionedKey, compacted)
    return compacted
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
    ensureToken()
    initialize()
}

void updated() {
    debugLog("updated() called.")
    ensureToken()
    initialize()
}

void uninstalled() {
    debugLog("uninstalled() called.")
    try {
        parent?.removeCachedChildViewEntry(app.id as Long)
    } catch (Exception ignored) {}
}

void initialize() {
    Map cfg = getEffectiveConfig()
    if (cfg.label && app.label != cfg.label) {
        app.updateLabel(cfg.label.toString())
    }
}

void ensureToken() {
    if (!state.accessToken) {
        try {
            createAccessToken()
        } catch (Exception ignored) {}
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
    } catch (Exception ignored) {}
}

Map saveViewConfigFromParent(def reqData, Integer viewNum) {
    ensureToken()
    state.viewNumber = viewNum
    Map cfg = sanitizeViewConfigPayload(reqData, null, viewNum)
    String initialLabel = (cfg.label ?: "Graph View #${viewNum}").toString()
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
    validMetricKeys.each { String k ->
        if (!orderList.contains(k)) orderList << k
    }

    Map<String, String> cleanColors = [:]
    def rawColors = (reqData?.colors instanceof Map) ? reqData.colors : (base.colors instanceof Map ? base.colors : [:])
    rawColors.each { k, v ->
        String keyStr = k.toString().trim()
        String valStr = v.toString().trim()
        if (validMetricKeys.contains(keyStr) && (valStr ==~ /^#[0-9a-fA-F]{6}$/)) {
            cleanColors[keyStr] = valStr
        }
    }

    Map<String, String> cleanLabels = [:]
    def rawLabels = (reqData?.labels instanceof Map) ? reqData.labels : (base.labels instanceof Map ? base.labels : [:])
    rawLabels.each { k, v ->
        String keyStr = k.toString().trim()
        String valStr = v?.toString()?.replaceAll(/[\r\n<>]/, "")?.trim()?.take(60) ?: ""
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
        if (keyStr ==~ /^mode_[a-z0-9_]+$/) validAnnKeys.add(keyStr)
    }
    validAnnKeys.each { String ak ->
        cleanAnnVis[ak] = (rawAnnVis[ak] != null) ? (rawAnnVis[ak].toString() != "false" && rawAnnVis[ak] != false) : true
    }

    Map<String, String> cleanAnnColors = [:]
    def rawAnnColors = (reqData?.annColors instanceof Map) ? reqData.annColors : (base.annColors instanceof Map ? base.annColors : [:])
    rawAnnColors.each { k, v ->
        String keyStr = k.toString().trim()
        String valStr = v.toString().trim()
        if ((validAnnKeys.contains(keyStr) || (keyStr ==~ /^mode_[a-z0-9_]+$/)) && (valStr ==~ /^#[0-9a-fA-F]{6}$/)) {
            cleanAnnColors[keyStr] = valStr
        }
    }

    Map<String, String> cleanAnnLabels = [:]
    def rawAnnLabels = (reqData?.annLabels instanceof Map) ? reqData.annLabels : (base.annLabels instanceof Map ? base.annLabels : [:])
    rawAnnLabels.each { k, v ->
        String keyStr = k.toString().trim()
        String valStr = v?.toString()?.replaceAll(/[\r\n<>]/, "")?.trim()?.take(60) ?: ""
        if ((validAnnKeys.contains(keyStr) || (keyStr ==~ /^mode_[a-z0-9_]+$/)) && valStr) {
            cleanAnnLabels[keyStr] = valStr
        }
    }

    String rawHeight = (reqData?.height != null ? reqData.height : (base.height ?: "320px")).toString().trim()
    String safeHeight = (rawHeight ==~ /^\d+(\.\d+)?(px|%|vh|rem|em)?$/) ? rawHeight : "320px"

    int parsedCols = 1
    try {
        parsedCols = Integer.parseInt((reqData?.cols ?: base.cols ?: "1").toString().trim())
    } catch (Exception ignored) {}
    String safeCols = Math.min(Math.max(parsedCols, 1), 10).toString()

    String rawViewLabel = (reqData?.label != null ? reqData.label : base.label)?.toString()?.replaceAll(/[\r\n<>]/, "")?.trim()?.take(100)
    String finalLabel = rawViewLabel ?: "Graph View #${viewNum}".take(100)

    return [
        viewNumber : viewNum,
        label      : finalLabel,
        metrics    : metricsList,
        metricOrder: orderList,
        preset     : (reqData?.preset ?: base.preset ?: "month").toString(),
        fromDate   : (reqData?.fromDate != null ? reqData.fromDate : (base.fromDate ?: "")).toString(),
        toDate     : (reqData?.toDate != null ? reqData.toDate : (base.toDate ?: "")).toString(),
        granularity: (reqData?.granularity ?: base.granularity ?: "60").toString(),
        yScale     : (reqData?.yScale ?: base.yScale ?: "adjusted").toString(),
        annotation : (reqData?.annotation != null ? reqData.annotation : (base.annotation ?: "true")).toString(),
        showTitles : (reqData?.showTitles != null ? reqData.showTitles : (base.showTitles ?: "true")).toString(),
        showStats  : (reqData?.showStats != null ? reqData.showStats : (base.showStats ?: "true")).toString(),
        theme      : (reqData?.theme ?: base.theme ?: "auto").toString(),
        cols       : safeCols,
        height     : safeHeight,
        zoom       : (reqData?.zoom != null ? reqData.zoom : (base.zoom ?: "false")).toString(),
        syncScrub  : (reqData?.syncScrub != null ? reqData.syncScrub : (base.syncScrub ?: "true")).toString(),
        colors     : cleanColors,
        labels     : cleanLabels,
        annVis     : cleanAnnVis,
        annColors  : cleanAnnColors,
        annLabels  : cleanAnnLabels,
        updatedAt  : now()
    ]
}

Map buildViewUrlsForChild(Long childId, String childToken, Map cfg) {
    String tokenParam = "access_token=${childToken ?: ''}"
    List<String> metrics = (cfg.metrics instanceof List) ? cfg.metrics : []
    String metricsStr = metrics.join(",")
    String preset = (cfg.preset ?: "month").toString()
    String fromDate = (cfg.fromDate ?: "").toString()
    String toDate = (cfg.toDate ?: "").toString()
    String gran = (cfg.granularity ?: "60").toString()
    String yScale = (cfg.yScale ?: "adjusted").toString()
    String ann = (cfg.annotation ?: "true").toString()
    String showTitles = (cfg.showTitles ?: "true").toString()
    String showStats = (cfg.showStats ?: "true").toString()
    String theme = (cfg.theme ?: "auto").toString()
    String cols = (cfg.cols ?: "1").toString()
    String height = (cfg.height ?: "320px").toString()
    String zoom = (cfg.zoom ?: "false").toString()
    String syncScrub = (cfg.syncScrub ?: "true").toString()

    String colorsEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.colors ?: [:]), "UTF-8")
    String labelsEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.labels ?: [:]), "UTF-8")
    String annVisEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.annVis ?: [:]), "UTF-8")
    String annColorsEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.annColors ?: [:]), "UTF-8")
    String annLabelsEnc = URLEncoder.encode(groovy.json.JsonOutput.toJson(cfg.annLabels ?: [:]), "UTF-8")
    String heightEnc = URLEncoder.encode(height, "UTF-8")

    String queryParams = "metrics=${metricsStr}&preset=${preset}&fromDate=${fromDate}&toDate=${toDate}&granularity=${gran}&yScale=${yScale}&annotation=${ann}&showTitles=${showTitles}&showStats=${showStats}&theme=${theme}&cols=${cols}&height=${heightEnc}&zoom=${zoom}&syncScrub=${syncScrub}&colors=${colorsEnc}&labels=${labelsEnc}&annVis=${annVisEnc}&annColors=${annColorsEnc}&annLabels=${annLabelsEnc}&${tokenParam}"

    return [
        svgUrl              : "/apps/api/${childId}/svg?${queryParams}",
        compactSvgUrl       : "/apps/api/${childId}/svg?id=${childId}&${tokenParam}",
        fullscreenUrl       : "/apps/api/${childId}/fullscreen?${queryParams}",
        compactFullscreenUrl: "/apps/api/${childId}/fullscreen?id=${childId}&${tokenParam}"
    ]
}

Map getEffectiveConfig() {
    Map cfg = (state.viewConfig instanceof Map) ? new LinkedHashMap(state.viewConfig as Map) : [:]
    if (cfg.viewNumber == null) {
        cfg.viewNumber = state.viewNumber ?: (app.id as Integer)
    }
    if (!cfg.label) {
        cfg.label = app.label ?: "Graph View #${cfg.viewNumber}"
    }
    return cfg
}

def handleApiUpdateConfig() {
    if (!isConstantTimeTokenValid(params.access_token as String) || !isEditorKeyValid(params.editor_key as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    try {
        ensureToken()
        Map existing = getEffectiveConfig()
        Integer viewNum = (existing.viewNumber ?: state.viewNumber ?: app.id) as Integer
        Long childId = app.id as Long
        String childToken = (state.accessToken ?: "") as String

        Map updatedConfig = sanitizeViewConfigPayload(request.JSON, existing, viewNum)
        updatedConfig.id = childId
        Map urls = buildViewUrlsForChild(childId, childToken, updatedConfig)

        state.viewConfig = updatedConfig
        if (updatedConfig.label && app.label != updatedConfig.label) {
            app.updateLabel(updatedConfig.label.toString())
        }
        parent.updateCachedChildViewEntry(childId, updatedConfig)
        debugLog("Updated config: preset=${updatedConfig.preset}, granularity=${updatedConfig.granularity}m, metrics=${updatedConfig.metrics?.size() ?: 0}")

        return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson([
            success: true,
            config : updatedConfig,
            urls   : urls
        ]))
    } catch (Exception e) {
        log.error("[Hub Metric Graphing View] handleApiUpdateConfig error: ${e.message}")
        return render(status: 400, contentType: "application/json", data: groovy.json.JsonOutput.toJson([success: false, error: "Failed to update Graph View configuration."]))
    }
}

def handleApiGetMetricFile() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    String dateStr = (params.date ?: "").toString().trim()
    String text = parent?.readMetricFileTextForDate(dateStr) ?: ""
    return render(contentType: "text/plain", data: text)
}

def handleApiGetLiveMetrics() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "Unauthorized")
    }
    Map snap = parent?.getLiveMetricSnapshotMap() ?: [success: false]
    return render(contentType: "application/json", data: groovy.json.JsonOutput.toJson(snap))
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

String getSharedChartPreloadLinks(Boolean includeZoom = false) {
    String zoomPreloads = includeZoom ? """
        <link rel="preload" href="https://cdn.jsdelivr.net/npm/hammerjs@2.0.8/hammer.min.js" as="script">
        <link rel="preload" href="https://cdn.jsdelivr.net/npm/chartjs-plugin-zoom@2.0.1/dist/chartjs-plugin-zoom.min.js" as="script">
    """ : ""
    return """
        <link rel="preload" href="https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js" as="script">
        <link rel="preload" href="https://cdn.jsdelivr.net/npm/chartjs-plugin-annotation@3.0.1/dist/chartjs-plugin-annotation.min.js" as="script">
        ${zoomPreloads}
    """
}

String getSubAppJsPrelude() {
    return getCachedChildStaticString("subAppJsPrelude") {
        """
function loadScriptChain(urls, callback, skipReadyFlag) {
var idx = 0;
function next() {
if (idx >= urls.length) {
if (!skipReadyFlag) window._rcChartLibsReady = true;
if (callback) callback();
return;
}
var currentUrl = urls[idx++];
var existing = document.querySelector('script[src="' + currentUrl + '"]');
if (existing && existing.getAttribute('data-loaded') === 'true') {
next();
return;
}
var s = document.createElement('script');
s.src = currentUrl;
s.async = false;
s.onload = function() {
s.setAttribute('data-loaded', 'true');
next();
};
s.onerror = next;
document.head.appendChild(s);
}
next();
}
"""
    }
}

String getSubAppCssBlock() {
    return getCachedChildStaticString("subAppCssBlock") {
        """
        .rc-settings-grid {
            display: grid;
            grid-template-columns: 1fr;
            gap: 0.85rem;
            align-items: start;
        }
        .rc-settings-left, .rc-settings-right {
            display: flex;
            flex-direction: column;
            gap: 0.85rem;
        }
        .rc-date-range-inline {
            display: flex;
            align-items: center;
            gap: 0.6rem;
            margin-top: 0.5rem;
            padding: 0.6rem 0.75rem;
            background-color: var(--surface-card, #ffffff);
            border: 1px solid var(--surface-border, #dee2e6);
            border-radius: 0.5rem;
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
            gap: 18px;
            box-sizing: border-box;
        }
        #chartsLoadingSpinner .rc-loading-text {
            font-size: 20px;
            line-height: 1.4;
            font-weight: 400;
            color: var(--text-color, #212529);
        }
        #chartsLoadingSpinner .hubitat-progress-spinner {
            width: 56px !important;
            height: 56px !important;
            font-size: 20px !important;
        }
        .metric-item-row {
            display: flex;
            align-items: center;
            justify-content: space-between;
            flex-wrap: nowrap;
            gap: 0.5rem;
            padding: 0.45rem 0.75rem;
            margin-bottom: 0;
            border: 1px solid var(--surface-border, #dee2e6);
            border-radius: 0.5rem;
            background-color: var(--surface-card, #ffffff);
            cursor: grab;
            user-select: none;
            box-shadow: none !important;
            transition: background-color 0.15s ease, border-color 0.15s ease;
        }
        .metric-item-row:hover {
            background-color: var(--surface-hover, rgba(0, 0, 0, 0.03));
        }
        .metric-item-row.dragging { opacity: 0.45; border: 1px dashed var(--primary-color, #3b82f6); }
        .metric-item-row.drag-over { border-top: 2px solid var(--primary-color, #3b82f6); }
        .metric-item-left { display: flex; align-items: center; gap: 0.5rem; flex: 1; min-width: 0; }
        input.metric-color-input {
            -webkit-appearance: none;
            -moz-appearance: none;
            appearance: none;
            width: 26px !important;
            height: 26px !important;
            min-width: 26px !important;
            max-width: 26px !important;
            border: 1px solid var(--surface-border, #dee2e6) !important;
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
            color: var(--text-color-secondary, #6c757d) !important;
            min-width: 22px;
            text-align: right;
        }
        .drag-handle {
            color: var(--text-color-secondary, #6c757d);
            font-size: 0.95rem;
            line-height: 1;
            margin-right: 2px;
            cursor: grab;
        }
        .chart-card-main {
            position: relative;
            background: var(--surface-card, #ffffff);
            border-radius: 0.5rem;
            padding: 0.85rem 1rem;
            margin-bottom: 0.85rem;
            border: 1px solid var(--surface-border, #dee2e6);
            box-shadow: none;
            min-width: 0;
            box-sizing: border-box;
            transition: border-color 0.15s ease, opacity 0.15s ease;
        }
        .chart-card-main.dragging { opacity: 0.45; border: 1px dashed var(--primary-color, #3b82f6); }
        .chart-card-main.drag-over { border-top: 2px solid var(--primary-color, #3b82f6); }
        .chart-card-drag-handle {
            position: absolute;
            top: 0.55rem;
            left: 0.65rem;
            z-index: 10;
            color: var(--text-color-secondary, #6c757d);
            font-size: 1.1rem;
            line-height: 1;
            padding: 0.2rem 0.35rem;
            border-radius: 0.35rem;
            cursor: grab;
            user-select: none;
            transition: color 0.15s ease, background-color 0.15s ease;
        }
        .chart-card-drag-handle:hover {
            color: var(--text-color, #212529);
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
            gap: 0.45rem;
            margin-bottom: 0.5rem;
            font-weight: 600 !important;
            font-size: 1rem !important;
            color: var(--text-color, #212529) !important;
        }
        .rc-chart-footer { display: flex; justify-content: space-between; align-items: center; margin-top: 0.5rem; flex-wrap: wrap; gap: 0.4rem; }
        .rc-chart-badges { display: flex; gap: 0.4rem; flex-wrap: wrap; margin-left: auto; }
        .rc-chart-canvas-wrap { position: relative; height: 260px; max-height: 260px; width: 100%; }
        """
    }
}

String renderSubAppPageHtml(Long childId, String childToken, Map cfg) {
    Map boot = parent.getSubAppBootstrapData(childId, cfg) ?: [:]
    Map urls = buildViewUrlsForChild(childId, childToken, cfg)
    Map metricOptions = (boot.metricOptions instanceof Map) ? (Map) boot.metricOptions : [:]
    List fileList = (boot.fileList instanceof List) ? (List) boot.fileList : []
    List availableDates = (boot.availableDates instanceof List) ? (List) boot.availableDates : []
    Map liveMetrics = (boot.liveMetrics instanceof Map) ? (Map) boot.liveMetrics : [:]
    List pendingLines = (boot.pendingLines instanceof List) ? (List) boot.pendingLines : []
    Boolean collectionDisabled = (boot.collectionDisabled == true)
    Boolean includeZoom = (cfg?.zoom?.toString() == "true")
    String childIdStr = childId.toString()
    String parentIdStr = (boot.parentId ?: "").toString()
    String editorKeyStr = (state.editorKey ?: "").toString()
    String apiUpdatePath = "/apps/api/${childIdStr}/api/updateConfig?access_token=${childToken ?: ''}&editor_key=${editorKeyStr}"
    String apiFilePath = "/apps/api/${childIdStr}/api/file?access_token=${childToken ?: ''}"
    String apiLivePath = "/apps/api/${childIdStr}/api/live?access_token=${childToken ?: ''}"

    String cfgJson = groovy.json.JsonOutput.toJson(cfg).replace("</script>", "<\\/script>")
    String urlsJson = groovy.json.JsonOutput.toJson(urls).replace("</script>", "<\\/script>")
    String metricOptionsJson = groovy.json.JsonOutput.toJson(metricOptions).replace("</script>", "<\\/script>")
    String availableDatesJson = groovy.json.JsonOutput.toJson(availableDates).replace("</script>", "<\\/script>")
    String fileListJson = groovy.json.JsonOutput.toJson(fileList).replace("</script>", "<\\/script>")
    String liveMetricsJson = groovy.json.JsonOutput.toJson(liveMetrics).replace("</script>", "<\\/script>")
    String pendingLinesJson = groovy.json.JsonOutput.toJson(pendingLines).replace("</script>", "<\\/script>")

    String oauthAlert = !childToken ? """
        <div class="surface-card border-1 surface-border border-round-lg p-3 mb-3 flex align-items-center gap-3">
            <div class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-warning">
                <i class="fa-regular fa-triangle-exclamation text-xl"></i>
            </div>
            <div class="text-sm text-900 line-height-3">
                <strong>OAuth Setup Required on Child App:</strong> Go to <em>Developer Tools &rarr; Apps Code</em>, open <strong>Hub Metric Graphing View</strong>, click <strong>OAuth</strong> in the top toolbar, enable it, and click <strong>Update</strong>.
            </div>
        </div>
    """ : ""

    String parentMainUrl = parentIdStr ? "/installedapp/configure/${parentIdStr}/mainPage" : "/installedapp/list"
    String viewHeaderTitle = (cfg?.label ?: app.label ?: "Graph View #${childIdStr}").toString()
    String serverAppLabelJson = groovy.json.JsonOutput.toJson((app.label ?: viewHeaderTitle).toString()).replace("</script>", "<\\/script>")
    String topNavBarHtml = """
        <div class="reliability-center w-full mb-3">
            <div class="surface-card border-1 surface-border border-round-lg p-3 flex flex-wrap align-items-center justify-content-between gap-3">
                <div class="flex align-items-center gap-3 min-w-0">
                    <span class="flex align-items-center justify-content-center border-circle flex-shrink-0 w-3rem h-3rem p-tag p-tag-info" aria-hidden="true"><i class="fa-regular fa-chart-line text-xl"></i></span>
                    <div class="min-w-0">
                        <div id="childViewHeaderTitle" class="text-xl font-bold text-900" style="overflow-wrap:anywhere;">${viewHeaderTitle.replace('&', '&amp;').replace('<', '&lt;').replace('>', '&gt;')}</div>
                        <div class="text-sm text-600 mt-1">Hub Metric Graphing &middot; Graph View</div>
                    </div>
                </div>
                <div class="flex flex-wrap align-items-center gap-2 flex-shrink-0">
                    <a href="${parentMainUrl}" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap no-underline"><span class="p-button-icon p-button-icon-left fa-regular fa-arrow-left"></span><span class="p-button-label">All Graph Views</span></a>
                </div>
            </div>
        </div>
    """

    StringBuilder sb = new StringBuilder(16384)
    sb.append(boot.headLinks ?: "")
    sb.append(getSharedChartPreloadLinks(includeZoom))
    sb.append("<style class=\"rc-theme-style\">")
    sb.append(boot.cssBlock ?: "")
    sb.append("\n")
    sb.append(getSubAppCssBlock())
    sb.append("</style>")
    sb.append("<div id=\"rcChildPageRoot\" class=\"w-full\">")
    sb.append(oauthAlert)
    sb.append(topNavBarHtml)

    // 1. Graph Settings Accordion (Top - always minimized on load)
    sb.append(renderSharedGraphSettingsAccordionHtml())

    // 2. Preview Accordion (Middle - open by default)
    sb.append("""<details id="previewAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root" open><summary><div class="hubitat-summary-left"><span>Preview</span></div><span id="previewAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></summary><div class="rc-accordion-body"><div id="mainChartsContainer"><div id="chartsLoadingSpinner"><div class="rc-loading-text">Please wait, loading graphs ...</div><span class="hubitat-progress-spinner" role="status" aria-label="Loading"></span></div></div></div></details>""")

    // 3. Fullscreen and SVG Image URLs Accordion (Bottom - always minimized on load)
    sb.append("""<details id="urlsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root"><summary><div class="hubitat-summary-left"><span>Fullscreen and SVG Image URLs</span></div><span id="urlsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span></summary><div class="rc-accordion-body"><div class="flex flex-column gap-3"><div class="flex flex-column gap-1"><label for="childSvgFull" class="font-bold pl-2 flex align-items-center"><span>SVG URL (Full Parameters)</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Standalone SVG image URL with all graph, color, and annotation parameters embedded directly in the query string.</span></span></label><div class="flex align-items-center gap-2 w-full"><input type="text" id="childSvgFull" class="p-inputtext p-component w-full border-round-3xl flex-1" data-pc-name="inputtext" data-pc-section="root" readonly><button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 btn-copy-url" data-target="childSvgFull"><span class="p-button-icon p-button-icon-left fa-regular fa-copy"></span><span class="p-button-label">Copy</span></button></div></div><div class="flex flex-column gap-1"><label for="childSvgCompact" class="font-bold pl-2 flex align-items-center"><span>Compact SVG URL (App ID #${childIdStr})</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Short SVG image URL that loads this Graph View's saved settings automatically by ID. Any changes made above take effect immediately without changing this URL.</span></span></label><div class="flex align-items-center gap-2 w-full"><input type="text" id="childSvgCompact" class="p-inputtext p-component w-full border-round-3xl flex-1" data-pc-name="inputtext" data-pc-section="root" readonly><button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 btn-copy-url" data-target="childSvgCompact"><span class="p-button-icon p-button-icon-left fa-regular fa-copy"></span><span class="p-button-label">Copy</span></button></div></div><div class="flex flex-column gap-1"><label for="childFsFull" class="font-bold pl-2 flex align-items-center"><span>Fullscreen URL (Full Parameters)</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Interactive Chart.js fullscreen page URL with all parameters embedded in the query string.</span></span></label><div class="flex align-items-center gap-2 w-full"><input type="text" id="childFsFull" class="p-inputtext p-component w-full border-round-3xl flex-1" data-pc-name="inputtext" data-pc-section="root" readonly><button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 btn-copy-url" data-target="childFsFull"><span class="p-button-icon p-button-icon-left fa-regular fa-copy"></span><span class="p-button-label">Copy</span></button></div></div><div class="flex flex-column gap-1"><label for="childFsCompact" class="font-bold pl-2 flex align-items-center"><span>Fullscreen Compact URL (App ID #${childIdStr})</span><span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Short interactive fullscreen URL tied to App ID #${childIdStr}. Updating settings above automatically updates this view.</span></span></label><div class="flex align-items-center gap-2 w-full"><input type="text" id="childFsCompact" class="p-inputtext p-component w-full border-round-3xl flex-1" data-pc-name="inputtext" data-pc-section="root" readonly><button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0 btn-copy-url" data-target="childFsCompact"><span class="p-button-icon p-button-icon-left fa-regular fa-copy"></span><span class="p-button-label">Copy</span></button></div></div></div></div></details>""")
    sb.append("</div>")

    sb.append("<script>(function(){")
    sb.append(boot.jsPrelude ?: "")
    sb.append("\n")
    sb.append(getSubAppJsPrelude())
    sb.append("""
        var ChildEditorApp = {
            appId: '${childIdStr}',
            childId: '${childIdStr}',
            parentId: '${parentIdStr}',
            suiteTitle: 'Hub Metric Graphing',
            appTypeName: 'Hub Metric Graphing View',
            serverAppLabel: ${serverAppLabelJson},
            apiUpdatePath: '${apiUpdatePath}',
            apiFilePath: '${apiFilePath}',
            apiLivePath: '${apiLivePath}',
            cfg: ${cfgJson},
            urls: ${urlsJson},
            metricOptions: ${metricOptionsJson},
            availableDates: ${availableDatesJson},
            fileList: ${fileListJson},
            liveMetrics: ${liveMetricsJson},
            pendingLines: ${pendingLinesJson},
            collectionDisabled: ${collectionDisabled},
            chartInstances: {},
            loadedDataPoints: [],
            metricOrder: [],
            metricVisibility: {},
            metricColors: {},
            metricCustomLabels: {},
            annotationVisibility: {},
            annotationColors: {},
            annotationCustomLabels: {},
            draggedIndex: null,
            userEditedSubAppName: false,
            enableZoomPan: false,
            enableSyncScrub: true,
            currentTheme: 'auto',
            currentYScale: 'adjusted',
            currentGranularity: '60',
            currentPreset: 'month',
            currentAnnotation: 'true',
            showTitles: 'true',
            showStats: 'true',
            currentLayout: '1',
            currentFromDate: '',
            currentToDate: '',
            fsHeight: '320px',
            _isLoadingFiles: false,
            storageKey: function(key) { return 'rc_child_' + this.childId + '_' + key; },
    """)
    sb.append(boot.dataAndLiveJs ?: "")
    sb.append("\n")
    sb.append(getSharedChartEndpointConfigJs())
    sb.append("\n")
    sb.append(getSharedEditorMethodsJs())
    sb.append("\n")
    sb.append(getDashboardChartJs(false))
    sb.append("\n")
    sb.append(getSubAppInitJs())
    sb.append("""};
        window.DashboardApp = ChildEditorApp;
        ChildEditorApp.init();
        if (window.autoCommitHubitatAppInstall) {
            window.autoCommitHubitatAppInstall('${childIdStr}');
        }
        var initLibs = [
            'https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js',
            'https://cdn.jsdelivr.net/npm/chartjs-plugin-annotation@3.0.1/dist/chartjs-plugin-annotation.min.js'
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
    })();</script>""")

    return sb.toString()
}

String renderSharedGraphSettingsAccordionHtml() {
    return getCachedChildStaticString("sharedGraphSettingsAccordionHtml") {
        """
        <details id="graphSettingsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none mb-3 hubitat-accordion" data-pc-name="card" data-pc-section="root" open>
            <summary>
                <div class="hubitat-summary-left"><span>Graph Settings</span></div>
                <span id="graphSettingsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span>
            </summary>
            <div class="rc-accordion-body">
                <div class="rc-settings-grid">
                    <div class="rc-settings-left">
                        <details id="generalSettingsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none hubitat-accordion" data-pc-name="card" data-pc-section="root">
                            <summary>
                                <div class="hubitat-summary-left flex align-items-center">
                                    <span>General Settings</span>
                                    <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Configure the Graph View name, date range, granularity, scaling, titles, stats, theme, zoom, layout, and graph height.</span></span>
                                </div>
                                <span id="generalSettingsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span>
                            </summary>
                            <div class="rc-accordion-body">
                                <div class="flex flex-column gap-1">
                                    <label for="subAppNameInput" class="font-bold pl-2 flex align-items-center">
                                        <span>Graph View Name</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Name of this Graph View in Hub Metric Graphing and your Hubitat Apps list. Leave empty or edit as desired.</span></span>
                                    </label>
                                    <input type="text" id="subAppNameInput" class="p-inputtext p-component w-full border-round-3xl" placeholder="e.g. All metrics" aria-label="Graph View Name" data-pc-name="inputtext" data-pc-section="root">
                                </div>
                                <div class="flex flex-column gap-1">
                                    <label for="datePresetSelector" class="font-bold pl-2 flex align-items-center">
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
                                        <select id="dateFilterFrom" class="p-inputtext p-component border-round-3xl" data-pc-name="inputtext" data-pc-section="root"></select>
                                        <span class="text-sm text-600 font-semibold">to</span>
                                        <select id="dateFilterTo" class="p-inputtext p-component border-round-3xl" data-pc-name="inputtext" data-pc-section="root"></select>
                                    </div>
                                </div>
                                <div class="flex flex-column gap-1">
                                    <label for="granularitySelector" class="font-bold pl-2 flex align-items-center">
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
                                <div class="flex flex-column gap-1">
                                    <label for="yScaleSelector" class="font-bold pl-2 flex align-items-center">
                                        <span>Y-Axis Scaling</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Full Range starts the Y-axis at 0. Adjusted Range zooms the Y-axis to ±10% around the visible min/max values.</span></span>
                                    </label>
                                    <select id="yScaleSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="full">Full Range</option>
                                        <option value="adjusted" selected>Adjusted Range (±10%)</option>
                                    </select>
                                </div>
                                <div class="flex flex-column gap-1">
                                    <label for="showTitlesSelector" class="font-bold pl-2 flex align-items-center">
                                        <span>Graph Titles</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Show or hide the metric title header above each graph card.</span></span>
                                    </label>
                                    <select id="showTitlesSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="true" selected>Show Titles</option>
                                        <option value="false">Hide Titles</option>
                                    </select>
                                </div>
                                <div class="flex flex-column gap-1">
                                    <label for="showStatsSelector" class="font-bold pl-2 flex align-items-center">
                                        <span>Min / Max / Avg Stats</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Show or hide the Minimum, Average, Maximum, and Latest summary badges on each graph card.</span></span>
                                    </label>
                                    <select id="showStatsSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="true" selected>Show Stats</option>
                                        <option value="false">Hide Stats</option>
                                    </select>
                                </div>
                                <div class="flex flex-column gap-1">
                                    <label for="syncScrubbingSelector" class="font-bold pl-2 flex align-items-center">
                                        <span>Crosshair / Synchronized Scrubbing</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">When enabled, hovering over any graph draws a vertical time crosshair and displays synchronized tooltips across all visible graphs at that exact timestamp.</span></span>
                                    </label>
                                    <select id="syncScrubbingSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="true" selected>Enabled (Sync All Tooltips &amp; Crosshairs)</option>
                                        <option value="false">Disabled</option>
                                    </select>
                                </div>
                                <div class="flex flex-column gap-1">
                                    <label for="themeSelector" class="font-bold pl-2 flex align-items-center">
                                        <span>Theme</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Choose Light or Dark mode, or Auto to follow your browser/OS color scheme.</span></span>
                                    </label>
                                    <select id="themeSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="auto" selected>Auto (System Default)</option>
                                        <option value="light">Light</option>
                                        <option value="dark">Dark</option>
                                    </select>
                                </div>
                                <div class="flex flex-column gap-1">
                                    <label for="zoomPanSelector" class="font-bold pl-2 flex align-items-center">
                                        <span>Graph Zoom &amp; Pan</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Enable mouse-wheel/pinch zooming and click-drag panning along the time axis.</span></span>
                                    </label>
                                    <select id="zoomPanSelector" class="p-inputtext p-component w-full border-round-3xl" data-pc-name="inputtext" data-pc-section="root">
                                        <option value="false" selected>Disabled</option>
                                        <option value="true">Enabled</option>
                                    </select>
                                </div>
                                <div class="flex flex-column gap-1">
                                    <label for="layoutSelector" class="font-bold pl-2 flex align-items-center">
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
                                <div class="flex flex-column gap-1">
                                    <label for="fsHeightInput" class="font-bold pl-2 flex align-items-center">
                                        <span>Graph Height</span>
                                        <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Height of each graph card (e.g. 320px, 40vh, or 100%).</span></span>
                                    </label>
                                    <input type="text" id="fsHeightInput" class="p-inputtext p-component w-full border-round-3xl" value="320px" placeholder="e.g. 320px, 50vh, 100%" aria-label="Graph Height" data-pc-name="inputtext" data-pc-section="root">
                                </div>
                            </div>
                        </details>
                    </div>
                    <div class="rc-settings-right">
                        <details id="visibleGraphsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none hubitat-accordion" data-pc-name="card" data-pc-section="root">
                            <summary>
                                <div class="hubitat-summary-left flex align-items-center">
                                    <span>Visible Graphs and Display Order</span>
                                    <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Toggle metrics to show them, drag rows by the handle (⠿) to reorder, edit the text box to rename a graph, or click the color swatch to customize its line color.</span></span>
                                </div>
                                <span id="visibleGraphsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span>
                            </summary>
                            <div class="rc-accordion-body">
                                <div class="flex justify-content-end align-items-center">
                                    <button type="button" id="resetMetricListBtn" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0" title="Reset all graph names, colors, order, and selection to defaults"><span class="p-button-icon p-button-icon-left fa-regular fa-rotate-left"></span><span class="p-button-label">Reset to Default</span></button>
                                </div>
                                <div id="metricOrderList" class="flex flex-column gap-2"></div>
                            </div>
                        </details>
                        <details id="eventAnnotationsAccordion" class="p-card p-component border-1 surface-border border-round-lg shadow-none hubitat-accordion" data-pc-name="card" data-pc-section="root">
                            <summary>
                                <div class="hubitat-summary-left flex align-items-center">
                                    <span>Event Annotations</span>
                                    <span class="rc-help-trigger" tabindex="0"><i class="fa-regular fa-circle-question"></i><span class="rc-help-popup">Toggle vertical event markers on the graphs, customize their labels, or change their marker colors.</span></span>
                                </div>
                                <span id="eventAnnotationsAccordionIcon" class="hubitat-accordion-icon"><i class="fa-regular fa-chevron-down"></i></span>
                            </summary>
                            <div class="rc-accordion-body">
                                <div class="flex justify-content-end align-items-center">
                                    <button type="button" id="resetAnnotationListBtn" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap flex-shrink-0" title="Reset all event annotations, titles, and colors to defaults"><span class="p-button-icon p-button-icon-left fa-regular fa-rotate-left"></span><span class="p-button-label">Reset to Default</span></button>
                                </div>
                                <div id="annotationOrderList" class="flex flex-column gap-2"></div>
                            </div>
                        </details>
                    </div>
                </div>
            </div>
        </details>
        """
    }
}

String getSharedEditorMethodsJs() {
    return getCachedChildStaticString("sharedEditorMethodsJs") {
        """
        getSuggestedSubAppName: function() {
            var self = this;
            return (self.cfg && self.cfg.viewNumber) ? ('Graph View #' + self.cfg.viewNumber) : (self.childId ? ('Graph View #' + self.childId) : 'Graph View');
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
            var observers = [];
            var rafScheduled = false;
            function onMutate() {
                if (self._pageUnloading || self._syncingHostHeader || rafScheduled) return;
                if (window.frameElement && !window.frameElement.isConnected) {
                    cleanupObservers();
                    return;
                }
                rafScheduled = true;
                requestAnimationFrame(function() {
                    rafScheduled = false;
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
            }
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
            var nameInput = document.getElementById('subAppNameInput');
            var chosenLabel = (nameInput && nameInput.value.trim() !== '') ? nameInput.value.trim() : self.getSuggestedSubAppName();
            var valOf = function(id, fallback) {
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
                        '<span class="drag-handle">⠿</span>' +
                        switchHtml +
                        '<i class="fa-regular ' + iconClass + ' text-600 fa-fw"></i>' +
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
                    e.preventDefault();
                    e.stopPropagation();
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
                return la.localeCompare(lb, undefined, { numeric: true, sensitivity: 'base' });
            });
            var rowsSpec = [
                ['backup', 'backup_fail'],
                ['eth_on', 'eth_off'],
                ['update'],
                ['local_backup'],
                ['matter_on', 'matter_off'],
                ['reboot'],
                ['wifi_on', 'wifi_off'],
                ['zigbee_on', 'zigbee_off'],
                ['zwave_on', 'zwave_off']
            ];
            if (modeKeys.length > 0) {
                rowsSpec.push(modeKeys);
            }
            rowsSpec.sort(function(a, b) {
                var ka = a[0], kb = b[0];
                var la = (self.annotationCatalog[ka] && self.annotationCatalog[ka].label) || ka;
                var lb = (self.annotationCatalog[kb] && self.annotationCatalog[kb].label) || kb;
                return la.localeCompare(lb, undefined, { numeric: true, sensitivity: 'base' });
            });
            var html = '';
            rowsSpec.forEach(function(rowKeys) {
                var validKeys = rowKeys.filter(function(k) { return Boolean(self.annotationCatalog[k]); });
                if (validKeys.length === 0) return;
                if (validKeys.length > 1) {
                    var isChecked = validKeys.every(function(k) { return self.annotationVisibility[k] !== false; });
                    validKeys.forEach(function(k) { self.annotationVisibility[k] = isChecked; });
                    var checked = isChecked ? 'checked' : '';
                    var switchHtml = '<div class="p-inputswitch p-component p-inputswitch-fixed-width' + (isChecked ? ' p-highlight' : '') + '" data-pc-name="inputswitch" data-pc-section="root" data-p-highlight="' + (isChecked ? 'true' : 'false') + '" data-p-disabled="false" style="position: relative;">' +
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
                        return '<div class="flex align-items-center justify-content-between gap-2 w-full min-w-0">' +
                               '<div class="metric-item-left">' +
                               (idx === 0 ? switchHtml : spacerHtml) +
                               '<i class="fa-regular ' + meta.icon + ' text-600 fa-fw flex-shrink-0"></i>' +
                               titleInput +
                               '</div>' +
                               '<div class="flex align-items-center gap-2 flex-shrink-0">' +
                               colorInput +
                               '</div>' +
                               '</div>';
                    }).join('');
                    html += '<div class="metric-item-row flex-column align-items-stretch gap-2" style="cursor:default!important;">' +
                            groupRowsHtml +
                            '</div>';
                    return;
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
                html += '<div class="metric-item-row" style="cursor:default!important;">' +
                        '<div class="metric-item-left">' +
                        switchHtml +
                        '<i class="fa-regular ' + meta.icon + ' text-600 fa-fw"></i>' +
                        titleInput +
                        '</div>' +
                        '<div class="flex align-items-center gap-2 flex-shrink-0">' +
                        colorInput +
                        '</div>' +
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
        """
    }
}

String getSubAppInitJs() {
    return getCachedChildStaticString("subAppInitJs") {
        """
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
            self.currentYScale = self.cfg.yScale || 'adjusted';
            self.showTitles = String(self.cfg.showTitles !== 'false');
            self.showStats = String(self.cfg.showStats !== 'false');
            self.enableSyncScrub = (String(self.cfg.syncScrub) !== 'false');
            self.currentTheme = self.cfg.theme || 'auto';
            self.enableZoomPan = (String(self.cfg.zoom) === 'true');
            self.currentLayout = String(self.sanitizeCols ? self.sanitizeCols(self.cfg.cols || '1') : (self.cfg.cols || '1'));
            self.fsHeight = self.sanitizeHeight(self.cfg.height || '320px');

            var subAppAccordions = [
                { id: 'graphSettingsAccordion', icon: 'graphSettingsAccordionIcon', defaultOpen: true },
                { id: 'generalSettingsAccordion', icon: 'generalSettingsAccordionIcon', defaultOpen: false },
                { id: 'visibleGraphsAccordion', icon: 'visibleGraphsAccordionIcon', defaultOpen: false },
                { id: 'eventAnnotationsAccordion', icon: 'eventAnnotationsAccordionIcon', defaultOpen: false },
                { id: 'previewAccordion', icon: 'previewAccordionIcon', defaultOpen: true },
                { id: 'urlsAccordion', icon: 'urlsAccordionIcon', defaultOpen: false }
            ];
            subAppAccordions.forEach(function(item) {
                var el = document.getElementById(item.id);
                if (!el) return;
                var savedState = null;
                try { savedState = localStorage.getItem(self.storageKey('acc_' + item.id)); } catch (eLs) {}
                el.open = (savedState === 'true') ? true : ((savedState === 'false') ? false : Boolean(item.defaultOpen));
            });

            self.setupAccordionToggles(subAppAccordions);

            subAppAccordions.forEach(function(item) {
                var el = document.getElementById(item.id);
                if (!el) return;
                el.addEventListener('toggle', function() {
                    try { localStorage.setItem(self.storageKey('acc_' + item.id), el.open ? 'true' : 'false'); } catch (eLs) {}
                });
            });

            var previewAcc = document.getElementById('previewAccordion');
            if (previewAcc) {
                previewAcc.addEventListener('toggle', function() {
                    if (previewAcc.open) self.renderAllCharts();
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

            self.setupHostHeaderObserver();
            self.applySubAppTheme(self.currentTheme);
            self.loadSelectedDateFiles();

            setTimeout(function() {
                self.populateFormFields();
                self.renderMetricOrderList();
                self.renderAnnotationList();
                self.renderUrls();
                self.setupCopyButtons();
                self.startLivePolling();
                self.setupVisibilityListener();
                self.syncHostPageTitleAndHeader();
                if (window.autoCommitHubitatAppInstall) {
                    window.autoCommitHubitatAppInstall(self.childId);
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
                    var trimmed = nameInput.value.trim();
                    self.userEditedSubAppName = (trimmed !== '' && trimmed !== self.getSuggestedSubAppName());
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
                heightInput.addEventListener('input', function() {
                    self.fsHeight = self.sanitizeHeight(heightInput.value || '320px');
                    self.renderAllCharts();
                    self.onConfigChanged(false);
                });
                heightInput.addEventListener('change', function() {
                    self.fsHeight = self.sanitizeHeight(heightInput.value || '320px');
                    self.renderAllCharts();
                    self.onConfigChanged(true);
                });
            }

            self.applySubAppTheme(self.currentTheme);
            if (self.setupHubitatThemeObserver) {
                self.setupHubitatThemeObserver();
            }
            if (window.matchMedia) {
                window.matchMedia('(prefers-color-scheme: dark)').addEventListener('change', function() {
                    if (self.currentTheme === 'auto') {
                        self.applySubAppTheme('auto');
                        self.renderAllCharts();
                    }
                });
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
                yScaleSelector: function(v) { self.currentYScale = v; },
                showTitlesSelector: function(v) { self.showTitles = v; },
                showStatsSelector: function(v) { self.showStats = v; },
                syncScrubbingSelector: function(v) { self.enableSyncScrub = (v === 'true'); },
                zoomPanSelector: function(v) { self.enableZoomPan = (v === 'true'); },
                layoutSelector: function(v) { self.currentLayout = v; }
            };
            Object.keys(fieldMap).forEach(function(id) {
                var el = document.getElementById(id);
                if (el) {
                    el.addEventListener('change', function() {
                        fieldMap[id](el.value);
                        if (id === 'zoomPanSelector' && self.enableZoomPan) {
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
                    self.renderUrls();
                }
            } catch (err) {
            } finally {
                self._isSaving = false;
                if (self._pendingSave) {
                    self._pendingSave = false;
                    self.saveConfigNow();
                }
            }
        }
        """
    }
}

def renderCompactFullscreenEndpoint() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "401 Unauthorized: Invalid or missing access token.")
    }
    debugLog("Rendering Fullscreen view endpoint.")
    Map cfg = (params.metrics && !params.id) ? null : (getEffectiveConfig() + [id: app.id])
    String html = generateStandaloneHtml(cfg)
    return render(contentType: "text/html", data: html)
}

def renderCompactSvgEndpoint() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, text: "401 Unauthorized: Invalid or missing access token.")
    }
    debugLog("Rendering SVG view endpoint.")
    Map cfg = (params.metrics && !params.id) ? null : (getEffectiveConfig() + [id: app.id])
    String html = generateSvgHtml(cfg)
    return render(contentType: "text/html", data: html)
}

String getSharedChartEndpointConfigJs() {
    return getCachedChildStaticString("sharedChartEndpointConfigJs") {
        """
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
                var modeSlug = lower.replace(/^mode\\s*=?\\s*/, '').trim().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+\$/g, '');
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
            if (!val) return '';
            var trimmed = String(val).trim();
            if (/^\\d+(\\.\\d+)?(px|%|vh|rem|em)?\$/i.test(trimmed)) {
                return trimmed;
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
        onLivePointPolled: async function(lastReadStr) {
            var self = this;
            var latestAvailableDate = (self.availableDates && self.availableDates.length > 0) ? self.availableDates[self.availableDates.length - 1] : '';
            var includesLatestDate = (self.currentPreset !== 'custom') || (!latestAvailableDate) || (self.currentToDate >= latestAvailableDate);

            if (includesLatestDate) {
                var liveEpoch = (self.liveMetrics && Number(self.liveMetrics.epoch) > 0) ? Number(self.liveMetrics.epoch) : Date.now();
                var liveAnnotation = (self.liveMetrics && self.liveMetrics.annotation) ? String(self.liveMetrics.annotation) : '';

                var newPoint = {
                    epoch: liveEpoch,
                    time: lastReadStr,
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
                };

                var lastLoaded = self.loadedDataPoints.length > 0 ? self.loadedDataPoints[self.loadedDataPoints.length - 1] : null;
                if (lastLoaded && (lastLoaded.time === newPoint.time || lastLoaded.epoch === newPoint.epoch)) {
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
            if (this.currentYScale === 'adjusted' && allRawValues.length > 0) {
                var minVal = Math.min.apply(null, allRawValues), maxVal = Math.max.apply(null, allRawValues);
                var span = (maxVal - minVal) || (maxVal === 0 ? 1 : Math.abs(maxVal * 0.2));
                yAxisConfig.min = Math.max(0, minVal - (span * 0.10));
                yAxisConfig.max = maxVal + (span * 0.10);
                yAxisConfig.beginAtZero = false;
            }
            var rawMaxVal = (allRawValues.length > 0) ? Math.max.apply(null, allRawValues) : 0;
            var stepMap = {
                freeOs: 50,
                cpuAvg: rawMaxVal > 5 ? 1.0 : 0.5,
                totalJava: 50,
                freeJava: 25,
                directJava: 5,
                dbSize: 5,
                storageSize: rawMaxVal <= 2 ? 0.1 : (rawMaxVal <= 10 ? 0.5 : 1.0),
                gatewayPing: rawMaxVal > 50 ? 10 : 5,
                packetLoss: 10,
                pingJitter: rawMaxVal > 10 ? 5 : 1,
                uptime: 86400,
                temp: 5
            };
            var customStep = stepMap[k];
            if (customStep) {
                if (this.currentYScale === 'adjusted' && allRawValues.length > 0) {
                    yAxisConfig.min = Math.floor(yAxisConfig.min / customStep) * customStep;
                    yAxisConfig.max = Math.ceil(yAxisConfig.max / customStep) * customStep;
                } else if (allRawValues.length > 0) {
                    yAxisConfig.min = 0;
                    yAxisConfig.max = Math.ceil((rawMaxVal * 1.05) / customStep) * customStep || customStep;
                }
                yAxisConfig.ticks = Object.assign(yAxisConfig.ticks || {}, { stepSize: customStep, color: tickColor });
            }
            return yAxisConfig;
        },
        sanitizeCols: function(raw) {
            var n = parseInt(String(raw || '1').trim(), 10);
            if (isNaN(n) || n < 1) return 1;
            if (n > 10) return 10;
            return n;
        },
        applyEndpointConfigOrParams: function(defaultMetrics) {
            var params = new URLSearchParams(window.location.search);
            var cfg = this.savedConfig;
            if (cfg && cfg.id !== undefined) {
                this.activeMetrics = Array.isArray(cfg.metrics) ? cfg.metrics : String(cfg.metrics !== undefined ? cfg.metrics : (defaultMetrics || '')).split(',').filter(Boolean);
                this.currentPreset = cfg.preset || 'month';
                this.currentGranularity = cfg.granularity || '60';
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
                    try {
                        if (params.has(paramKey)) return JSON.parse(decodeURIComponent(params.get(paramKey))) || {};
                    } catch (e) {}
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
        """
    }
}

String getDashboardChartJs(Boolean isStandalone = false) {
    String cacheKey = isStandalone ? "dashboardChartJs_true" : "dashboardChartJs_false"
    return getCachedChildStaticString(cacheKey) {
        String renderTargetContainer = isStandalone ? "chartsContainer" : "mainChartsContainer"
        String canvasPrefix = isStandalone ? "chartCanvas_" : "mainCanvas_"
        String containerClass = isStandalone ? "chart-card" : "chart-card-main"

        """
        lttbDownsample: function(data, threshold) {
            if (threshold >= data.length || threshold === 0) return data;
            var sampled = [], sampledIndex = 0;
            var every = (data.length - 2) / (threshold - 2);
            var a = 0, maxAreaPoint, maxArea, area, nextA;
            sampled[sampledIndex++] = data[a];
            for (var i = 0; i < threshold - 2; i++) {
                var avgX = 0, avgY = 0, avgRangeStart = Math.floor((i + 1) * every) + 1, avgRangeEnd = Math.floor((i + 2) * every) + 1;
                avgRangeEnd = avgRangeEnd < data.length ? avgRangeEnd : data.length;
                var avgRangeLength = avgRangeEnd - avgRangeStart;
                for (; avgRangeStart < avgRangeEnd; avgRangeStart++) { avgX += data[avgRangeStart].x; avgY += data[avgRangeStart].y; }
                avgX /= avgRangeLength; avgY /= avgRangeLength;
                var rangeOffs = Math.floor((i + 0) * every) + 1, rangeTo = Math.floor((i + 1) * every) + 1;
                var pointAX = data[a].x, pointAY = data[a].y;
                maxArea = -1;
                for (; rangeOffs < rangeTo; rangeOffs++) {
                    area = Math.abs((pointAX - avgX) * (data[rangeOffs].y - pointAY) - (pointAX - data[rangeOffs].x) * (avgY - pointAY)) * 0.5;
                    if (area > maxArea) { maxArea = area; maxAreaPoint = data[rangeOffs]; nextA = rangeOffs; }
                }
                sampled[sampledIndex++] = maxAreaPoint;
                a = nextA;
            }
            sampled[sampledIndex++] = data[data.length - 1];
            return sampled;
        },
        getGranularPoints: function(rawPoints, metricKey) {
            var self = this;
            var intervalMin = parseInt(this.currentGranularity, 10) || 1;
            if (intervalMin <= 1 || !rawPoints || rawPoints.length === 0) return rawPoints;
            var metricKeys = (this.metricOrder && this.metricVisibility)
                ? this.metricOrder.filter(function(k) { return Boolean(self.metricVisibility[k]); })
                : ((this.activeMetrics && this.activeMetrics.length > 0) ? this.activeMetrics.slice() : ['freeOs','cpuAvg','totalJava','freeJava','directJava','dbSize','storageSize','gatewayPing','packetLoss','pingJitter','uptime','temp']);
            if (metricKey && metricKeys.indexOf(metricKey) === -1) metricKeys.push(metricKey);
            var lastEpoch = rawPoints[rawPoints.length - 1].epoch || 0;
            var cacheKey = intervalMin + '_' + rawPoints.length + '_' + lastEpoch + '_' + metricKeys.join(',');
            if (this._granularCacheKey === cacheKey && this._granularCacheData) {
                return this._granularCacheData;
            }
            var intervalMs = intervalMin * 60 * 1000;
            var aggregated = [];
            var bucket = [];
            var bucketEpoch = rawPoints[0].epoch;
            function flushBucket(bList) {
                var entry = Object.assign({}, bList[0]);
                entry.time = bList[0].time;
                for (var m = 0; m < metricKeys.length; m++) {
                    var k = metricKeys[m];
                    var sum = 0, validCount = 0;
                    for (var b = 0; b < bList.length; b++) {
                        if (bList[b][k] !== undefined && bList[b][k] !== null) { sum += Number(bList[b][k]); validCount++; }
                    }
                    entry[k] = validCount > 0 ? Number((sum / validCount).toFixed(2)) : 0;
                }
                aggregated.push(entry);
            }
            for (var i = 0; i < rawPoints.length; i++) {
                var p = rawPoints[i];
                if (p.epoch - bucketEpoch < intervalMs) {
                    bucket.push(p);
                } else {
                    if (bucket.length > 0) flushBucket(bucket);
                    bucket = [p];
                    bucketEpoch = p.epoch;
                }
            }
            if (bucket.length > 0) flushBucket(bucket);
            this._granularCacheKey = cacheKey;
            this._granularCacheData = aggregated;
            return aggregated;
        },
        extractRawEvents: function() {
            var self = this;
            if (self.currentAnnotation === 'false' || !self.loadedDataPoints || self.loadedDataPoints.length === 0) return [];
            var rawEvents = [];
            for (var i = 0; i < self.loadedDataPoints.length; i++) {
                var point = self.loadedDataPoints[i];
                var annVal = point.annotation || '';
                if (typeof annVal === 'string' && annVal.trim().length > 0) {
                    var labels = annVal.split(';');
                    for (var j = 0; j < labels.length; j++) {
                        var cleanLabel = labels[j].trim();
                        if (cleanLabel.length > 0) {
                            var annKey = self.classifyAnnotationKey ? self.classifyAnnotationKey(cleanLabel) : 'update';
                            if (self.annotationVisibility && self.annotationVisibility[annKey] === false) {
                                continue;
                            }
                            var displayTitle = cleanLabel;
                            var customTitle = (self.annotationCustomLabels && self.annotationCustomLabels[annKey]) ? self.annotationCustomLabels[annKey].trim() : '';
                            if (customTitle) {
                                if (annKey === 'update' && cleanLabel.toLowerCase() !== 'firmware update') {
                                    displayTitle = customTitle + ' (' + cleanLabel + ')';
                                } else {
                                    displayTitle = customTitle;
                                }
                            }
                            var defaultColor = (self.annotationCatalog && self.annotationCatalog[annKey]) ? self.annotationCatalog[annKey].color : '#6f42c1';
                            var chosenColor = self.sanitizeHexColor(self.annotationColors && self.annotationColors[annKey], defaultColor);
                            rawEvents.push({
                                key: annKey,
                                label: displayTitle,
                                color: chosenColor,
                                epoch: Number(point.epoch)
                            });
                        }
                    }
                }
            }
            rawEvents.sort(function(a, b) { return a.epoch - b.epoch; });
            return rawEvents;
        },
        findClosestRenderedIndex: function(renderedPoints, targetEpoch) {
            var low = 0;
            var high = renderedPoints.length - 1;
            if (high <= 0) return 0;
            while (low <= high) {
                var mid = (low + high) >>> 1;
                var midEpoch = Number(renderedPoints[mid].epoch);
                if (midEpoch < targetEpoch) {
                    low = mid + 1;
                } else if (midEpoch > targetEpoch) {
                    high = mid - 1;
                } else {
                    return mid;
                }
            }
            if (low >= renderedPoints.length) return renderedPoints.length - 1;
            if (high < 0) return 0;
            var diffLow = Math.abs(Number(renderedPoints[low].epoch) - targetEpoch);
            var diffHigh = Math.abs(Number(renderedPoints[high].epoch) - targetEpoch);
            return (diffLow < diffHigh) ? low : high;
        },
        buildAnnotations: function(renderedPoints, metricKey, preExtractedEvents, overrideWidth) {
            var self = this;
            if (self.currentAnnotation === 'false' || !renderedPoints || renderedPoints.length === 0) return {};

            var rawEvents = preExtractedEvents || self.extractRawEvents();
            if (rawEvents.length === 0) return {};

            var estWidth = overrideWidth || 700;
            if (!overrideWidth) {
                var canvas = metricKey ? document.getElementById('${canvasPrefix}' + metricKey) : null;
                if (canvas && canvas.clientWidth > 0) {
                    estWidth = canvas.clientWidth;
                } else {
                    var container = document.getElementById('${renderTargetContainer}');
                    if (container && container.clientWidth > 0) {
                        estWidth = container.clientWidth;
                        var colsCount = self.sanitizeCols ? self.sanitizeCols(self.layoutCols || self.currentLayout || '1') : (parseInt(self.layoutCols || self.currentLayout || '1', 10) || 1);
                        if (colsCount > 1) {
                            estWidth = Math.floor(estWidth / colsCount) - 16;
                        }
                    } else if (typeof window !== 'undefined' && window.innerWidth > 0) {
                        estWidth = window.innerWidth - 30;
                    }
                }
            }
            estWidth = Math.max(280, estWidth);

            var totalPoints = Math.max(1, renderedPoints.length);
            var pxPerUnit = estWidth / totalPoints;

            var measurer = document.createElement('canvas').getContext('2d');
            measurer.font = '600 10px system-ui, -apple-system, sans-serif';

            var annotations = {};
            var tierRightEdges = [];

            rawEvents.forEach(function(item, idx) {
                var closestIndex = self.findClosestRenderedIndex(renderedPoints, item.epoch);
                var xPos = closestIndex * pxPerUnit;
                var textWidth = measurer.measureText(item.label).width;
                var badgeWidth = textWidth + 14;
                var badgeRightEdge = xPos + (badgeWidth / 2);

                var chosenTier = 0;
                while (chosenTier < tierRightEdges.length) {
                    if (xPos >= tierRightEdges[chosenTier] + 6) {
                        break;
                    }
                    chosenTier++;
                }

                tierRightEdges[chosenTier] = badgeRightEdge;

                annotations['evt_' + idx] = {
                    type: 'line',
                    scaleID: 'x',
                    value: closestIndex,
                    borderColor: item.color || '#6f42c1',
                    borderWidth: 2,
                    borderDash: [4, 4],
                    label: {
                        display: true,
                        content: item.label,
                        position: 'end',
                        yAdjust: -6 - (chosenTier * 22),
                        backgroundColor: 'rgba(52, 64, 84, 0.88)',
                        color: '#ffffff',
                        font: { size: 10, weight: '600' },
                        padding: 4
                    }
                };
            });

            return annotations;
        },
        resetChartZoom: function(metricKey, e) {
            if (e) {
                if (typeof e.preventDefault === 'function') e.preventDefault();
                if (typeof e.stopPropagation === 'function') e.stopPropagation();
            }
            var app = window.DashboardApp || this;
            var chart = app.chartInstances[metricKey];
            if (chart && typeof chart.resetZoom === 'function') {
                chart.resetZoom();
            }
        },
        syncScrubIndex: function(sourceChart, targetIndex) {
            var self = this;
            if (!self.enableSyncScrub || !self.chartInstances) return;
            Object.keys(self.chartInstances).forEach(function(k) {
                var chart = self.chartInstances[k];
                if (chart && chart !== sourceChart && chart.data && chart.data.datasets && chart.data.datasets.length > 0) {
                    var meta = chart.getDatasetMeta(0);
                    if (meta && meta.data && meta.data[targetIndex]) {
                        var point = meta.data[targetIndex];
                        chart.tooltip.setActiveElements([{ datasetIndex: 0, index: targetIndex }], { x: point.x, y: point.y });
                        chart._activeCrosshairIndex = targetIndex;
                        chart.draw();
                    }
                }
            });
        },
        clearSyncScrub: function(sourceChart) {
            var self = this;
            if (!self.chartInstances) return;
            Object.keys(self.chartInstances).forEach(function(k) {
                var chart = self.chartInstances[k];
                if (chart && chart !== sourceChart) {
                    chart.tooltip.setActiveElements([], {});
                    chart._activeCrosshairIndex = null;
                    chart.draw();
                }
            });
        },
        setupPreviewCardDragReorder: function(container) {
            var self = this;
            if (!container) return;
            var cards = container.querySelectorAll('.chart-card-main[data-metric]');
            cards.forEach(function(card) {
                var handle = card.querySelector('.chart-card-drag-handle');
                if (handle) {
                    handle.addEventListener('mousedown', function() { card.setAttribute('draggable', 'true'); });
                    handle.addEventListener('mouseup', function() { card.removeAttribute('draggable'); });
                    handle.addEventListener('mouseleave', function() { if (!card.classList.contains('dragging')) card.removeAttribute('draggable'); });
                }
                card.addEventListener('dragstart', function(e) {
                    var mKey = card.getAttribute('data-metric');
                    if (!mKey) { e.preventDefault(); return; }
                    self._draggedChartMetric = mKey;
                    card.classList.add('dragging');
                    if (e.dataTransfer) {
                        e.dataTransfer.effectAllowed = 'move';
                        try { e.dataTransfer.setData('text/plain', mKey); } catch (err) {}
                    }
                });
                card.addEventListener('dragend', function(e) {
                    if (e) { e.preventDefault(); e.stopPropagation(); }
                    card.classList.remove('dragging');
                    card.removeAttribute('draggable');
                    cards.forEach(function(c) { c.classList.remove('drag-over'); });
                    self._draggedChartMetric = null;
                });
                card.addEventListener('dragover', function(e) {
                    if (!self._draggedChartMetric) return;
                    e.preventDefault();
                    if (e.dataTransfer) e.dataTransfer.dropEffect = 'move';
                    if (card.getAttribute('data-metric') !== self._draggedChartMetric) {
                        card.classList.add('drag-over');
                    }
                });
                card.addEventListener('dragleave', function(e) {
                    if (e) { e.preventDefault(); e.stopPropagation(); }
                    card.classList.remove('drag-over');
                });
                card.addEventListener('drop', function(e) {
                    if (!self._draggedChartMetric) return;
                    e.preventDefault();
                    e.stopPropagation();
                    card.classList.remove('drag-over');
                    var srcMetric = self._draggedChartMetric;
                    var tgtMetric = card.getAttribute('data-metric');
                    self._draggedChartMetric = null;
                    if (!srcMetric || !tgtMetric || srcMetric === tgtMetric) return;
                    var srcIdx = self.metricOrder.indexOf(srcMetric);
                    var tgtIdx = self.metricOrder.indexOf(tgtMetric);
                    if (srcIdx !== -1 && tgtIdx !== -1 && srcIdx !== tgtIdx) {
                        var moved = self.metricOrder.splice(srcIdx, 1)[0];
                        var newTgtIdx = self.metricOrder.indexOf(tgtMetric);
                        if (srcIdx < tgtIdx) {
                            self.metricOrder.splice(newTgtIdx + 1, 0, moved);
                        } else {
                            self.metricOrder.splice(newTgtIdx, 0, moved);
                        }
                        if (self.renderMetricOrderList) self.renderMetricOrderList();
                        if (self.updateSuggestedSubAppName) self.updateSuggestedSubAppName(false);
                        self.renderAllCharts();
                        if (self.onConfigChanged) self.onConfigChanged(true);
                    }
                });
            });
        },
        renderAllCharts: function() {
            var self = this;
            if (!window._rcChartLibsReady || typeof Chart === 'undefined' || self._isLoadingFiles) {
                return;
            }
            var container = document.getElementById('${renderTargetContainer}');
            if (!container) return;

            var active = (self.metricOrder && self.metricVisibility) ? self.metricOrder.filter(function(k) { return self.metricVisibility[k]; }) : (self.activeMetrics || []);
            if (active.length === 0) {
                Object.keys(self.chartInstances).forEach(function(k) {
                    try { self.chartInstances[k].destroy(); } catch (e) {}
                });
                self.chartInstances = {};
                container.innerHTML = '<div class="surface-ground border-1 surface-border border-round-lg p-5 text-center text-600 text-sm">No metrics selected to display.</div>';
                return;
            }

            var colsCount = self.sanitizeCols ? self.sanitizeCols(self.layoutCols || self.currentLayout || '1') : (parseInt(self.layoutCols || self.currentLayout || '1', 10) || 1);
            var isGrid = (colsCount > 1);
            var colsChanged = (self._lastRenderedCols !== undefined && self._lastRenderedCols !== colsCount);
            self._lastRenderedCols = colsCount;
            if (isGrid) {
                container.style.display = 'grid';
                container.style.gridTemplateColumns = 'repeat(' + colsCount + ', minmax(0, 1fr))';
                container.style.gap = '1rem';
            } else {
                container.style.display = 'flex';
                container.style.flexDirection = 'column';
                container.style.gridTemplateColumns = '';
                container.style.gap = '0';
            }

            var existingKeys = Object.keys(self.chartInstances);
            var hasResetBtns = Boolean(container.querySelector('.btn-reset-zoom'));
            var hasSpinner = Boolean(container.querySelector('#chartsLoadingSpinner'));
            var zoomStateChanged = (self.enableZoomPan !== hasResetBtns);

            var needsDomRebuild = hasSpinner ||
                                   zoomStateChanged ||
                                   existingKeys.length !== active.length ||
                                   active.some(function(k, idx) { return existingKeys[idx] !== k; });

            var customHeightStyle = '';
            var hVal = self.sanitizeHeight(self.customHeight || self.fsHeight);
            if (hVal) {
                customHeightStyle = (/^\\d+\$/.test(hVal)) ? ('height:' + hVal + 'px; max-height:' + hVal + 'px;') : ('height:' + hVal + '; max-height:' + hVal + ';');
            }

            var displayBadges = (self.showStats !== 'false');
            var displayTitles = (self.showTitles !== 'false');

            if (needsDomRebuild) {
                existingKeys.forEach(function(k) {
                    try { self.chartInstances[k].destroy(); } catch (e) {}
                });
                self.chartInstances = {};

                var html = '';
                var statBadgeCls = 'p-tag p-component surface-ground border-1 surface-border text-color font-normal gap-1';
                var isPreviewEditor = Boolean(!${isStandalone} && self.metricOrder && self.metricVisibility);
                active.forEach(function(k) {
                    var defaultLabel = self.metricOptions[k] || k;
                    var rawDisplayLabel = (self.metricCustomLabels && self.metricCustomLabels[k] !== undefined && self.metricCustomLabels[k].trim() !== '') ? self.metricCustomLabels[k] : defaultLabel;
                    var displayLabel = escapeHtml(rawDisplayLabel);
                    var iconClass = self.getDefaultIcon(k);
                    var dragHandleHtml = isPreviewEditor ? '<span class="chart-card-drag-handle" title="Drag to reorder graph" aria-label="Drag to reorder graph">⠿</span>' : '';
                    var headerHtml = '<div class="chart-card-header" id="headerWrap_' + k + '" style="' + (displayTitles ? '' : 'display:none;') + '"><i class="fa-regular ' + iconClass + ' text-600"></i><span id="titleText_' + k + '">' + displayLabel + '</span></div>';
                    var resetBtn = self.enableZoomPan ? '<button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap btn-reset-zoom" onclick="window.DashboardApp ? window.DashboardApp.resetChartZoom(\\'' + k + '\\', event) : DashboardApp.resetChartZoom(\\'' + k + '\\', event)"><span class="p-button-icon p-button-icon-left fa-regular fa-rotate-left"></span><span class="p-button-label">Reset Zoom</span></button>' : '';
                    html += '<div class="${containerClass}" data-metric="' + k + '" style="margin-bottom:' + (isGrid ? '0' : '1rem') + ';">' + dragHandleHtml + headerHtml + '<div class="rc-chart-canvas-wrap" style="' + customHeightStyle + '"><canvas id="${canvasPrefix}' + k + '"></canvas></div><div class="rc-chart-footer"><div>' + resetBtn + '</div><div class="rc-chart-badges" style="' + (displayBadges ? '' : 'display:none;') + '"><span class="' + statBadgeCls + '"><span>Max:</span><strong id="badgeMax_' + k + '">--</strong></span><span class="' + statBadgeCls + '"><span>Min:</span><strong id="badgeMin_' + k + '">--</strong></span><span class="' + statBadgeCls + '"><span>Avg:</span><strong id="badgeAvg_' + k + '">--</strong></span></div></div></div>';
                });
                container.innerHTML = html;
                if (isPreviewEditor && self.setupPreviewCardDragReorder) {
                    self.setupPreviewCardDragReorder(container);
                }
            } else {
                active.forEach(function(k) {
                    var headerEl = document.getElementById('headerWrap_' + k);
                    if (headerEl) headerEl.style.display = displayTitles ? 'flex' : 'none';
                    var titleTextEl = document.getElementById('titleText_' + k);
                    if (titleTextEl) {
                        var defaultLabel = self.metricOptions[k] || k;
                        var rawDisplayLabel = (self.metricCustomLabels && self.metricCustomLabels[k] !== undefined && self.metricCustomLabels[k].trim() !== '') ? self.metricCustomLabels[k] : defaultLabel;
                        titleTextEl.textContent = rawDisplayLabel;
                    }
                    var wrapEl = document.getElementById('${canvasPrefix}' + k)?.parentElement;
                    if (wrapEl && customHeightStyle) {
                        wrapEl.style.cssText = customHeightStyle;
                    }
                    var cardEl = wrapEl ? wrapEl.parentElement : null;
                    if (cardEl) {
                        cardEl.style.marginBottom = isGrid ? '0' : '1rem';
                    }
                });
                container.querySelectorAll('.rc-chart-badges').forEach(function(el) {
                    el.style.display = displayBadges ? 'flex' : 'none';
                });
            }

            var isDark = (document.documentElement.getAttribute('data-theme') === 'dark');
            var gridColor = isDark ? 'rgba(255, 255, 255, 0.08)' : 'rgba(0, 0, 0, 0.06)';
            var tickColor = isDark ? '#94a3b8' : '#6c757d';

            var zoomPluginConfig = self.enableZoomPan ? {
                zoom: {
                    wheel: { enabled: true },
                    pinch: { enabled: true },
                    mode: 'x'
                },
                pan: {
                    enabled: true,
                    mode: 'x'
                }
            } : false;

            var crosshairPlugin = {
                id: 'syncCrosshairScrubber',
                afterDraw: function(chart) {
                    var idx = (chart._activeCrosshairIndex !== undefined && chart._activeCrosshairIndex !== null) ? chart._activeCrosshairIndex : (chart.tooltip?._active && chart.tooltip._active[0] ? chart.tooltip._active[0].index : null);
                    if (idx !== null && chart.scales.x && chart.getDatasetMeta(0)?.data[idx]) {
                        var x = chart.getDatasetMeta(0).data[idx].x;
                        var topY = chart.scales.y.top;
                        var bottomY = chart.scales.y.bottom;
                        var ctx = chart.ctx;
                        ctx.save();
                        ctx.beginPath();
                        ctx.moveTo(x, topY);
                        ctx.lineTo(x, bottomY);
                        ctx.lineWidth = 1;
                        ctx.setLineDash([3, 3]);
                        ctx.strokeStyle = isDark ? 'rgba(255, 255, 255, 0.45)' : 'rgba(0, 0, 0, 0.35)';
                        ctx.stroke();
                        ctx.restore();
                    }
                }
            };

            var rawEvents = self.extractRawEvents();

            active.forEach(function(k) {
                var chosenColor = self.sanitizeHexColor(self.metricColors && self.metricColors[k], self.getDefaultColor(k));
                var bgAlpha = 'rgba(0, 123, 255, 0.15)';
                if (chosenColor.startsWith('#') && chosenColor.length === 7) {
                    var cr = parseInt(chosenColor.slice(1,3), 16);
                    var cg = parseInt(chosenColor.slice(3,5), 16);
                    var cb = parseInt(chosenColor.slice(5,7), 16);
                    bgAlpha = 'rgba(' + cr + ',' + cg + ',' + cb + ',' + (isDark ? '0.18' : '0.15') + ')';
                }
                var meta = { color: chosenColor, bg: bgAlpha };
                var defaultLabel = self.metricOptions[k] || k;
                var rawDisplayLabel = (self.metricCustomLabels && self.metricCustomLabels[k] !== undefined && self.metricCustomLabels[k].trim() !== '') ? self.metricCustomLabels[k] : defaultLabel;

                var workingPoints = self.getGranularPoints(self.loadedDataPoints, k);
                var allRawValues = workingPoints.map(function(d) { return (d[k] !== undefined && d[k] !== null) ? Number(d[k]) : 0; });

                var maxEl = document.getElementById('badgeMax_' + k);
                var minEl = document.getElementById('badgeMin_' + k);
                var avgEl = document.getElementById('badgeAvg_' + k);
                if (allRawValues.length > 0) {
                    var maxVal = Math.max.apply(null, allRawValues);
                    var minVal = Math.min.apply(null, allRawValues);
                    var sumVal = allRawValues.reduce(function(a, b) { return a + b; }, 0);
                    if (maxEl) maxEl.textContent = self.formatNumber(maxVal);
                    if (minEl) minEl.textContent = self.formatNumber(minVal);
                    if (avgEl) avgEl.textContent = self.formatNumber(sumVal / allRawValues.length);
                } else {
                    if (maxEl) maxEl.textContent = '--';
                    if (minEl) minEl.textContent = '--';
                    if (avgEl) avgEl.textContent = '--';
                }

                var labels, plotValues, finalRenderedPoints;
                if (workingPoints.length > 1000) {
                    var structuredData = workingPoints.map(function(d, idx) { return { x: idx, y: (d[k] !== undefined && d[k] !== null) ? Number(d[k]) : 0, rawTime: d.time, epoch: d.epoch }; });
                    var decimated = self.lttbDownsample(structuredData, 1000);
                    labels = decimated.map(function(d) { return d.rawTime || ''; });
                    plotValues = decimated.map(function(d) { return d.y; });
                    finalRenderedPoints = decimated;
                } else {
                    labels = workingPoints.map(function(d) { return d.time || ''; });
                    plotValues = allRawValues;
                    finalRenderedPoints = workingPoints;
                }

                var yAxisConfig = self.computeYAxisConfig(k, allRawValues, gridColor, tickColor);

                var isDense = plotValues.length > 150;
                var existingChart = self.chartInstances[k];
                var chartAnnotations = self.buildAnnotations(finalRenderedPoints, k, rawEvents);

                if (existingChart) {
                    existingChart.data.labels = labels;
                    existingChart.data.datasets[0].label = rawDisplayLabel;
                    existingChart.data.datasets[0].data = plotValues;
                    existingChart.data.datasets[0].borderColor = meta.color;
                    existingChart.data.datasets[0].backgroundColor = meta.bg;
                    existingChart.data.datasets[0].tension = isDense ? 0 : 0.2;
                    existingChart.data.datasets[0].pointRadius = isDense ? 0 : 3;
                    existingChart.options.scales.x = Object.assign(existingChart.options.scales.x || {}, {
                        type: 'category',
                        grid: { color: gridColor },
                        ticks: { color: tickColor }
                    });
                    existingChart.options.scales.y = Object.assign(existingChart.options.scales.y || {}, yAxisConfig);
                    if (!existingChart.options.plugins) {
                        existingChart.options.plugins = {};
                    }
                    existingChart.options.plugins.legend = { display: false };
                    existingChart.options.plugins.annotation = {
                        annotations: chartAnnotations
                    };
                    existingChart.options.plugins.zoom = zoomPluginConfig;
                    existingChart.update('none');
                    if (colsChanged) {
                        try { existingChart.resize(); } catch (eRs) {}
                    }
                } else {
                    var canvas = document.getElementById('${canvasPrefix}' + k);
                    if (!canvas) return;
                    var ctx = canvas.getContext('2d');
                    var pluginsConfig = {
                        legend: { display: false },
                        annotation: { annotations: chartAnnotations },
                        tooltip: {
                            mode: 'index',
                            intersect: false,
                            callbacks: {
                                label: function(context) {
                                    var lbl = displayTitles ? (context.dataset.label || '') : '';
                                    if (lbl) lbl += ': ';
                                    if (context.parsed.y !== null) lbl += self.formatNumber(context.parsed.y);
                                    return lbl;
                                }
                            }
                        }
                    };
                    if (zoomPluginConfig) {
                        pluginsConfig.zoom = zoomPluginConfig;
                    }

                    var newChart = new Chart(ctx, {
                        type: 'line',
                        data: {
                            labels: labels,
                            datasets: [{
                                label: rawDisplayLabel,
                                data: plotValues,
                                borderColor: meta.color,
                                backgroundColor: meta.bg,
                                fill: true,
                                tension: isDense ? 0 : 0.2,
                                pointRadius: isDense ? 0 : 3,
                                pointHoverRadius: 5
                            }]
                        },
                        plugins: [crosshairPlugin],
                        options: {
                            responsive: true,
                            maintainAspectRatio: false,
                            animation: false,
                            layout: {
                                padding: {
                                    bottom: 24
                                }
                            },
                            interaction: {
                                mode: 'index',
                                intersect: false
                            },
                            onHover: function(evt, activeElements, chart) {
                                if (activeElements && activeElements.length > 0) {
                                    self.syncScrubIndex(chart, activeElements[0].index);
                                } else {
                                    self.clearSyncScrub(chart);
                                }
                            },
                            scales: {
                                x: {
                                    type: 'category',
                                    grid: { color: gridColor },
                                    ticks: { color: tickColor }
                                },
                                y: yAxisConfig
                            },
                            plugins: pluginsConfig
                        }
                    });

                    canvas.addEventListener('mouseleave', function() {
                        self.clearSyncScrub(null);
                    });

                    self.chartInstances[k] = newChart;
                }
            });
        },
        """
    }
}

String generateStandaloneHtml(Map savedConfigMap = null) {
    Map boot = parent.getSubAppBootstrapData(app.id as Long, savedConfigMap) ?: [:]
    Map metricOptions = (boot.metricOptions instanceof Map) ? (Map) boot.metricOptions : [:]
    List fileList = (boot.fileList instanceof List) ? (List) boot.fileList : []
    List availableDates = (boot.availableDates instanceof List) ? (List) boot.availableDates : []
    Map liveMetrics = (boot.liveMetrics instanceof Map) ? (Map) boot.liveMetrics : [:]
    List pendingLines = (boot.pendingLines instanceof List) ? (List) boot.pendingLines : []
    Boolean collectionDisabled = (boot.collectionDisabled == true)
    Boolean includeZoom = (savedConfigMap?.zoom?.toString() == "true" || params?.zoom?.toString() == "true")
    String childIdStr = app.id.toString()
    String childTokenStr = (state.accessToken ?: params?.access_token ?: "").toString()
    String apiFilePath = "/apps/api/${childIdStr}/api/file?access_token=${childTokenStr}"
    String apiLivePath = "/apps/api/${childIdStr}/api/live?access_token=${childTokenStr}"

    String liveMetricsJson = groovy.json.JsonOutput.toJson(liveMetrics).replace("</script>", "<\\/script>")
    String metricOptionsJson = groovy.json.JsonOutput.toJson(metricOptions).replace("</script>", "<\\/script>")
    String availableDatesJson = groovy.json.JsonOutput.toJson(availableDates).replace("</script>", "<\\/script>")
    String fileListJson = groovy.json.JsonOutput.toJson(fileList).replace("</script>", "<\\/script>")
    String pendingLinesJson = groovy.json.JsonOutput.toJson(pendingLines).replace("</script>", "<\\/script>")
    String savedConfigJson = groovy.json.JsonOutput.toJson(savedConfigMap ?: [:]).replace("</script>", "<\\/script>")

    StringBuilder sb = new StringBuilder()
    sb.append("""
        <!DOCTYPE html>
        <html lang="en">
        <head>
            <meta charset="utf-8">
            <meta name="viewport" content="width=device-width, initial-scale=1">
            <title>Hub Metric Graphing</title>
            <link rel="stylesheet" href="/ui2/css/primevue.min.css">
            <link rel="stylesheet" href="/ui2/css/primeflex.min.css">
            <link rel="stylesheet" href="/ui2/css/fontawesome.min.css">
            <link rel="stylesheet" href="/ui2/css/fontawesome-regular.min.css">
            ${boot.headLinks ?: ""}
            ${getSharedChartPreloadLinks(includeZoom)}
            <style class="rc-theme-style">
    """)
    sb.append(boot.cssBlock ?: "")
    sb.append("\n")
    sb.append(getSubAppCssBlock())
    sb.append("""
                body { background-color: var(--surface-ground, #f4f6f9); color: var(--text-color, #212529); padding: 15px; margin: 0; font-family: var(--font-family, Roboto, system-ui, -apple-system, sans-serif); transition: background-color 0.2s ease, color 0.2s ease; }
                .chart-card { background: var(--surface-card, #ffffff); border-radius: 0.5rem; padding: 15px; border: 1px solid var(--surface-border, #dee2e6); }
            </style>
        </head>
        <body>
            <div class="w-full p-0" id="chartsContainer"></div>
            <script>
            (function() {
    """)
    sb.append(boot.jsPrelude ?: "")
    sb.append("\n")
    sb.append(getSubAppJsPrelude())
    sb.append("""
                var StandaloneApp = {
                    apiFilePath: '${apiFilePath}',
                    apiLivePath: '${apiLivePath}',
                    metricOptions: ${metricOptionsJson},
                    availableDates: ${availableDatesJson},
                    liveMetrics: ${liveMetricsJson},
                    fileList: ${fileListJson},
                    pendingLines: ${pendingLinesJson},
                    savedConfig: ${savedConfigJson},
                    collectionDisabled: ${collectionDisabled},
                    chartInstances: {},
                    loadedDataPoints: [],
                    metricColors: {},
                    metricCustomLabels: {},
                    annotationVisibility: {},
                    annotationColors: {},
                    annotationCustomLabels: {},
                    enableZoomPan: false,
                    enableSyncScrub: true,
                    init: function() {
                        this.setupAnnotationsState();
                        this.applyEndpointConfigOrParams('');
                        this.applyThemeAttribute(this.currentTheme);
                        this.loadSelectedDateFiles();
                        this.startLivePolling();
                        this.setupVisibilityListener();
                    },
    """)
    sb.append(boot.dataAndLiveJs ?: "")
    sb.append("\n")
    sb.append(getSharedChartEndpointConfigJs())
    sb.append("\n")
    sb.append(getDashboardChartJs(true))
    sb.append("""};
                window.DashboardApp = StandaloneApp;
                StandaloneApp.init();
                var initLibs = [
                    'https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js',
                    'https://cdn.jsdelivr.net/npm/chartjs-plugin-annotation@3.0.1/dist/chartjs-plugin-annotation.min.js'
                ];
                if (StandaloneApp.enableZoomPan) {
                    initLibs.push(
                        'https://cdn.jsdelivr.net/npm/hammerjs@2.0.8/hammer.min.js',
                        'https://cdn.jsdelivr.net/npm/chartjs-plugin-zoom@2.0.1/dist/chartjs-plugin-zoom.min.js'
                    );
                }
                loadScriptChain(initLibs, function() {
                    StandaloneApp.renderAllCharts();
                });
            })();
            </script>
        </body>
        </html>
    """)
    return sb.toString()
}

String generateSvgHtml(Map savedConfigMap = null) {
    Map boot = parent.getSubAppBootstrapData(app.id as Long, savedConfigMap) ?: [:]
    Map metricOptions = (boot.metricOptions instanceof Map) ? (Map) boot.metricOptions : [:]
    List fileList = (boot.fileList instanceof List) ? (List) boot.fileList : []
    List availableDates = (boot.availableDates instanceof List) ? (List) boot.availableDates : []
    Map liveMetrics = (boot.liveMetrics instanceof Map) ? (Map) boot.liveMetrics : [:]
    List pendingLines = (boot.pendingLines instanceof List) ? (List) boot.pendingLines : []
    Boolean collectionDisabled = (boot.collectionDisabled == true)
    String childIdStr = app.id.toString()
    String childTokenStr = (state.accessToken ?: params?.access_token ?: "").toString()
    String apiFilePath = "/apps/api/${childIdStr}/api/file?access_token=${childTokenStr}"
    String apiLivePath = "/apps/api/${childIdStr}/api/live?access_token=${childTokenStr}"

    String liveMetricsJson = groovy.json.JsonOutput.toJson(liveMetrics).replace("</script>", "<\\/script>")
    String metricOptionsJson = groovy.json.JsonOutput.toJson(metricOptions).replace("</script>", "<\\/script>")
    String availableDatesJson = groovy.json.JsonOutput.toJson(availableDates).replace("</script>", "<\\/script>")
    String fileListJson = groovy.json.JsonOutput.toJson(fileList).replace("</script>", "<\\/script>")
    String pendingLinesJson = groovy.json.JsonOutput.toJson(pendingLines).replace("</script>", "<\\/script>")
    String savedConfigJson = groovy.json.JsonOutput.toJson(savedConfigMap ?: [:]).replace("</script>", "<\\/script>")

    StringBuilder sb = new StringBuilder()
    sb.append("""
        <!DOCTYPE html>
        <html lang="en">
        <head>
            <meta charset="utf-8">
            <title>Hubitat Metric SVG Export</title>
            <link rel="preconnect" href="https://cdn.jsdelivr.net" crossorigin>
            ${getSharedChartPreloadLinks(false)}
            <style>
                body, html { margin: 0; padding: 0; width: 100%; height: 100%; overflow: auto; background: transparent; font-family: system-ui, -apple-system, sans-serif; }
                #svgOutputContainer { width: 100%; min-height: 100%; display: flex; align-items: flex-start; justify-content: center; }
                #svgOutputContainer svg { width: 100%; height: auto; display: block; }
                #exportCanvasHost { position: fixed; left: -10000px; top: 0; pointer-events: none; opacity: 0; }
            </style>
        </head>
        <body>
            <div id="svgOutputContainer"></div>
            <div id="exportCanvasHost"></div>
            <script>
            (function() {
    """)
    sb.append(boot.jsPrelude ?: "")
    sb.append("\n")
    sb.append(getSubAppJsPrelude())
    sb.append("""
                var SvgExportApp = {
                    apiFilePath: '${apiFilePath}',
                    apiLivePath: '${apiLivePath}',
                    metricOptions: ${metricOptionsJson},
                    availableDates: ${availableDatesJson},
                    liveMetrics: ${liveMetricsJson},
                    fileList: ${fileListJson},
                    pendingLines: ${pendingLinesJson},
                    savedConfig: ${savedConfigJson},
                    collectionDisabled: ${collectionDisabled},
                    loadedDataPoints: [],
                    metricColors: {},
                    metricCustomLabels: {},
                    annotationVisibility: {},
                    annotationColors: {},
                    annotationCustomLabels: {},
                    init: function() {
                        this.setupAnnotationsState();
                        this.applyEndpointConfigOrParams('');
                        this.applyThemeAttribute(this.currentTheme);
                        this.loadSelectedDateFiles();
                        this.startLivePolling();
                        this.setupVisibilityListener();
                    },
    """)
    sb.append(boot.dataAndLiveJs ?: "")
    sb.append("\n")
    sb.append(getSharedChartEndpointConfigJs())
    sb.append("\n")
    sb.append(getDashboardChartJs(true))
    sb.append("""
                    renderAllCharts: function() {
                        var self = this;
                        if (!window._rcChartLibsReady || typeof Chart === 'undefined' || self._isLoadingFiles) {
                            return;
                        }
                        var container = document.getElementById('svgOutputContainer');
                        var host = document.getElementById('exportCanvasHost');
                        if (!container || !host) return;

                        var active = Array.isArray(self.activeMetrics) ? self.activeMetrics : [];
                        var isDark = (document.documentElement.getAttribute('data-theme') === 'dark');
                        document.body.style.backgroundColor = isDark ? '#0f172a' : '#f4f6f9';
                        var bgColor = isDark ? '#1e293b' : '#ffffff';
                        var surfaceBg = isDark ? '#0f172a' : '#f4f6f9';
                        var borderColor = isDark ? '#334155' : '#e2e8f0';
                        var gridColor = isDark ? 'rgba(255, 255, 255, 0.08)' : 'rgba(0, 0, 0, 0.06)';
                        var tickColor = isDark ? '#94a3b8' : '#6c757d';
                        var titleColor = isDark ? '#f8fafc' : '#2c3e50';

                        if (active.length === 0) {
                            container.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 160" width="100%" height="100%"><rect x="0" y="0" width="800" height="160" fill="' + surfaceBg + '"/><text x="400" y="85" text-anchor="middle" fill="' + tickColor + '" font-family="system-ui, sans-serif" font-size="15">No metrics selected to display.</text></svg>';
                            return;
                        }

                        var colsCount = self.sanitizeCols ? self.sanitizeCols(self.layoutCols || self.currentLayout || '1') : (parseInt(self.layoutCols || self.currentLayout || '1', 10) || 1);
                        var isGrid = (colsCount > 1);
                        var rowsCount = Math.ceil(active.length / colsCount);

                        var cardW = (colsCount === 1) ? 800 : ((colsCount === 2) ? 580 : 480);
                        var cardH = 400;
                        var parsedH = parseInt(self.customHeight, 10);
                        if (!isNaN(parsedH) && parsedH >= 140) {
                            cardH = parsedH;
                        }
                        var pad = 12;
                        var gap = 14;
                        var totalW = (colsCount * cardW) + ((colsCount - 1) * gap) + (pad * 2);
                        var totalH = (rowsCount * cardH) + ((rowsCount - 1) * gap) + (pad * 2);

                        var rawEvents = self.extractRawEvents();
                        var displayTitles = (self.showTitles !== 'false');
                        var displayBadges = (self.showStats !== 'false');

                        host.innerHTML = '';
                        var svgParts = [];
                        svgParts.push('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ' + totalW + ' ' + totalH + '" width="100%" height="100%">');
                        svgParts.push('<rect x="0" y="0" width="' + totalW + '" height="' + totalH + '" fill="' + surfaceBg + '"/>');

                        active.forEach(function(k, idx) {
                            var colIdx = idx % colsCount;
                            var rowIdx = Math.floor(idx / colsCount);
                            var xOffset = pad + colIdx * (cardW + gap);
                            var yOffset = pad + rowIdx * (cardH + gap);

                            var chosenColor = self.sanitizeHexColor(self.metricColors && self.metricColors[k], self.getDefaultColor(k));
                            var bgAlpha = 'rgba(0, 123, 255, 0.15)';
                            if (chosenColor.startsWith('#') && chosenColor.length === 7) {
                                var cr = parseInt(chosenColor.slice(1,3), 16);
                                var cg = parseInt(chosenColor.slice(3,5), 16);
                                var cb = parseInt(chosenColor.slice(5,7), 16);
                                bgAlpha = 'rgba(' + cr + ',' + cg + ',' + cb + ',' + (isDark ? '0.18' : '0.15') + ')';
                            }

                            var defaultLabel = self.metricOptions[k] || k;
                            var displayLabel = (self.metricCustomLabels && self.metricCustomLabels[k] !== undefined && self.metricCustomLabels[k].trim() !== '') ? self.metricCustomLabels[k] : defaultLabel;

                            var workingPoints = self.getGranularPoints(self.loadedDataPoints, k);
                            var allRawValues = workingPoints.map(function(d) { return (d[k] !== undefined && d[k] !== null) ? Number(d[k]) : 0; });

                            var statsSubtitle = '';
                            if (displayBadges && allRawValues.length > 0) {
                                var maxVal = Math.max.apply(null, allRawValues);
                                var minVal = Math.min.apply(null, allRawValues);
                                var sumVal = allRawValues.reduce(function(a, b) { return a + b; }, 0);
                                var avgVal = sumVal / allRawValues.length;
                                statsSubtitle = 'Max: ' + self.formatNumber(maxVal) + '   |   Min: ' + self.formatNumber(minVal) + '   |   Avg: ' + self.formatNumber(avgVal);
                            }

                            var labels, plotValues, finalRenderedPoints;
                            if (workingPoints.length > 1000) {
                                var structuredData = workingPoints.map(function(d, pIdx) { return { x: pIdx, y: (d[k] !== undefined && d[k] !== null) ? Number(d[k]) : 0, rawTime: d.time, epoch: d.epoch }; });
                                var decimated = self.lttbDownsample(structuredData, 1000);
                                labels = decimated.map(function(d) { return d.rawTime || ''; });
                                plotValues = decimated.map(function(d) { return d.y; });
                                finalRenderedPoints = decimated;
                            } else {
                                labels = workingPoints.map(function(d) { return d.time || ''; });
                                plotValues = allRawValues;
                                finalRenderedPoints = workingPoints;
                            }

                            var yAxisConfig = self.computeYAxisConfig(k, allRawValues, gridColor, tickColor);
                            var isDense = plotValues.length > 150;
                            var chartAnnotations = self.buildAnnotations(finalRenderedPoints, k, rawEvents, cardW - 30);

                            var canvas = document.createElement('canvas');
                            canvas.width = cardW;
                            canvas.height = cardH;
                            canvas.style.width = cardW + 'px';
                            canvas.style.height = cardH + 'px';
                            host.appendChild(canvas);

                            var bgPlugin = {
                                id: 'customCanvasBg_' + idx,
                                beforeDraw: function(ch) {
                                    var c = ch.ctx;
                                    c.save();
                                    c.fillStyle = bgColor;
                                    c.fillRect(0, 0, ch.width, ch.height);
                                    c.strokeStyle = borderColor;
                                    c.lineWidth = 1;
                                    c.strokeRect(0.5, 0.5, ch.width - 1, ch.height - 1);
                                    c.restore();
                                }
                            };

                            var chartInstance = new Chart(canvas.getContext('2d'), {
                                type: 'line',
                                data: {
                                    labels: labels,
                                    datasets: [{
                                        label: displayLabel,
                                        data: plotValues,
                                        borderColor: chosenColor,
                                        backgroundColor: bgAlpha,
                                        fill: true,
                                        tension: isDense ? 0 : 0.2,
                                        pointRadius: isDense ? 0 : 3
                                    }]
                                },
                                plugins: [bgPlugin],
                                options: {
                                    responsive: false,
                                    maintainAspectRatio: false,
                                    animation: false,
                                    devicePixelRatio: 2,
                                    layout: { padding: { top: 14, right: 16, bottom: 14, left: 14 } },
                                    scales: {
                                        x: { type: 'category', grid: { color: gridColor }, ticks: { color: tickColor } },
                                        y: yAxisConfig
                                    },
                                    plugins: {
                                        legend: { display: false },
                                        title: {
                                            display: displayTitles,
                                            text: displayLabel,
                                            color: titleColor,
                                            align: 'center',
                                            font: { size: 15, weight: '600' },
                                            padding: { top: 2, bottom: displayBadges ? 2 : 10 }
                                        },
                                        subtitle: {
                                            display: Boolean(displayBadges && statsSubtitle),
                                            text: statsSubtitle,
                                            color: tickColor,
                                            align: 'end',
                                            font: { size: 12, weight: '500' },
                                            padding: { bottom: 8 }
                                        },
                                        annotation: { annotations: chartAnnotations }
                                    }
                                }
                            });

                            var pngDataUrl = canvas.toDataURL('image/png');
                            chartInstance.destroy();
                            svgParts.push('<image x="' + xOffset + '" y="' + yOffset + '" width="' + cardW + '" height="' + cardH + '" href="' + pngDataUrl + '"/>');
                        });

                        host.innerHTML = '';
                        svgParts.push('</svg>');
                        container.innerHTML = svgParts.join('');
                    }
                };
                window.DashboardApp = SvgExportApp;
                SvgExportApp.init();
                loadScriptChain([
                    'https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js',
                    'https://cdn.jsdelivr.net/npm/chartjs-plugin-annotation@3.0.1/dist/chartjs-plugin-annotation.min.js'
                ], function() {
                    SvgExportApp.renderAllCharts();
                });
            })();
            </script>
        </body>
        </html>
    """)
    return sb.toString()
}