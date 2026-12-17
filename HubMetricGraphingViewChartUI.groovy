library(
    name: "HubMetricGraphingViewChartUI",
    namespace: "rcHubMetricGraph",
    author: "Rasmus Christiansen",
    category: "Utility",
    description: "Chart.js Dashboard Renderer, Fullscreen Standalone View, and Multi-Graph SVG Renderer for Hub Metric Graphing Graph."
)

String getDashboardChartJs(Boolean isStandalone = false) {
    String cacheKey = isStandalone ? "dashboardChartJs_true" : "dashboardChartJs_false"
    return getCachedChildStaticString(cacheKey) {
        String renderTargetContainer = isStandalone ? "chartsContainer" : "mainChartsContainer"
        String canvasPrefix = isStandalone ? "chartCanvas_" : "mainCanvas_"
        String containerClass = isStandalone ? "chart-card" : "chart-card-main"

        stripLibraryMarkers("""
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
                if (p._g === intervalMin) {
                    if (bucket.length > 0) { flushBucket(bucket); bucket = []; }
                    aggregated.push(p);
                    bucketEpoch = p.epoch + intervalMs;
                } else if (bucket.length === 0) {
                    bucket = [p];
                    bucketEpoch = p.epoch;
                } else if (p.epoch - bucketEpoch < intervalMs) {
                    bucket.push(p);
                } else {
                    flushBucket(bucket);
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
            var pts = self.loadedDataPoints;
            var ptsLen = pts.length;
            var firstEp = ptsLen > 0 ? (pts[0].epoch || 0) : 0;
            var lastPt = ptsLen > 0 ? pts[ptsLen - 1] : null;
            var lastEp = lastPt ? (lastPt.epoch || 0) : 0;
            var lastAnn = lastPt ? String(lastPt.annotation || '') : '';
            var evSig = String(self.currentAnnotation || 'true') + '|' + ptsLen + '|' + firstEp + '|' + lastEp + '|' + lastAnn + '|' +
                        JSON.stringify(self.annotationVisibility || {}) + '|' +
                        JSON.stringify(self.annotationCustomLabels || {}) + '|' +
                        JSON.stringify(self.annotationColors || {});
            if (self._rawEventsCacheSig === evSig && Array.isArray(self._rawEventsCacheData)) {
                return self._rawEventsCacheData;
            }
            var rawEvents = [];
            for (var i = 0; i < ptsLen; i++) {
                var point = pts[i];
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
            self._rawEventsCacheSig = evSig;
            self._rawEventsCacheData = rawEvents;
            return rawEvents;
        },
        smoothMetricValues: function(rawArr) {
            var mode = this.sanitizeSmoothing ? this.sanitizeSmoothing(this.currentSmoothing) : String(this.currentSmoothing || 'off');
            if (mode === 'off' || !Array.isArray(rawArr) || rawArr.length < 3) return rawArr;
            var granMin = Math.max(parseInt(this.currentGranularity, 10) || 1, 1);
            var medRadius = 1, avgRadius = 1;
            if (mode === 'light') { medRadius = Math.max(1, Math.round(3 / granMin)); avgRadius = Math.max(1, Math.round(3 / granMin)); }
            else if (mode === 'medium') { medRadius = Math.max(2, Math.round(7 / granMin)); avgRadius = Math.max(2, Math.round(7 / granMin)); }
            else if (mode === 'high') { medRadius = Math.max(3, Math.round(15 / granMin)); avgRadius = Math.max(4, Math.round(22 / granMin)); }
            var n = rawArr.length, despiked = new Array(n), winBuf = new Array((medRadius * 2) + 1);
            for (var i = 0; i < n; i++) {
                var v = rawArr[i];
                if (v === null || v === undefined || isNaN(v)) { despiked[i] = null; continue; }
                var lo = Math.max(0, i - medRadius), hi = Math.min(n - 1, i + medRadius), cnt = 0;
                for (var j = lo; j <= hi; j++) {
                    var wv = rawArr[j];
                    if (wv !== null && wv !== undefined && !isNaN(wv)) {
                        var numW = Number(wv), ins = cnt;
                        while (ins > 0 && winBuf[ins - 1] > numW) { winBuf[ins] = winBuf[ins - 1]; ins--; }
                        winBuf[ins] = numW; cnt++;
                    }
                }
                if (cnt === 0) despiked[i] = Number(v);
                else if ((cnt % 2) === 1) despiked[i] = winBuf[(cnt - 1) >> 1];
                else { var mid = cnt >> 1; despiked[i] = (winBuf[mid - 1] + winBuf[mid]) * 0.5; }
            }
            function centeredBoxcar(src, radius) {
                var out = new Array(n), sum = 0, count = 0, initEnd = Math.min(n - 1, radius);
                for (var k = 0; k <= initEnd; k++) { if (src[k] !== null) { sum += src[k]; count++; } }
                for (var idx = 0; idx < n; idx++) {
                    var nextAdd = idx + radius;
                    if (idx > 0 && nextAdd < n && src[nextAdd] !== null) { sum += src[nextAdd]; count++; }
                    var prevRem = idx - radius - 1;
                    if (prevRem >= 0 && src[prevRem] !== null) { sum -= src[prevRem]; count--; }
                    if (count <= 0) { sum = 0; out[idx] = null; }
                    else out[idx] = (src[idx] === null) ? null : (sum / count);
                }
                return out;
            }
            var pass1 = centeredBoxcar(despiked, avgRadius), pass2 = centeredBoxcar(pass1, avgRadius);
            for (var r = 0; r < n; r++) { if (pass2[r] !== null) pass2[r] = Math.round(pass2[r] * 100) / 100; }
            return pass2;
        },
        getPreparedMetricSeries: function(k) {
            var self = this;
            var gran = String(self.currentGranularity || '60');
            var smoothingMode = self.sanitizeSmoothing ? self.sanitizeSmoothing(self.currentSmoothing) : 'off';
            var rawPts = self.loadedDataPoints || [];
            var rawLen = rawPts.length;
            var firstEp = rawLen > 0 ? (rawPts[0].epoch || 0) : 0;
            var lastPt = rawLen > 0 ? rawPts[rawLen - 1] : null;
            var lastEp = lastPt ? (lastPt.epoch || 0) : 0;
            var lastVal = (lastPt && lastPt[k] !== undefined && lastPt[k] !== null) ? String(lastPt[k]) : '';
            var scaleTag = (k === 'temp' && self.isFahrenheitScale && self.isFahrenheitScale()) ? 'F' : 'C';
            var tfTag = String(self.hubTimeFormat || window._rcHubTimeFormat || '24');
            var cacheSig = gran + '|' + smoothingMode + '|' + scaleTag + '|' + tfTag + '|' + rawLen + '|' + firstEp + '|' + lastEp + '|' + lastVal;
            if (!self._seriesCache) self._seriesCache = {};
            var hit = self._seriesCache[k];
            if (hit && hit.sig === cacheSig) {
                return hit;
            }
            var workingPoints = self.getGranularPoints(rawPts, k);
            var wLen = workingPoints.length;
            var allRawValues = new Array(wLen);
            var maxVal = null, minVal = null, sumVal = 0;
            for (var i = 0; i < wLen; i++) {
                var rawV = workingPoints[i][k];
                var numV = self.toDisplayMetricValue ? self.toDisplayMetricValue(k, rawV) : ((rawV !== undefined && rawV !== null) ? Number(rawV) : 0);
                allRawValues[i] = numV;
                if (i === 0) {
                    maxVal = numV;
                    minVal = numV;
                } else {
                    if (numV > maxVal) maxVal = numV;
                    if (numV < minVal) minVal = numV;
                }
                sumVal += numV;
            }
            var avgVal = wLen > 0 ? (sumVal / wLen) : null;
            var seriesValues = (smoothingMode !== 'off' && self.smoothMetricValues) ? self.smoothMetricValues(allRawValues) : allRawValues;
            var labels, plotValues, finalRenderedPoints;
            if (wLen > 1000) {
                var structuredData = new Array(wLen);
                for (var s = 0; s < wLen; s++) {
                    structuredData[s] = { x: s, y: seriesValues[s], rawTime: workingPoints[s].time, epoch: workingPoints[s].epoch };
                }
                var decimated = self.lttbDownsample(structuredData, 1000);
                labels = decimated.map(function(d) { return d.rawTime || ''; });
                plotValues = decimated.map(function(d) { return d.y; });
                finalRenderedPoints = decimated;
            } else {
                labels = workingPoints.map(function(d) { return d.time || ''; });
                plotValues = seriesValues;
                finalRenderedPoints = workingPoints;
            }
            var entry = {
                sig: cacheSig,
                smoothingMode: smoothingMode,
                allRawValues: allRawValues,
                maxVal: maxVal,
                minVal: minVal,
                avgVal: avgVal,
                labels: labels,
                plotValues: plotValues,
                finalRenderedPoints: finalRenderedPoints
            };
            self._seriesCache[k] = entry;
            return entry;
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
        resolveCanvasHeightInfo: function(rawHeight) {
            var hVal = this.sanitizeHeight(rawHeight);
            if (!hVal) {
                return { px: 260, style: 'height:260px; max-height:260px;', raw: '260px' };
            }
            var getSafeViewportHeight = function() {
                if (${isStandalone}) {
                    return Math.max(200, window.innerHeight || document.documentElement.clientHeight || 760);
                }
                var vpH = 760;
                try {
                    if (window.top && window.top !== window && window.top.innerHeight > 100) {
                        vpH = window.top.innerHeight;
                    } else if (window.screen && window.screen.availHeight > 100) {
                        vpH = Math.round(window.screen.availHeight * 0.85);
                    } else if (window.innerHeight > 100) {
                        vpH = Math.min(window.innerHeight, 1080);
                    }
                } catch (eVp) {
                    if (window.screen && window.screen.availHeight > 100) {
                        vpH = Math.round(window.screen.availHeight * 0.85);
                    }
                }
                return Math.max(200, vpH);
            };
            var lower = hVal.toLowerCase();
            var targetPx = 260;
            if (lower.slice(-1) === '%') {
                var pct = Math.max(0, Math.min(100, parseFloat(lower) || 0));
                if (pct <= 0) {
                    return { px: 0, style: 'height:0px; max-height:0px; min-height:0px; overflow:hidden; visibility:hidden;', raw: '0%' };
                }
                var refH = Math.max(160, getSafeViewportHeight() - 110);
                targetPx = Math.max(1, Math.round(refH * (pct / 100)));
                return { px: targetPx, style: 'height:' + targetPx + 'px; max-height:' + targetPx + 'px;', raw: hVal };
            }
            if (lower.slice(-2) === 'vh') {
                var vhVal = Math.max(0, Math.min(100, parseFloat(lower) || 0));
                if (vhVal <= 0) {
                    return { px: 0, style: 'height:0px; max-height:0px; min-height:0px; overflow:hidden; visibility:hidden;', raw: '0vh' };
                }
                targetPx = Math.max(1, Math.round(getSafeViewportHeight() * (vhVal / 100)));
                return { px: targetPx, style: 'height:' + targetPx + 'px; max-height:' + targetPx + 'px;', raw: hVal };
            }
            if (lower.slice(-3) === 'rem' || lower.slice(-2) === 'em') {
                var emNum = Math.max(1, parseFloat(lower) || 20);
                targetPx = Math.max(100, Math.round(emNum * 14));
                return { px: targetPx, style: 'height:' + targetPx + 'px; max-height:' + targetPx + 'px;', raw: hVal };
            }
            targetPx = Math.max(100, Math.min(10000, Math.round(parseFloat(lower) || 320)));
            return { px: targetPx, style: 'height:' + targetPx + 'px; max-height:' + targetPx + 'px;', raw: targetPx + 'px' };
        },
        buildAnnotations: function(renderedPoints, metricKey, preExtractedEvents, overrideWidth, overridePlotHeight) {
            var self = this;
            if (self.currentAnnotation === 'false' || !renderedPoints || renderedPoints.length === 0) return {};

            var rawEvents = preExtractedEvents || self.extractRawEvents();
            if (rawEvents.length === 0) return {};

            var canvas = metricKey ? document.getElementById('${canvasPrefix}' + metricKey) : null;
            var wrapNode = canvas ? canvas.parentElement : null;
            var existingCh = (metricKey && self.chartInstances) ? self.chartInstances[metricKey] : null;
            var estWidth = overrideWidth || 700;
            if (!overrideWidth) {
                if (existingCh && existingCh.chartArea && (existingCh.chartArea.right - existingCh.chartArea.left) > 80) {
                    estWidth = existingCh.chartArea.right - existingCh.chartArea.left;
                } else if (wrapNode && wrapNode.clientWidth > 0) {
                    estWidth = Math.max(180, wrapNode.clientWidth - 56);
                } else {
                    var container = document.getElementById('${renderTargetContainer}');
                    if (container && container.clientWidth > 0) {
                        var rawW = container.clientWidth;
                        var colsCount = self.sanitizeCols ? self.sanitizeCols(self.layoutCols || self.currentLayout || '1') : (parseInt(self.layoutCols || self.currentLayout || '1', 10) || 1);
                        if (colsCount > 1) {
                            rawW = Math.floor(rawW / colsCount) - 16;""" + "\n" + """                        }
                        estWidth = Math.max(180, rawW - 88);
                    } else if (typeof window !== 'undefined' && window.innerWidth > 0) {
                        estWidth = Math.max(180, window.innerWidth - 96);
                    }
                }
            }
            estWidth = Math.max(180, estWidth);

            var availPlotH = 200;
            if (overridePlotHeight && overridePlotHeight > 0) {
                availPlotH = overridePlotHeight;
            } else if (existingCh && existingCh.chartArea && (existingCh.chartArea.bottom - existingCh.chartArea.top) > 20) {
                availPlotH = existingCh.chartArea.bottom - existingCh.chartArea.top;
            } else if (wrapNode && wrapNode.clientHeight > 0) {
                availPlotH = Math.max(24, wrapNode.clientHeight - 56);
            }
            var maxTiers = Math.max(1, Math.floor((availPlotH - 4) / 22));

            var totalPoints = Math.max(1, renderedPoints.length);
            var pxPerUnit = estWidth / totalPoints;

            if (!self._annMeasureCtx) {
                self._annMeasureCtx = document.createElement('canvas').getContext('2d');
            }
            var measurer = self._annMeasureCtx;
            measurer.font = '600 11px Roboto, Helvetica, Arial, sans-serif';

            var annotations = {};
            var tierRightEdges = [];

            rawEvents.forEach(function(item, idx) {
                var closestIndex = self.findClosestRenderedIndex(renderedPoints, item.epoch);
                var xPos = closestIndex * pxPerUnit;
                var textWidth = measurer.measureText(item.label).width;
                var badgeWidth = textWidth + 14;
                var badgeLeftEdge = xPos - (badgeWidth / 2);
                var badgeRightEdge = xPos + (badgeWidth / 2);

                var chosenTier = -1;
                var limit = Math.min(tierRightEdges.length, maxTiers);
                for (var t = 0; t < limit; t++) {
                    if (badgeLeftEdge >= tierRightEdges[t] + 6) {
                        chosenTier = t;
                        break;
                    }
                }
                if (chosenTier === -1) {
                    if (tierRightEdges.length < maxTiers) {
                        chosenTier = tierRightEdges.length;
                    } else {
                        var minEdge = Infinity;
                        chosenTier = 0;
                        for (var m = 0; m < maxTiers; m++) {
                            if (tierRightEdges[m] < minEdge) {
                                minEdge = tierRightEdges[m];
                                chosenTier = m;
                            }
                        }
                    }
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
                        font: { family: 'Roboto, Helvetica, Arial, sans-serif', size: 11, weight: '600' },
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
                        if (self._visibleGraphsHydrated && self.renderMetricOrderList) self.renderMetricOrderList();
                        if (self._settingsControlsHydrated && self.updateSuggestedSubAppName) self.updateSuggestedSubAppName(false);
                        self.renderAllCharts();
                        if (self.onConfigChanged) self.onConfigChanged(true);
                    }
                });
            });
        },
        renderAllCharts: function() {
            var self = this;
            if (self.updateChildAccordionBadges) self.updateChildAccordionBadges();
            if (!window._rcMetricChartLibsReady || typeof Chart === 'undefined' || self._isLoadingFiles) {
                return;
            }
            var renderToken = (self._chartRenderToken = (self._chartRenderToken || 0) + 1);
            if (self._progressiveRenderRaf) {
                cancelAnimationFrame(self._progressiveRenderRaf);
                self._progressiveRenderRaf = null;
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
                if (self._onInitialChartsPainted) self._onInitialChartsPainted();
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

            var heightInfo = self.resolveCanvasHeightInfo(self.customHeight || self.fsHeight);
            var customHeightStyle = heightInfo.style;
            var displayBadges = (self.showStats !== 'false');
            var displayTitles = (self.showTitles !== 'false');
            var containerW = container.clientWidth || 0;
            var heightChanged = (self._lastRenderedHeightPx !== undefined && self._lastRenderedHeightPx !== heightInfo.px) ||
                                (self._lastRenderedHeightRaw !== undefined && self._lastRenderedHeightRaw !== heightInfo.raw);
            var widthChanged = (self._lastRenderedContainerW !== undefined && containerW > 0 && Math.abs(self._lastRenderedContainerW - containerW) > 2);
            var chromeChanged = (self._lastShowTitles !== undefined && self._lastShowTitles !== displayTitles) ||
                                (self._lastShowStats !== undefined && self._lastShowStats !== displayBadges);
            self._lastRenderedHeightPx = heightInfo.px;
            self._lastRenderedHeightRaw = heightInfo.raw;
            if (containerW > 0) self._lastRenderedContainerW = containerW;
            self._lastShowTitles = displayTitles;
            self._lastShowStats = displayBadges;

            var hasMissingCanvases = !needsDomRebuild && active.some(function(k) { return !document.getElementById('${canvasPrefix}' + k); });
            if (hasMissingCanvases) needsDomRebuild = true;
            var domMatchesActiveCards = !hasSpinner && !zoomStateChanged && !hasMissingCanvases &&
                                        container.querySelectorAll('.${containerClass}[data-metric]').length === active.length &&
                                        Array.prototype.every.call(container.querySelectorAll('.${containerClass}[data-metric]'), function(el, idx) {
                                            return el.getAttribute('data-metric') === active[idx];
                                        });
            if (needsDomRebuild && existingKeys.length === 0 && domMatchesActiveCards) {
                needsDomRebuild = false;
            }

            if (needsDomRebuild) {
                existingKeys.forEach(function(k) {
                    try { self.chartInstances[k].destroy(); } catch (e) {}
                });
                self.chartInstances = {};

                var html = '';
                var statBadgeCls = 'rc-meta-pill';
                var isPreviewEditor = Boolean(!${isStandalone} && self.metricOrder && self.metricVisibility);
                active.forEach(function(k) {
                    var defaultLabel = self.metricOptions[k] || k;
                    var rawDisplayLabel = (self.metricCustomLabels && self.metricCustomLabels[k] !== undefined && self.metricCustomLabels[k].trim() !== '') ? self.metricCustomLabels[k] : defaultLabel;
                    var displayLabel = escapeHtml(rawDisplayLabel);
                    var iconClass = self.getDefaultIcon(k);
                    var dragHandleHtml = isPreviewEditor ? '<span class="chart-card-drag-handle" title="Drag to reorder graph" aria-label="Drag to reorder graph"><i class="fa-regular fa-grip-dots-vertical" aria-hidden="true"></i></span>' : '';
                    var headerHtml = '<div class="chart-card-header" id="headerWrap_' + k + '" style="' + (displayTitles ? '' : 'display:none;') + '"><i class="fa-regular ' + iconClass + ' text-600"></i><span id="titleText_' + k + '">' + displayLabel + '</span></div>';
                    var resetBtn = self.enableZoomPan ? '<button type="button" class="p-button p-component reliability-action-button p-button-rounded px-3 white-space-nowrap btn-reset-zoom" data-reset-metric="' + escapeHtml(k) + '"><span class="p-button-icon p-button-icon-left fa-regular fa-rotate-left"></span><span class="p-button-label">Reset Zoom</span></button>' : '';""" + "\n" + """                    html += '<div class="${containerClass}" data-metric="' + k + '" style="margin-bottom:' + (isGrid ? '0' : '1rem') + ';">' + dragHandleHtml + headerHtml + '<div class="rc-chart-canvas-wrap" style="' + customHeightStyle + '"><canvas id="${canvasPrefix}' + k + '"></canvas></div><div class="rc-chart-footer"><div>' + resetBtn + '</div><div class="rc-chart-badges" style="' + (displayBadges ? '' : 'display:none;') + '"><span class="' + statBadgeCls + '"><span>Max:</span><strong id="badgeMax_' + k + '">--</strong></span><span class="' + statBadgeCls + '"><span>Min:</span><strong id="badgeMin_' + k + '">--</strong></span><span class="' + statBadgeCls + '"><span>Avg:</span><strong id="badgeAvg_' + k + '">--</strong></span></div></div></div>';
                });
                container.innerHTML = html;
                container.querySelectorAll('.btn-reset-zoom[data-reset-metric]').forEach(function(rzBtn) {
                    rzBtn.addEventListener('click', function(ev) {
                        self.resetChartZoom(rzBtn.getAttribute('data-reset-metric'), ev);
                    });
                });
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

            if (heightInfo.px <= 0) {
                Object.keys(self.chartInstances).forEach(function(k) {
                    try { self.chartInstances[k].destroy(); } catch (e) {}
                });
                self.chartInstances = {};
                active.forEach(function(k) {
                    var workingPts = self.getGranularPoints(self.loadedDataPoints, k);
                    var maxEl = document.getElementById('badgeMax_' + k);
                    var minEl = document.getElementById('badgeMin_' + k);
                    var avgEl = document.getElementById('badgeAvg_' + k);
                    if (workingPts.length > 0) {
                        var firstV = self.toDisplayMetricValue ? self.toDisplayMetricValue(k, workingPts[0][k]) : Number(workingPts[0][k] || 0);
                        var hiV = firstV, loV = firstV, sumV = firstV;
                        for (var rIdx = 1; rIdx < workingPts.length; rIdx++) {
                            var curV = self.toDisplayMetricValue ? self.toDisplayMetricValue(k, workingPts[rIdx][k]) : Number(workingPts[rIdx][k] || 0);
                            if (curV > hiV) hiV = curV;
                            if (curV < loV) loV = curV;
                            sumV += curV;
                        }
                        if (maxEl) maxEl.textContent = self.formatNumber(hiV);
                        if (minEl) minEl.textContent = self.formatNumber(loV);
                        if (avgEl) avgEl.textContent = self.formatNumber(sumV / workingPts.length);
                    } else {
                        if (maxEl) maxEl.textContent = '--';
                        if (minEl) minEl.textContent = '--';
                        if (avgEl) avgEl.textContent = '--';
                    }
                });
                return;
            }

            if (!needsDomRebuild && (colsChanged || heightChanged || widthChanged || chromeChanged)) {
                active.forEach(function(k) {
                    if (self.chartInstances[k]) {
                        try { self.chartInstances[k].destroy(); } catch (eD) {}
                        delete self.chartInstances[k];
                    }
                    var oldCanvas = document.getElementById('${canvasPrefix}' + k);
                    var wrapEl = oldCanvas ? oldCanvas.parentElement : null;
                    if (wrapEl) {
                        if (customHeightStyle) wrapEl.style.cssText = customHeightStyle;
                        wrapEl.innerHTML = '<canvas id="${canvasPrefix}' + k + '"></canvas>';
                    }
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
                    if (!self.enableSyncScrub) return;
                    var idx = (chart._activeCrosshairIndex !== undefined && chart._activeCrosshairIndex !== null) ? chart._activeCrosshairIndex : (chart.tooltip?._active && chart.tooltip._active[0] ? chart.tooltip._active[0].index : null);
                    if (idx !== null && chart.scales.x && chart.getDatasetMeta(0)?.data[idx]) {
                        var x = chart.getDatasetMeta(0).data[idx].x;
                        var topY = chart.scales.y.top;
                        var bottomY = chart.scales.y.bottom;
                        var darkNow = (document.documentElement.getAttribute('data-theme') === 'dark');
                        var ctx = chart.ctx;
                        ctx.save();
                        ctx.beginPath();
                        ctx.moveTo(x, topY);
                        ctx.lineTo(x, bottomY);
                        ctx.lineWidth = 1;
                        ctx.setLineDash([3, 3]);
                        ctx.strokeStyle = darkNow ? 'rgba(255, 255, 255, 0.45)' : 'rgba(0, 0, 0, 0.35)';
                        ctx.stroke();
                        ctx.restore();
                    }
                }
            };

            var rawEvents = self.extractRawEvents();
            if (!self._lastXRangeSigByMetric) self._lastXRangeSigByMetric = {};

            var renderSingleMetricChart = function(k) {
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

                var prep = self.getPreparedMetricSeries(k);
                var allRawValues = prep.allRawValues;

                var maxEl = document.getElementById('badgeMax_' + k);
                var minEl = document.getElementById('badgeMin_' + k);
                var avgEl = document.getElementById('badgeAvg_' + k);
                if (allRawValues.length > 0) {
                    if (maxEl) maxEl.textContent = self.formatNumber(prep.maxVal);
                    if (minEl) minEl.textContent = self.formatNumber(prep.minVal);
                    if (avgEl) avgEl.textContent = self.formatNumber(prep.avgVal);
                } else {
                    if (maxEl) maxEl.textContent = '--';
                    if (minEl) minEl.textContent = '--';
                    if (avgEl) avgEl.textContent = '--';
                }

                var labels = prep.labels;
                var plotValues = prep.plotValues;
                var finalRenderedPoints = prep.finalRenderedPoints;

                var yAxisConfig = self.computeYAxisConfig(k, allRawValues, gridColor, tickColor);

                var isDense = plotValues.length > 150;
                var existingChart = self.chartInstances[k];
                var xRangeSig = String(self.currentGranularity || '60') + '|' + String(self.currentFromDate || '') + '|' + String(self.currentToDate || '') + '|' + labels.length;
                var xRangeChanged = (self._lastXRangeSigByMetric[k] !== undefined && self._lastXRangeSigByMetric[k] !== xRangeSig);
                self._lastXRangeSigByMetric[k] = xRangeSig;

                if (existingChart) {
                    if (xRangeChanged && typeof existingChart.resetZoom === 'function') {
                        try { existingChart.resetZoom('none'); } catch (eRz) {}
                    }
                    var plotH = (existingChart.chartArea && (existingChart.chartArea.bottom - existingChart.chartArea.top) > 20)
                        ? (existingChart.chartArea.bottom - existingChart.chartArea.top)
                        : Math.max(24, heightInfo.px - 56);
                    var chartAnnotations = self.buildAnnotations(finalRenderedPoints, k, rawEvents, undefined, plotH);

                    if (existingChart._lastSeriesSig !== prep.sig) {
                        existingChart.data.labels = labels;
                        existingChart.data.datasets[0].data = plotValues;
                        existingChart._lastSeriesSig = prep.sig;
                    }
                    var smMode1 = prep.smoothingMode || 'off';
                    var lineTens1 = (smMode1 === 'high') ? 0.35 : ((smMode1 === 'medium') ? 0.3 : ((smMode1 === 'light') ? 0.25 : (isDense ? 0 : 0.2)));
                    existingChart.data.datasets[0].label = rawDisplayLabel;
                    existingChart.data.datasets[0].borderColor = meta.color;
                    existingChart.data.datasets[0].backgroundColor = meta.bg;
                    existingChart.data.datasets[0].tension = lineTens1;
                    existingChart.data.datasets[0].cubicInterpolationMode = (smMode1 !== 'off') ? 'monotone' : 'default';
                    existingChart.data.datasets[0].pointRadius = isDense ? 0 : 3;
                    existingChart.options.scales.x = Object.assign(existingChart.options.scales.x || {}, {
                        type: 'category',
                        grid: { color: gridColor },
                        ticks: { color: tickColor }
                    });
                    existingChart.options.scales.y = yAxisConfig;
                    if (!existingChart.options.plugins) {
                        existingChart.options.plugins = {};
                    }
                    existingChart.options.plugins.legend = { display: false };
                    existingChart.options.plugins.annotation = {
                        animations: false,
                        annotations: chartAnnotations
                    };
                    existingChart.options.plugins.zoom = zoomPluginConfig;
                    existingChart.update('none');
                } else {
                    var canvas = document.getElementById('${canvasPrefix}' + k);
                    if (!canvas) return;
                    var initPlotH = Math.max(24, heightInfo.px - 56);
                    var chartAnnotations = self.buildAnnotations(finalRenderedPoints, k, rawEvents, undefined, initPlotH);
                    var ctx = canvas.getContext('2d');
                    var pluginsConfig = {
                        legend: { display: false },
                        annotation: { animations: false, annotations: chartAnnotations },
                        tooltip: {
                            mode: 'index',
                            intersect: false,
                            callbacks: {
                                label: function(context) {
                                    var showT = (self.showTitles !== 'false');
                                    var lbl = showT ? (context.dataset.label || '') : '';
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
                                tension: (prep.smoothingMode === 'high') ? 0.35 : ((prep.smoothingMode === 'medium') ? 0.3 : ((prep.smoothingMode === 'light') ? 0.25 : (isDense ? 0 : 0.2))),
                                cubicInterpolationMode: (prep.smoothingMode && prep.smoothingMode !== 'off') ? 'monotone' : 'default',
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
                    newChart._lastSeriesSig = prep.sig;

                    canvas.addEventListener('mouseleave', function() {
                        self.clearSyncScrub(null);
                    });

                    self.chartInstances[k] = newChart;
                }
            };

            var immediateBudget = Math.max(4, colsCount * 2);
            var newlyCreated = 0;
            var deferredKeys = [];
            for (var aIdx = 0; aIdx < active.length; aIdx++) {
                var mKey = active[aIdx];
                if (self.chartInstances[mKey]) {
                    renderSingleMetricChart(mKey);
                } else if (newlyCreated < immediateBudget) {
                    newlyCreated++;
                    renderSingleMetricChart(mKey);
                } else {""" + "\n" + """                    deferredKeys.push(mKey);
                }
            }

            if (deferredKeys.length === 0) {
                if (self._onInitialChartsPainted) self._onInitialChartsPainted();
                return;
            }

            var chunkSize = Math.max(3, colsCount);
            var pumpDeferred = function() {
                if (self._chartRenderToken !== renderToken) return;
                var liveContainer = document.getElementById('${renderTargetContainer}');
                if (!liveContainer || !liveContainer.isConnected) {
                    self._progressiveRenderRaf = null;
                    return;
                }
                var count = 0;
                while (deferredKeys.length > 0 && count < chunkSize) {
                    renderSingleMetricChart(deferredKeys.shift());
                    count++;
                }
                if (deferredKeys.length > 0) {
                    self._progressiveRenderRaf = requestAnimationFrame(pumpDeferred);
                } else {
                    self._progressiveRenderRaf = null;
                    if (self._onInitialChartsPainted) self._onInitialChartsPainted();
                }
            };
            self._progressiveRenderRaf = requestAnimationFrame(pumpDeferred);
        },
        """)
    }
}

String getChildStandaloneBundleJs() {
    String modeSuffix = (parent?.getModeAnnotationCatalogEntries()?.keySet()?.join("_") ?: "")
    return getCachedChildStaticString("childStandaloneBundleJs_${modeSuffix}") {
        Map pBoot = parent?.getChildSharedJsBlocks() ?: [:]
        StringBuilder b = new StringBuilder(32768)
        b.append(pBoot.jsPrelude ?: "")
        b.append("\n")
        b.append(getSubAppJsPrelude())
        b.append("\nwindow._rcMountMetricStandalone_${CHILD_STATIC_VERSION} = function(boot) {\n")
        b.append("if (boot && boot.hubTimeZone) window._rcHubTimeZone = boot.hubTimeZone;\n")
        b.append("if (boot && boot.hubTempScale) window._rcHubTempScale = boot.hubTempScale;\n")
        b.append("if (boot && boot.hubTimeFormat) window._rcHubTimeFormat = boot.hubTimeFormat;\n")
        b.append(stripLibraryMarkers("""
                var StandaloneApp = Object.assign({
                    isStandaloneEndpoint: true,
                    dataRevision: 1,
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
                        var self = this;
                        var pn = window.location.pathname || '';
                        if (/\\/fullscreen\\/?\$/.test(pn) && self.queryTokenEnc !== undefined) {
                            var baseP = pn.replace(/\\/fullscreen\\/?\$/, '');
                            var tq = self.queryTokenEnc ? ('?access_token=' + self.queryTokenEnc) : '';
                            self.apiFilePath = baseP + '/api/file' + tq;
                            self.apiFilesBatchPath = baseP + '/api/filesBatch' + tq;
                            self.apiLivePath = baseP + '/api/live' + tq;
                        }
                        this.setupAnnotationsState();
                        this.applyEndpointConfigOrParams('');
                        this.applyThemeAttribute(this.currentTheme);
                        this.loadSelectedDateFiles();
                        this.startLivePolling();
                        this.setupVisibilityListener();
                        var fsResizeTimer = null;
                        if (window._rcMetricStandaloneResizeCleanup) window._rcMetricStandaloneResizeCleanup();
                        var onFsResize = function() {
                            if (fsResizeTimer) clearTimeout(fsResizeTimer);
                            fsResizeTimer = setTimeout(function() {
                                fsResizeTimer = null;
                                self.renderAllCharts();
                            }, 100);
                        };
                        window.addEventListener('resize', onFsResize);
                        window._rcMetricStandaloneResizeCleanup = function() {
                            if (fsResizeTimer) clearTimeout(fsResizeTimer);
                            window.removeEventListener('resize', onFsResize);
                        };
                    },
        """))
        b.append(pBoot.dataAndLiveJs ?: "")
        b.append("\n")
        b.append(getSharedChartEndpointConfigJs())
        b.append("\n")
        b.append(getDashboardChartJs(true))
        b.append(stripLibraryMarkers("""
                }, boot || {});
                window.DashboardApp = StandaloneApp;
                StandaloneApp.init();
                var initLibs = [
                    'https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js',
                    'https://cdnjs.cloudflare.com/ajax/libs/chartjs-plugin-annotation/3.0.1/chartjs-plugin-annotation.min.js'
                ];
                if (StandaloneApp.enableZoomPan) {
                    initLibs.push(
                        'https://cdn.jsdelivr.net/npm/hammerjs@2.0.8/hammer.min.js',
                        'https://cdn.jsdelivr.net/npm/chartjs-plugin-zoom@2.0.1/dist/chartjs-plugin-zoom.min.js'
                    );
                }
                loadScriptChain(initLibs, function() {
                    if (typeof Chart !== 'undefined') {
                        Chart.defaults.font.family = 'Roboto, Helvetica, Arial, sans-serif';
                        Chart.defaults.font.size = 12;
                        var isDk = (document.documentElement.getAttribute('data-theme') === 'dark');
                        Chart.defaults.color = isDk ? '#94a3b8' : '#6c757d';
                        Chart.defaults.borderColor = isDk ? 'rgba(255, 255, 255, 0.08)' : 'rgba(0, 0, 0, 0.06)';
                    }
                    StandaloneApp.renderAllCharts();
                });
        };"""))
        b.toString()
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
    Integer dataRev = (boot.dataRevision ?: 1) as Integer
    String hubTz = (boot.hubTimeZone ?: "UTC").toString()
    String hubTempScale = (boot.hubTempScale ?: "C").toString()
    String hubTimeFormat = (boot.hubTimeFormat ?: "24").toString()
    String childIdStr = app.id.toString()
    String childTokenStr = (state.accessToken ?: params?.access_token ?: "").toString()
    String tokenEnc = URLEncoder.encode(childTokenStr, "UTF-8")
    String apiFilePath = "/apps/api/${childIdStr}/api/file?access_token=${tokenEnc}"
    String apiFilesBatchPath = "/apps/api/${childIdStr}/api/filesBatch?access_token=${tokenEnc}"
    String apiLivePath = "/apps/api/${childIdStr}/api/live?access_token=${tokenEnc}"

    String bootJson = safeInlineJson([
        parentId          : (boot.parentId ?: "").toString(),
        hubTimeZone       : hubTz,
        hubTempScale      : hubTempScale,
        hubTimeFormat     : hubTimeFormat,
        dataRevision      : dataRev,
        queryTokenEnc     : tokenEnc,
        apiFilePath       : apiFilePath,
        apiFilesBatchPath : apiFilesBatchPath,
        apiLivePath       : apiLivePath,
        metricOptions     : metricOptions,
        availableDates    : availableDates,
        liveMetrics       : liveMetrics,
        fileList          : fileList,
        pendingLines      : pendingLines,
        savedConfig       : (savedConfigMap ?: [:]),
        collectionDisabled: collectionDisabled
    ])

    String parentStaticVer = (boot.staticVersion ?: "v84").toString()
    String modeSuffixEnc = URLEncoder.encode((boot.modeCacheSuffix ?: "").toString(), "UTF-8")
    String mountFn = "_rcMountMetricStandalone_${CHILD_STATIC_VERSION}"
    String relCssUrl = "/apps/api/${childIdStr}/api/asset?k=child_css&v=${CHILD_STATIC_VERSION}_${parentStaticVer}&access_token=${tokenEnc}"
    String relJsUrl = "/apps/api/${childIdStr}/api/asset?k=standalone_js&v=${CHILD_STATIC_VERSION}_${parentStaticVer}&m=${modeSuffixEnc}&access_token=${tokenEnc}"
    String reqTheme = ((savedConfigMap?.theme?.toString() ?: params?.theme?.toString() ?: "").trim().toLowerCase())
    String safeReqTheme = (reqTheme == "dark" || reqTheme == "light") ? reqTheme : "auto"
    String initThemeDir = (safeReqTheme == "dark") ? "mdc-dark-indigo" : "mdc-light-indigo"

    StringBuilder sb = new StringBuilder(8192)
    sb.append(stripLibraryMarkers("""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="referrer" content="same-origin">
<title>Hub Metric Graphing</title>
<link id="rcUi2ThemeCssLink" rel="stylesheet" href="/ui2/themes/${initThemeDir}/theme.css">
<link rel="stylesheet" href="/ui2/css/primevue.min.css">
<link rel="stylesheet" href="/ui2/css/primeflex.min.css">
<link rel="stylesheet" href="/ui2/css/fontawesome.min.css">
<link rel="stylesheet" href="/ui2/css/fontawesome-regular.min.css">
<link rel="stylesheet" href="/ui2/css/vue-hub2.min.css">
${getSharedChartPreloadLinks(includeZoom)}
<script>(function(){try{var p='${safeReqTheme}',d=(p==='dark');if(p==='auto'){var ls=window.localStorage,f=false;if(ls){for(var i=0;i<ls.length;i++){var k=ls.key(i)||'',v=String(ls.getItem(k)||'').toLowerCase(),kl=k.toLowerCase();if(kl.indexOf('theme')>=0||kl.indexOf('dark')>=0||kl==='uimode'||kl==='colorscheme'){if(v==='dark'||v==='true'||v.indexOf('dark')>=0){d=true;f=true;break;}if(v==='light'||v==='false'){d=false;f=true;break;}}}}if(!f&&window.matchMedia&&window.matchMedia('(prefers-color-scheme: dark)').matches)d=true;}document.documentElement.setAttribute('data-theme',d?'dark':'light');if(d){var tl=document.getElementById('rcUi2ThemeCssLink');if(tl)tl.href='/ui2/themes/mdc-dark-indigo/theme.css';}}catch(e){}})();</script>"""))
    if (childTokenStr) {
        sb.append("""<style class="rc-critical-style">${boot.criticalCss ?: ""}</style><link rel="stylesheet" href="${relCssUrl}">""")
    } else {
        sb.append("<style class=\"rc-theme-style\">")
        sb.append(boot.cssBlock ?: "")
        sb.append("\n")
        sb.append(getSubAppCssBlock())
        sb.append("</style>")
    }
    sb.append(stripLibraryMarkers("""<style>html{font-size:14px}body{background-color:var(--surface-ground,#f4f6f9);color:var(--text-color,var(--text-primary));padding:1rem;margin:0;font-family:var(--font-family,Roboto,Helvetica,Arial,sans-serif);transition:background-color 0.2s ease,color 0.2s ease}.chart-card{background:var(--surface-card,var(--bg-primary));border-radius:var(--border-radius,0.5rem);padding:1rem;border:1px solid var(--surface-border,var(--border-color));min-width:0;box-sizing:border-box}</style>
</head>
<body>
<div class="w-full p-0" id="chartsContainer"></div>"""))
    if (childTokenStr) {
        sb.append("""<script>(function(){var b=${bootJson},fn='${mountFn}';var s=document.createElement('script');s.src='${relJsUrl}';s.async=false;s.onload=function(){if(typeof window[fn]==='function')window[fn](b);};document.head.appendChild(s);})();</script>""")
    } else {
        sb.append("<script>(function(){")
        sb.append(getChildStandaloneBundleJs())
        sb.append("\nwindow['${mountFn}'](${bootJson});})();</script>")
    }
    sb.append("</body></html>")
    return sb.toString()
}

String getChildSvgBundleJs() {
    String modeSuffix = (parent?.getModeAnnotationCatalogEntries()?.keySet()?.join("_") ?: "")
    return getCachedChildStaticString("childSvgBundleJs_${modeSuffix}") {
        Map pBoot = parent?.getChildSharedJsBlocks() ?: [:]
        StringBuilder b = new StringBuilder(32768)
        b.append(pBoot.jsPrelude ?: "")
        b.append("\n")
        b.append(getSubAppJsPrelude())
        b.append("\nwindow._rcMountMetricSvg_${CHILD_STATIC_VERSION} = function(boot) {\n")
        b.append("if (boot && boot.hubTimeZone) window._rcHubTimeZone = boot.hubTimeZone;\n")
        b.append("if (boot && boot.hubTempScale) window._rcHubTempScale = boot.hubTempScale;\n")
        b.append("if (boot && boot.hubTimeFormat) window._rcHubTimeFormat = boot.hubTimeFormat;\n")
        b.append(stripLibraryMarkers("""
                var SvgExportApp = Object.assign({
                    isStandaloneEndpoint: true,
                    dataRevision: 1,
                    loadedDataPoints: [],
                    metricColors: {},
                    metricCustomLabels: {},
                    annotationVisibility: {},
                    annotationColors: {},
                    annotationCustomLabels: {},
                    init: function() {
                        var self = this;
                        var pn = window.location.pathname || '';
                        if (/\\/svg\\/?\$/.test(pn) && self.queryTokenEnc !== undefined) {
                            var baseP = pn.replace(/\\/svg\\/?\$/, '');
                            var tq = self.queryTokenEnc ? ('?access_token=' + self.queryTokenEnc) : '';
                            self.apiFilePath = baseP + '/api/file' + tq;
                            self.apiFilesBatchPath = baseP + '/api/filesBatch' + tq;
                            self.apiLivePath = baseP + '/api/live' + tq;
                        }
                        this.setupAnnotationsState();
                        this.applyEndpointConfigOrParams('');
                        this.applyThemeAttribute(this.currentTheme);
                        this.loadSelectedDateFiles();
                        this.startLivePolling();
                        this.setupVisibilityListener();
                        var fsResizeTimer = null;
                        if (window._rcMetricSvgResizeCleanup) window._rcMetricSvgResizeCleanup();
                        var onSvgResize = function() {
                            if (fsResizeTimer) clearTimeout(fsResizeTimer);
                            fsResizeTimer = setTimeout(function() {
                                fsResizeTimer = null;
                                self.renderAllCharts();
                            }, 100);
                        };
                        window.addEventListener('resize', onSvgResize);
                        window._rcMetricSvgResizeCleanup = function() {
                            if (fsResizeTimer) clearTimeout(fsResizeTimer);
                            window.removeEventListener('resize', onSvgResize);
                        };
                    },
        """))
        b.append(pBoot.dataAndLiveJs ?: "")
        b.append("\n")
        b.append(getSharedChartEndpointConfigJs())
        b.append("\n")
        b.append(getDashboardChartJs(true))
        b.append(stripLibraryMarkers("""
                    renderAllCharts: function() {
                        var self = this;
                        if (!window._rcMetricChartLibsReady || typeof Chart === 'undefined' || self._isLoadingFiles) {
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
                            container.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 160" width="100%" height="100%"><rect x="0" y="0" width="800" height="160" fill="' + surfaceBg + '"/><text x="400" y="85" text-anchor="middle" fill="' + tickColor + '" font-family="Roboto, Helvetica, Arial, sans-serif" font-size="14">No metrics selected to display.</text></svg>';
                            return;
                        }

                        var colsCount = self.sanitizeCols ? self.sanitizeCols(self.layoutCols || self.currentLayout || '1') : (parseInt(self.layoutCols || self.currentLayout || '1', 10) || 1);
                        var rowsCount = Math.ceil(active.length / colsCount);

                        var cardW = (colsCount === 1) ? 800 : ((colsCount === 2) ? 580 : 480);
                        var cardH = 400;
                        var hRaw = String(self.customHeight || '').trim().toLowerCase();
                        if (hRaw.slice(-1) === '%' || hRaw.slice(-2) === 'vh') {
                            var pctVal = Math.max(0, Math.min(100, parseFloat(hRaw) || 0));
                            if (pctVal <= 0) {
                                container.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 800 1" width="100%" height="0"></svg>';
                                return;
                            }
                            cardH = Math.max(100, Math.round(760 * (pctVal / 100)));
                        } else if (hRaw.slice(-3) === 'rem' || hRaw.slice(-2) === 'em') {
                            var emVal = Math.max(1, parseFloat(hRaw) || 20);
                            cardH = Math.max(100, Math.min(10000, Math.round(emVal * 14)));
                        } else {
                            var parsedH = parseInt(hRaw, 10);
                            if (!isNaN(parsedH) && parsedH >= 100) {
                                cardH = Math.min(10000, parsedH);
                            }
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

                            var prep = self.getPreparedMetricSeries(k);
                            var allRawValues = prep.allRawValues;

                            var statsSubtitle = '';
                            if (displayBadges && allRawValues.length > 0) {
                                statsSubtitle = 'Max: ' + self.formatNumber(prep.maxVal) + '   |   Min: ' + self.formatNumber(prep.minVal) + '   |   Avg: ' + self.formatNumber(prep.avgVal);
                            }

                            var labels = prep.labels;
                            var plotValues = prep.plotValues;
                            var finalRenderedPoints = prep.finalRenderedPoints;

                            var yAxisConfig = self.computeYAxisConfig(k, allRawValues, gridColor, tickColor);
                            var isDense = plotValues.length > 150;
                            var chartAnnotations = self.buildAnnotations(finalRenderedPoints, k, rawEvents, cardW - 30, Math.max(24, cardH - 70));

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
                                        tension: (prep.smoothingMode === 'high') ? 0.35 : ((prep.smoothingMode === 'medium') ? 0.3 : ((prep.smoothingMode === 'light') ? 0.25 : (isDense ? 0 : 0.2))),
                                        cubicInterpolationMode: (prep.smoothingMode && prep.smoothingMode !== 'off') ? 'monotone' : 'default',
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
                                            font: { family: 'Roboto, Helvetica, Arial, sans-serif', size: 14, weight: '600' },
                                            padding: { top: 2, bottom: displayBadges ? 2 : 10 }
                                        },
                                        subtitle: {
                                            display: Boolean(displayBadges && statsSubtitle),
                                            text: statsSubtitle,
                                            color: tickColor,
                                            align: 'end',
                                            font: { family: 'Roboto, Helvetica, Arial, sans-serif', size: 12, weight: '500' },
                                            padding: { bottom: 8 }
                                        },
                                        annotation: { animations: false, annotations: chartAnnotations }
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
                }, boot || {});
                window.DashboardApp = SvgExportApp;
                SvgExportApp.init();
                loadScriptChain([
                    'https://cdn.jsdelivr.net/npm/chart.js@4.4.3/dist/chart.umd.min.js',
                    'https://cdnjs.cloudflare.com/ajax/libs/chartjs-plugin-annotation/3.0.1/chartjs-plugin-annotation.min.js'
                ], function() {
                    if (typeof Chart !== 'undefined') {
                        Chart.defaults.font.family = 'Roboto, Helvetica, Arial, sans-serif';
                        Chart.defaults.font.size = 12;
                    }
                    SvgExportApp.renderAllCharts();
                });
        };"""))
        b.toString()
    }
}

String generateSvgHtml(Map savedConfigMap = null) {
    Map boot = parent.getSubAppBootstrapData(app.id as Long, savedConfigMap) ?: [:]
    Map metricOptions = (boot.metricOptions instanceof Map) ? (Map) boot.metricOptions : [:]
    List fileList = (boot.fileList instanceof List) ? (List) boot.fileList : []
    List availableDates = (boot.availableDates instanceof List) ? (List) boot.availableDates : []
    Map liveMetrics = (boot.liveMetrics instanceof Map) ? (Map) boot.liveMetrics : [:]
    List pendingLines = (boot.pendingLines instanceof List) ? (List) boot.pendingLines : []
    Boolean collectionDisabled = (boot.collectionDisabled == true)
    Integer dataRev = (boot.dataRevision ?: 1) as Integer
    String hubTz = (boot.hubTimeZone ?: "UTC").toString()
    String hubTempScale = (boot.hubTempScale ?: "C").toString()
    String hubTimeFormat = (boot.hubTimeFormat ?: "24").toString()
    String childIdStr = app.id.toString()
    String childTokenStr = (state.accessToken ?: params?.access_token ?: "").toString()
    String tokenEnc = URLEncoder.encode(childTokenStr, "UTF-8")
    String apiFilePath = "/apps/api/${childIdStr}/api/file?access_token=${tokenEnc}"
    String apiFilesBatchPath = "/apps/api/${childIdStr}/api/filesBatch?access_token=${tokenEnc}"
    String apiLivePath = "/apps/api/${childIdStr}/api/live?access_token=${tokenEnc}"

    String bootJson = safeInlineJson([
        parentId          : (boot.parentId ?: "").toString(),
        hubTimeZone       : hubTz,
        hubTempScale      : hubTempScale,
        hubTimeFormat     : hubTimeFormat,
        dataRevision      : dataRev,
        queryTokenEnc     : tokenEnc,
        apiFilePath       : apiFilePath,
        apiFilesBatchPath : apiFilesBatchPath,
        apiLivePath       : apiLivePath,
        metricOptions     : metricOptions,
        availableDates    : availableDates,
        liveMetrics       : liveMetrics,
        fileList          : fileList,
        pendingLines      : pendingLines,
        savedConfig       : (savedConfigMap ?: [:]),
        collectionDisabled: collectionDisabled
    ])

    String parentStaticVer = (boot.staticVersion ?: "v84").toString()
    String modeSuffixEnc = URLEncoder.encode((boot.modeCacheSuffix ?: "").toString(), "UTF-8")
    String mountFn = "_rcMountMetricSvg_${CHILD_STATIC_VERSION}"
    String relJsUrl = "/apps/api/${childIdStr}/api/asset?k=svg_js&v=${CHILD_STATIC_VERSION}_${parentStaticVer}&m=${modeSuffixEnc}&access_token=${tokenEnc}"

    StringBuilder sb = new StringBuilder(4096)
    sb.append(stripLibraryMarkers("""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="referrer" content="same-origin">
<title>Hubitat Metric SVG Export</title>
${getSharedChartPreloadLinks(false)}
<style>
html { font-size: 14px; }
body, html { margin: 0; padding: 0; width: 100%; height: 100%; overflow: auto; background: transparent; font-family: var(--font-family, Roboto, Helvetica, Arial, sans-serif); }
#svgOutputContainer { width: 100%; min-height: 100%; display: flex; align-items: flex-start; justify-content: center; }
#svgOutputContainer svg { width: 100%; height: auto; display: block; }
#exportCanvasHost { position: fixed; left: -10000px; top: 0; pointer-events: none; opacity: 0; }
</style>
</head>
<body>
<div id="svgOutputContainer"></div>
<div id="exportCanvasHost"></div>"""))
    if (childTokenStr) {
        sb.append("""<script>(function(){var b=${bootJson},fn='${mountFn}';var s=document.createElement('script');s.src='${relJsUrl}';s.async=false;s.onload=function(){if(typeof window[fn]==='function')window[fn](b);};document.head.appendChild(s);})();</script>""")
    } else {
        sb.append("<script>(function(){")
        sb.append(getChildSvgBundleJs())
        sb.append("\nwindow['${mountFn}'](${bootJson});})();</script>")
    }
    sb.append("</body></html>")
    return sb.toString()
}