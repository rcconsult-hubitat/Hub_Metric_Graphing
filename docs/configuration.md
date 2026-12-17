[← Back to Overview](../README.md) · [Main Dashboard](main-page.md) · **Collection Settings** · [Child Graphs & Dashboard Embedding](child-graphs.md)

# Collection Settings — Hub Metric Graphing

Open **Collection Settings** by clicking **Configure** on the first KPI card or the **gear icon** in the top action bar of the [Main Dashboard](main-page.md). From here you control background 1-minute sampling, archive retention, which of the 12 hub health metrics are recorded, child Graph accordion behavior, OAuth token security, and diagnostic logging.

![Hub Metric Graphing Collection Settings](images/configuration.png)

---

## Navigation & Live Summary Pills

- **UI2 Blue Back Arrow (`← Back to Hub Metric Graphing`)**: Located in the Hubitat app header next to the page title, returning you to the [Main Dashboard](main-page.md) in a single click. Click **Done** at the bottom of the page whenever you want to save configuration edits.
- **5 Collapsible Accordions with Live `.rc-meta-pill` Badges**: Every configuration card displays a live summary pill on the right side of its header that updates immediately as you toggle switches, change retention days, or enable/disable metrics—letting you verify all settings at a glance even when sections are collapsed.

---

## 1. Collection and Retention

**Live Summary Badge Example:** `Enabled · 1 Minute · Retention: 1 year (365 days)`

| Setting | Default | What It Does |
| :--- | :--- | :--- |
| **Enable Data Collection** | `Enabled` | Master switch for background 1-minute diagnostic sampling and system/radio/mode event capture. Disabling pauses new logging while keeping all stored files and Graphs accessible. |
| **Poll Interval** | `1 Minute` *(fixed)* | Fixed at 1-minute resolution (~10 KB/day compressed) for consistent time-series alignment across all Graphs and event markers. Samples buffer in RAM and flush to flash storage every 5 minutes. |
| **Data Retention (Days)** | `365` | Number of days (`1` to `3,650` days / up to **10 years**) to keep daily `.json.gz` metric archives in Hubitat File Manager before automatic nightly cleanup at `00:02`. Inline validation prevents out-of-range saves outside `1–3650`. |

---

## 2. Metrics to Collect (12-Metric UI2 Picker)

**Live Summary Badge Example:** `12 / 12 metrics selected`

The **Metrics to Collect** section provides a clean Hubitat UI2 tile grid listing all **12 supported hub health and network metrics** in alphabetical order, complete with a live `X / 12 metrics selected` banner and one-click **Select All** and **Clear** buttons. Click anywhere on a metric tile (or its toggle switch) to enable or disable recording for that metric:

| Metric Title (A–Z) | Metric Key (`metrics=`) | Default | Description |
| :--- | :--- | :--- | :--- |
| **5 min. CPU Average (%)** | `cpuAvg` | `Enabled` | 5-minute Linux OS processor load average reported by the hub (scaled with fine `0.1` chart steps up to `4.0` across the hub's 4 CPU cores). |
| **Database Size (MB)** | `dbSize` | `Enabled` | On-disk size of Hubitat's internal H2 database in megabytes. Helpful for spotting runaway event/state growth early. |
| **Direct Java (MB)** | `directJava` | `Enabled` | Off-heap / Direct `ByteBuffer` memory consumed by the JVM and Netty network I/O buffers. |
| **Free Java (MB)** | `freeJava` | `Enabled` | Currently unused memory inside the allocated JVM heap. |
| **Free OS (MB)** | `freeOs` | `Enabled` | Available Linux operating system memory on the hub—the primary indicator for spotting gradual memory decay before hub slowdowns. |
| **Gateway Packet Loss (%)** | `packetLoss` | `Enabled` | Percentage of lost ICMP echo packets to your LAN default gateway (plotted with `1%` minimum Y-axis step resolution). |
| **Gateway Ping Jitter (ms)** | `pingJitter` | `Enabled` | Standard deviation (`mdev` / `stddev`) of ICMP ping round-trip times to your LAN default gateway. |
| **Gateway Ping Latency (ms)** | `gatewayPing` | `Enabled` | Average ICMP round-trip latency in milliseconds from the hub to your LAN default gateway (plotted with `1 ms` step resolution). |
| **Hub Temperature (°C / °F)** | `temp` | `Enabled` | Internal SoC/board temperature of the Hubitat hub. Stored in canonical `°C` on disk and displayed automatically in `°C` or `°F` matching your Hubitat Location settings. |
| **Hub Uptime (Seconds)** | `uptime` | `Enabled` | Continuous elapsed seconds since the last hub boot (drops cleanly back toward `0` on reboots). |
| **Local Storage Utilization (MB)** | `storageSize` | `Enabled` | Total disk space consumed inside Hubitat local File Manager storage. |
| **Total Java (MB)** | `totalJava` | `Enabled` | Total JVM heap allocation in megabytes. |

> **Zero Loopback Overhead When Disabled**: If all three gateway ping metrics (`Gateway Packet Loss`, `Gateway Ping Jitter`, and `Gateway Ping Latency`) are turned off, the 1-minute collector skips the gateway ICMP ping probe altogether.

---

## 3. Graphs

**Live Summary Badge:** `Remember Accordions: On` *(or `Preview Only on Open`)*

- **Remember Expanded/Collapsed Accordions** *(Default: `Enabled`)*:
  - When **Enabled**, each child Graph remembers which settings accordions (`Graph Settings`, `General Settings`, `Visible Graphs and Display Order`, `Event Annotations`, `Preview`, `Fullscreen and SVG Image URLs`) you left open or closed in your browser.
  - When **Disabled**, opening any child Graph starts with **Preview** expanded and all configuration/URL accordions collapsed.

---

## 4. Security & OAuth Token

**Live Summary Badge:** `OAuth Active` *(or `OAuth Off`)*

- **Regenerate OAuth Token**:
  - Displays a confirmation dialog warning that active dashboard URLs will need to be updated.
  - Confirming immediately revokes existing tokens and generates fresh OAuth `access_token`s and internal `editor_key`s across **both the parent app and all child Graphs**.
  - After rotating tokens, copy the refreshed dashboard links from each child Graph's **Fullscreen and SVG Image URLs** section.

---

## 5. Logging

**Live Summary Badge:** `Info & Warnings` *(or `Info + Debug (30m)`)*

- **Enable Debug Logging** *(Default: `Disabled`)*:
  - Enables detailed diagnostic logging in Hubitat **Logs** (`[Hub Metric Graphing #<appId>]`) with automatic redaction of OAuth tokens and editor keys.
  - Automatically turns **off after 30 minutes** to keep hub logs clean.

---

[← Back to Overview](../README.md) · [← Main Dashboard](main-page.md) · **Collection Settings** · [Child Graphs & Dashboard Embedding →](child-graphs.md)
