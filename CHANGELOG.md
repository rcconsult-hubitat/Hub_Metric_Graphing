# Changelog — Hub Metric Graphing

All notable user-facing changes to **Hub Metric Graphing** (`rcHubMetricGraph`) are documented in this file.

## [1.4.1] - 2026-12-17

- **Faster Multi-Week/Month Child Graph Rendering**: Added direct `O(N)` primitive-array columnar downsampling (`5m`/`15m`/`60m`, preserving event annotations) and parallel `/api/filesBatch` prefetching for snappier Child Graph loads.
- **Live Accordion Summary Badges, UI2 Back Navigation & Page Guides**: Added live `.rc-meta-pill` summary badges across all Parent Configuration and Child Graph accordions, unified UI2 primary-blue back arrows, and added multi-page `docs/` user guides with screenshots.

## [1.4.0] - 2026-12-15

- **Configurable Graph Smoothing**: Added non-destructive **Graph Smoothing** (`Off`, `Light`, `Medium`, `High`) in **Graph Settings** and via the `&smoothing=` Fullscreen/SVG dashboard URL parameter to clean up transient spikes while preserving genuine step changes.
- **Unified Metric Titles & CSV Headers**: Standardized all 12 metric display titles alphabetically (`5 min. CPU Average (%)`, `Database Size (MB)`, `Direct Java (MB)`, `Free Java (MB)`, `Free OS (MB)`, `Gateway Packet Loss (%)`, `Gateway Ping Jitter (ms)`, `Gateway Ping Latency (ms)`, `Hub Temperature (°C/°F)`, `Hub Uptime (Seconds)`, `Local Storage Utilization (MB)`, and `Total Java (MB)`) across settings, Graph editors, and CSV export/import headers.
- **Hubitat UI2 Alignment, Dark-Theme Embeds & Nordic Sorting**: Standardized UI2 typography (`Roboto`), control heights, non-truncating metadata pills, Chart.js axis/annotation measurement fonts, pre-paint `auto` dark-theme boot on standalone **Fullscreen** and **SVG** embeds, explicit UTF-8 API error headers, and Nordic (`A–Z, æ, ø, å`) alphabetical sorting across modes, dropdowns, and tables.

## [1.3.0] - 2026-12-10

- **Faster Multi-Month Graph Loading & Instant Repeat Opens**: Multi-week and multi-month hub health charts now load and redraw dramatically faster with progressive chart rendering, local browser day caching, and live incremental updates without re-downloading full daily history.
- **Sortable Hubitat UI2 Live Values Table & Smoother Navigation**: Upgraded **Live Values** to a sortable Hubitat UI2 table (sorted alphabetically by default), sorted Graph card event-annotation summaries alphabetically, refined nested Graph Settings sub-accordions, and improved one-click and keyboard navigation between the main dashboard, settings, and child Graphs.
- **Reverse-Proxy, Hub Login Security & SPA Reliability**: Improved standalone **Fullscreen** and **SVG** dashboard embeds behind reverse proxies, hardened Hub Login Security loopback detection and `403` endpoint privilege separation, eliminated browser listener accumulation across Hubitat SPA transitions, retired legacy pre-v1.2 shims and legacy JSON array parsers, and protected CSV exports against spreadsheet formula injection.

## [1.2.2] - 2026-12-07

- **Cleaner Help Popovers & Dialogs**: Upgraded inline **(?)** tooltips, the **Overview & Quick Guide** popover, and confirmation modals to native Hubitat UI2 overlay and dialog styling with keyboard dismissal and improved light/dark contrast.
- **Unified Metric & Annotation Editor Styling**: Standardized compact custom-label inputs, reset buttons, dropdown sizing, and toggle-to-icon spacing across metric and event-annotation rows in light and dark themes.

## [1.2.1] - 2026-12-06

- **Hubitat Temperature (`°C` / `°F`) & `12h`/`24h` Clock Alignment**: Graph timelines, tooltips, `Live Values`, SVG exports, and CSV exports/imports now automatically honor your Hubitat **Celsius / Fahrenheit** temperature scale and **12-hour / 24-hour** clock setting while keeping stored history in canonical `°C`.
- **Consistent Regional Date & Number Formatting**: Timelines follow your browser's **DD/MM** or **MM/DD** date order, and all `Live Values`, weekly storage estimates (`KB`), and chart statistics consistently use your browser's thousand and decimal separators.
- **Clearer CPU, Ping & Packet-Loss Graph Scaling**: Renamed `5m CPU avg` to **`5 min. CPU Average (%)`** with fine `0.1` Y-axis steps capped at `4.0` (4 CPU cores), and refined **Gateway Ping** (`1 ms`) and **Packet Loss** (`1%`) Y-axis steps so subtle network and load changes stand out clearly.

## [1.2.0] - 2026-12-04

- **Dashboard Pause / Resume Toggle**: Added one-click collection and Graph pause/resume controls directly on the main dashboard.
- **Interactive Overview & Quick Guide**: Added a top-bar **Overview & Quick Guide** and inline **(?)** help popups across settings and Graph controls.
- **Faster Navigation & Modular Packaging**: Added one-click back navigation from child Graphs, nested Graph Settings sections, weekly storage usage estimates, and modular `#include` library bundle packaging for faster page loads and compilation.
- **Child Sub-App Rename**: Renamed child sub-app display title from *View* to *Graph* while preserving existing HPM UUIDs and OAuth tokens for seamless in-place upgrades.

## [1.0.0] - 2026-11-30

- **Initial Public HPM Release**: Long-term local graphing of 12 Hubitat hub health, CPU, JVM/OS memory, database size, internal temperature, and network ping/jitter/packet-loss metrics with Hubitat history backfill, non-destructive smoothing, interactive Fullscreen and `2x` HiDPI SVG dashboard views, shortlink and URL-parameter overrides, and Hubitat UI2 light/dark theme styling.
