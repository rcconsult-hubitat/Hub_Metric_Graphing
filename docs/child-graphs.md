[← Back to Overview](../README.md) · [Main Dashboard](main-page.md) · [Collection Settings](configuration.md) · **Child Graphs & Dashboard Embedding**

# Child Graphs & Dashboard Embedding — Hub Metric Graphing

Every **Hub Metric Graphing Graph** (including the default **`All metrics`** Graph created on install and any custom Graphs you add) is a standalone child app with its own metric selection, display order, event annotation filters, interactive Chart.js editor, **Fullscreen** page, and `2x` HiDPI **SVG** image endpoint. All edits inside a Graph auto-save immediately in the background.

![Hub Metric Graphing Child Graph Editor](images/child-graph-editor.png)

---

## Navigation & 6 Live-Pill Accordions

- **UI2 Blue Back Arrow (`← Back to Hub Metric Graphing`)**: Located in the Hubitat app header next to the Graph title, returning you to the [Main Dashboard](main-page.md) in a single click.
- **6 Collapsible Accordions with Live `.rc-meta-pill` Badges**: All three top-level sections (**Graph Settings**, **Preview**, and **Fullscreen and SVG Image URLs**) plus all three nested sub-accordions inside **Graph Settings** (**General Settings**, **Visible Graphs and Display Order**, and **Event Annotations**) show real-time summary pills:
  - **Graph Settings**: e.g., `Latest Month · 1h Avg · 12 / 12 metrics · 18 annotations`
  - **General Settings**: e.g., `Latest Month · 1h Avg · Smooth: Off · Y-Axis: Adjusted · 2 Columns`
  - **Visible Graphs and Display Order**: e.g., `12 / 12 visible`
  - **Event Annotations**: e.g., `18 / 18 enabled` *(or `Off`)*
  - **Preview**: e.g., `12 graphs · 2026-11-18 – 2026-12-17`
  - **Fullscreen and SVG Image URLs**: e.g., `4 URLs Ready · App #389`

---

## 1. Graph Settings

### A. General Settings (12 Controls)

Every control includes an inline **`?` help icon** and updates both the live **Preview** and any Shortlink-embedded dashboards immediately:

| Setting | Options / Format | Default | Description |
| :--- | :--- | :--- | :--- |
| **Graph Name** | Free text (up to 100 chars) | `All metrics` or `Graph #N` | Sets the child app's display label in Hubitat's **Apps** list, on the Main Dashboard, and in Graph headers. |
| **Date Range** | `Latest Day`, `Latest Week`, `Latest Month`, `Latest Year`, `Specific Date Range...` | `Latest Month` | Selects the window of daily `.json` / `.json.gz` metric files to plot. Choosing `Specific Date Range...` reveals inline **From** and **To** date selectors. |
| **View Granularity** | `Raw (1m)`, `5-Minute Average`, `15-Minute Average`, `1-Hour Average` | `1-Hour Average` | Downsamples 1-minute readings into 5, 15, or 60-minute averages to clarify long-term trends and speed up multi-month views. |
| **Graph Smoothing** | `Off (Raw Data)`, `Light`, `Medium`, `High` | `Off (Raw Data)` | Non-destructive median despike + weighted moving-average curve filter (`Light` ~7m despike, `Medium` ~15m jitter filter, `High` ~30–45m trend curve). Stored raw readings and Min/Max/Avg badges remain exact. |
| **Y-Axis Scaling** | `Adjusted Range (±10%)`, `Full Range` | `Adjusted Range (±10%)` | `Adjusted Range` frames `±10%` around visible min/max values using metric-aware step multiples (`0.1` CPU up to `4.0`, `1 ms` ping, `1%` packet loss); `Full Range` anchors Y-axes at `0` (`0.0–4.0` for CPU). |
| **Graph Titles** | `Show Titles`, `Hide Titles` | `Show Titles` | Shows or hides the metric title header above each chart card. |
| **Min / Max / Avg Stats** | `Show Stats`, `Hide Stats` | `Show Stats` | Shows or hides the **Max**, **Min**, and **Avg** summary badges on each chart card. |
| **Crosshair / Synchronized Scrubbing** | `Enabled (Sync All Tooltips & Crosshairs)`, `Disabled` | `Enabled` | Hovering over any chart draws a synchronized vertical time crosshair and simultaneous tooltips across **all visible charts**—ideal for correlating a memory dip with CPU, DB size, or ping changes at the exact same timestamp. |
| **Theme** | `Auto (Follow Hubitat / System)`, `Dark`, `Light` | `Auto` | Follows your Hubitat UI2 / OS light or dark mode automatically (including pre-paint dark-theme boot on standalone embeds), or forces `Light` or `Dark`. |
| **Graph Zoom & Pan** | `Disabled`, `Enabled` | `Disabled` | Enables mouse-wheel / pinch zooming and click-drag panning along the time axis (with a per-chart **Reset Zoom** button when zoomed). |
| **Columns** | `1 Column (Stacked)` to `10 Columns` | `1 Column (Stacked)` | Displays visible metric charts in a responsive multi-column grid (`1` to `10` columns per row). |
| **Graph Height** | CSS length (`px`, `%`, `vh`, `rem`, `em`) | `320px` | Sets per-chart height (minimum `100px`). Tap or hold the **Up / Down** arrow keys to adjust smoothly in 1-unit steps. |

---

### B. Visible Graphs and Display Order

Control which collected hub metrics appear in this Graph, customize titles and colors, and set their exact layout order:

- **Visibility, Custom Labels & Colors (`#RRGGBB`)**:
  - Toggle any metric switch on or off for this Graph without stopping background collection.
  - Edit the text field on any row to give a metric a custom display label, or click its color swatch to pick a custom `#RRGGBB` line/fill color.
  - Click **Reset to Default** to restore default metric visibility, alphabetical titles, colors, and ordering.
- **Two Ways to Drag-and-Drop (`⠿`)**:
  1. Drag the **`⠿` grip handle** on any metric row in **Visible Graphs and Display Order**.
  2. Or drag the **`⠿` grip handle** in the upper-left corner of any rendered chart card **directly inside Preview** to reorder multi-column dashboards visually.

---

### C. Event Annotations (5 Alphabetical Categories)

Vertical event markers are overlaid directly onto your metric timelines so you can immediately see whether a memory drop, CPU spike, or ping change coincided with a hub event. Inside **Event Annotations**, markers are organized into **5 alphabetical groups** with individual toggle switches, custom label inputs, `#RRGGBB` color pickers, and a **Reset to Default** button:

| Category (A–Z) | Event Markers & Keys | Default Labels |
| :--- | :--- | :--- |
| **Backups** | `backup`, `backup_fail`, `local_backup` | `cloud backup`, `cloud backup failed`, `local backup` |
| **Hub Modes** | Dynamic `mode_<modeName>` keys (sorted `A–Z, æ, ø, å`) | `mode = Day`, `mode = Evening`, `mode = Night`, `mode = Away`, etc. |
| **Network** | `eth_on`, `eth_off`, `wifi_on`, `wifi_off` | `ethernet = on`, `ethernet = off`, `wifi = on`, `wifi = off` |
| **Radios** | `matter_on`, `matter_off`, `zigbee_on`, `zigbee_off`, `zwave_on`, `zwave_off` | `matter = on/off`, `zigbee = on/off`, `zwave = on/off` |
| **System** | `update`, `reboot` | `firmware update` *(includes firmware version when recorded)*, `reboot` |

---

## 2. Preview & Standalone Fullscreen View

The **Preview** accordion (expanded by default) renders live interactive charts matching your standalone **Fullscreen** and **SVG** outputs:

![Hub Metric Graphing Standalone Fullscreen View](images/child-graph-fullscreen.png)

- **Synchronized Crosshairs & Event Tooltips**: Scrubbing across any chart aligns vertical crosshairs across every visible metric and highlights any system, backup, network, radio, or mode annotations recorded in that time bucket.
- **Live Incremental Updates & Regional Formatting**: Open Preview and Fullscreen pages poll new 1-minute samples automatically (pausing while the tab is hidden), honor your Hubitat **`°C` / `°F`** temperature scale and **`12h` / `24h`** clock, format dates (`DD/MM` vs. `MM/DD`) and thousand/decimal separators to your browser locale, and preserve peaks on >1,000-point ranges via **LTTB** downsampling.

---

## 3. Fullscreen and SVG Image URLs (Dashboard Embedding)

Expand **Fullscreen and SVG Image URLs** to copy ready-to-use links via one-click **Copy** buttons. Every Graph exposes both a `2x` HiDPI vector **SVG** endpoint (ideal for Hubitat Dashboard Image tiles, SharpTools, HD+, and wall tablets) and an interactive **Fullscreen** HTML/Chart.js endpoint in two modes:

### Mode 1: Compact Shortlink URLs (`?id=<childId>`) — *Recommended*

```text
http://hubitat.local/apps/api/<childId>/svg?id=<childId>&access_token=<YOUR_TOKEN>
http://hubitat.local/apps/api/<childId>/fullscreen?id=<childId>&access_token=<YOUR_TOKEN>
```

- Dynamically loads all saved metric, layout, smoothing, theme, and annotation settings from child Graph `<childId>`.
- Any edits made inside the Graph editor automatically update every dashboard tile using the Shortlink without changing the URL.

### Mode 2: Parameterized Override URLs (Omit `id=`)

```text
http://hubitat.local/apps/api/<childId>/svg?metrics=freeOs,cpuAvg,freeJava,dbSize&preset=week&granularity=15&smoothing=light&cols=2&theme=dark&access_token=<YOUR_TOKEN>
http://hubitat.local/apps/api/<childId>/fullscreen?metrics=freeOs,cpuAvg,gatewayPing,temp&preset=month&granularity=60&annotation=true&zoom=true&syncScrub=true&access_token=<YOUR_TOKEN>
```

- Omitting `id` applies query-string parameters directly, letting a single child Graph power multiple differently configured dashboard embeds.

### Complete URL Parameter Reference

| URL Parameter | Accepted Values | Default | Applies To | Description |
| :--- | :--- | :--- | :--- | :--- |
| `access_token` | Child Graph OAuth token *(required)* | — | Fullscreen & SVG | Authenticates read-only dashboard access to this child Graph (never grants write/editor permissions). |
| `id` | Child App ID *(optional)* | — | Fullscreen & SVG | Enables **Shortlink mode**, loading all saved settings from the Graph. Omit `id` to apply the query overrides below. |
| `metrics` | Comma-separated metric keys | — *(required when `id` omitted)* | Fullscreen & SVG | Ordered metric keys to display: `cpuAvg`, `dbSize`, `directJava`, `freeJava`, `freeOs`, `packetLoss`, `pingJitter`, `gatewayPing`, `temp`, `uptime`, `storageSize`, `totalJava`. |
| `preset` | `day`, `week`, `month`, `year`, `custom` | `month` | Fullscreen & SVG | Time range window to load. |
| `fromDate` | `YYYY-MM-DD` | — | Fullscreen & SVG | Start date (inclusive) when `preset=custom`. |
| `toDate` | `YYYY-MM-DD` | — | Fullscreen & SVG | End date (inclusive) when `preset=custom`. |
| `granularity` | `1`, `5`, `15`, `60` | `60` | Fullscreen & SVG | Aggregation bucket in minutes (`1` = Raw 1m, `5` = 5m Avg, `15` = 15m Avg, `60` = 1h Avg). |
| `smoothing` | `off`, `light`, `medium`, `high` | `off` | Fullscreen & SVG | Non-destructive curve smoothing (`off` plots exact/granular values; Min/Max/Avg stats remain untouched). |
| `yScale` | `adjusted`, `full` | `adjusted` | Fullscreen & SVG | `adjusted` zooms `±10%` around visible min/max; `full` anchors Y-axes at `0` (`0.0–4.0` for CPU). |
| `showTitles` | `true`, `false` | `true` | Fullscreen & SVG | Shows or hides the metric title header on each chart card. |
| `showStats` | `true`, `false` | `true` | Fullscreen & SVG | Shows or hides **Max**, **Min**, and **Avg** summary badges. |
| `theme` | `auto`, `light`, `dark` | `auto` | Fullscreen & SVG | Color theme (`auto` tracks browser/OS `prefers-color-scheme`). |
| `cols` | `1` to `10` | `1` | Fullscreen & SVG | Number of side-by-side graph columns per row. |
| `height` | URL-encoded CSS length | `320px` | Fullscreen & SVG | Per-chart height (e.g., `320px`, `50%25`, `45vh`, `20rem`). |
| `zoom` | `true`, `false` | `false` | Fullscreen only | Enables mouse-wheel / pinch zooming and click-drag panning along the time axis. |
| `syncScrub` | `true`, `false` | `true` | Fullscreen only | Enables synchronized vertical time crosshairs and simultaneous tooltips across all visible charts. |
| `colors` | URL-encoded JSON object | `{}` | Fullscreen & SVG | Per-metric `#RRGGBB` hex colors (e.g., `%7B%22freeOs%22%3A%22%233b82f6%22%7D`). |
| `labels` | URL-encoded JSON object | `{}` | Fullscreen & SVG | Per-metric custom display titles (e.g., `%7B%22freeOs%22%3A%22Free%20RAM%22%7D`). |
| `annotation` | `true`, `false` | `true` | Fullscreen & SVG | Master switch to show or hide all vertical event annotation markers. |
| `annVis` | URL-encoded JSON object | `{}` | Fullscreen & SVG | Per-event visibility booleans (e.g., `%7B%22backup%22%3Afalse%2C%22reboot%22%3Atrue%7D`). |
| `annColors` | URL-encoded JSON object | `{}` | Fullscreen & SVG | Per-event `#RRGGBB` marker colors (e.g., `%7B%22reboot%22%3A%22%23dc3545%22%7D`). |
| `annLabels` | URL-encoded JSON object | `{}` | Fullscreen & SVG | Per-event custom marker labels (e.g., `%7B%22update%22%3A%22Hub%20Update%22%7D`). |

> **Reverse-Proxy & HTTPS Ready**: Standalone Fullscreen and SVG endpoints use origin- and subpath-relative URLs so they work cleanly over `http://hubitat.local`, Hubitat HTTPS / Hub Login Security, and reverse proxies while keeping `editor_key` write credentials isolated to the in-hub UI.

---

[← Back to Overview](../README.md) · [← Main Dashboard](main-page.md) · [← Collection Settings](configuration.md) · **Child Graphs & Dashboard Embedding**
