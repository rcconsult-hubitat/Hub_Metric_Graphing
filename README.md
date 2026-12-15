# Hub Metric Graphing for Hubitat Elevation

**Hub Metric Graphing** (`rcHubMetricGraph`) lets you monitor your **Hubitat Elevation** hub's health, memory, CPU, database growth, network quality, and system events over time—directly on your hub with no external servers required. Build customizable interactive or crisp `2x` HiDPI SVG graphs and embed them into any dashboard using a simple shortlink or custom URL parameters.

---

## What User Needs It Solves

1. **Catching Hub Slowdowns & Memory Leaks Before Crashes**
   Hubitat shows instantaneous hub diagnostics (free OS memory, JVM heap, CPU load), but provides no built-in historical charts. Gradual Free OS memory decay, JVM heap pressure, H2 database growth, or thermal spikes often go unnoticed until automations lag or the hub becomes unresponsive.
2. **Correlating Performance Changes with Hub Events ("Why Did My Memory Drop?")**
   Raw numbers alone rarely explain *what* triggered a shift in CPU, memory, or latency. Hub Metric Graphing automatically embeds vertical event annotations onto your timelines whenever a hub reboot, firmware upgrade, cloud/local backup, network interface change, Zigbee/Z-Wave/Matter radio state change, or Location Mode transition occurs—and can even backfill past hub events retroactively.
3. **Zero External Servers & Zero Database Bloat**
   Traditional graphing setups require maintaining external hardware (Raspberry Pi, NAS, InfluxDB, or Grafana), while storing history inside hub app state or virtual devices bloats the hub database and slows down backups. Hub Metric Graphing runs 100% locally on your hub and stores up to **10 years (3,650 days)** of compact daily history (~10 KB/day) without touching your hub database.
4. **Drop-In Dashboard & Wall-Tablet Visualization**
   Starts ready out of the box with an automatic **`All metrics`** Graph and lets you build unlimited custom **Graphs**—each providing both an interactive **Fullscreen** page and a responsive **SVG** view, configurable via a permanent **Shortlink** or dynamic **URL query parameters** for Hubitat Dashboards, SharpTools, HD+, ActionTiles, or wall tablets.

---

## How It Works

### 1. Data Collection & RAM Write Buffer
- **1-Minute Sampling**: Every minute (`0 * * ? * *`), the parent app queries internal hub diagnostic endpoints (`127.0.0.1:8080`) and optional gateway ICMP ping statistics with short-lived in-memory response caching (`MEMORY_CACHE`) to avoid redundant loopback calls.
- **Batched Flash Writes**: Instead of rewriting a file on flash storage every 60 seconds, new JSON Lines samples are queued in a thread-safe in-memory buffer (`WRITE_BUFFER`) and flushed to today's active file (`rc_hub_metrics_YYYY-MM-DD.json`) every **5 minutes** (and immediately before configuration saves, exports, or nightly maintenance).
- **Live Pending Merge**: Whenever you open a preview, fullscreen chart, or SVG endpoint, buffered in-RAM samples from the current 5-minute window are merged seamlessly on the fly so graphs are always up to the latest minute.

### 2. Nightly Columnar Delta v2 + GZIP Compression & Retention
- At **00:02 local hub time** (`nightlyGzipCleanup`), any completed prior-day `.json` file is transformed into a compact **Columnar Delta v2** structure (scaled integer deltas per metric array) and compressed with `GZIPOutputStream` into `rc_hub_metrics_YYYY-MM-DD.json.gz`, after which the uncompressed daily file is removed.
- Files older than your configured **Data Retention** period (default **365 days**, configurable up to **3,650 days / 10 years**) are automatically purged.

### 3. Automatic System Event Annotations
The parent app subscribes to hub location events and monitors internal hub/radio state changes, embedding timestamped event markers directly into the metric stream:
- **Lifecycle & Maintenance**: Hub Reboots (`reboot`), Firmware Updates with version number (`update`), Cloud Backups & Cloud Backup Failures (`backup`, `backup_fail`), and Local Backups (`local_backup`).
- **Network Interfaces**: Ethernet connected/disconnected (`eth_on`, `eth_off`) and Wi-Fi enabled/disabled (`wifi_on`, `wifi_off`).
- **Wireless Radios**: Zigbee radio on/off (`zigbee_on`, `zigbee_off`), Z-Wave radio on/off (`zwave_on`, `zwave_off`), and Matter online/offline (`matter_on`, `matter_off`).
- **Location Modes**: Dynamic annotations for all configured hub modes (`mode = Day`, `mode = Night`, `mode = Away`, etc.).

### 4. Modular Parent / Child Graph Architecture, Speed & Endpoint Security
- **Modular Apps & Libraries**: Split cleanly across 2 apps (`Hub Metric Graphing` and `Hub Metric Graphing Graph`) and 6 `#include` libraries (`DashboardUI`, `PageUI`, `Storage`, `ViewChartUI`, `ViewEditorHTML`, `ViewEditorInit`) for fast compilation, automatic first-open install persistence (including a default `All metrics` Graph), and prewarmed immutable CSS/JS asset bundles.
- **Parent & Child Graph Isolation**: Each saved Graph is an independent child app with its own isolated OAuth `access_token` and `editor_key`, interactive Chart.js editor/fullscreen endpoint, and `2x` HiDPI SVG export endpoint.
- **Fast Multi-Month Loading & Multi-Tier Caching**: Combines a batched multi-day API (`/api/filesBatch`) with incremental live/today deltas, 45-day raw and 90-entry pre-downsampled (`5m`/`15m`/`60m`) server RAM caches, immutable HTTP caching on versioned CSS/JS bundles and completed daily archives, a **browser IndexedDB day cache** (automatically invalidated via `dataRevision` on import, backfill, or clear), and progressive Chart.js canvas reuse.
- **Hardened Security, Reverse-Proxy Support & Log Hygiene**: Enforces constant-time OAuth validation (`MessageDigest.isEqual`) with `403` `editor_key` privilege separation on mutating routes, origin/subpath-relative URL resolution for HTTPS and reverse proxies, Subresource Integrity (`SRI` SHA-384 hashes) on CDN scripts, `same-origin` referrer policy, CSV formula-injection escaping, strict filename/parameter allowlists, a 20 MB GZIP decompression ceiling, and automatic credential redaction in logs (with 30-minute debug log auto-shutoff).

---

## Installation

### Via Hubitat Package Manager (Recommended)
1. Open **Hubitat Package Manager (HPM)** on your hub.
2. Search for **Hub Metric Graphing** (via **Search by Keywords** or **Browse by Tags**), or select **Install** -> **From a URL** and paste:
   ```text
   https://raw.githubusercontent.com/rcconsult-hubitat/Hub_Metric_Graphing/main/packageManifest.json
   ```
3. Follow the prompts. HPM will install the **6 required libraries** plus both **Hub Metric Graphing** and **Hub Metric Graphing Graph**, and enable **OAuth** on both apps automatically.
4. Go to **Apps** -> **Add User App** -> **Hub Metric Graphing** (installs immediately on open and creates a ready-to-use **All metrics** Graph).

### Manual Installation
1. In Hubitat **Developer Tools -> Libraries Code**, click **New Library** and save all **6 required libraries** first: `HubMetricGraphingDashboardUI.groovy`, `HubMetricGraphingPageUI.groovy`, `HubMetricGraphingStorage.groovy`, `HubMetricGraphingViewChartUI.groovy`, `HubMetricGraphingViewEditorHTML.groovy`, and `HubMetricGraphingViewEditorInit.groovy`.
2. In **Developer Tools -> Apps Code**, click **New App**, import or paste `Hub_Metric_Graphing.groovy`, click **Save**, then click **OAuth** -> **Enable OAuth in App** -> **Update**.
3. Click **New App** again, import or paste `Hub_Metric_Graphing_Graph.groovy`, click **Save**, then click **OAuth** -> **Enable OAuth in App** -> **Update**.
4. Go to **Apps** -> **Add User App** -> **Hub Metric Graphing**.

---

## Configuration Reference

### Parent App — Metric Collection Settings (`Configure` / Gear Icon)

The **Metrics to Collect** section includes a Hubitat UI2 metric picker with a live `X / 12 metrics selected` counter and one-click **Select All** / **Clear** controls:

| Section | Setting | Default | Description |
| :--- | :--- | :--- | :--- |
| **Collection and Retention** | **Enable Data Collection** | `Enabled` | Master switch to start or pause background 1-minute metric polling and event capture while keeping historical data viewable. |
| | **Poll Interval** | `1 Minute` *(fixed)* | Fixed at 1-minute resolution (~10 KB/day compressed) for consistent time-series alignment. |
| | **Data Retention (Days)** | `365` | Number of days (`1` to `3650`) to retain daily `.json.gz` files in Hubitat File Manager before automatic nightly cleanup. |
| **Metrics to Collect** | **5 min. CPU Average (%)** | `Enabled` | 5-minute OS load average of the hub processor. |
| *(12-Metric UI2 Picker)* | **Database Size (MB)** | `Enabled` | On-disk size of Hubitat's internal H2 database. |
| | **Direct Java (MB)** | `Enabled` | Off-heap / Direct ByteBuffer memory used by the JVM and Netty I/O. |
| | **Free Java (MB)** | `Enabled` | Unused memory inside the current JVM heap allocation. |
| | **Free OS (MB)** | `Enabled` | Available Linux operating system memory reported by the hub. |
| | **Gateway Packet Loss (%)** | `Enabled` | Percentage of lost ICMP packets to your LAN default gateway. |
| | **Gateway Ping Jitter (ms)** | `Enabled` | Standard deviation (`mdev`/`stddev`) of gateway ping round-trip times. |
| | **Gateway Ping Latency (ms)** | `Enabled` | Average ICMP round-trip latency from the hub to your LAN default gateway. |
| | **Hub Temperature (°C / °F)** | `Enabled` | Internal SoC/board temperature of the Hubitat hub (stored in canonical `°C` and displayed in `°C` or `°F` matching Hubitat Location settings). |
| | **Hub Uptime (Seconds)** | `Enabled` | Continuous elapsed seconds since the last hub boot. |
| | **Local Storage Utilization (MB)** | `Enabled` | Total space consumed in Hubitat local File Manager storage. |
| | **Total Java (MB)** | `Enabled` | Allocated JVM heap size in megabytes. |
| **Graphs** | **Remember Expanded/Collapsed Accordions** | `Enabled` | Remembers expanded/collapsed accordions when opening a Graph (when disabled, all accordions start minimized except Preview). |
| **Security & OAuth Token** | **Regenerate OAuth Token** | *Action button* | Immediately revokes OAuth `access_token`s and rotates fresh tokens and `editor_key`s across both the parent app and all child Graphs. |
| **Logging** | **Enable Debug Logging** | `Disabled` | Enables verbose diagnostic trace messages in Hubitat **Logs** and automatically turns off after 30 minutes (tokens and keys are automatically redacted). |

### Parent App — Main Dashboard Panels
- **Top Action Bar**: Quick-access `?` **Overview & Quick Guide** popover, **Open Hubitat File Manager** folder shortcut, and **Metric Collection Settings** gear button.
- **Overview KPI Cards & Status Bar**: Displays tracked metric count (click the green/red **gauge icon** to pause or resume collection in one click), configured Graphs, recorded days/files, last read timestamp, retention policy, and **average weekly storage consumption (`KB`)**.
- **Graph Management**:
  - View (with configuration summary pills, **Visible Graphs**, and **Event Annotations** summary per card), click to open, or **Delete** saved **Hub Metric Graphing Graph** instances.
  - Create a new Graph by entering an optional label and clicking **Save** or **Save and Open Graph**.
- **Live Values**: Real-time sortable Hubitat UI2 table (sorted alphabetically by default) showing the latest sampled reading for every enabled metric, formatted with your Hubitat `12h`/`24h` time format, `°C`/`°F` temperature scale, and browser-locale thousand/decimal markers.
- **File Management**:
  - **Export Metric Data**: Select any recorded `From` / `To` date range and download combined records as compact **JSON** (JSON Lines, canonical `°C`) or **CSV** (matching your hub's `°C`/`°F` unit header, including event annotations).
  - **Import Metric Data**: Upload external `.json` (compact JSON Lines / Columnar Delta v2) or `.csv` backups matching the current unified metric column headers (or raw metric keys) into Hubitat File Manager (merges by timestamp and automatically normalizes `Hub Temperature (°F)` CSV columns into canonical `°C`).
  - **Import Events Retroactively**: Scans Hubitat's Location Event log and local backup records to backfill past reboots, firmware updates, cloud backups/failures, local backups, mode changes, and Zigbee radio on/off events into existing daily metric files with live progress status (`✓ Backfilled X events (Y days)`). *(Note: Wi-Fi, Ethernet, Z-Wave, and Matter on/off events are recorded live going forward, as Hubitat does not retain historical timestamps for them.)*
  - **Hubitat File Manager**: Quick shortcut to `/hub/fileManager`.
  - **Reset Storage (`Clear All Data`)**: Confirmation-protected wipe of all `rc_hub_metrics_*` files and caches.

---

### Child App — Graph Settings (`Hub Metric Graphing Graph`)

Each child Graph includes a top-bar **`←` Back to Hub Metric Graphing** button, inline **`?` help popups**, and three collapsible sections: **Graph Settings** (with nested **General Settings**, **Visible Graphs and Display Order**, and **Event Annotations** sub-accordions), **Preview**, and **Fullscreen and SVG Image URLs**.

#### 1. General Settings
| Setting | Options / Format | Default | Description |
| :--- | :--- | :--- | :--- |
| **Graph Name** | Free text (up to 100 chars) | Auto-named | Updates the child app's label in Hubitat's **Apps** list and Graph headers. |
| **Date Range** | `Latest Day`, `Latest Week`, `Latest Month`, `Latest Year`, `Specific Date Range...` | `Latest Month` | Time window of daily `.json` / `.json.gz` files to load and plot. |
| **View Granularity** | `Raw (1m)`, `5-Minute Average`, `15-Minute Average`, `1-Hour Average` | `1-Hour Average` | Downsamples data over 5, 15, or 60-minute buckets to smooth noise and accelerate multi-month views. |
| **Graph Smoothing** | `Off (Raw Data)`, `Light`, `Medium`, `High` | `Off (Raw Data)` | Applies a non-destructive median despike + 2-pass moving-average trend filter to the plotted curve without altering stored raw values or Min/Max/Avg stats. |
| **Y-Axis Scaling** | `Full Range`, `Adjusted Range (±10%)` | `Adjusted Range (±10%)` | `Full Range` anchors the Y-axis at `0` (`0.0–4.0` for CPU); `Adjusted Range` zooms `±10%` around visible min/max values with metric-aware step multiples (`0.1` CPU up to `4.0`, `1 ms` ping, `1%` packet loss). |
| **Graph Titles** | `Show Titles`, `Hide Titles` | `Show Titles` | Toggles the header title above each metric card. |
| **Min / Max / Avg Stats** | `Show Stats`, `Hide Stats` | `Show Stats` | Toggles the **Max**, **Min**, and **Avg** summary badges beneath each chart. |
| **Crosshair / Synchronized Scrubbing** | `Enabled`, `Disabled` | `Enabled` | Draws a synchronized vertical time crosshair and simultaneous tooltips across all visible charts when hovering any graph. |
| **Theme** | `Auto (System Default)`, `Light`, `Dark` | `Auto` | Controls background, grid, text, and tooltip styling (automatically tracks OS/browser dark mode when set to `Auto`). |
| **Graph Zoom & Pan** | `Disabled`, `Enabled` | `Disabled` | Loads Hammer.js + `chartjs-plugin-zoom` to support mouse-wheel / pinch zooming and click-drag panning along the time axis (with a per-chart **Reset Zoom** button). |
| **Columns** | `1` to `10` | `1` | Multi-column responsive grid layout when displaying multiple metrics side by side. |
| **Graph Height** | CSS length (`px`, `%`, `vh`, `rem`, `em`) | `320px` | Per-graph canvas height used in Fullscreen and SVG renders. |

#### 2. Visible Graphs, Display Order & Interactive Features
- **Direct Preview & List Drag-and-Drop**: Drag rows in the settings list—or drag the `⠿` handle in the upper-left corner of any rendered chart card directly inside **Preview**—to reorder graphs.
- **Visibility, Custom Titles, Colors & Reset**: Toggle individual metrics per Graph, customize display titles and `#RRGGBB` colors, or click **Reset to Default**.
- **Instant Auto-Save, Live Auto-Refresh & Regional Formatting**: Changes save automatically in the background; open Preview, Fullscreen, and SVG views poll new 1-minute readings live (pausing when the tab is hidden), format temperatures (`°C`/`°F`), timestamps (`12h`/`24h`, `DD/MM` vs. `MM/DD`), and thousand/decimal separators to match your hub and browser locale, downsample ranges >1,000 points with peak-preserving **LTTB**, and support **Up / Down** arrow key steps on `Graph Height`.

#### 3. Categorized Event Annotations
- **Alphabetical Event Groups**: Event markers are grouped into **Backups**, **Hub Modes**, **Network**, **Radios**, and **System**, with paired switches, custom labels, custom `#RRGGBB` marker colors, and a one-click **Reset to Default** button.

#### 4. Dashboard Embedding: Shortlinks vs. URL Parameters
Every Graph provides ready-to-copy **Fullscreen** (interactive Chart.js) and **SVG** (`2x` HiDPI responsive `<svg>`) URLs in two modes:

1. **Compact Shortlink URLs (`?id=<childId>&access_token=<token>`) — *Recommended***
   - `/apps/api/<childId>/svg?id=<childId>&access_token=<token>`
   - `/apps/api/<childId>/fullscreen?id=<childId>&access_token=<token>`
   - Dynamically loads the Graph's saved settings. Updating settings inside the Graph updates all linked dashboards automatically without changing the URL.
2. **Parameterized URLs (`/svg?metrics=...` or `/fullscreen?metrics=...` without `id=`)**
   - Overrides settings directly in the query string so one Graph can power multiple differently styled dashboard tiles:

| URL Parameter | Accepted Values | Default | Description |
| :--- | :--- | :--- | :--- |
| `access_token` | OAuth token *(required)* | — | Child Graph OAuth token. |
| `id` | Child App ID *(optional)* | — | Uses saved Graph settings (Shortlink mode). Omit `id` to apply query overrides below. |
| `metrics` | Comma-separated keys | — *(required when `id` is omitted)* | Metric keys in display order (e.g., `freeOs,cpuAvg,freeJava,dbSize`). |
| `preset` | `day`, `week`, `month`, `year`, `custom` | `month` | Time window preset to load. |
| `fromDate` / `toDate` | `YYYY-MM-DD` | — | Start and end dates when `preset=custom`. |
| `granularity` | `1`, `5`, `15`, `60` | `60` | Aggregation interval in minutes (`1` = Raw 1m, `60` = 1-Hour Average). |
| `smoothing` | `off`, `light`, `medium`, `high` | `off` | Non-destructive curve smoothing (`off` plots raw/granular values; stats remain exact). |
| `yScale` | `adjusted`, `full` | `adjusted` | `adjusted` zooms `±10%` around min/max; `full` anchors at `0`. |
| `showTitles` / `showStats` | `true`, `false` | `true` | Show or hide chart titles and Min/Avg/Max summary badges. |
| `theme` | `auto`, `light`, `dark` | `auto` | Color theme (`auto` follows browser/OS dark mode). |
| `cols` | `1` to `10` | `1` | Number of side-by-side graph columns per row. |
| `height` | URL-encoded CSS height | `320px` | Per-graph height (e.g., `320px`, `50%25`, `45vh`). |
| `zoom` / `syncScrub` | `true`, `false` | `false` / `true` | Mouse-wheel/pinch zoom & pan, and synchronized crosshairs/tooltips (Fullscreen). |
| `colors` / `labels` | URL-encoded JSON object | `{}` | Per-metric `#RRGGBB` colors and custom titles. |
| `annotation` | `true`, `false` | `true` | Master toggle for system/radio/mode event markers. |
| `annVis` / `annColors` / `annLabels` | URL-encoded JSON object | `{}` | Per-event visibility booleans, `#RRGGBB` colors, and custom marker labels. |

---

## Repository Policy

This repository serves as an automated release mirror for **Hubitat Package Manager (HPM)** and is maintained directly from the author's local workspace. External Pull Requests and GitHub Issues are disabled.

## License

Released under the [MIT License](LICENSE).
