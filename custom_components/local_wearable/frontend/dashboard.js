/**
 * The "Local Wearable" choice in Home Assistant's Add dashboard dialog.
 *
 * Built from standard cards when opened, so there is nothing to set up, and each person sees
 * the ring they upload from.
 */

const DASHBOARD = "local-wearable";

const heading = (text, icon) => ({ type: "heading", heading: text, icon });

const tile = (entity, name, options = {}) => ({ type: "tile", entity, name, ...options });

/** Full width, because the time of the reading doesn't fit in half. */
const timedTile = (entity, name, color) =>
  tile(entity, name, {
    color,
    state_content: ["state", "measured_at"],
    grid_options: { columns: "full" },
  });

const graph = (statistic, options) => ({
  type: "statistics-graph",
  entities: [statistic],
  hide_legend: true,
  grid_options: { columns: "full" },
  ...options,
});

const heartRate = (statistic, period, days) =>
  graph(statistic, {
    period,
    days_to_show: days,
    chart_type: "line",
    stat_types: ["mean", "min", "max"],
  });

const steps = (statistic, period, days) =>
  graph(statistic, { period, days_to_show: days, chart_type: "bar", stat_types: ["change"] });

const section = (...cards) => ({ type: "grid", cards: cards.filter(Boolean) });

function todaySections({ entities, statistics }) {
  return [
    section(
      heading("Now", "mdi:ring"),
      timedTile(entities.heart_rate, "Heart rate", "red"),
      statistics.blood_oxygen && timedTile(entities.blood_oxygen, "Blood oxygen", "blue"),
      tile(entities.steps_today, "Steps today", { color: "green" }),
      tile(entities.battery, "Ring battery"),
      tile(entities.last_sync, "Last sync"),
    ),
    statistics.heart_rate &&
      section(
        heading("Heart rate, last 24 hours", "mdi:heart-pulse"),
        heartRate(statistics.heart_rate, "hour", 1),
      ),
    statistics.steps &&
      section(heading("Steps, last 24 hours", "mdi:walk"), steps(statistics.steps, "hour", 1)),
  ];
}

function trendSections({ statistics }) {
  return [
    statistics.heart_rate &&
      section(
        heading("Heart rate, last 7 days", "mdi:heart-pulse"),
        heartRate(statistics.heart_rate, "day", 7),
        heading("Heart rate, last 30 days"),
        heartRate(statistics.heart_rate, "day", 30),
      ),
    statistics.steps &&
      section(
        heading("Steps, last 7 days", "mdi:walk"),
        steps(statistics.steps, "day", 7),
        heading("Steps, last 30 days"),
        steps(statistics.steps, "day", 30),
      ),
    statistics.blood_oxygen &&
      section(
        heading("Blood oxygen, last 30 days", "mdi:water-percent"),
        graph(statistics.blood_oxygen, {
          period: "day",
          days_to_show: 30,
          chart_type: "line",
          stat_types: ["mean", "min"],
        }),
      ),
  ];
}

const view = (title, path, icon, sections) => ({
  title,
  path,
  icon,
  type: "sections",
  max_columns: 3,
  sections: sections.filter(Boolean),
});

const message = (content) => ({ views: [{ title: "Local Wearable", cards: [{ type: "markdown", content }] }] });

class LocalWearableDashboard {
  static async generate(_config, hass) {
    let wearables;
    try {
      wearables = await hass.callWS({ type: "local_wearable/mine" });
    } catch {
      return message("Add the **Local Wearable** integration first, under Settings, Devices & services.");
    }
    if (wearables.length === 0) {
      return message(
        `No ring is linked to your account yet, ${hass.user.name}.\n\n` +
          "In the Local Wearable app, open Settings and connect to Home Assistant with a token " +
          "from **this** account. Your ring appears here after its first upload.",
      );
    }
    return {
      title: "Wearable",
      views: [
        view("Today", "today", "mdi:calendar-today", wearables.flatMap(todaySections)),
        view("Trends", "trends", "mdi:chart-line", wearables.flatMap(trendSections)),
      ],
    };
  }
}

// Home Assistant can load this twice, for example after an update.
if (!customElements.get(`ll-strategy-dashboard-${DASHBOARD}`)) {
  customElements.define(
    `ll-strategy-dashboard-${DASHBOARD}`,
    class extends HTMLElement {
      static generate = LocalWearableDashboard.generate;
    },
  );
  window.customStrategies = window.customStrategies || [];
  window.customStrategies.push({
    type: DASHBOARD,
    strategyType: "dashboard",
    name: "Local Wearable",
    description: "Your own ring's heart rate, steps and blood oxygen. Each person sees their own.",
  });
}
