# Hub Metric Graphing for Hubitat Elevation

**Hub Metric Graphing** (`rcHubMetricGraph`) is a self-contained, zero-external-server diagnostic telemetry and graphing suite for **Hubitat Elevation**. It continuously records 12 internal hub and network health metrics at 1-minute resolution, automatically annotates key system lifecycle events, stores up to 10 years of compressed history directly in Hubitat File Manager (~10 KB/day), and renders interactive multi-graph views as well as standalone SVG images for any dashboard.

---

## What User Needs It Solves

1. **Catching Hub Slowdowns & Memory Leaks Before Crashes**
   Hubitat shows instantaneous hub diagnostics (free OS memory, JVM heap, CPU load), but provides no built-in historical charts. Gradual Free OS memory decay, JVM heap pressure, H2 database growth, or thermal spikes often go unnoticed until automations lag or the hub becomes unresponsive.
2. **Correlating Performance Changes with Hub Events ("Why Did My Memory Drop?")**
   Raw numbers alone rarely explain *what* triggered a shift in CPU, memory, or latency. Hub Metric Graphing automatically embeds vertical event annotations onto your timelines whenever a hub reboot, firmware upgrade, cloud/local backup, network interface change, Zigbee/Z-Wave/Matter radio state change, or Location Mode transition occurs—and can even backfill past hub events retroactively.
3. **Zero External Servers & Zero Database Bloat**
   Traditional graphing setups require maintaining external hardware (Raspberry Pi / NAS running InfluxDB, Grafana, or Node-RED), while storing time-series samples inside Hubitat `state` or virtual device attributes bloats the internal H2 database and slows nightly backups. Hub Metric Graphing runs 100% locally on the hub and writes directly to **Hubitat File Manager** using RAM write-buffering and nightly **Columnar Delta v2 + GZIP** compression (~10 KB per full day of 1,440 samples).
4. **Drop-In Dashboard & Wall-Tablet Visualization**
   Through dedicated **Child Graph View Sub-Apps**, you can build unlimited custom views—each exposing both an interactive **Fullscreen Chart.js** web view (with synchronized crosshairs, tooltips, and zoom/pan) and a lightweight, zero-JavaScript **SVG Image URL** that embeds cleanly into Hubitat Dashboards, SharpTools, HD+, ActionTiles, or wall-mounted tablets with automatic Light/Dark theme support.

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

### 4. Parent / Child Sub-App Architecture & Endpoint Security
- **Parent App (`Hub Metric Graphing`)**: Features `installOnOpen` one-step setup, native Hubitat UI2 styling, background collection, retention, live telemetry inspection, data import/export, retroactive event import, and child view lifecycle.
- **Child App (`Hub Metric Graphing View`)**: Each saved view is an independent child app instance with its own isolated OAuth `access_token` and `editor_key`. Updating a child view's settings immediately updates its **Compact Fullscreen** and **Compact SVG** URLs without needing to edit dashboard tiles.
- **Hardened Endpoints & Log Hygiene**: All API, Fullscreen, and SVG endpoints enforce constant-time token validation (`MessageDigest.isEqual`), strict filename allowlist patterns, HTML/JSON sanitization, a 20 MB GZIP decompression ceiling, and automatic credential/token redaction in logs.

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
| **Security & OAuth Token** | **Regenerate OAuth Token** | *Action button* | Immediately revokes the parent app's current OAuth `access_token` and issues a new one. |
| **Logging** | **Enable Debug Logging** | `Disabled` | Enables verbose diagnostic trace messages in Hubitat **Logs** (tokens and keys are automatically redacted). |

### Parent App — Main Dashboard Panels
- **Overview KPI Cards**: Displays active tracked metric count, total configured Graph Sub-Apps, recorded days/files count, last read timestamp, and active retention policy.
- **Sub App Management**:
  - View, **Open**, or **Delete** existing **Hub Metric Graphing View** child sub-apps.
  - Create a new view by entering an optional label and clicking **Save** or **Save and Open new Sub App**.
- **Live Values**: Real-time table showing the latest sampled reading for every enabled metric.
- **File Management**:
  - **Export Metric Data**: Select any recorded `From` / `To` date range and download combined records as **JSON** or **CSV** (including event annotations).
  - **Import Metric Data**: Upload external `.json` or `.csv` backups into Hubitat File Manager (merges by timestamp, overwriting duplicate timestamps with imported values).
  - **Import Events Retroactively**: Scans Hubitat's Location Event log and local backup records to backfill past reboots, firmware updates, cloud backups/failures, local backups, mode changes, and Zigbee radio on/off events into existing daily metric files.
  - **Hubitat File Manager**: Quick shortcut to `/hub/fileManager`.
  - **Reset Storage (`Clear All Data`)**: Confirmation-protected wipe of all `rc_hub_metrics_*` files and caches.

---

### Child App — Graph View Settings (`Hub Metric Graphing View`)

Each child view includes three collapsible sections: **Graph Settings**, **Preview** (live interactive preview), and **Urls for fullscreen and SVG image**.

#### 1. General Settings
| Setting | Options / Format | Default | Description |
| :--- | :--- | :--- | :--- |
| **Sub-App Name** | Free text (up to 100 chars) | Auto-named | Updates the child app's label in Hubitat's **Apps** list and view headers. |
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

#### 2. Metrics Selection, Ordering, Custom Labels & Colors
- **Drag-and-Drop Ordering**: Drag any metric row by its handle to reorder how charts appear in the grid.
- **Visibility Toggle**: Enable or disable individual metrics per view without affecting what the parent app records.
- **Custom Title & Color Picker**: Override any metric's display title and hex line/fill color (`#RRGGBB`) specifically for that view.

#### 3. Event Annotations Customization
- **Master Toggle**: Enable or disable vertical event annotation lines for the view.
- **Per-Event Controls**: Individually toggle visibility, rename the badge label, or customize the hex color for Reboots, Firmware Updates, Cloud/Local Backups, Ethernet/Wi-Fi changes, Zigbee/Z-Wave/Matter radio events, and each Hubitat Location Mode.

#### 4. Dashboard & External Embed URLs
Every child view generates four ready-to-copy local hub URLs (protected by that child view's own OAuth token):
- **Compact SVG URL** *(Recommended for Dashboards)*: `/apps/api/<childId>/svg?id=<childId>&access_token=<token>` — Short static URL that dynamically reflects any future setting changes saved in the child app.
- **SVG URL (Full Parameters)**: Embeds all query parameters directly in the URL for stateless/override rendering.
- **Fullscreen Compact URL** *(Recommended for Kiosks / Iframes / Bookmarks)*: `/apps/api/<childId>/fullscreen?id=<childId>&access_token=<token>` — Interactive Chart.js page tied to the child app's saved configuration.
- **Fullscreen URL (Full Parameters)**: Full query-string interactive Chart.js URL.

---

## Repository Policy

This repository serves as an automated release mirror for **Hubitat Package Manager (HPM)** and is maintained directly from the author's local workspace. External Pull Requests and GitHub Issues are disabled.

## License

Released under the [MIT License](LICENSE).
