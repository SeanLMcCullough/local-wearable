/**
 * The Local Wearable choices in Home Assistant's Add dashboard dialog.
 *
 * Built from standard cards when opened, so there is nothing to set up, and new people and
 * rings appear by themselves.
 */

const heading = (text, icon) => ({ type: "heading", heading: text, icon });

const section = (...cards) => ({ type: "grid", cards: cards.filter(Boolean) });

const tile = (entity, name, options = {}) => ({ type: "tile", entity, name, ...options });

/** Full width, because the time of the reading doesn't fit in half. */
const timedTile = (entity, name, color) =>
  tile(entity, name, {
    color,
    state_content: ["state", "measured_at"],
    grid_options: { columns: "full" },
  });

/** Everyone's line or bars for one metric, on one chart. Null if nobody has readings. */
function graph(wearables, metric, options) {
  const shown = wearables.filter(({ statistics }) => statistics[metric]);
  if (shown.length === 0) return null;
  return {
    type: "statistics-graph",
    entities: shown.map(({ owner, statistics }) => ({ entity: statistics[metric], name: owner })),
    hide_legend: shown.length === 1,
    grid_options: { columns: "full" },
    ...options,
  };
}

/** Highs and lows are left out when people share a chart, because the bands would overlap. */
const heartRate = (wearables, period, days) =>
  graph(wearables, "heart_rate", {
    period,
    days_to_show: days,
    chart_type: "line",
    stat_types: wearables.length === 1 ? ["mean", "min", "max"] : ["mean"],
  });

/** A total for each hour or day, such as steps. */
const totals = (wearables, metric, period, days) =>
  graph(wearables, metric, {
    period,
    days_to_show: days,
    chart_type: "bar",
    stat_types: ["change"],
  });

/** One bar for each night, on the day it ended. */
const sleep = (wearables, days) =>
  graph(wearables, "sleep", {
    period: "day",
    days_to_show: days,
    chart_type: "bar",
    stat_types: ["mean"],
  });

const bloodOxygen = (wearables) =>
  graph(wearables, "blood_oxygen", {
    period: "day",
    days_to_show: 30,
    chart_type: "line",
    stat_types: ["mean"],
  });

/** Each chart under its title, or null if there is nothing to chart. */
function chartSection(icon, ...titledGraphs) {
  const shown = titledGraphs.filter(([, card]) => card);
  if (shown.length === 0) return null;
  return section(...shown.flatMap(([title, card], i) => [heading(title, i ? undefined : icon), card]));
}

function nowSection({ entities, statistics }, title) {
  const halves = [
    tile(entities.steps_today, "Steps today", { color: "green" }),
    statistics.active_energy &&
      tile(entities.active_energy_today, "Active energy today", { color: "orange" }),
    statistics.sleep && tile(entities.sleep_last_night, "Sleep last night", { color: "indigo" }),
    tile(entities.battery, "Ring battery"),
  ].filter(Boolean);
  // Fills its row, so it never sits beside a gap.
  const columns = halves.length % 2 === 0 ? "full" : 6;
  return section(
    heading(title, "mdi:ring"),
    timedTile(entities.heart_rate, "Heart rate", "red"),
    statistics.blood_oxygen && timedTile(entities.blood_oxygen, "Blood oxygen", "blue"),
    ...halves,
    tile(entities.last_sync, "Last sync", { grid_options: { columns } }),
  );
}

const view = (title, path, icon, sections) => ({
  title,
  path,
  icon,
  type: "sections",
  max_columns: 3,
  sections: sections.filter(Boolean),
});

const message = (content) => ({
  views: [{ title: "Local Wearable", cards: [{ type: "markdown", content }] }],
});

async function generate(hass, everyone) {
  let wearables;
  try {
    wearables = await hass.callWS({ type: "local_wearable/wearables", everyone });
  } catch {
    return message(
      "Add the **Local Wearable** integration first, under Settings, Devices & services.",
    );
  }
  if (wearables.length === 0) {
    return message(
      (everyone
        ? "No rings are linked yet.\n\n"
        : `No ring is linked to your account yet, ${hass.user.name}.\n\n`) +
        "In the Local Wearable app, open Settings and connect to Home Assistant with a token " +
        "from your **own** account. Your ring appears here after its first upload.",
    );
  }
  return {
    title: "Wearable",
    views: [
      view("Today", "today", "mdi:calendar-today", [
        ...wearables.map((wearable) => nowSection(wearable, everyone ? wearable.owner : "Now")),
        chartSection("mdi:heart-pulse", [
          "Heart rate, last 24 hours",
          heartRate(wearables, "hour", 1),
        ]),
        chartSection("mdi:walk", ["Steps, last 24 hours", totals(wearables, "steps", "hour", 1)]),
        chartSection("mdi:fire", [
          "Active energy, last 24 hours",
          totals(wearables, "active_energy", "hour", 1),
        ]),
      ]),
      view("Trends", "trends", "mdi:chart-line", [
        chartSection(
          "mdi:heart-pulse",
          ["Heart rate, last 7 days", heartRate(wearables, "day", 7)],
          ["Heart rate, last 30 days", heartRate(wearables, "day", 30)],
        ),
        chartSection(
          "mdi:sleep",
          ["Sleep, last 7 nights", sleep(wearables, 7)],
          ["Sleep, last 30 nights", sleep(wearables, 30)],
        ),
        chartSection(
          "mdi:walk",
          ["Steps, last 7 days", totals(wearables, "steps", "day", 7)],
          ["Steps, last 30 days", totals(wearables, "steps", "day", 30)],
        ),
        chartSection(
          "mdi:fire",
          ["Active energy, last 7 days", totals(wearables, "active_energy", "day", 7)],
          ["Active energy, last 30 days", totals(wearables, "active_energy", "day", 30)],
        ),
        chartSection("mdi:water-percent", [
          "Blood oxygen, last 30 days",
          bloodOxygen(wearables),
        ]),
      ]),
    ],
  };
}

function offer(type, name, description, everyone) {
  const element = `ll-strategy-dashboard-${type}`;
  // Home Assistant can load this twice, for example after an update.
  if (customElements.get(element)) return;
  customElements.define(
    element,
    class extends HTMLElement {
      static generate = (_config, hass) => generate(hass, everyone);
    },
  );
  window.customStrategies = window.customStrategies || [];
  window.customStrategies.push({ type, strategyType: "dashboard", name, description });
}

offer(
  "local-wearable",
  "Local Wearable",
  "Your own heart rate, steps, sleep, energy and blood oxygen. Each person sees only their own ring.",
  false,
);
offer(
  "local-wearable-household",
  "Local Wearable household",
  "Everyone's heart rate, steps, sleep, energy and blood oxygen side by side, for anyone who opens it.",
  true,
);
