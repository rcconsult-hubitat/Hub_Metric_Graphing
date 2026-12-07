# Changelog — Hub Metric Graphing

All notable user-facing changes to **Hub Metric Graphing** (`rcHubMetricGraph`) are documented in this file.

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
