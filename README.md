# Hub Metric Graphing for Hubitat Elevation

**Hub Metric Graphing** (`rcHubMetricGraph`) lets you monitor your **Hubitat Elevation** hub's health, memory, CPU, database growth, network quality, and system events over time—directly on your hub with no external servers required. Build customizable interactive or crisp `2x` HiDPI SVG graphs and embed them into any dashboard using a simple shortlink or custom URL parameters.

---

## What User Needs It Solves

1. **Catching Hub Slowdowns & Memory Leaks Before Crashes**
   Hubitat shows instantaneous hub diagnostics (free OS memory, JVM heap, CPU load), but provides no built-in historical charts. Gradual Free OS memory decay, JVM heap pressure, H2 database growth, or thermal spikes often go unnoticed until automations lag or the hub becomes unresponsive.
2. **Correlating Performance Changes with Hub Events ("Why Did My Memory Drop?")**
   Raw numbers alone rarely explain *what* triggered a shift in CPU, memory, or latency. Hub Metric Graphing automatically embeds vertical event annotations onto your timelines whenever a hub reboot, firmware upgrade, cloud/local backup, network interface change, Zigbee/Z-Wave/Matter radio state change, or Location Mode transition occurs—and can even backfill past hub events retroactively.
3. **Zero External Servers & Zero Database Bloat**
   Traditional graphing setups require maintaining external hardware (Raspberry Pi / NAS running InfluxDB, Grafana, or Node-RED), while storing time-series samples inside Hubitat `state` or virtual device attributes bloats the internal H2 database and slows nightly backups. Hub Metric Graphing runs 100% locally on the hub and writes directly to **Hubitat File Manager** using RAM write-buffering and nightly **Columnar Delta v2 + GZIP** compression (~10 KB per full day of 1,440 samples).
4. **Drop-In Dashboard & Wall-Tablet Visualization**
   Through dedicated **Graph View** child sub-apps, you can build unlimited custom views—each providing both an interactive **Fullscreen Chart.js** page and a responsive `2x` HiDPI **SVG** view, configurable via a permanent **Shortlink** or dynamic **URL query parameters** for Hubitat Dashboards, SharpTools, HD+, ActionTiles, or wall tablets.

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

### 4. Parent / Child Sub-App Architecture, Speed & Endpoint Security
- **Parent App (`Hub Metric Graphing`)**: Features `installOnOpen` one-step setup, native Hubitat UI2 styling, background collection, retention, live telemetry inspection, data import/export, retroactive event import with live progress reporting, and Graph View management.
- **Child App (`Hub Metric Graphing View`)**: Each saved view is an independent child app with its own isolated OAuth `access_token` and `editor_key`, interactive Chart.js editor/fullscreen endpoint, and `2x` HiDPI SVG export endpoint.
- **Fast Multi-Month Loading & Multi-Tier Caching**: Combines a batched multi-day API (`/api/filesBatch`), a 45-day server RAM historical cache, immutable HTTP caching on versioned CSS/JS bundles and completed daily archives, and a **browser IndexedDB day cache** (automatically invalidated via `dataRevision` whenever data is imported, backfilled, or cleared) with progressive rendering and flash-free theme startup.
- **Hardened Endpoints & Log Hygiene**: Enforces constant-time token validation (`MessageDigest.isEqual`), strict filename allowlist patterns, HTML/JSON sanitization, a 20 MB GZIP decompression ceiling, and automatic credential/token redaction in logs (with 30-minute automatic debug shutoff).

---

## Installation

### Via Hubitat Package Manager (Recommended)
1. Open **Hubitat Package Manager (HPM)** on your hub.
2. Search for **Hub Metric Graphing** (via **Search by Keywords** or **Browse by Tags**), or select **Install** -> **From a URL** and paste:
   ```text
   https://raw.githubusercontent.com/rcconsult-hubitat/Hub_Metric_Graphing/main/packageManifest.json
   ```
3. Follow the prompts. HPM will install both **Hub Metric Graphing** and **Hub Metric Graphing View** and enable **OAuth** on both automatically.
4. Go to **Apps** -> **Add User App** -> **Hub Metric Graphing** (installs immediately on open).

### Manual Installation
1. In Hubitat **Developer Tools -> Apps Code**, click **New App**, import or paste `Hub_Metric_Graphing.groovy`, click **Save**, then click **OAuth** -> **Enable OAuth in App** -> **Update**.
2. Click **New App** again, import or paste `Hub_Metric_Graphing_View.groovy`, click **Save**, then click **OAuth** -> **Enable OAuth in App** -> **Update**.
3. Go to **Apps** -> **Add User App** -> **Hub Metric Graphing**.

---

## Configuration Reference

### Parent App — Metric Collection Settings (`Configure` / Gear Icon)

The **Metrics to Collect** section includes a searchable Hubitat UI2 metric picker with instant search filtering and one-click Select All / Clear All controls:

| Section | Setting | Default | Description |
| :--- | :--- | :--- | :--- |
| **Collection and Retention** | **Enable Data Collection** | `Enabled` | Master switch to start or pause background 1-minute metric polling and event capture while keeping historical data viewable. |
| | **Poll Interval** | `1 Minute` *(fixed)* | Fixed at 1-minute resolution (~10 KB/day compressed) for consistent time-series alignment. |
| | **Data Retention (Days)** | `365` | Number of days (`1` to `3650`) to retain daily `.json.gz` files in Hubitat File Manager before automatic nightly cleanup. |
| **Metrics to Collect** | **5m CPU avg** | `Enabled` | 5-minute OS load average of the hub processor. |
| *(Searchable UI2 Picker)* | **Database Size (MB / H2 Disk)** | `Enabled` | On-disk size of Hubitat's internal H2 database. |
| | **Direct Java (MB)** | `Enabled` | Off-heap / Direct ByteBuffer memory used by the JVM and Netty I/O. |
| | **Free Java (MB)** | `Enabled` | Unused memory inside the current JVM heap allocation. |
| | **Free OS (MB)** | `Enabled` | Available Linux operating system memory reported by the hub. |
| | **Gateway Packet Loss (%)** | `Enabled` | Percentage of lost ICMP packets to your LAN default gateway. |
| | **Gateway Ping Jitter (ms)** | `Enabled` | Standard deviation (`mdev`/`stddev`) of gateway ping round-trip times. |
| | **Gateway Ping Latency (ms)** | `Enabled` | Average ICMP round-trip latency from the hub to your LAN default gateway. |
| | **Hub Temperature (°C)** | `Enabled` | Internal SoC/board temperature of the Hubitat hub. |
| | **Hub Uptime (Seconds)** | `Enabled` | Continuous elapsed seconds since the last hub boot. |
| | **Local Storage Utilization (MB)** | `Enabled` | Total space consumed in Hubitat local File Manager storage. |
| | **Total Java (MB)** | `Enabled` | Allocated JVM heap size in megabytes. |
| **Graph Views** | **Remember Expanded/Collapsed Accordions** | `Enabled` | Remembers expanded/collapsed accordions when opening a Graph View (when disabled, all accordions start minimized except Preview). |
| **Security & OAuth Token** | **Regenerate OAuth Token** | *Action button* | Immediately revokes the parent app's current OAuth `access_token` and issues a new one. |
| **Logging** | **Enable Debug Logging** | `Disabled` | Enables verbose diagnostic trace messages in Hubitat **Logs** and automatically turns off after 30 minutes (tokens and keys are automatically redacted). |

### Parent App — Main Dashboard Panels
- **Overview KPI Cards**: Displays active tracked metric count, total configured Graph Views, recorded days/files count, last read timestamp, and active retention policy.
- **Graph View Management**:
  - View (including a summary of **Visible Graphs** per view), click to open, or **Delete** existing **Hub Metric Graphing View** child sub-apps.
  - Create a new view by entering an optional label and clicking **Save** or **Save and Open View**.
- **Live Values**: Real-time table showing the latest sampled reading for every enabled metric.
- **File Management**:
  - **Export Metric Data**: Select any recorded `From` / `To` date range and download combined records as **JSON** or **CSV** (including event annotations).
  - **Import Metric Data**: Upload external `.json` or `.csv` backups into Hubitat File Manager (merges by timestamp, overwriting duplicate timestamps with imported values).
  - **Import Events Retroactively**: Scans Hubitat's Location Event log and local backup records to backfill past reboots, firmware updates, cloud backups/failures, local backups, mode changes, and Zigbee radio on/off events into existing daily metric files with live progress status (`✓ Backfilled X events (Y days)`).
  - **Hubitat File Manager**: Quick shortcut to `/hub/fileManager`.
  - **Reset Storage (`Clear All Data`)**: Confirmation-protected wipe of all `rc_hub_metrics_*` files and caches.

---

### Child App — Graph View Settings (`Hub Metric Graphing View`)

Each child view includes three collapsible sections: **Graph Settings**, **Preview** (live interactive preview), and **Fullscreen and SVG Image URLs**.

#### 1. General Settings
| Setting | Options / Format | Default | Description |
| :--- | :--- | :--- | :--- |
| **Graph View Name** | Free text (up to 100 chars) | Auto-named | Updates the child app's label in Hubitat's **Apps** list and view headers. |
| **Date Range** | `Latest Day`, `Latest Week`, `Latest Month`, `Latest Year`, `Specific Date Range...` | `Latest Month` | Time window of daily `.json` / `.json.gz` files to load and plot. |
| **View Granularity** | `Raw (1m)`, `5-Minute Average`, `15-Minute Average`, `1-Hour Average` | `1-Hour Average` | Downsamples data over 5, 15, or 60-minute buckets to smooth noise and accelerate multi-month views. |
| **Y-Axis Scaling** | `Full Range`, `Adjusted Range (±10%)` | `Adjusted Range (±10%)` | `Full Range` anchors the Y-axis at `0`; `Adjusted Range` zooms tightly (`±10%` padding) around visible min/max values to highlight subtle trends. |
| **Graph Titles** | `Show Titles`, `Hide Titles` | `Show Titles` | Toggles the header title above each metric card. |
| **Min / Max / Avg Stats** | `Show Stats`, `Hide Stats` | `Show Stats` | Toggles the **Min**, **Avg**, **Max**, and **Latest** summary badges beneath each chart. |
| **Crosshair / Synchronized Scrubbing** | `Enabled`, `Disabled` | `Enabled` | Draws a synchronized vertical time crosshair and simultaneous tooltips across all visible charts when hovering any graph. |
| **Theme** | `Auto (System Default)`, `Light`, `Dark` | `Auto` | Controls background, grid, text, and tooltip styling (automatically tracks OS/browser dark mode when set to `Auto`). |
| **Graph Zoom & Pan** | `Disabled`, `Enabled` | `Disabled` | Loads Hammer.js + `chartjs-plugin-zoom` to support mouse-wheel / pinch zooming and click-drag panning along the time axis. |
| **Columns** | `1` to `10` | `1` | Multi-column responsive grid layout when displaying multiple metrics side by side. |
| **Graph Height** | CSS length (`px`, `%`, `vh`, `rem`, `em`) | `320px` | Per-graph canvas height used in Fullscreen and SVG renders. |

#### 2. Visible Graphs, Display Order & Interactive Features
- **Direct Preview & List Drag-and-Drop**: Drag rows in the settings list—or drag the `⠿` handle in the upper-left corner of any rendered chart card directly inside **Preview**—to reorder graphs.
- **Visibility, Custom Titles, Colors & Reset**: Toggle individual metrics per view, customize display titles and `#RRGGBB` colors, or click **Reset to Default**.
- **Instant Auto-Save, Live Auto-Refresh & Smart Rendering**: Changes save automatically in the background; open Preview, Fullscreen, and SVG views poll new 1-minute readings live (pausing when the tab is hidden); ranges >1,000 points use peak-preserving **LTTB downsampling**; and `Graph Height` supports **Up / Down** arrow key accelerating steps.

#### 3. Categorized Event Annotations
- **Alphabetical Event Groups**: Event markers are grouped into **Backups**, **Hub Modes**, **Network**, **Radios**, and **System**, with paired switches, custom labels, custom `#RRGGBB` marker colors, and a one-click **Reset to Default** button.

#### 4. Dashboard Embedding: Shortlinks vs. URL Parameters
Every Graph View provides ready-to-copy **Fullscreen** (interactive Chart.js) and **SVG** (`2x` HiDPI responsive `<svg>`) URLs in two modes:

1. **Compact Shortlink URLs (`?id=<childId>&access_token=<token>`) — *Recommended***
   - `/apps/api/<childId>/svg?id=<childId>&access_token=<token>`
   - `/apps/api/<childId>/fullscreen?id=<childId>&access_token=<token>`
   - Dynamically loads the Graph View's saved settings. Updating settings inside the Graph View updates all linked dashboards automatically without changing the URL.
2. **Parameterized URLs (`/svg?metrics=...` or `/fullscreen?metrics=...` without `id=`)**
   - Overrides settings directly in the query string so one Graph View can power multiple differently styled dashboard tiles:

| URL Parameter | Accepted Values | Default | Description |
| :--- | :--- | :--- | :--- |
| `access_token` | OAuth token *(required)* | — | Child Graph View OAuth token. |
| `id` | Child App ID *(optional)* | — | Uses saved Graph View settings (Shortlink mode). Omit `id` to apply query overrides below. |
| `metrics` | Comma-separated keys | Saved metrics | Metric keys in display order (e.g., `freeOs,cpuAvg,freeJava,dbSize`). |
| `preset` | `day`, `week`, `month`, `year`, `custom` | `month` | Time window preset to load. |
| `fromDate` / `toDate` | `YYYY-MM-DD` | — | Start and end dates when `preset=custom`. |
| `granularity` | `1`, `5`, `15`, `60` | `60` | Aggregation interval in minutes (`1` = Raw 1m, `60` = 1-Hour Average). |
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
