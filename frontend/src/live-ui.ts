import { periods } from "./period";
export const html = (value: unknown) =>
  String(value ?? "").replace(
    /[&<>"']/g,
    (c) =>
      ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[
        c
      ]!,
  );
export const button = (action: string, label: string, id = "", cls = "btn") =>
  '<button type="button" class="' +
  cls +
  '" data-action="' +
  action +
  '" data-id="' +
  html(id) +
  '">' +
  html(label) +
  "</button>";
export const field = (title: string, element: string) =>
  "<label>" + html(title) + element + "</label>";
export const input = (
  key: string,
  type = "text",
  value = "",
  required = false,
) =>
  '<input name="' +
  key +
  '" type="' +
  type +
  '" value="' +
  html(value) +
  '" ' +
  (required ? "required" : "") +
  ">";
export const select = (key: string, items: [string, string][], selected = "") =>
  '<select name="' +
  key +
  '">' +
  items
    .map(
      ([id, text]) =>
        '<option value="' +
        html(id) +
        '" ' +
        (selected === id ? "selected" : "") +
        ">" +
        html(text) +
        "</option>",
    )
    .join("") +
  "</select>";
export const form = (name: string, body: string, label: string, id = "") =>
  '<form class="fields" data-form="' +
  name +
  '" data-id="' +
  html(id) +
  '">' +
  body +
  '<button class="btn primary">' +
  html(label) +
  "</button></form>";
export const panel = (name: string, tools = "") =>
  '<div class="entry"><b>' +
  html(name) +
  '</b><div class="row">' +
  tools +
  "</div></div>";
export const empty = (text: string) =>
  '<p class="empty">' + html(text) + "</p>";
export const roleOptions: [string, string][] = [
  ["OWNER", "Владелец"],
  ["MEMBER", "Участник"],
  ["GUEST", "Гость"],
];
export const roleName = (v: string) =>
  roleOptions.find(([key]) => key === v)?.[1] ?? v;
export const dateLabel = (v: string | null) =>
  v ? new Date(v).toLocaleDateString("ru") : "Без срока";
export function localTime(iso: string | null) {
  if (!iso) return "";
  const d = new Date(iso);
  return new Date(d.getTime() - d.getTimezoneOffset() * 60000)
    .toISOString()
    .slice(0, 16);
}

export function periodFields(period: string, from: string, to: string) {
  return (
    field("Период", select("period", periods, period)) +
    "<div data-period-dates" +
    (period === "RANGE" ? "" : " hidden") +
    ">" +
    field("С", input("from", "date", from)) +
    field("По включительно", input("to", "date", to)) +
    "</div>"
  );
}
document.addEventListener("change", (event) => {
  const el = event.target;
  if (el instanceof HTMLSelectElement && el.name === "period") {
    const dates = el.form?.querySelector<HTMLElement>("[data-period-dates]");
    if (dates) dates.hidden = el.value !== "RANGE";
  }
});
