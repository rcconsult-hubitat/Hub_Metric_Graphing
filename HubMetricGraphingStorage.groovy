library(
    name: "HubMetricGraphingStorage",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    category: "Utility",
    description: "Hub File I/O, GZIP Rollover, Columnar Delta Encoding, and Historical Event Backfill for Hub Metric Graphing."
)

String sanitizeFilenameForLog(String fileName) {
    return UNSAFE_LABEL_CHARS_PATTERN.matcher((fileName ?: "").toString()).replaceAll("").take(80)
}

Boolean writeHubFileDirect(String fileName, byte[] fileBytes, Boolean logWrite = true) {
    if (!isSafeFilename(fileName)) {
        errorLog("Security reject: writeHubFileDirect invalid filename '${sanitizeFilenameForLog(fileName)}'")
        return false
    }
    try {
        uploadHubFile(fileName, fileBytes)
        if (fileName.endsWith(".json") && !fileName.endsWith(".json.gz") && fileBytes != null) {
            MEMORY_CACHE.put("activeDayFileBytes", [fileName: fileName, bytes: fileBytes])
        }
        if (isMetricFilename(fileName)) {
            Map cachedFiles = MEMORY_CACHE.get("hubFileNames")
            if (cachedFiles?.data instanceof List) {
                List<String> list = new ArrayList<String>((List<String>) cachedFiles.data)
                if (!list.contains(fileName)) {
                    list << fileName
                    MEMORY_CACHE.put("hubFileNames", [time: cachedFiles.time ?: now(), data: list])
                    state.cachedHubFiles = list
                }
            }
        }
        if (logWrite) {
            debugLog("writeHubFileDirect: Wrote ${fileName} (${fileBytes?.length ?: 0} bytes)")
        }
        return true
    } catch (Exception e) {
        errorLog("writeHubFileDirect failed for ${fileName}: ${e.message}")
        return false
    }
}

Boolean writeHubFileDirect(String fileName, String fileContent) {
    try {
        return writeHubFileDirect(fileName, fileContent.getBytes("UTF-8"), true)
    } catch (Exception e) {
        errorLog("writeHubFileDirect string failed for ${fileName}: ${e.message}")
        return false
    }
}

Boolean appendHubFileDirect(String fileName, byte[] newEntryBytes) {
    if (!isSafeFilename(fileName)) {
        errorLog("Security reject: appendHubFileDirect invalid filename '${sanitizeFilenameForLog(fileName)}'")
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
            } catch (java.nio.file.NoSuchFileException ignored) {
            } catch (Exception dlEx) {
                warnLog("appendHubFileDirect read failed for ${sanitizeFilenameForLog(fileName)}: ${dlEx.message}")
            }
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
        errorLog("appendHubFileDirect failed for ${fileName}: ${e.message}")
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
        errorLog("Security reject: deleteHubFileDirect invalid filename '${sanitizeFilenameForLog(fileName)}'")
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
    } catch (java.nio.file.NoSuchFileException ignored) {
        debugLog("deleteHubFileDirect: File already absent (${sanitizeFilenameForLog(fileName)})")
    } catch (Exception e) {
        warnLog("deleteHubFileDirect failed for ${sanitizeFilenameForLog(fileName)}: ${e.message}")
    }
}

List<String> getActualHubFiles(Boolean forceRefresh = false) {
    long nowTime = now()
    if (!forceRefresh) {
        Map cachedFiles = MEMORY_CACHE.get("hubFileNames")
        if (cachedFiles != null && (nowTime - (cachedFiles.time as Long)) < 3600000L && cachedFiles.data instanceof List) {
            return new ArrayList<String>(((List<String>) cachedFiles.data).findAll { isMetricFilename(it?.toString()) })
        }
        if (state.cachedHubFiles instanceof List && !((List) state.cachedHubFiles).isEmpty()) {
            List<String> restored = new ArrayList<String>(((List) state.cachedHubFiles).collect { it?.toString() }.findAll { isMetricFilename(it) })
            TimeZone tz = location.timeZone ?: TimeZone.getDefault()
            String todayRaw = "rc_hub_metrics_${new Date(nowTime).format('yyyy-MM-dd', tz)}.json"
            if (!restored.contains(todayRaw)) {
                restored << todayRaw
            }
            if (restored.size() != ((List) state.cachedHubFiles).size()) {
                state.cachedHubFiles = restored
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
                if (f && f.name) {
                    String fName = f.name.toString()
                    if (isMetricFilename(fName)) {
                        fileNames << fName
                        if (f.size != null) {
                            String sStr = f.size.toString().trim()
                            if (sStr.isNumber()) {
                                totalBytes += sStr.toLong()
                            }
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
    } catch (Exception e) {
        debugLog("getActualHubFiles query skipped: ${e.message}")
    }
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
    if (state.knownDates != sorted) {
        state.knownDates = sorted
    }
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
                if (f && f.name && isMetricFilename(f.name.toString()) && f.size != null) {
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
    } catch (Exception e) {
        debugLog("calculateStorageSizeMb skipped: ${e.message}")
    }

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
        baos = new ByteArrayOutputStream(Math.min(Math.max(compressedBytes.length * 3, 512), 1048576))
        byte[] buffer = new byte[4096]
        int maxOutputBytes = 20971520
        int totalRead = 0
        int len
        while ((len = gzis.read(buffer)) > 0) {
            totalRead += len
            if (totalRead > maxOutputBytes) {
                throw new IllegalStateException("GZIP payload exceeds 20 MB decompression safety limit")
            }
            baos.write(buffer, 0, len)
        }
        return baos.toByteArray()
    } finally {
        if (gzis != null) try { gzis.close() } catch (Exception ignored) {}
        if (bais != null) try { bais.close() } catch (Exception ignored) {}
        if (baos != null) try { baos.close() } catch (Exception ignored) {}
    }
}

Double getWeeklyStorageConsumptionKb() {
    def raw = state?.avgWeeklyStorageKb
    if (raw == null) return null
    try {
        double d = (raw as Number).doubleValue()
        if (Double.isNaN(d) || Double.isInfinite(d) || d < 0.0d) return null
        return d
    } catch (Exception ignored) {
        return null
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
                String fName = f.name?.toString()
                if (!fName) return
                java.util.regex.Matcher m = (fName =~ METRIC_FILE_PATTERN)
                if (!m.matches()) return
                long sz = 0L
                if (f.size != null) {
                    String sStr = f.size.toString().trim()
                    if (sStr.isNumber()) {
                        sz = sStr.toLong()
                        totalHubBytes += sz
                    }
                }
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
                    } catch (java.nio.file.NoSuchFileException ignored) {
                        debugLog("nightlyGzipCleanup: File already absent (${fName})")
                    } catch (Exception dlEx) {
                        warnLog("nightlyGzipCleanup: Failed reading ${fName}: ${dlEx.message}")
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
                        } catch (Exception colEx) {
                            warnLog("nightlyGzipCleanup columnar conversion fallback for ${fName}: ${colEx.message}")
                        }
                        byte[] compressed = gzipCompressBytes(payloadBytes)
                        if (compressed && compressed.length > 0) {
                            Boolean uploaded = writeHubFileDirect(gzJsonName, compressed)
                            if (uploaded) {
                                deleteHubFileDirect(fName)
                                debugLog("Columnar GZIP compressed ${fName} (${rawBytes.length}B -> ${compressed.length}B)")
                            } else {
                                warnLog("nightlyGzipCleanup failed writing compressed archive ${gzJsonName}; keeping ${fName}.")
                            }
                        } else {
                            warnLog("nightlyGzipCleanup produced empty GZIP output for ${fName}; keeping uncompressed file.")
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
        errorLog("nightlyGzipCleanup exception: ${e.message}")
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
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    def reqData = null
    try { reqData = request.JSON } catch (Exception ignored) {}
    String edKey = (params.editor_key ?: (reqData instanceof Map ? reqData.editor_key : null)) as String
    if (!isParentEditorKeyValid(edKey)) {
        warnLog("Rejected forbidden /api/clear request (invalid or missing editor_key).")
        return render(status: 403, contentType: "text/plain; charset=utf-8", text: "Forbidden")
    }
    clearAllDataFiles()
    return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: true, dataRevision: getDataRevision()]))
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
            } catch (java.nio.file.NoSuchFileException ignored) {
            } catch (Exception rawEx) {
                warnLog("readMetricFileTextForDate failed reading ${rawName}: ${rawEx.message}")
            }
            if (rawBytes != null && rawBytes.length > 0) {
                content = new String(rawBytes, "UTF-8")
            } else {
                byte[] gzBytes = null
                try {
                    gzBytes = downloadHubFile(gzName)
                } catch (java.nio.file.NoSuchFileException ignored) {
                } catch (Exception gzEx) {
                    warnLog("readMetricFileTextForDate failed reading ${gzName}: ${gzEx.message}")
                }
                if (gzBytes != null && gzBytes.length > 0) {
                    byte[] decompressed = gzipDecompressBytes(gzBytes)
                    if (decompressed != null && decompressed.length > 0) {
                        content = new String(decompressed, "UTF-8")
                    }
                }
            }
        }
    } catch (Exception e) {
        warnLog("readMetricFileTextForDate error for ${dateStr}: ${e.message}")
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

String extractMetricTodayLinesSince(String todayText, long sinceEpoch) {
    if (!todayText || sinceEpoch <= 0L) return todayText ?: ""
    List<Map> recs = parseMetricRecordsFromText(todayText, false)
    if (!recs || recs.isEmpty()) return ""
    StringBuilder sb = new StringBuilder(Math.min(todayText.length(), 4096))
    recs.each { Map r ->
        long ep = ((r.e != null ? r.e : r.epoch) ?: 0L) as Long
        if (ep > sinceEpoch) {
            sb.append(groovy.json.JsonOutput.toJson(r)).append("\n")
        }
    }
    return sb.toString()
}

String downsampleMetricColumnarDirect(Map colObj, int granMin) {
    if (colObj == null || colObj.v != 2 || !(colObj.e instanceof List)) return null
    List eArr = (List) colObj.e
    int n = eArr.size()
    if (n == 0) return ""
    for (int i = 1; i < n; i++) {
        if (((eArr.get(i) ?: 0) as Long) < 0L) return null
    }
    long intervalMs = ((long) granMin) * 60000L
    int[] rowBucket = new int[n]
    List<Long> bucketEpochs = new ArrayList<Long>(Math.max(24, (int) (1500 / granMin)))
    long curE = 0L
    long curBucketStart = 0L
    int curBucketIdx = -1
    for (int i = 0; i < n; i++) {
        curE += ((eArr.get(i) ?: 0) as Long)
        if (curBucketIdx < 0 || (curE - curBucketStart) >= intervalMs) {
            curBucketIdx++
            curBucketStart = curE
            bucketEpochs.add(curE)
        }
        rowBucket[i] = curBucketIdx
    }
    int bCount = bucketEpochs.size()
    if (bCount == 0) return ""
    List<Map> bucketMaps = new ArrayList<Map>(bCount)
    for (int bi = 0; bi < bCount; bi++) {
        Map bm = new LinkedHashMap()
        bm.e = bucketEpochs.get(bi)
        bm._g = granMin
        bucketMaps.add(bm)
    }
    COLUMNAR_METRIC_SCALES.each { String k, Integer scaleObj ->
        List mArr = (colObj[k] instanceof List) ? (List) colObj[k] : null
        if (mArr == null || mArr.isEmpty()) return
        int scale = Math.max((scaleObj ?: 1) as int, 1)
        double invScale = (scale == 1) ? 1.0d : (1.0d / ((double) scale))
        int mLen = Math.min(n, mArr.size())
        double[] bSums = new double[bCount]
        int[] bCnts = new int[bCount]
        long curVal = 0L
        for (int i = 0; i < mLen; i++) {
            long delta = (mArr.get(i) ?: 0) as Long
            curVal += delta
            if (curVal != 0L) {
                double dVal = (scale == 1) ? ((double) curVal) : (((double) curVal) * invScale)
                int bi = rowBucket[i]
                bSums[bi] += dVal
                bCnts[bi]++
            }
        }
        int dec = (k in ["pl", "tp"]) ? 1 : 2
        for (int bi = 0; bi < bCount; bi++) {
            int c = bCnts[bi]
            if (c > 0) {
                double avg = bSums[bi] / ((double) c)
                bucketMaps.get(bi).put(k, (k == "u") ? Math.round(avg) : compactMetricNum(avg, dec))
            }
        }
    }
    Map annMap = (colObj.a instanceof Map) ? (Map) colObj.a : null
    if (annMap != null && !annMap.isEmpty()) {
        List<String>[] bucketAnns = new List[bCount]
        annMap.each { def idxKey, def annVal ->
            if (annVal == null) return
            String aStr = annVal.toString().trim()
            if (!aStr) return
            String idxStr = idxKey?.toString() ?: ""
            if (idxStr.isInteger()) {
                int rowIdx = idxStr as int
                if (rowIdx >= 0 && rowIdx < n) {
                    int bi = rowBucket[rowIdx]
                    if (bucketAnns[bi] == null) bucketAnns[bi] = new ArrayList<String>(2)
                    bucketAnns[bi].add(aStr)
                }
            }
        }
        for (int bi = 0; bi < bCount; bi++) {
            if (bucketAnns[bi] != null && !bucketAnns[bi].isEmpty()) {
                bucketMaps.get(bi).put("a", bucketAnns[bi].join("; "))
            }
        }
    }
    StringBuilder sb = new StringBuilder(Math.max(512, bCount * 96))
    for (int bi = 0; bi < bCount; bi++) {
        sb.append(groovy.json.JsonOutput.toJson(bucketMaps.get(bi))).append("\n")
    }
    return sb.toString()
}

String readDownsampledPastDayText(String dateStr, int granMin) {
    if (!(granMin in [5, 15, 60])) {
        return readMetricFileTextForDate(dateStr)
    }
    String cacheKey = "histDayGran_${granMin}_${dateStr}"
    Map cached = MEMORY_CACHE.get(cacheKey)
    if (cached?.data instanceof String && ((String) cached.data).length() > 0) {
        cached.time = now()
        return (String) cached.data
    }
    String rawTxt = readMetricFileTextForDate(dateStr)
    if (!rawTxt) return ""
    String trimmedRaw = rawTxt.trim()
    if (trimmedRaw.startsWith('{"v":2') && trimmedRaw.indexOf(10) < 0) {
        try {
            def colParsed = new groovy.json.JsonSlurper().parseText(trimmedRaw)
            if (colParsed instanceof Map) {
                String fastOut = downsampleMetricColumnarDirect((Map) colParsed, granMin)
                if (fastOut != null) {
                    if (fastOut) cacheHistoricalDownsampledText(cacheKey, fastOut)
                    return fastOut
                }
            }
        } catch (Exception ignored) {}
    }
    List<Map> recs = parseMetricRecordsFromText(rawTxt, false)
    if (!recs || recs.isEmpty()) return ""
    recs.sort { a, b -> (((a.e ?: 0L) as Long) <=> ((b.e ?: 0L) as Long)) }
    long intervalMs = ((long) granMin) * 60000L
    List<String> shortNumKeys = ["u", "fo", "ca", "tj", "fj", "dj", "db", "ls", "gp", "pl", "pj", "tp"]
    StringBuilder sb = new StringBuilder(Math.max(512, recs.size() * 4))
    List<Map> bucket = new ArrayList<Map>()
    long bucketEpoch = (recs[0].e ?: 0L) as Long
    Closure flushBucket = { List<Map> bList ->
        Map out = new LinkedHashMap()
        out.e = (bList[0].e ?: 0L) as Long
        out._g = granMin
        shortNumKeys.each { String sk ->
            double sum = 0.0d
            int cnt = 0
            for (int bi = 0; bi < bList.size(); bi++) {
                def v = bList[bi][sk]
                if (v instanceof Number) {
                    sum += ((Number) v).doubleValue()
                    cnt++
                }
            }
            if (cnt > 0) {
                double avg = sum / cnt
                out[sk] = (sk == "u") ? Math.round(avg) : compactMetricNum(avg, (sk in ["pl", "tp"] ? 1 : 2))
            }
        }
        List<String> anns = []
        for (int bi = 0; bi < bList.size(); bi++) {
            String aStr = (bList[bi].a ?: "").toString().trim()
            if (aStr) anns << aStr
        }
        if (!anns.isEmpty()) {
            out.a = anns.join("; ")
        }
        sb.append(groovy.json.JsonOutput.toJson(out)).append("\n")
    }
    for (int i = 0; i < recs.size(); i++) {
        Map p = recs[i]
        long ep = (p.e ?: 0L) as Long
        if (ep - bucketEpoch < intervalMs) {
            bucket.add(p)
        } else {
            if (!bucket.isEmpty()) flushBucket(bucket)
            bucket = new ArrayList<Map>()
            bucket.add(p)
            bucketEpoch = ep
        }
    }
    if (!bucket.isEmpty()) flushBucket(bucket)
    String outTxt = sb.toString()
    if (outTxt) {
        cacheHistoricalDownsampledText(cacheKey, outTxt)
    }
    return outTxt
}

String readMetricFileResponseText(String dateStr, def rawSince = null, def rawGranularity = null) {
    if (!dateStr || !(dateStr ==~ ISO_DATE_ONLY_PATTERN)) return ""
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
    if (dateStr < todayStr && rawGranularity != null) {
        int granMin = 1
        try { granMin = Integer.parseInt(rawGranularity.toString().trim()) } catch (Exception ignored) {}
        if (granMin in [5, 15, 60]) {
            return readDownsampledPastDayText(dateStr, granMin)
        }
    }
    String txt = readMetricFileTextForDate(dateStr)
    if (dateStr == todayStr && rawSince != null) {
        long sinceEp = 0L
        try { sinceEp = Long.parseLong(rawSince.toString().trim()) } catch (Exception ignored) {}
        if (sinceEp > 0L) {
            return extractMetricTodayLinesSince(txt, sinceEp)
        }
    }
    return txt
}

def handleApiGetMetricFile() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    String dateStr = (params.date ?: "").toString().trim()
    if (!dateStr && params.name) {
        java.util.regex.Matcher m = (params.name.toString() =~ METRIC_FILE_PATTERN)
        if (m.matches()) dateStr = m.group(1)
    }
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
    Boolean isImmutablePast = Boolean.valueOf(dateStr && (dateStr ==~ ISO_DATE_ONLY_PATTERN) && dateStr < todayStr)
    String text = readMetricFileResponseText(dateStr, params.since, params.granularity)
    Map<String, String> hdrs = (isImmutablePast && text)
        ? ["Cache-Control": "private, max-age=604800, immutable"]
        : ["Cache-Control": "no-store"]
    return render(contentType: "text/plain; charset=utf-8", headers: hdrs, data: text)
}

Map buildMetricFilesBatchPayload(def rawFrom, def rawTo, def rawDates, def rawTodaySince = null, def rawGranularity = null) {
    TimeZone tz = location.timeZone ?: TimeZone.getDefault()
    String todayStr = new Date(now()).format("yyyy-MM-dd", tz)
    long todaySinceEpoch = 0L
    if (rawTodaySince != null) {
        try { todaySinceEpoch = Long.parseLong(rawTodaySince.toString().trim()) } catch (Exception ignored) {}
    }
    int granMin = 1
    if (rawGranularity != null) {
        try { granMin = Integer.parseInt(rawGranularity.toString().trim()) } catch (Exception ignored) {}
        if (!(granMin in [5, 15, 60])) granMin = 1
    }
    List<String> targetDates = []
    String rawDatesStr = (rawDates ?: "").toString().trim()
    String datesCsv = (rawDatesStr.length() > 1200) ? rawDatesStr.substring(0, 1200) : rawDatesStr
    if (datesCsv) {
        String[] rawTokens = datesCsv.split(",")
        int maxToks = Math.min(rawTokens.length, 100)
        for (int ti = 0; ti < maxToks; ti++) {
            String d = rawTokens[ti].trim()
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
    Boolean todayDeltaApplied = false
    Map<String, String> filesMap = new LinkedHashMap<String, String>()
    targetDates.each { String d ->
        String txt = ""
        if (d < todayStr && granMin > 1) {
            txt = readDownsampledPastDayText(d, granMin)
        } else {
            txt = readMetricFileTextForDate(d)
            if (d == todayStr && todaySinceEpoch > 0L && txt) {
                txt = extractMetricTodayLinesSince(txt, todaySinceEpoch)
                todayDeltaApplied = true
            }
        }
        if (txt != null && (txt.length() > 0 || (d == todayStr && todayDeltaApplied))) {
            filesMap[d] = txt
        }
    }
    Boolean allImmutable = (!targetDates.isEmpty() && targetDates.every { String d -> d < todayStr })
    return [
        success        : true,
        rev            : getDataRevision(),
        immutable      : allImmutable,
        granularity    : granMin,
        todayDelta     : todayDeltaApplied,
        todaySinceEpoch: (todayDeltaApplied ? todaySinceEpoch : 0L),
        files          : filesMap
    ]
}

def handleApiGetMetricFilesBatch() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    Map payload = buildMetricFilesBatchPayload(params.from, params.to, params.dates, params.todaySinceEpoch, params.granularity)
    Boolean isImm = (payload.immutable == true)
    Map<String, String> hdrs = isImm
        ? ["Cache-Control": "private, max-age=604800, immutable"]
        : ["Cache-Control": "no-store"]
    return render(contentType: "application/json; charset=utf-8", headers: hdrs, data: groovy.json.JsonOutput.toJson(payload))
}

def handleApiStaticAsset() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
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
    return render(status: 404, contentType: "text/plain; charset=utf-8", text: "Not found")
}

def handleApiGetLiveMetrics() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson(getLiveMetricSnapshotMap()))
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
    long epochVal = (obj.e ?: 0) as Long
    Map rec = new LinkedHashMap()
    rec.e = epochVal

    if (!filterDisabled || settings?.trackUptime != false) {
        long uVal = (obj.u ?: 0) as Long
        if (uVal > 0L) rec.u = uVal
    }
    if (!filterDisabled || settings?.trackFreeOs != false) {
        Number v = compactMetricNum(obj.fo, 2)
        if (v != 0) rec.fo = v
    }
    if (!filterDisabled || settings?.trackCpuAvg != false) {
        Number v = compactMetricNum(obj.ca, 2)
        if (v != 0) rec.ca = v
    }
    if (!filterDisabled || settings?.trackTotalJava != false) {
        Number v = compactMetricNum(obj.tj, 2)
        if (v != 0) rec.tj = v
    }
    if (!filterDisabled || settings?.trackFreeJava != false) {
        Number v = compactMetricNum(obj.fj, 2)
        if (v != 0) rec.fj = v
    }
    if (!filterDisabled || settings?.trackDirectJava != false) {
        Number v = compactMetricNum(obj.dj, 2)
        if (v != 0) rec.dj = v
    }
    if (!filterDisabled || settings?.trackDatabaseSize != false) {
        Number v = compactMetricNum(obj.db, 2)
        if (v != 0) rec.db = v
    }
    if (!filterDisabled || settings?.trackStorageSize != false) {
        Number v = compactMetricNum(obj.ls, 2)
        if (v != 0) rec.ls = v
    }
    if (!filterDisabled || settings?.trackGatewayPing != false) {
        Number v = compactMetricNum(obj.gp, 2)
        if (v != 0) rec.gp = v
    }
    if (!filterDisabled || settings?.trackPacketLoss != false) {
        Number v = compactMetricNum(obj.pl, 1)
        if (v != 0) rec.pl = v
    }
    if (!filterDisabled || settings?.trackPingJitter != false) {
        Number v = compactMetricNum(obj.pj, 2)
        if (v != 0) rec.pj = v
    }
    if (!filterDisabled || settings?.trackTemperature != false) {
        Number v = compactMetricNum(obj.tp, 1)
        if (v != 0) rec.tp = v
    }
    String annStr = UNSAFE_LABEL_CHARS_PATTERN.matcher((obj.a ?: "").toString()).replaceAll("").take(160)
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
    trimmed.readLines().each { String line ->
        String l = line.trim()
        if (l.startsWith("{") && l.endsWith("}")) {
            try {
                def obj = slurper.parseText(l)
                if (obj instanceof Map) {
                    Map m = (Map) obj
                    if (m.v == 2 && m.e instanceof List) {
                        records.addAll(expandColumnarRecordMap(m, filterDisabled))
                    } else if (m.e != null) {
                        records.add(buildSparseMetricRecord(m, filterDisabled))
                    }
                }
            } catch (Exception ex) {
                debugLog("Skipped malformed metric JSON line: ${ex.message}")
            }
        }
    }
    return records
}

String buildColumnarDeltaJson(List<Map> records) {
    if (!records || records.isEmpty()) return ""
    Map<Long, Map> byEpoch = new TreeMap<Long, Map>()
    records.each { Map r ->
        Long ep = r?.e as Long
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
        return render(status: 401, contentType: "text/plain; charset=utf-8", text: "Unauthorized")
    }
    Map reqData = null
    Boolean jsonMalformed = false
    try {
        def parsed = request?.JSON
        if (parsed instanceof Map) reqData = (Map) parsed
    } catch (Exception ex) {
        jsonMalformed = true
        debugLog("Malformed JSON on /api/uploadMetricFile: ${ex.message}")
    }
    String edKey = (params.editor_key ?: reqData?.editor_key) as String
    if (!isParentEditorKeyValid(edKey)) {
        warnLog("Rejected forbidden /api/uploadMetricFile request (invalid or missing editor_key).")
        return render(status: 403, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Forbidden"}')
    }
    if (jsonMalformed) {
        return render(status: 400, contentType: "application/json; charset=utf-8", data: '{"success":false,"error":"Malformed JSON request body."}')
    }
    try {
        flushWriteBuffer()
        String fName = reqData?.name as String
        String fContent = reqData?.content as String

        if (!isMetricFilename(fName) || fContent == null || fContent.length() > 10485760) {
            warnLog("Rejected upload for invalid filename or oversized payload: ${sanitizeFilenameForLog(fName)}")
            return render(status: 400, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false, error: "Invalid metric file or size limit exceeded"]))
        }

        List<Map> records = parseMetricRecordsFromText(fContent, false)
        if (!records || records.isEmpty()) {
            return render(status: 400, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false, error: "No valid metric records in payload"]))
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
        return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: ok, dataRevision: getDataRevision()]))
    } catch (Exception e) {
        errorLog("handleApiUploadMetricFile exception: ${e.message}")
    }
    return render(status: 400, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false]))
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
        if (norm ==~ ISO_DATE_ONLY_PATTERN) {
            norm = "${norm}T00:00:00.000+0000"
        } else {
            java.util.regex.Matcher mTz = ISO_SEC_TZ_PATTERN.matcher(norm)
            if (mTz.matches()) {
                norm = "${mTz.group(1)}.000${mTz.group(2)}"
            }
        }
        Date d = toDateTime(norm)
        if (d != null && d.time > 0L) return d.time
    } catch (Exception ignored) {}
    try {
        java.util.regex.Matcher m = ISO_FULL_PARSE_PATTERN.matcher(s)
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
                weeklyStorageKb    : getWeeklyStorageConsumptionKb(),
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
                    try {
                        attrEvents = getLocationEventsSince(attrName, queryStartDate)
                    } catch (Exception e2) {
                        warnLog("importHistoricalEventsRetroactively failed querying location events for '${attrName}': ${e2.message}")
                    }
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
                            String cleanMode = UNSAFE_LABEL_CHARS_PATTERN.matcher(eVal).replaceAll("").replace("|", "").replace(";", "").take(40)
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
                    if (prevVer != null && ver && ver != prevVer && FW_VERSION_PATTERN.matcher(ver).matches()) {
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
                message      : "Up to date (0 events added)",
                importedCount: 0,
                daysUpdated  : 0
            ])
            return [
                importedCount      : 0,
                daysUpdated        : 0,
                noMetricFiles      : false,
                weeklyStorageKb    : getWeeklyStorageConsumptionKb(),
                clientPendingByDate: [:]
            ]
        }

        int importedCount = 0
        int daysUpdated = 0
        int totalDays = eventsByDate.size()
        int dayIdx = 0
        Map<String, List<Map>> clientPendingByDate = [:]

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
                                    if (tok.equalsIgnoreCase("reboot") || FW_VERSION_PATTERN.matcher(tok).matches()) {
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
                    closestRec.a = UNSAFE_LABEL_CHARS_PATTERN.matcher(nextA).replaceAll("").take(160)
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
            ? "Backfilled ${importedCount} ${importedCount == 1 ? 'event' : 'events'} (${daysUpdated} ${daysUpdated == 1 ? 'day' : 'days'})"
            : "Up to date (0 events added)"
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
            weeklyStorageKb    : getWeeklyStorageConsumptionKb(),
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
        warnLog("Rejected unauthorized request to /api/importHistoricalEvents.")
        return render(status: 401, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false, error: "Unauthorized (invalid access token)."]))
    }
    def reqData = null
    try { reqData = request.JSON } catch (Exception ignored) {}
    String edKey = (params.editor_key ?: (reqData instanceof Map ? reqData.editor_key : null)) as String
    if (!isParentEditorKeyValid(edKey)) {
        warnLog("Rejected forbidden request to /api/importHistoricalEvents (invalid or missing editor_key).")
        return render(status: 403, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false, error: "Forbidden"]))
    }
    try {
        Map res = importHistoricalEventsRetroactively()
        return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([
            success            : true,
            importedCount      : (res.importedCount ?: 0),
            daysUpdated        : (res.daysUpdated ?: 0),
            noMetricFiles      : (res.noMetricFiles == true),
            dataRevision       : (res.dataRevision ?: getDataRevision()),
            weeklyStorageKb    : res.weeklyStorageKb,
            clientPendingByDate: (res.clientPendingByDate ?: [:])
        ]))
    } catch (Exception e) {
        String errMsg = "${e.class?.simpleName ?: 'Exception'}: ${e.message ?: e.toString()}"
        errorLog("handleApiImportHistoricalEvents error: ${errMsg}")
        return render(status: 500, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false, error: "Failed to backfill historical events. Check Hubitat Logs for details."]))
    }
}

def handleApiImportHistoricalEventsStatus() {
    if (!isConstantTimeTokenValid(params.access_token as String)) {
        warnLog("Rejected unauthorized request to /api/importHistoricalEventsStatus.")
        return render(status: 401, contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson([success: false, error: "Unauthorized"]))
    }
    Map st = BACKFILL_STATUS.get((app?.id ?: 0).toString()) ?: [running: false, phase: "idle", message: "", importedCount: 0, daysUpdated: 0]
    Map resp = new LinkedHashMap(st)
    resp.success = true
    return render(contentType: "application/json; charset=utf-8", data: groovy.json.JsonOutput.toJson(resp))
}