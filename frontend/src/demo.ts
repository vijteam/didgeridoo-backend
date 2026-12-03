import "./styles.css";
import { periodBounds } from "./period";
import { periodFields } from "./live-ui";
import mascotUrl from "./assets/didi.webp";
import {
  space,
  seed,
  iso,
  offset,
  type DemoStore,
  type Space,
  type Task,
} from "./model";

const $ = (id: string) => document.getElementById(id)!;
const dialog = document.querySelector<HTMLDialogElement>("#dialog")!;
const esc = (value: unknown) =>
  String(value ?? "").replace(
    /[&<>"']/g,
    (c) =>
      ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[
        c
      ]!,
  );
const uid = () => crypto.randomUUID();
const key = "didgeridoo-site-demo-v1";
const roleNames: Record<string, string> = {
  owner: "Владелец",
  member: "Участник",
  guest: "Гость",
};
const priorityNames = ["Низкий", "Средний", "Высокий", "Срочный"];
function nice(s: string) {
  return s
    ? new Date(s + "T12:00:00").toLocaleDateString("ru", {
        day: "numeric",
        month: "short",
      })
    : "Без срока";
}
let db: DemoStore = seed();
try {
  const stored = JSON.parse(localStorage.getItem(key) || "null");
  if (stored && Array.isArray(stored.spaces)) db = stored;
} catch {}
let fromDate = "",
  toDate = "";
let route = "space",
  sid = db.spaces.find((s) => s.members.me)?.id || "",
  view = "board",
  q = "",
  assigned = "",
  tagFilter: string[] = [],
  metricPeriod = "",
  metricFrom = "",
  metricTo = "",
  when = "",
  sort = "",
  month = new Date(new Date().getFullYear(), new Date().getMonth(), 1);
let toastId: number;
let focusTimer = { seconds: 600, end: 0, left: 600 };
let authMode = "login";
const S = (id?: string | null) => db.spaces.find((s) => s.id === id)!,
  T = (id?: string) => db.tasks.find((t) => t.id === id)!,
  who = (id: string) =>
    id === "me" ? db.profile.name : db.people[id] || "Бывший участник";
const access = (s: Space | undefined) => s?.members.me || "",
  own = (s: Space) => access(s) === "owner",
  member = (s: Space) => ["owner", "member"].includes(access(s));
function save() {
  try {
    localStorage.setItem(key, JSON.stringify(db));
  } catch {
    notify("Изменения доступны только в этой вкладке");
  }
}
function notify(msg: string) {
  $("notice").textContent = msg;
  clearTimeout(toastId);
  toastId = setTimeout(() => ($("notice").textContent = ""), 2900);
}
const paths: Record<string, string> = {
  search: "M20 20l-5-5 M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0",
  filters: "M3 7h6 M13 7h8 M3 17h10 M17 17h4 M9 4v6 M17 14v6",
  board: "M3 4h18v16H3z M9 4v16 M15 4v16",
  list: "M8 6h13 M8 12h13 M8 18h13 M3 6h1 M3 12h1 M3 18h1",
  mine: "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8 M4 21a8 8 0 0 1 16 0",
  inbox: "M3 6h18v13H3z M3 7l9 6 9-6",
  spaces: "M3 5h7v6H3z M14 5h7v6h-7z M3 15h7v6H3z M14 15h7v6h-7z",
  cal: "M3 5h18v16H3z M7 3v4 M17 3v4 M3 10h18",
  timer: "M12 6a8 8 0 1 0 0 16 8 8 0 0 0 0-16 M12 10v5l3 1 M9 2h6",
  people:
    "M8 12a3 3 0 1 0 0-6 3 3 0 0 0 0 6 M2 20a6 6 0 0 1 12 0 M15 6a3 3 0 0 1 0 6 M16 15a5 5 0 0 1 5 5",
  stats: "M3 21h18 M6 17v-6 M12 17V4 M18 17V8",
  gear: "M4 7h16 M4 17h16 M9 4v6 M16 14v6",
  plus: "M12 4v16 M4 12h16",
  menu: "M3 6h18 M3 12h18 M3 18h18",
};
const icon = (k: string) =>
  '<svg class="icon" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round"><path d="' +
  paths[k] +
  '"/></svg>';
const btn = (
  a: string,
  label: string,
  v: string | number = "",
  cls = "btn",
  attrs = "",
) =>
  '<button class="' +
  cls +
  '" data-act="' +
  a +
  '" data-val="' +
  esc(v) +
  '" ' +
  attrs +
  ">" +
  label +
  "</button>";
const opt = (values: (string | string[])[], selected: string) =>
  values
    .map((v) => {
      const [key, label] = Array.isArray(v) ? v : [v, v];
      return (
        '<option value="' +
        esc(key) +
        '" ' +
        (key === selected ? "selected" : "") +
        ">" +
        esc(label) +
        "</option>"
      );
    })
    .join("");
const avatar = (id: string) =>
  id === "me" && db.profile.avatar
    ? '<img class="avatar" alt="" style="object-fit:cover" src="' +
      esc(db.profile.avatar) +
      '">'
    : '<span class="avatar ' +
      (id === "me" ? "apricot" : "") +
      '" title="' +
      esc(who(id)) +
      '">' +
      esc(who(id).slice(0, 1)) +
      "</span>";
function modal(title: string, body: string) {
  $("content").innerHTML = "<h2>" + esc(title) + "</h2>" + body;
  if (!dialog.open) dialog.showModal();
}
function close() {
  if (dialog.open) dialog.close();
}
function go(r: string, id?: string) {
  close();
  route = r;
  if (id) sid = id;
  metricPeriod = metricFrom = metricTo = "";
  q = assigned = when = sort = fromDate = toDate = "";
  tagFilter = [];
  document.body.classList.remove("menu");
  render();
  window.scrollTo(0, 0);
}
const mascot =
  '<img class="banner-didi" alt="Диди, птица с клювом-трубой" src="' +
  mascotUrl +
  '">';
import { brand } from "./brand";
const titles: Record<string, string> = {
  all: "Все задачи",
  mine: "Мои задачи",
  spaces: "Пространства",
  inbox: "Приглашения",
  people: "Участники",
  stats: "Аналитика",
  settings: "Настройки",
  profile: "Профиль",
};
const available = () => db.spaces.filter(access);
const nav = (r: string, label: string, k: string, n: string | number = "") =>
  btn(
    "go",
    icon(k) + esc(label) + (n ? '<span class="count">' + n + "</span>" : ""),
    r,
    "nav " + (route === r ? "active" : ""),
  );
function render(statsPerson = "") {
  if (!db.signed) {
    renderAuth();
    return;
  }
  if (!S(sid) || !access(S(sid))) {
    sid = available()[0]?.id || "";
    if (!sid && ["space", "settings", "people", "stats"].includes(route))
      route = "spaces";
  }
  document.querySelector<HTMLElement>(".app")!.style.display = "";
  $("side").style.display = "";
  $("top").style.display = "";
  $("side").innerHTML =
    brand +
    nav("mine", "Мои задачи", "mine") +
    nav("all", "Все задачи", "list") +
    nav(
      "inbox",
      "Приглашения",
      "inbox",
      db.inbox.filter((i) => i.to === "me").length,
    ) +
    nav("spaces", "Пространства", "spaces") +
    '<div class="section-label">Мои пространства' +
    btn("newspace", "＋", "", "iconbtn") +
    "</div>" +
    available()
      .map((s) =>
        btn(
          "space",
          '<i class="dot" style="--dot:' +
            (s.color === "#8062cf" ? "#5986cc" : s.color) +
            '"></i>' +
            esc(s.name),
          s.id,
          "nav " +
            (sid === s.id &&
            ["space", "people", "settings", "stats"].includes(route)
              ? "active"
              : ""),
        ),
      )
      .join("") +
    '<div class="foot">' +
    btn(
      "go",
      avatar("me") +
        "<span>" +
        esc(db.profile.name) +
        "<small>Профиль</small></span>",
      "profile",
      "nav",
    ) +
    "</div>";
  const s = S(sid),
    local = ["space", "settings", "people", "stats"].includes(route);
  $("top").innerHTML =
    '<div class="row">' +
    btn("menu", icon("menu"), "", "iconbtn mobile") +
    '<span class="crumb">Пространства &nbsp;/&nbsp; <b>' +
    esc(local ? s.name : titles[route]) +
    '</b></span></div><div class="top-actions"><a class="btn mode-link" href="?mode=server">На сервер</a>' +
    btn("timer", icon("timer") + '<span id="topclock">Фокус</span>') +
    "</div>";
  if (local) {
    const members = Object.keys(s.members);
    const faces =
      '<button class="facepile" data-act="local" data-val="people" aria-label="Участники пространства, ' +
      members.length +
      '">' +
      members.slice(0, 3).map(avatar).join("") +
      (members.length > 3
        ? '<span class="avatar">+' + (members.length - 3) + "</span>"
        : "") +
      "</button>";
    $("page").innerHTML =
      '<section class="space-header"><div><h1>' +
      esc(s.name) +
      "</h1><p>" +
      esc(s.desc || "") +
      '</p></div><div class="banner-art">' +
      mascot +
      '</div></section><div class="space-tabs"><div class="tabs">' +
      [
        ["space", "Задачи"],
        ["people", "Люди"],
        ["stats", "Аналитика"],
        ["settings", "Настройки"],
      ]
        .map(([r, n]) => btn("local", n, r, "tab " + (r === route ? "on" : "")))
        .join("") +
      '</div><div class="space-actions">' +
      faces +
      '<span class="badge">' +
      roleNames[access(s)] +
      "</span></div></div>";
  } else $("page").innerHTML = "<h1>" + titles[route] + "</h1>";
  if (["space", "all", "mine"].includes(route)) taskArea();
  if (route === "spaces") spacePage();
  if (route === "inbox") inboxPage();
  if (route === "people") peoplePage(s);
  if (route === "stats") statsPage(s, statsPerson);
  if (route === "settings") settingsPage(s);
  if (route === "profile") profilePage();
  updateClock();
}
function add(markup: string) {
  $("page").insertAdjacentHTML("beforeend", markup);
}
function scopeTasks() {
  return db.tasks.filter(
    (t) =>
      access(S(t.sid)) &&
      (route === "space"
        ? t.sid === sid
        : route === "mine"
          ? t.who === "me"
          : true),
  );
}
function filtered(tasks = scopeTasks()) {
  const rows = tasks.filter(
    (t) =>
      (t.title + " " + t.desc).toLowerCase().includes(q.toLowerCase()) &&
      (!assigned || (t.who || "-") === assigned) &&
      tagFilter.every((tag) => t.tags.includes(tag)) &&
      (!when ||
        (when === "today"
          ? t.due === offset(0)
          : when === "week"
            ? t.due &&
              t.due >= offset(-(new Date().getDay() + 6) % 7) &&
              t.due <= offset(6 - ((new Date().getDay() + 6) % 7))
            : when === "range"
              ? t.due &&
                (!fromDate || t.due >= fromDate) &&
                (!toDate || t.due <= toDate)
              : t.due &&
                t.due < offset(0) &&
                t.status !== S(t.sid).stages.at(-1))),
  );
  if (sort === "date")
    rows.sort((a, b) => (a.due || "9999").localeCompare(b.due || "9999"));
  if (sort === "status")
    rows.sort((a, b) => a.status.localeCompare(b.status, "ru"));
  return rows;
}
function taskArea() {
  const local = route === "space";
  const canCreate = local ? member(S(sid)) : available().some(member);
  add(
    '<div class="board-heading"><h2>' +
      (local ? "Задачи команды" : "Задачи") +
      "</h2>" +
      (canCreate
        ? btn("newtask", icon("plus") + "Создать задачу", "", "btn primary")
        : "") +
      '</div><div class="tools"><div class="tabs">' +
      [
        ["board", "Доска", "board"],
        ["list", "Список", "list"],
        ["cal", "Календарь", "cal"],
      ]
        .map(([v, n, k]) =>
          btn("view", icon(k) + n, v, "tab " + (view === v ? "on" : "")),
        )
        .join("") +
      '</div><label class="board-search">' +
      icon("search") +
      '<input id="search" aria-label="Поиск задач" placeholder="Поиск задач…" value="' +
      esc(q) +
      '"></label>' +
      btn(
        "filters",
        icon("filters") +
          "Фильтры" +
          ([assigned, tagFilter.length, when, sort].some(Boolean) ? " •" : ""),
      ) +
      '</div><div id="results"></div>',
  );
  results();
}
function card(t: Task) {
  const space = S(t.sid);
  const overdue =
    t.due && t.due < offset(0) && t.status !== space.stages.at(-1);
  const tags = t.tags
    .map((tag) => {
      const tone = ["", "warm", "green"][
        Math.max(0, space.tags.indexOf(tag)) % 3
      ];
      return '<span class="tag ' + tone + '">' + esc(tag) + "</span>";
    })
    .join(" ");
  const dueLabel = (overdue ? "Просрочено · " : "") + nice(t.due);
  const context = route === "space" ? "" : " · " + esc(space.name);
  const assignee = t.who
    ? '<span class="assignee">' + avatar(t.who) + esc(who(t.who)) + "</span>"
    : "<span>Свободна</span>";
  const foot =
    '<div class="taskfoot"><span class="due' +
    (overdue ? " overdue" : "") +
    '">' +
    icon("cal") +
    esc(dueLabel) +
    context +
    "</span>" +
    assignee +
    "</div>";
  return btn(
    "task",
    tags + "<h3>" + esc(t.title) + "</h3>" + foot,
    t.id,
    "task",
    view === "board" && statusAllowed(t) ? 'draggable="true"' : "",
  );
}
function results() {
  const r = $("results"),
    rows = filtered();
  if (view === "cal") {
    calendar(r, rows);
    return;
  }
  if (
    !rows.length &&
    ([q, assigned, tagFilter.length, when].some(Boolean) || route === "mine")
  ) {
    r.innerHTML =
      '<p class="empty">' +
      (route === "mine" && !scopeTasks().length
        ? "У вас пока нет назначенных задач."
        : "Задач по этому запросу нет.") +
      "</p>" +
      btn("clear", "Сбросить фильтры") +
      btn("go", "Все задачи", "all");
    return;
  }
  if (view === "list") {
    r.innerHTML =
      rows
        .map((t) =>
          btn(
            "task",
            "<b>" +
              esc(t.title) +
              '</b><span class="badge">' +
              esc(t.status) +
              '</span><span class="sub">' +
              esc(S(t.sid).name) +
              " · " +
              nice(t.due) +
              "</span>",
            t.id,
            "listrow",
          ),
        )
        .join("") || '<p class="empty">Список пока пуст</p>';
    return;
  }
  const stages =
    route === "space" ? S(sid).stages : ["Не выполнено", "Выполнено"];
  r.innerHTML =
    '<div class="board" style="--cols:' +
    stages.length +
    '">' +
    stages
      .map((st, index) => {
        const tasks = rows.filter((t) =>
          route === "space"
            ? t.status === st
            : t.status === S(t.sid).stages.at(-1)
              ? st === stages[1]
              : st === stages[0],
        );
        return (
          '<section class="lane" data-stage-index="' +
          index +
          '"><div class="lanehead">' +
          esc(st) +
          " <span>" +
          tasks.length +
          "</span></div>" +
          tasks.map(card).join("") +
          (tasks.length ? "" : '<p class="empty">Пока пусто</p>') +
          "</section>"
        );
      })
      .join("") +
    "</div>";
}
function calendar(r: HTMLElement, rows: Task[]) {
  const start = (month.getDay() + 6) % 7,
    days = new Date(month.getFullYear(), month.getMonth() + 1, 0).getDate();
  const nav = btn("month", "←", "-1") + btn("month", "→", "1");
  r.innerHTML =
    '<div class="bar"><h3>' +
    esc(month.toLocaleDateString("ru", { month: "long", year: "numeric" })) +
    '</h3><div class="row">' +
    nav +
    '</div></div><div class="calendar">' +
    ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"]
      .map((x) => '<div class="weekday">' + x + "</div>")
      .join("") +
    "<div></div>".repeat(start) +
    Array.from({ length: days }, (_, i) => {
      const date = iso(new Date(month.getFullYear(), month.getMonth(), i + 1));
      return (
        '<div class="day ' +
        (date === offset(0) ? "today" : "") +
        '">' +
        (i + 1) +
        rows
          .filter((t) => t.due === date)
          .map((t) => btn("task", esc(t.title), t.id, ""))
          .join("") +
        "</div>"
      );
    }).join("") +
    "</div>";
  const noDate = rows.filter((t) => !t.due);
  if (noDate.length)
    r.innerHTML +=
      '<h3 class="spacer">Без срока</h3>' + noDate.map(card).join("");
}
const field = (label: string, control: string) =>
  "<label>" + label + control + "</label>";
const input = (name: string, value = "", attrs = "") =>
  '<input name="' + name + '" value="' + esc(value) + '" ' + attrs + ">";
const select = (
  name: string,
  values: (string | string[])[],
  value = "",
  attrs = "",
) =>
  '<select name="' +
  name +
  '" ' +
  attrs +
  ">" +
  opt(values, value) +
  "</select>";
const submit = (label: string) =>
  '<button class="btn primary" type="submit">' + esc(label) + "</button>";
const form = (action: string, body: string, id = "") =>
  '<form class="fields" data-form="' +
  action +
  '" data-id="' +
  esc(id) +
  '">' +
  body +
  "</form>";
const entry = (a: string, b: string) =>
  '<div class="entry"><div>' +
  a +
  '</div><div class="row">' +
  b +
  "</div></div>";
const roleOpts = Object.entries(roleNames);
function writable(t: Task) {
  return (
    member(S(t.sid)) &&
    (own(S(t.sid)) || t.creator === "me" || (t.who === "me" && t.edit))
  );
}
function manage(t: Task) {
  return member(S(t.sid)) && (own(S(t.sid)) || t.creator === "me");
}
function statusAllowed(t: Task) {
  return manage(t) || (member(S(t.sid)) && (!t.who || t.who === "me"));
}
function moveTask(task: Task | undefined, status?: string) {
  if (
    !task ||
    !status ||
    !statusAllowed(task) ||
    task.status === status ||
    !S(task.sid).stages.includes(status)
  )
    return false;
  history(task, "Статус: " + task.status + " → " + status);
  task.status = status;
  save();
  return true;
}
let draggedCard: HTMLElement | null = null;
const slot = document.createElement("div");
slot.className = "drop-slot";
slot.ariaHidden = "true";
function clearTarget() {
  slot.remove();
  boardPage.querySelector(".drop-target")?.classList.remove("drop-target");
}
function clearDrag() {
  clearTarget();
  draggedCard?.classList.remove("in-transit");
  draggedCard = null;
}
function targetStatus(lane: HTMLElement | null) {
  if (!lane || !draggedCard) return;
  const stages = S(T(draggedCard.dataset.val).sid).stages;
  const index = Number(lane.dataset.stageIndex);
  return route === "space"
    ? stages[index]
    : index === 1
      ? stages.at(-1)
      : stages[0];
}
const boardPage = $("page");
boardPage.addEventListener("dragstart", (e) => {
  const card =
    e.target instanceof Element &&
    e.target.closest<HTMLElement>(".board .task[draggable=true]");
  if (!card || !e.dataTransfer) return;
  draggedCard = card;
  e.dataTransfer.effectAllowed = "move";
  e.dataTransfer.setData("text/plain", card.dataset.val || "");
  requestAnimationFrame(() => {
    if (draggedCard === card) card.classList.add("in-transit");
  });
});
boardPage.addEventListener("dragover", (e) => {
  if (!draggedCard) return;
  const lane =
    e.target instanceof Element ? e.target.closest<HTMLElement>(".lane") : null;
  const changedLane = lane && !lane.contains(draggedCard);
  if (!lane || !changedLane) {
    clearTarget();
    return;
  }
  e.preventDefault();
  if (e.dataTransfer) e.dataTransfer.dropEffect = "move";
  if (lane.classList.contains("drop-target")) return;
  clearTarget();
  lane.classList.add("drop-target");
  const task = T(draggedCard.dataset.val);
  const projected = scopeTasks().map((row) =>
    row === task ? { ...row, status: targetStatus(lane) ?? row.status } : row,
  );
  const ids = filtered(projected).map((row) => row.id);
  const next = Array.from(lane.querySelectorAll<HTMLElement>(".task")).find(
    (card) => ids.indexOf(card.dataset.val || "") > ids.indexOf(task.id),
  );
  slot.style.setProperty("--slot-height", draggedCard.offsetHeight + "px");
  lane.insertBefore(slot, next || null);
});
boardPage.addEventListener("dragleave", (e) => {
  const lane =
    e.target instanceof Element
      ? e.target.closest<HTMLElement>(".drop-target")
      : null;
  if (
    lane &&
    !(e.relatedTarget instanceof Node && lane.contains(e.relatedTarget))
  )
    clearTarget();
});
boardPage.addEventListener("drop", (e) => {
  if (!draggedCard) return;
  e.preventDefault();
  const lane =
    e.target instanceof Element ? e.target.closest<HTMLElement>(".lane") : null;
  const source = draggedCard;
  const status = targetStatus(lane);
  const task = T(source.dataset.val);
  clearDrag();
  if (!lane || lane.contains(source) || !moveTask(task, status)) return;
  results();
  const landed = boardPage.querySelector(
    '.task[data-val="' + CSS.escape(task.id) + '"]',
  );
  landed?.classList.add("arrived");
  if (landed && status === S(task.sid).stages.at(-1)) {
    const tick = document.createElement("span");
    tick.className = "done-flash";
    tick.textContent = "✓";
    tick.ariaHidden = "true";
    landed.append(tick);
    setTimeout(() => tick.remove(), 1150);
  }
  notify("«" + task.title + "» → " + status);
});
boardPage.addEventListener("dragend", clearDrag);
function history(t: Task, event: string) {
  t.history.unshift({ at: Date.now(), by: "me", text: event });
}
function detail(id: string) {
  const t = T(id),
    s = S(t?.sid);
  if (!t || !access(s)) return;
  const can = member(s);
  modal(
    t.title,
    '<p class="sub">' +
      esc(s.name) +
      " · " +
      esc(t.priority) +
      ' приоритет</p><p class="spacer">' +
      esc(t.desc || "Описание пока не добавлено.") +
      '</p><div class="row">' +
      t.tags.map((x) => '<span class="tag">' + esc(x) + "</span>").join("") +
      '</div><div class="entry"><div><small>Исполнитель</small><h3>' +
      esc(t.who ? who(t.who) : "Без исполнителя") +
      "</h3></div>" +
      (can && !t.who
        ? btn("claim", "Взять себе", id, "btn primary")
        : can && t.self && t.who === "me"
          ? btn("release", "Вернуть задачу", id)
          : "") +
      "</div>" +
      field(
        "Статус",
        select(
          "status",
          s.stages,
          t.status,
          'id="taskstatus" data-id="' +
            id +
            '" ' +
            (statusAllowed(t) ? "" : "disabled"),
        ),
      ) +
      '<p class="sub spacer">Срок · ' +
      nice(t.due) +
      '</p><div class="row">' +
      (writable(t) ? btn("edit", "Редактировать", id) : "") +
      (manage(t) ? btn("deleteTask", "Удалить", id, "btn danger") : "") +
      (t.who === "me" ? btn("go", "Мои задачи", "mine") : "") +
      '</div><details class="spacer"><summary>История изменений (' +
      t.history.length +
      ')</summary><ul class="history">' +
      t.history
        .map(
          (h) =>
            "<li>" +
            esc(
              new Date(h.at).toLocaleString("ru", {
                day: "numeric",
                month: "short",
                hour: "2-digit",
                minute: "2-digit",
              }),
            ) +
            " · " +
            esc(who(h.by)) +
            " · " +
            esc(h.text) +
            "</li>",
        )
        .join("") +
      "</ul></details>",
  );
}
function editTask(
  t: Task | null = null,
  destination: string | null = null,
  prefill: Partial<Task> = {},
) {
  const choices = available().filter(member),
    s = t
      ? S(t.sid)
      : S(destination) || (route === "space" ? S(sid) : choices[0]);
  if (!s || !member(s) || (t && !writable(t))) return;
  const initial = t || {
    title: "",
    desc: "",
    due: "",
    priority: "Средний",
    tags: [],
    who: "",
    status: s.stages[0],
    edit: false,
    ...prefill,
  };
  const assignees = [
    ["", "Без исполнителя"],
    ...Object.keys(s.members)
      .filter((k) => s.members[k] !== "guest" && (own(s) || k === "me"))
      .map((k) => [k, who(k)]),
  ];
  const authorship = t ? manage(t) : true;
  modal(
    t ? "Редактировать задачу" : "Новая задача",
    form(
      "task",
      (!t && route !== "space"
        ? field(
            "Пространство",
            select(
              "space",
              choices.map((x) => [x.id, x.name]),
              s.id,
              'id="draftspace"',
            ),
          )
        : "") +
        field(
          "Название",
          input("title", initial.title, 'required maxlength="160" autofocus'),
        ) +
        field(
          "Описание",
          '<textarea name="desc" maxlength="4000">' +
            esc(initial.desc) +
            "</textarea>",
        ) +
        field("Срок", input("due", initial.due, 'type="date"')) +
        field(
          "Приоритет",
          select("priority", priorityNames, initial.priority),
        ) +
        (!t ? field("Статус", select("stage", s.stages, initial.status)) : "") +
        (!t || own(s)
          ? field("Исполнитель", select("who", assignees, initial.who))
          : "") +
        (s.tags.length
          ? "<fieldset><legend>Теги</legend>" +
            s.tags
              .map((x) =>
                field(
                  esc(x),
                  '<input type="checkbox" name="tag" value="' +
                    esc(x) +
                    '" ' +
                    (initial.tags.includes(x) ? "checked" : "") +
                    ">",
                ),
              )
              .join("") +
            "</fieldset>"
          : "") +
        (authorship
          ? field(
              "Разрешить исполнителю редактировать",
              input(
                "edit",
                "1",
                'type="checkbox" ' + (initial.edit ? "checked" : ""),
              ),
            )
          : "") +
        '<input type="hidden" name="sid" value="' +
        esc(s.id) +
        '">' +
        submit(t ? "Сохранить" : "Создать задачу"),
      t?.id || "",
    ),
  );
}
function filterDialog() {
  const tasks = scopeTasks();
  modal(
    "Фильтры",
    form(
      "filters",
      field(
        "Исполнитель",
        select(
          "assigned",
          [
            ["", "Любой"],
            ["-", "Без исполнителя"],
            ...[...new Set(tasks.map((t) => t.who).filter(Boolean))].map(
              (k) => [k, who(k)],
            ),
          ],
          assigned,
        ),
      ) +
        "<fieldset><legend>Теги</legend>" +
        [...new Set(tasks.flatMap((t) => t.tags))]
          .map((tag) =>
            field(
              esc(tag),
              input(
                "tag",
                tag,
                'type="checkbox" ' + (tagFilter.includes(tag) ? "checked" : ""),
              ),
            ),
          )
          .join("") +
        "</fieldset>" +
        field(
          "Срок",
          select(
            "when",
            [
              ["", "Любой"],
              ["today", "Сегодня"],
              ["week", "Эта неделя"],
              ["range", "Интервал"],
              ["late", "Просрочено"],
            ],
            when,
          ),
        ) +
        '<div class="fields" id="rangefields" ' +
        (when === "range" ? "" : 'style="display:none"') +
        ">" +
        field("От", input("from", fromDate, 'type="date"')) +
        field("До", input("to", toDate, 'type="date"')) +
        "</div>" +
        field(
          "Сортировка",
          select(
            "sort",
            [
              ["", "По порядку"],
              ["date", "По сроку"],
              ["status", "По статусу"],
            ],
            sort,
          ),
        ) +
        submit("Применить"),
    ),
  );
}
function spacePage() {
  add(
    '<div class="bar"><input id="spacequery" aria-label="Поиск пространств" placeholder="Найти пространство" style="max-width:320px">' +
      btn(
        "newspace",
        icon("plus") + "Создать пространство",
        "",
        "btn primary",
      ) +
      '</div><div id="spacecards" class="spacegrid"></div>',
  );
  spaceCards("");
}
function spaceCards(term: string) {
  $("spacecards").innerHTML =
    available()
      .filter((s) => s.name.toLowerCase().includes(term.toLowerCase()))
      .map((s) =>
        btn(
          "space",
          '<span class="badge">' +
            roleNames[access(s)] +
            '</span><h2 class="spacer">' +
            esc(s.name) +
            '</h2><p class="sub">' +
            db.tasks.filter((t) => t.sid === s.id).length +
            " задач · " +
            Object.keys(s.members).length +
            " чел.</p>",
          s.id,
          "panel",
        ),
      )
      .join("") || '<p class="empty">Пространств не найдено</p>';
}
function inboxPage() {
  const inbox = db.inbox.filter((i) => i.to === "me");
  add(
    '<div class="spacer">' +
      (inbox
        .map((i) =>
          entry(
            "<strong>" +
              esc(S(i.sid).name) +
              '</strong><p class="sub">Вас пригласили с ролью «' +
              roleNames[i.role] +
              "»</p>",
            btn("accept", "Принять", i.id, "btn primary") +
              btn("decline", "Отклонить", i.id),
          ),
        )
        .join("") || '<p class="empty">Новых приглашений нет</p>') +
      "</div>",
  );
}
function peoplePage(s: Space) {
  add(
    '<div class="bar"><h2>Команда · ' +
      Object.keys(s.members).length +
      "</h2>" +
      (own(s) ? btn("invite", "Пригласить", "", "btn primary") : "") +
      "</div>" +
      Object.entries(s.members)
        .map(([id, r]) =>
          entry(
            '<div class="person">' +
              avatar(id) +
              "<div><b>" +
              esc(who(id)) +
              "</b><small>" +
              roleNames[r] +
              (id === "me" ? " · Вы" : "") +
              "</small></div></div>",
            own(s) && id !== "me" ? btn("memberEdit", "Изменить", id) : "",
          ),
        )
        .join(""),
  );
  if (own(s)) {
    const pending = db.inbox.filter((i) => i.sid === sid && i.to !== "me");
    if (pending.length)
      add(
        '<h3 class="spacer">Ждут ответа</h3>' +
          pending
            .map((i) =>
              entry(
                esc(i.to) + " · " + roleNames[i.role],
                btn("cancelInvite", "Отменить", i.id),
              ),
            )
            .join(""),
      );
  }
}
function statsPage(s: Space, person = "") {
  const ids = own(s)
    ? Object.keys(s.members).filter((id) => s.members[id] !== "guest")
    : member(s)
      ? ["me"]
      : [];
  const rows = db.tasks.filter(
    (t) => t.sid === sid && (!person || t.who === person),
  );
  const bounds = periodBounds(metricPeriod, metricFrom, metricTo);
  const within = (value: number) =>
    !bounds ||
    (value >= Date.parse(bounds.from) && value < Date.parse(bounds.to));
  const created = rows.filter((t) => within(t.history.at(-1)?.at ?? 0));
  const overdue = rows.filter(
    (t) =>
      t.due &&
      t.due < offset(0) &&
      t.status !== s.stages.at(-1) &&
      within(new Date(t.due + "T00:00:00").getTime()),
  );
  add(
    '<div class="bar"><h2>Сейчас в пространстве</h2>' +
      (ids.length
        ? select(
            "scope",
            [["", "Вся команда"], ...ids.map((id) => [id, who(id)])],
            person,
            'id="statperson" style="width:auto"',
          )
        : "") +
      "</div>" +
      form(
        "metrics",
        periodFields(metricPeriod, metricFrom, metricTo) + submit("Применить"),
      ) +
      '<div class="stats">' +
      [
        ["Всего задач", created.length],
        ["Просрочено", overdue.length],
        [
          "Завершено сейчас",
          rows.filter((t) => t.status === s.stages.at(-1)).length,
        ],
      ]
        .map(
          ([label, n]) =>
            '<div class="panel">' + label + "<strong>" + n + "</strong></div>",
        )
        .join("") +
      '</div><h3 class="spacer">По статусам сейчас</h3>' +
      s.stages
        .map((st) => {
          const n = rows.filter((t) => t.status === st).length;
          return (
            "<p>" +
            esc(st) +
            " · " +
            n +
            '</p><div class="meter"><i style="width:' +
            (rows.length ? (100 * n) / rows.length : 0) +
            '%"></i></div><br>'
          );
        })
        .join(""),
  );
}
function settingsPage(s: Space) {
  add(
    '<div class="bar"><h2>Настройки пространства</h2></div>' +
      entry(esc(s.name), own(s) ? btn("rename", "Переименовать") : ""),
  );
  for (const [k, name] of [
    ["stages", "Статусы"],
    ["tags", "Теги"],
  ] as const) {
    add(
      '<div class="bar"><h3>' +
        name +
        "</h3>" +
        (own(s) ? btn("addLabel", "Добавить", k) : "") +
        "</div>" +
        s[k]
          .map((x, i) =>
            entry(
              esc(x),
              own(s)
                ? btn("renameLabel", "Переименовать", k + ":" + i) +
                    (k === "tags" || (i > 0 && i < s[k].length - 1)
                      ? btn("dropLabel", "Удалить", k + ":" + i)
                      : "") +
                    (k === "stages" && i > 1 && i < s[k].length - 1
                      ? btn("moveStage", "← Раньше", i)
                      : "")
                : "",
            ),
          )
          .join(""),
    );
  }
  add(
    '<div class="row spacer">' +
      btn("leave", "Покинуть пространство") +
      (own(s)
        ? btn("dropSpace", "Удалить пространство", "", "btn danger")
        : "") +
      "</div>",
  );
}
function profilePage() {
  add(
    entry(
      '<div class="person">' + avatar("me") + "<b>Аватар</b></div>",
      '<label class="btn">Выбрать фото<input id="avatarfile" type="file" accept="image/png,image/jpeg,image/webp" style="width:1px;opacity:0"></label>' +
        (db.profile.avatar ? btn("clearAvatar", "Убрать") : ""),
    ) +
      '<div class="spacer panel">' +
      form(
        "profile",
        field(
          "Отображаемое имя",
          input("name", db.profile.name, 'required maxlength="40"'),
        ) +
          field(
            "Имя пользователя",
            input("user", db.profile.user, 'required maxlength="32"'),
          ) +
          submit("Сохранить"),
      ) +
      "</div>" +
      entry(
        'Электронная почта<p class="sub">' +
          esc(db.profile.email) +
          (db.profile.verified
            ? " · Подтверждена"
            : " · Ожидает подтверждения") +
          "</p>",
        btn("email", "Изменить") +
          (db.profile.verified ? "" : btn("verify", "Подтвердить")),
      ) +
      entry("Безопасность", btn("password", "Сменить пароль")) +
      entry(
        "Демо-аккаунт",
        btn("logout", "Выйти") +
          btn("dropAccount", "Удалить аккаунт", "", "btn danger"),
      ),
  );
}
function renderAuth() {
  document.querySelector<HTMLElement>(".app")!.style.display = "block";
  $("side").style.display = "none";
  $("top").style.display = "none";
  const reg = authMode === "register",
    reset = authMode === "restore";
  $("page").innerHTML =
    '<section class="auth panel"><a class="mode-link" href="?mode=server">Вход на сервер</a>' +
    brand +
    "<h2>" +
    (reg ? "Регистрация" : reset ? "Восстановить доступ" : "Войти") +
    '</h2><p class="sub spacer">Локальная демонстрация. Используйте вымышленные данные.</p>' +
    form(
      "auth",
      (reg ? field("Ваше имя", input("name", "", "required")) : "") +
        field(
          "Почта",
          input("email", reg ? "" : db.profile.email, 'type="email" required'),
        ) +
        (!reset
          ? field(
              "Демо-пароль",
              input("pass", "", 'type="password" required autocomplete="off"'),
            )
          : "") +
        (!reg && !reset && !db.deleted && !db.profile.passHash
          ? "<small>Пароль для этой примерки: demo123</small>"
          : "") +
        submit(reg ? "Создать аккаунт" : reset ? "Получить демо-код" : "Войти"),
    ) +
    '<div class="row spacer">' +
    (authMode !== "login" ? btn("authMode", "Вход", "login") : "") +
    (!reg ? btn("authMode", "Регистрация", "register") : "") +
    (!reset ? btn("authMode", "Забыли пароль?", "restore") : "") +
    "</div></section>";
}
function confirmAction(
  title: string,
  text: string,
  a: string,
  v = "",
  label = "Подтвердить",
) {
  modal(
    title,
    '<p class="spacer">' +
      esc(text) +
      '</p><div class="row">' +
      btn(a, esc(label), v, "btn primary") +
      btn("close", "Отмена") +
      "</div>",
  );
}
function nameModal(title: string, action: string, value = "", id = "") {
  modal(
    title,
    form(
      action,
      field(
        "Название",
        input("value", value, 'required maxlength="64" autofocus'),
      ) + submit("Сохранить"),
      id,
    ),
  );
}
function persist(msg?: string) {
  save();
  close();
  render();
  if (msg) notify(msg);
}
function removeSpace(id: string) {
  db.spaces = db.spaces.filter((s) => s.id !== id);
  db.tasks = db.tasks.filter((t) => t.sid !== id);
  db.inbox = db.inbox.filter((i) => i.sid !== id);
}
function freePerson(s: Space, id: string) {
  for (const t of db.tasks.filter((t) => t.sid === s.id && t.who === id)) {
    t.who = "";
    t.self = false;
    history(t, "Снято назначение");
  }
}
function leaveSpace(s: Space, successor: string) {
  const others = Object.entries(s.members).filter(([id]) => id !== "me");
  if (own(s) && !others.some(([, r]) => r === "owner")) {
    if (!successor) {
      removeSpace(s.id);
      return;
    }
    s.members[successor] = "owner";
  }
  freePerson(s, "me");
  delete s.members.me;
}
function clockRemaining() {
  return focusTimer.end
    ? Math.max(0, Math.ceil((focusTimer.end - Date.now()) / 1000))
    : focusTimer.left;
}
function clockText() {
  const n = clockRemaining();
  return [Math.floor(n / 60), n % 60]
    .map((x) => String(x).padStart(2, "0"))
    .join(":");
}
function updateClock() {
  if (focusTimer.end && clockRemaining() === 0) {
    focusTimer.end = 0;
    focusTimer.left = 0;
    notify("Время фокуса вышло");
    if (dialog.open && $("clockface")) timerDialog();
  }
  if ($("clockface")) $("clockface").textContent = clockText();
  if ($("topclock"))
    $("topclock").textContent =
      focusTimer.end || focusTimer.left !== focusTimer.seconds
        ? clockText()
        : "Фокус";
}
function timerDialog() {
  modal(
    "Таймер фокуса",
    '<p class="sub">Отсчёт продолжится, если закрыть окно.</p><div class="clock" id="clockface">' +
      clockText() +
      "</div>" +
      select(
        "duration",
        [
          ["10", "Проба · 10 секунд"],
          ["600", "10 минут"],
          ["1500", "25 минут"],
        ],
        String(focusTimer.seconds),
        'id="clockduration" ' + (focusTimer.end ? "disabled" : ""),
      ) +
      '<div class="row spacer">' +
      btn(
        "toggleclock",
        focusTimer.end
          ? "Пауза"
          : focusTimer.left === focusTimer.seconds
            ? "Запустить"
            : focusTimer.left
              ? "Продолжить"
              : "Ещё раз",
        "",
        "btn primary",
      ) +
      btn("resetclock", "Сбросить") +
      "</div>",
  );
}
function accessCode(action: string) {
  const needsNew = action === "password" || action === "restore";
  modal(
    action === "email"
      ? "Сменить почту"
      : needsNew
        ? "Задать новый пароль"
        : "Подтвердить почту",
    '<p class="sub spacer">Демо-код — 123456. Письмо не отправляется.</p>' +
      form(
        "code",
        (action === "email"
          ? field("Новая почта", input("email", "", 'type="email" required'))
          : "") +
          (action === "email" || action === "password"
            ? field(
                "Текущий демо-пароль",
                input("old", "", 'type="password" required autocomplete="off"'),
              )
            : "") +
          field(
            "Код",
            input("code", "", 'inputmode="numeric" pattern="123456" required'),
          ) +
          (needsNew
            ? field(
                "Новый демо-пароль",
                input(
                  "pass",
                  "",
                  'type="password" required autocomplete="off"',
                ),
              )
            : "") +
          submit("Подтвердить"),
        action,
      ),
  );
}
document.addEventListener("click", (event) => {
  const b =
    event.target instanceof Element &&
    event.target.closest<HTMLButtonElement>("button[data-act]");
  if (!b) return;
  const a = b.dataset.act,
    v = b.dataset.val || "",
    s = S(sid),
    t = T(v);
  switch (a) {
    case "menu":
      document.body.classList.toggle("menu");
      break;
    case "close":
      close();
      break;
    case "go":
      go(v);
      break;
    case "space":
      if (access(S(v))) go("space", v);
      break;
    case "local":
      go(v, sid);
      break;
    case "view":
      view = v;
      render();
      break;
    case "month":
      month = new Date(month.getFullYear(), month.getMonth() + Number(v), 1);
      results();
      break;
    case "clear":
      q = assigned = when = sort = fromDate = toDate = "";
      tagFilter = [];
      render();
      break;
    case "filters":
      filterDialog();
      break;
    case "newtask":
      editTask();
      break;
    case "task":
      detail(v);
      break;
    case "edit":
      editTask(t);
      break;
    case "claim":
    case "release": {
      if (
        !t ||
        !member(S(t.sid)) ||
        (a === "claim" ? !!t.who : !(t.who === "me" && t.self))
      )
        return;
      t.who = a === "claim" ? "me" : "";
      t.self = a === "claim";
      history(t, t.self ? "Взята в работу" : "Возвращена без исполнителя");
      save();
      render();
      detail(v);
      break;
    }
    case "deleteTask":
      if (t && manage(t))
        confirmAction(
          "Удалить задачу?",
          t.title + ". Восстановить её будет нельзя.",
          "confirmDelete",
          v,
          "Удалить",
        );
      break;
    case "confirmDelete":
      if (t && manage(t)) {
        db.tasks = db.tasks.filter((x) => x.id !== v);
        persist("Задача удалена");
      }
      break;
    case "newspace":
      nameModal("Новое пространство", "newspace");
      break;
    case "rename":
      if (own(s)) nameModal("Название пространства", "rename", s.name);
      break;
    case "accept":
    case "decline": {
      const i = db.inbox.find((i) => i.id === v && i.to === "me");
      if (!i) break;
      db.inbox = db.inbox.filter((x) => x.id !== v);
      if (a === "accept") S(i.sid).members.me = i.role;
      save();
      go(
        a === "accept" ? "space" : "inbox",
        a === "accept" ? i.sid : undefined,
      );
      notify(
        a === "accept" ? "Вы вступили в пространство" : "Приглашение отклонено",
      );
      break;
    }
    case "invite":
      if (own(s))
        modal(
          "Пригласить в команду",
          form(
            "invite",
            field(
              "Имя пользователя",
              input(
                "user",
                "",
                'required maxlength="32" placeholder="Например, marina"',
              ),
            ) +
              field("Будущая роль", select("role", roleOpts, "member")) +
              submit("Отправить приглашение"),
          ),
        );
      break;
    case "cancelInvite":
      if (own(s)) {
        db.inbox = db.inbox.filter(
          (i) => !(i.id === v && i.sid === sid && i.to !== "me"),
        );
        persist("Приглашение отменено");
      }
      break;
    case "memberEdit":
      if (own(s) && v !== "me" && s.members[v])
        modal(
          "Роль · " + who(v),
          form(
            "role",
            field("Роль", select("role", roleOpts, s.members[v])) +
              submit("Применить"),
            v,
          ) +
            '<div class="spacer">' +
            btn("exclude", "Исключить из пространства", v, "btn danger") +
            "</div>",
        );
      break;
    case "exclude":
      if (own(s) && v !== "me")
        confirmAction(
          "Исключить участника?",
          who(v) + " потеряет доступ. Назначенные задачи освободятся.",
          "confirmExclude",
          v,
          "Исключить",
        );
      break;
    case "confirmExclude":
      if (own(s) && v !== "me") {
        freePerson(s, v);
        delete s.members[v];
        persist("Участник исключён");
      }
      break;
    case "confirmGuest":
      if (own(s) && v !== "me") {
        freePerson(s, v);
        s.members[v] = "guest";
        persist("Роль изменена");
      }
      break;
    case "addLabel":
      if (own(s))
        nameModal(
          v === "tags" ? "Новый тег" : "Промежуточный статус",
          "label",
          "",
          v,
        );
      break;
    case "renameLabel": {
      const [k, i] = v.split(":");
      if (k !== "tags" && k !== "stages") break;
      if (own(s)) nameModal("Переименовать", "label", s[k][+i], v);
      break;
    }
    case "moveStage":
      if (own(s) && +v > 1 && +v < s.stages.length - 1) {
        const i = +v;
        [s.stages[i - 1], s.stages[i]] = [s.stages[i], s.stages[i - 1]];
        persist("Порядок обновлён");
      }
      break;
    case "dropLabel": {
      if (!own(s)) break;
      const [k, i] = v.split(":");
      if (k !== "tags" && k !== "stages") break;
      const name = s[k][+i];
      const affected = db.tasks.filter(
        (t) =>
          t.sid === sid &&
          (k === "tags" ? t.tags.includes(name) : t.status === name),
      ).length;
      confirmAction(
        "Удалить «" + name + "»?",
        "Затронуто задач: " +
          affected +
          ". " +
          (k === "tags"
            ? "Метка будет снята."
            : "Задачи перейдут в «" + s.stages[0] + "»."),
        "confirmDropLabel",
        v,
        "Удалить",
      );
      break;
    }
    case "confirmDropLabel": {
      const [k, i] = v.split(":");
      if (k !== "tags" && k !== "stages") break;
      if (
        !own(s) ||
        (k === "stages" && (+i === 0 || +i === s.stages.length - 1))
      )
        break;
      const name = s[k].splice(+i, 1)[0];
      for (const t of db.tasks.filter((t) => t.sid === sid)) {
        if (k === "tags" && t.tags.includes(name)) {
          t.tags = t.tags.filter((x) => x !== name);
          history(t, "Снят тег «" + name + "»");
        }
        if (k === "stages" && t.status === name) {
          t.status = s.stages[0];
          history(t, "Статус изменён на «" + t.status + "»");
        }
      }
      persist("Изменения сохранены");
      break;
    }
    case "leave": {
      const others = Object.entries(s.members).filter(([id]) => id !== "me"),
        last = own(s) && !others.some(([, r]) => r === "owner"),
        candidates = others.filter(([, r]) => r === "member");
      if (last && candidates.length)
        modal(
          "Передать пространство",
          form(
            "leave",
            field(
              "Кому передать владение",
              select(
                "next",
                candidates.map(([id]) => [id, who(id)]),
              ),
            ) + submit("Передать и выйти"),
          ) +
            '<div class="spacer">' +
            btn("dropSpace", "Удалить пространство", "", "btn danger") +
            "</div>",
        );
      else
        confirmAction(
          "Покинуть пространство?",
          last
            ? "После вашего выхода пространство будет удалено."
            : "Ваши назначения освободятся.",
          "confirmLeave",
        );
      break;
    }
    case "confirmLeave":
      leaveSpace(s, "");
      save();
      go("spaces");
      break;
    case "dropSpace":
      if (own(s))
        confirmAction(
          "Удалить пространство?",
          s.name + " и все его задачи будут удалены из этой демоверсии.",
          "confirmDropSpace",
          "",
          "Удалить",
        );
      break;
    case "confirmDropSpace":
      if (own(s)) {
        removeSpace(sid);
        save();
        go("spaces");
      }
      break;
    case "email":
    case "verify":
    case "password":
      accessCode(a);
      break;
    case "clearAvatar":
      db.profile.avatar = "";
      persist("Аватар удалён");
      break;
    case "logout":
      db.signed = false;
      authMode = "login";
      persist();
      break;
    case "authMode":
      authMode = v;
      render();
      break;
    case "dropAccount":
      modal(
        "Удалить демо-аккаунт?",
        form(
          "dropAccount",
          "<p>Вы потеряете доступ ко всем пространствам. Единоличные пространства будут удалены.</p>" +
            field(
              "Демо-пароль",
              input("pass", "", 'type="password" required'),
            ) +
            submit("Удалить аккаунт"),
        ),
      );
      break;
    case "timer":
      timerDialog();
      break;
    case "toggleclock":
      if (focusTimer.end) {
        focusTimer.left = clockRemaining();
        focusTimer.end = 0;
      } else
        focusTimer.end =
          Date.now() + 1000 * (focusTimer.left || focusTimer.seconds);
      timerDialog();
      updateClock();
      break;
    case "resetclock":
      focusTimer.left = focusTimer.seconds;
      focusTimer.end = 0;
      timerDialog();
      updateClock();
      break;
  }
});
$("shade").onclick = () => document.body.classList.remove("menu");
document.addEventListener("keydown", (e) => {
  if (e.key === "Escape") document.body.classList.remove("menu");
});
document.addEventListener("input", (e) => {
  if (!(e.target instanceof HTMLInputElement)) return;
  if (e.target.id === "search") {
    q = e.target.value;
    results();
  }
  if (e.target.id === "spacequery") spaceCards(e.target.value);
});
document.addEventListener("change", (e) => {
  const el = e.target;
  if (!(el instanceof HTMLInputElement || el instanceof HTMLSelectElement))
    return;
  const id = el.id,
    v = el.value;
  if (id === "taskstatus" && moveTask(T(el.dataset.id!), v)) {
    render();
    detail(el.dataset.id!);
  }
  if (id === "avatarfile") {
    const file = el instanceof HTMLInputElement && el.files?.[0];
    if (!file) return;
    if (
      file.size > 700000 ||
      !["image/png", "image/jpeg", "image/webp"].includes(file.type)
    ) {
      notify("Выберите PNG, JPEG или WebP до 700 КБ");
      return;
    }
    const reader = new FileReader();
    reader.onload = () => {
      db.profile.avatar = String(reader.result);
      persist("Аватар обновлён");
    };
    reader.readAsDataURL(file);
  }
  if (id === "statperson") render(v);
  if (id === "draftspace") {
    const f = new FormData(el.form!);
    editTask(null, v, {
      title: String(f.get("title") || ""),
      desc: String(f.get("desc") || ""),
      due: String(f.get("due") || ""),
      priority: String(f.get("priority") || ""),
    });
  }
  if (el.name === "when" && $("rangefields"))
    $("rangefields").style.display = v === "range" ? "grid" : "none";
  if (id === "clockduration") {
    focusTimer = { seconds: +v, left: +v, end: 0 };
    timerDialog();
    updateClock();
  }
});
const initialPass = "demo123";
async function digest(value: string) {
  const bytes = await crypto.subtle.digest(
    "SHA-256",
    new TextEncoder().encode(value),
  );
  return Array.from(new Uint8Array(bytes), (b) =>
    b.toString(16).padStart(2, "0"),
  ).join("");
}
async function validPass(value: string) {
  return db.profile.passHash
    ? db.profile.passHash === (await digest(value))
    : value === initialPass;
}
function archives(): Record<string, DemoStore> {
  try {
    return JSON.parse(localStorage.getItem(key + "-accounts") || "{}");
  } catch {
    return {};
  }
}
function archiveCurrent(accounts: Record<string, DemoStore>) {
  if (!db.deleted) accounts[db.profile.email.toLowerCase()] = db;
  localStorage.setItem(key + "-accounts", JSON.stringify(accounts));
}
function fieldError(f: HTMLFormElement, name: string, msg: string) {
  const el = f.elements.namedItem(name);
  if (!(
    el instanceof HTMLInputElement ||
    el instanceof HTMLSelectElement ||
    el instanceof HTMLTextAreaElement
  ))
    return;
  el.setCustomValidity(msg);
  el.reportValidity();
  el.addEventListener("input", () => el.setCustomValidity(""), { once: true });
}
document.addEventListener("submit", async (e) => {
  const f = e.target;
  if (!(f instanceof HTMLFormElement) || !f.dataset.form) return;
  e.preventDefault();
  const data = new FormData(f),
    g = (k: string) => String(data.get(k) || "").trim(),
    a = f.dataset.form,
    id = f.dataset.id || "",
    s = S(sid);
  if (a === "metrics") {
    try {
      periodBounds(g("period"), g("from"), g("to"));
    } catch (error) {
      return fieldError(
        f,
        "to",
        error instanceof Error ? error.message : "Проверьте даты",
      );
    }
    metricPeriod = g("period");
    metricFrom = g("from");
    metricTo = g("to");
    render(
      document.querySelector<HTMLSelectElement>("#statperson")?.value || "",
    );
    return;
  }
  if (a === "filters") {
    if (g("when") === "range" && g("to") && g("from") > g("to"))
      return fieldError(f, "to", "Конец интервала раньше начала");
    fromDate = g("from");
    toDate = g("to");
    assigned = g("assigned");
    tagFilter = data.getAll("tag").map(String);
    when = g("when");
    sort = g("sort");
    close();
    render();
    return;
  }
  if (a === "task") {
    const old = T(id),
      sp = S(g("sid"));
    if (!member(sp) || (old && !writable(old))) return;
    const title = g("title");
    if (!title) return fieldError(f, "title", "Введите название задачи");
    const t: Task = old || {
      title: "",
      desc: "",
      due: "",
      priority: "Средний",
      tags: [],
      id: uid(),
      sid: sp.id,
      creator: "me",
      self: false,
      edit: false,
      who: "",
      status: g("stage") || sp.stages[0],
      history: [],
    };
    const update: Partial<Task> = {
      title,
      desc: g("desc"),
      due: g("due"),
      priority: g("priority"),
      tags: data.getAll("tag").map(String),
    };
    if (data.has("who")) {
      update.who = g("who");
      if (update.who !== t.who) t.self = false;
    }
    if (!old || manage(old)) update.edit = data.has("edit");
    const changed = (Object.keys(update) as (keyof Task)[]).filter(
      (k) => JSON.stringify(update[k]) !== JSON.stringify(t[k]),
    );
    const labels: Partial<Record<keyof Task, string>> = {
      title: "название",
      desc: "описание",
      due: "срок",
      priority: "приоритет",
      tags: "теги",
      who: "исполнитель",
      edit: "права исполнителя",
    };
    Object.assign(t, update);
    if (!old) db.tasks.unshift(t);
    if (!old || changed.length)
      history(
        t,
        old
          ? "Обновлено: " + changed.map((k) => labels[k]).join(", ")
          : "Создана задача",
      );
    save();
    render();
    detail(t.id);
    notify(old ? "Изменения сохранены" : "Задача создана");
    return;
  }
  if (a === "newspace" || a === "rename") {
    const n = g("value");
    if (!n) return fieldError(f, "value", "Укажите название");
    if (a === "newspace") {
      const sp = space(uid(), n, "owner", "", "#a089d7");
      sp.members = { me: "owner" };
      sp.stages = ["Планы", "Готово"];
      sp.tags = [];
      db.spaces.push(sp);
      save();
      go("space", sp.id);
    } else if (own(s)) {
      s.name = n;
      persist("Название обновлено");
    }
    return;
  }
  if (a === "label" && own(s)) {
    const [k, i] = id.split(":");
    if (k !== "tags" && k !== "stages") return;
    const v = g("value");
    if (
      !v ||
      s[k].some(
        (x, n) => x.toLowerCase() === v.toLowerCase() && n !== Number(i),
      )
    )
      return fieldError(f, "value", "Укажите уникальное название");
    if (i === undefined)
      s[k].splice(k === "stages" ? s[k].length - 1 : s[k].length, 0, v);
    else {
      const before = s[k][+i];
      s[k][+i] = v;
      for (const t of db.tasks.filter((t) => t.sid === sid)) {
        if (k === "tags") t.tags = t.tags.map((x) => (x === before ? v : x));
        if (k === "stages" && t.status === before) t.status = v;
      }
    }
    persist("Сохранено");
    return;
  }
  if (a === "invite" && own(s)) {
    const user = g("user").replace(/^@/, "");
    if (
      !user ||
      user === db.profile.user ||
      s.members[user] ||
      db.inbox.some((i) => i.sid === sid && i.to === user)
    )
      return fieldError(f, "user", "Участник уже здесь или приглашён");
    db.inbox.push({ id: uid(), sid, to: user, role: g("role") });
    persist("Демо-приглашение создано");
    return;
  }
  if (a === "role" && own(s) && id !== "me") {
    const next = g("role");
    if (next === "guest" && s.members[id] !== "guest") {
      const n = db.tasks.filter((t) => t.sid === sid && t.who === id).length;
      confirmAction(
        "Изменить роль на гостя?",
        "Освободится задач: " + n + ".",
        "confirmGuest",
        id,
      );
    } else {
      s.members[id] = next;
      persist("Роль обновлена");
    }
    return;
  }
  if (a === "leave" && own(s) && s.members[g("next")] === "member") {
    leaveSpace(s, g("next"));
    save();
    go("spaces");
    return;
  }
  if (a === "profile") {
    if (!g("name") || !g("user")) return;
    db.profile.name = g("name");
    db.profile.user = g("user");
    persist("Профиль сохранён");
    return;
  }
  if (a === "auth") {
    const email = g("email").toLowerCase(),
      all = archives(),
      same = !db.deleted && db.profile.email.toLowerCase() === email;
    if (authMode === "register") {
      if (same || Object.hasOwn(all, email))
        return fieldError(f, "email", "У этой почты уже есть демо-аккаунт");
      archiveCurrent(all);
      db = seed();
      db.profile = {
        name: g("name"),
        user: email.split("@")[0],
        email,
        verified: false,
        passHash: await digest(g("pass")),
      };
      db.spaces = [];
      db.inbox = [];
      db.tasks = [];
      db.signed = true;
      save();
      go("spaces");
      return;
    }
    const candidate = same ? db : all[email];
    if (!candidate) return fieldError(f, "email", "Демо-аккаунт не найден");
    if (authMode === "restore") {
      if (!same) {
        archiveCurrent(all);
        db = candidate;
        db.signed = false;
      }
      accessCode("restore");
      return;
    }
    const ok = candidate.profile.passHash
      ? candidate.profile.passHash === (await digest(g("pass")))
      : g("pass") === initialPass;
    if (!ok) return fieldError(f, "pass", "Проверьте демо-пароль");
    if (!same) {
      archiveCurrent(all);
      db = candidate;
    }
    db.signed = true;
    save();
    go("spaces");
    return;
  }
  if (a === "code") {
    if (g("code") !== "123456") return;
    if ((id === "email" || id === "password") && !(await validPass(g("old"))))
      return fieldError(f, "old", "Неверный демо-пароль");
    if (id === "email") {
      const all = archives(),
        next = g("email").toLowerCase();
      if (next !== db.profile.email.toLowerCase() && Object.hasOwn(all, next))
        return fieldError(f, "email", "Эта почта занята");
      delete all[db.profile.email.toLowerCase()];
      localStorage.setItem(key + "-accounts", JSON.stringify(all));
      db.profile.email = next;
      db.profile.verified = true;
    }
    if (id === "verify") db.profile.verified = true;
    if (id === "restore" || id === "password")
      db.profile.passHash = await digest(g("pass"));
    authMode = "login";
    persist("Изменения сохранены");
    return;
  }
  if (a === "dropAccount") {
    if (!(await validPass(g("pass"))))
      return fieldError(f, "pass", "Неверный демо-пароль");
    const all = archives();
    delete all[db.profile.email.toLowerCase()];
    localStorage.setItem(key + "-accounts", JSON.stringify(all));
    for (const sp of [...available()]) {
      const other = Object.entries(sp.members).filter(([id]) => id !== "me");
      leaveSpace(
        sp,
        (other.find(([, r]) => r === "member") || other[0] || [])[0],
      );
    }
    db.profile = { name: "", user: "", email: "", verified: false };
    db.deleted = true;
    db.signed = false;
    authMode = "register";
    persist("Демо-аккаунт удалён");
  }
});
setInterval(updateClock, 350);
render();
