[← Back to Overview](../README.md) · **Main Dashboard** · [Collection Settings](configuration.md) · [Child Graphs & Dashboard Embedding](child-graphs.md)

# Main Dashboard — Hub Metric Graphing

The **Hub Metric Graphing** main page gives you a real-time overview of your Hubitat hub's background metric collection, instant access to the ready-made **`All metrics`** Graph and any custom Graphs you create, a live sortable table of current hub diagnostics, and tools to backfill hub event markers, export/import history, or reset storage.

![Hub Metric Graphing Main Dashboard](images/main-page.png)

---

## 1. Top Action Bar

Three rounded action buttons in the upper-right corner provide one-click access to help, stored files, and collection settings:

- **Overview & Quick Guide (`?`)**: Opens an interactive walkthrough popover summarizing how to toggle metric collection, build custom Graphs, inspect live hub diagnostics, and backfill or export historical data (press `Esc` or click outside to dismiss).
- **Open Hubitat File Manager**: Opens Hubitat's **File Manager** (`/hub/fileManager`) in a new browser tab so you can inspect `rc_hub_metrics_YYYY-MM-DD.json` and `.json.gz` daily archives directly.
- **Metric Collection Settings (Gear Icon)**: Opens [Collection Settings](configuration.md) where you choose which of the 12 hub metrics to record, set your retention period, rotate OAuth tokens, or enable 30-minute debug logging.

> **Paused Collection Banner**: Whenever metric collection is paused, a clear status banner appears above the KPI cards reminding you that background polling is off while all stored history remains viewable.

---

## 2. Overview KPI Cards & Storage Status Bar

Three KPI cards and a live status bar summarize hub monitoring health and local flash consumption:

1. **Metrics Tracked / Collection Paused**
   - Displays how many of the 12 hub health and network metrics are actively enabled for 1-minute sampling.
   - **One-Click Pause / Resume (Gauge Icon)**: Click the circular **gauge icon** on the left side of the card to pause or resume background 1-minute polling and event capture immediately—without opening settings or touching stored archives. Green indicates active collection; red indicates paused collection.
   - **Configure Button**: Opens [Collection Settings](configuration.md) directly from the card.
2. **Graphs**
   - Shows the number of saved **Hub Metric Graphing Graph** child apps configured for previews, interactive fullscreen views, and dashboard SVG tiles.
3. **Days Recorded**
   - Shows how many calendar days of hub telemetry are available and the exact count of `rc_hub_metrics_*` daily files stored in Hubitat File Manager.

Directly beneath the KPI cards, the **Status Summary Row** displays:
- Active metric count
- **Last read** timestamp (formatted automatically in your Hubitat `12h` or `24h` clock setting)
- Fixed **1 Minute** poll interval and retention policy (`Retention X days; daily auto-compression enabled`)
- **Average weekly storage consumption (`KB`)** (~10 KB/day compressed, formatted with your browser locale's thousand and decimal separators).

---

## 3. Graph Management

When you first open **Hub Metric Graphing**, it automatically creates a ready-to-use **`All metrics`** Graph so you can view charts immediately without manual setup. You can also build unlimited custom **Graphs**—for example, *Memory & Database*, *CPU & Thermal*, or *Gateway Network Quality*.

- **Existing Graphs**:
  - Lists every saved Graph alphabetically with summary pills displaying its configured time preset, granularity, visible metric count/list, and enabled **Event Annotations** summary (sorted alphabetically).
  - **Open Graph**: Click any Graph card to launch its [Child Graph Editor](child-graphs.md) to customize time ranges, smoothing, event markers, multi-column layouts, or copy Fullscreen and SVG dashboard URLs.
  - **Delete**: Deletes a child Graph after confirmation while preserving all daily metric archives in File Manager.
- **Create New Graph**:
  - Enter an optional title in **Enter Graph name...** (or leave blank to auto-name as `Graph #2`, `Graph #3`, etc.).
  - Click **Save** to add the Graph to the list while staying on the main dashboard, or click **Save and Open Graph** to create it and jump directly into its editor.

---

## 4. Live Values

Expand the **Live Values** accordion to inspect instantaneous diagnostic readings polled directly from your hub (while expanded, values refresh automatically and pause polling whenever the browser tab is hidden):

- **A–Z Sortable Hubitat UI2 Table**: Click column headers (**Metric** or **Live Value**) to sort ascending or descending. By default, metrics are sorted alphabetically (`A–Z`, with Nordic/international locale support).
- **Hubitat Scale, Clock & Locale Formatting**:
  - **Hub Temperature** automatically displays in **`°C` or `°F`** according to your Hubitat Location temperature scale (while always storing canonical `°C` on disk).
  - Numeric readings (`MB`, `%`, `ms`, `Seconds`) format thousand and decimal separators using your browser locale, and the **Last Read** header badge follows your Hubitat `12-hour` or `24-hour` time format.

---

## 5. File Management

Expand the **File Management** accordion to export, import, backfill hub event markers, or reset stored telemetry:

- **Export Metric Data (`JSON` / `CSV`)**
  - Select any recorded **From** and **To** date range and click **Export to JSON** (compact JSON Lines with canonical `°C` temperature values and event annotations) or **Export to CSV** (UTF-8 with BOM, spreadsheet formula-injection protection, unified metric column headers matching your hub's `°C`/`°F` temperature scale, and an event annotation column).
  - Buffered in-RAM samples from the current 5-minute window are flushed before export so downloads are always up to the latest minute.
- **Import Metric Data (`JSON` / `CSV` with `°F → °C` Normalization)**
  - Click **Import from JSON** or **Import from CSV** to upload external backups (supports compact JSON Lines, Columnar Delta v2 JSON, unified CSV headers, and raw metric keys).
  - **Automatic Temperature Normalization**: When importing a CSV containing a **`Hub Temperature (°F)`** column, values are automatically converted into canonical **`°C`** before writing so history stays consistent even if you later switch hub temperature scales.
  - Imported entries merge by timestamp (overwriting duplicate timestamps with imported records) and automatically invalidate browser caches across open Graphs.
- **Import Events Retroactively**
  - Click **Import events retroactively** to scan Hubitat's Location Event history and local backup records and backfill missing event annotations into your existing daily metric files with live progress feedback (`✓ Backfilled X events (Y days)`).
  - **Retroactively imported events**: Hub reboots (`reboot`), firmware updates (`update`), cloud backups & failures (`backup`, `backup_fail`), local backups (`local_backup`), Location Mode transitions (`mode = ...`), and Zigbee radio on/off events (`zigbee_on`, `zigbee_off`).
  - **Recorded live going forward only**: Wi-Fi on/off, Ethernet on/off, Z-Wave on/off, and Matter on/off (Hubitat does not store historical timestamps for these transitions).
- **Hubitat File Manager**
  - Click **View File Manager** to inspect or download raw `rc_hub_metrics_YYYY-MM-DD.json` and `.json.gz` files in `/hub/fileManager`.
- **Reset Storage (`Clear All Data`)**
  - Permanently deletes all `rc_hub_metrics_*` files from File Manager and clears active memory caches after a confirmation prompt, while preserving your metric settings and saved Graphs.

---

[← Back to Overview](../README.md) · **Main Dashboard** · [Collection Settings →](configuration.md) · [Child Graphs & Dashboard Embedding →](child-graphs.md)
