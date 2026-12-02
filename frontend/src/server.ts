import "./styles.css";
import mascot from "./assets/didi.webp";
import { brand } from "./brand";
import {
  ApiError,
  read,
  write,
  pages,
  board,
  type BoardColumn,
  segment,
  type SpaceSummary,
  type Status,
  type Tag,
  type Member,
  type Invitation,
  type TaskView,
  type Analytics,
  type Change,
} from "./api";
import {
  html,
  button,
  field,
  input,
  select,
  form,
  panel,
  empty,
  roleOptions,
  roleName,
  dateLabel,
  localTime,
} from "./live-ui";

import { periodBounds } from "./period";
import { periodFields } from "./live-ui";

const page = document.querySelector<HTMLElement>("#page")!;
const side = document.querySelector<HTMLElement>("#side")!;
const top = document.querySelector<HTMLElement>("#top")!;
const dialog = document.querySelector<HTMLDialogElement>("#dialog")!;
const content = document.querySelector<HTMLElement>("#content")!;
const tabs = ["Задачи", "Участники", "Аналитика", "Настройки"];
let route = "Пространства",
  spaces: SpaceSummary[] = [],
  space: SpaceSummary | null = null,
  statuses: Status[] = [],
  tags: Tag[] = [],
  members: Member[] = [],
  tasks: TaskView[] = [];
let view = "Доска",
  query = "",
  whoFilter = "",
  tagFilter: string[] = [],
  deadlinePeriod = "",
  deadlineStart = "",
  deadlineEnd = "",
  spaceSearch = "",
  metricPeriod = "",
  sort = "",
  month = new Date(),
  selectedMember = "",
  from = "",
  to = "";
let connectionFailed = false;
let self: { username: string; id?: string } | null = null,
  busy = false,
  dragId = "";
const base = () => "/spaces/" + segment(space!.id);
const taskUrl = (t: TaskView) =>
  "/spaces/" + segment(t.spaceId) + "/tasks/" + segment(t.id);
interface SpaceData {
  members: Member[];
  statuses: Status[];
  tags: Tag[];
}
const sourceData = new Map<string, SpaceData>();
function scope(t?: TaskView): SpaceData {
  if (!t || t.spaceId === space?.id) return { members, statuses, tags };
  const source = sourceData.get(t.spaceId);
  if (!source)
    throw new Error("Нет данных исходного пространства. Обновите список.");
  return source;
}
const memName = (id: string | null, t?: TaskView) =>
  scope(t).members.find((m) => m.userId === id)?.displayName ||
  id ||
  "Свободна";
const myMember = (t?: TaskView) =>
  scope(t).members.find(
    (m) => (self?.id && m.userId === self.id) || m.username === self?.username,
  );
const isOwner = (t?: TaskView) => myMember(t)?.role === "OWNER";
const isWriter = (t?: TaskView) =>
  ["OWNER", "MEMBER"].includes(myMember(t)?.role || "");
const manages = (t: TaskView) =>
  isWriter(t) && (isOwner(t) || myMember(t)?.userId === t.creatorId);
const canChange = (t: TaskView) =>
  isWriter(t) &&
  (manages(t) || !t.assigneeId || t.assigneeId === myMember(t)?.userId);
const priorityNames: [string, string][] = [
  ["LOW", "Низкий"],
  ["MEDIUM", "Средний"],
  ["HIGH", "Высокий"],
  ["URGENT", "Срочный"],
];
const priorityLabel = (v: string) =>
  priorityNames.find(([id]) => id === v)?.[1] || v;
const timestamp = (v: string | null) =>
  v
    ? new Date(v).toLocaleString("ru", {
        dateStyle: "short",
        timeStyle: "short",
      })
    : "—";
const nav = (action: string, label: string, id = "", active = false) =>
  button(action, label, id, "nav " + (active ? "active" : ""));
function message(e: unknown) {
  return e instanceof Error ? e.message : String(e);
}
function notice(text: string) {
  document.getElementById("notice")!.textContent = text;
}
function modal(title: string, body: string) {
  content.innerHTML = "<h2>" + html(title) + "</h2>" + body;
  if (!dialog.open) dialog.showModal();
}
function chrome() {
  side.innerHTML =
    brand +
    ["Пространства", "Все задачи", "Мои задачи", "Приглашения", "Аккаунт"]
      .map((r) => nav("route", r, r, route === r))
      .join("") +
    '<div class="section-label">Мои пространства</div>' +
    spaces.map((x) => nav("space", x.name, x.id, space?.id === x.id)).join("") +
    '<div class="foot"><a class="btn" href="?mode=demo">В деморежим</a></div>';
  top.innerHTML =
    '<div class="row">' +
    button("menu", "☰", "", "iconbtn mobile") +
    '<span class="crumb">Сервер / ' +
    html(space?.name || route) +
    "</span></div>" +
    button("refresh", "Обновить");
}
function heading(title: string, actions = "") {
  return (
    '<div class="board-heading"><h2>' +
    html(title) +
    "</h2>" +
    actions +
    "</div>"
  );
}
function frame(body: string) {
  chrome();
  const header = space
    ? '<section class="space-header"><div><h1>' +
      html(space.name) +
      "</h1><p>" +
      html(roleName(myMember()?.role || "")) +
      '</p></div><div class="banner-art"><img class="banner-didi" alt="Диди" src="' +
      mascot +
      '"></div></section><div class="space-tabs"><div class="tabs">' +
      tabs
        .map((r) => button("route", r, r, "tab " + (r === route ? "on" : "")))
        .join("") +
      "</div></div>"
    : "<h1>" + html(route) + "</h1>";
  page.innerHTML = header + body;
}
function loginForm() {
  return form(
    "login",
    field("Почта или имя", input("identifier", "text", "", true)) +
      field("Пароль", input("password", "password", "", true)),
    "Войти",
  );
}
async function context() {
  if (!space) return;
  members = await pages<Member>(base() + "/memberships");
}
function reset() {
  query = whoFilter = sort = selectedMember = from = to = "";
  metricPeriod =
    spaceSearch =
    deadlinePeriod =
    deadlineStart =
    deadlineEnd =
      "";
  tagFilter = [];
  sourceData.clear();
  tasks = [];
  tags = [];
  statuses = [];
  members = [];
  dragId = "";
}
async function show() {
  notice("");
  chrome();
  if (route === "Аккаунт") {
    self = await read("/users/me");
    frame(
      panel(self?.username || "Аккаунт", button("logout", "Выйти")) +
        button("delete-account", "Удалить аккаунт", "", "btn danger"),
    );
    return;
  }
  if (route === "Пространства") {
    spaces = await pages<SpaceSummary>("/spaces");
    const matches = spaceSearch
      ? await pages<SpaceSummary>(
          "/spaces?" + new URLSearchParams({ name: spaceSearch }),
        )
      : spaces;
    frame(
      heading(
        "Доступные пространства",
        button("new-space", "Создать пространство", "", "btn primary"),
      ) +
        form(
          "space-search",
          field("Название пространства", input("name", "search", spaceSearch)),
          "Найти",
        ) +
        (matches
          .map((s) => panel(s.name, button("space", "Открыть", s.id)))
          .join("") ||
          empty(spaceSearch ? "Совпадений нет." : "Пространств пока нет.")),
    );
    return;
  }
  if (route === "Приглашения") {
    const inbox = await pages<Invitation>("/users/me/invitations");
    frame(invitations(inbox, false));
    return;
  }
  if (route === "Все задачи" || route === "Мои задачи") {
    await taskPage();
    return;
  }
  if (!space) return;
  if (route === "Задачи") {
    await taskPage();
    return;
  }
  await context();
  if (route === "Участники") {
    const invites = isOwner()
      ? await pages<Invitation>(base() + "/invitations")
      : [];
    frame(
      heading(
        "Участники",
        isOwner() ? button("invite", "Пригласить", "", "btn primary") : "",
      ) +
        members
          .map((m) =>
            panel(
              m.displayName + " · " + roleName(m.role),
              isOwner() &&
                (m.userId !== myMember()?.userId ||
                  members.filter((x) => x.role === "OWNER").length > 1)
                ? button("member", "Управлять", m.userId)
                : "",
            ),
          )
          .join("") +
        (isOwner() ? heading("Приглашения") + invitations(invites, true) : ""),
    );
    return;
  }
  if (route === "Аналитика") {
    const ownId = myMember()?.userId;
    const options: [string, string][] = [
      ["", "Вся команда"],
      ...members
        .filter((m) => m.role !== "GUEST" && (isOwner() || m.userId === ownId))
        .map((m): [string, string] => [m.userId, m.displayName]),
    ];
    if (!options.some(([id]) => id === selectedMember)) selectedMember = "";
    const filters = form(
      "metrics",
      field("Показатели", select("member", options, selectedMember)) +
        periodFields(metricPeriod, from, to),
      "Применить",
    );
    frame(heading("Аналитика") + filters + '<section id="metrics"></section>');
    const bounds = periodBounds(metricPeriod, from, to);
    const range = bounds ? "?" + new URLSearchParams(bounds) : "";
    const m = await read<Analytics>(
      base() +
        (selectedMember ? "/memberships/" + segment(selectedMember) : "") +
        "/analytics" +
        range,
    );
    document.getElementById("metrics")!.innerHTML =
      heading("Результат") +
      panel("Всего задач: " + m.total) +
      panel("Просрочено: " + m.overdue) +
      heading("По статусам сейчас") +
      m.statuses.map((item) => panel(item.name, String(item.count))).join("");
    return;
  }
  await catalogs();
  const section = (
    kind: "statuses" | "tags",
    label: string,
    list: (Tag | Status)[],
  ) =>
    heading(label, isOwner() ? button("catalog-add", "Добавить", kind) : "") +
    list
      .map((x, i) =>
        panel(
          x.name,
          isOwner()
            ? button("catalog-edit", "Название", kind + "/" + x.id) +
                (kind === "tags" || (i > 0 && i < list.length - 1)
                  ? button("catalog-delete", "Удалить", kind + "/" + x.id)
                  : "") +
                (kind === "statuses" && i > 1 && i < list.length - 1
                  ? button("stage-up", "Выше", x.id)
                  : "")
            : "",
        ),
      )
      .join("");
  frame(
    heading("Пространство") +
      panel(space.name, isOwner() ? button("rename", "Переименовать") : "") +
      section("statuses", "Статусы", statuses) +
      section("tags", "Теги", tags) +
      heading("Участие") +
      button("leave", "Покинуть пространство") +
      (isOwner()
        ? button("delete-space", "Удалить пространство", "", "btn danger")
        : ""),
  );
}
function invitations(items: Invitation[], outgoing: boolean) {
  return (
    items
      .map((i) =>
        panel(
          i.spaceName +
            (outgoing && i.inviteeId ? " · " + memName(i.inviteeId) : "") +
            " · " +
            roleName(i.role) +
            " · " +
            ({
              PENDING: "Ожидает",
              ACCEPTED: "Принято",
              DECLINED: "Отклонено",
              CANCELLED: "Отменено",
            }[i.state] || i.state),
          i.state === "PENDING"
            ? outgoing
              ? button("decide", "Отменить", i.id + "/CANCELLED")
              : button("decide", "Принять", i.id + "/ACCEPTED") +
                button("decide", "Отклонить", i.id + "/DECLINED")
            : "",
        ),
      )
      .join("") || empty("Приглашений пока нет.")
  );
}
async function catalogs() {
  [statuses, tags] = await Promise.all([
    read<Status[]>(base() + "/statuses"),
    read<Tag[]>(base() + "/tags"),
  ]);
  statuses.sort((a, b) => a.position - b.position);
}
function taskCard(t: TaskView) {
  const { statuses, tags } = scope(t);
  const stage = statuses.find((x) => x.id === t.statusId);
  const late =
    t.deadline &&
    new Date(t.deadline) < new Date() &&
    stage &&
    stage.kind !== "FINAL";
  return (
    '<button class="task" data-action="task" data-id="' +
    html(t.id) +
    '" draggable="' +
    canChange(t) +
    '">' +
    (!space
      ? '<span class="tag">' +
        html(spaces.find((s) => s.id === t.spaceId)?.name) +
        "</span> "
      : "") +
    (t.tagIds || [])
      .map(
        (id) =>
          '<span class="tag">' +
          html(tags.find((x) => x.id === id)?.name || id) +
          "</span>",
      )
      .join(" ") +
    "<h3>" +
    html(t.title) +
    '</h3><div class="taskfoot"><span class="due ' +
    (late ? "overdue" : "") +
    '">' +
    html(dateLabel(t.deadline)) +
    "</span><span>" +
    html(memName(t.assigneeId, t)) +
    "</span></div></button>"
  );
}
function calendar() {
  const year = month.getFullYear(),
    m = month.getMonth(),
    off = (new Date(year, m, 1).getDay() + 6) % 7;
  return (
    heading(
      month.toLocaleDateString("ru", { month: "long", year: "numeric" }),
      button("month", "←", "-1") + button("month", "→", "1"),
    ) +
    '<div class="calendar">' +
    ["Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"]
      .map((x) => '<div class="weekday">' + x + "</div>")
      .join("") +
    "<div></div>".repeat(off) +
    Array.from(
      { length: new Date(year, m + 1, 0).getDate() },
      (_, i) =>
        '<div class="day">' +
        (i + 1) +
        tasks
          .filter(
            (t) =>
              t.deadline &&
              new Date(t.deadline).toDateString() ===
                new Date(year, m, i + 1).toDateString(),
          )
          .map((t) => button("task", t.title, t.id))
          .join("") +
        "</div>",
    ).join("") +
    "</div>" +
    (tasks.some((t) => !t.deadline)
      ? heading("Без срока") +
        tasks
          .filter((t) => !t.deadline)
          .map(taskCard)
          .join("")
      : "")
  );
}
const lostAccess = (error: unknown) =>
  error instanceof ApiError && (error.status === 403 || error.status === 404);
async function currentUserId() {
  if (!self || self.id) return self?.id;
  for (const s of spaces) {
    try {
      const roster = await pages<Member>(
        "/spaces/" + segment(s.id) + "/memberships",
      );
      const actor = roster.find((m) => m.username === self?.username);
      if (actor) return (self.id = actor.userId);
    } catch (error) {
      if (!lostAccess(error)) throw error;
    }
  }
}
async function loadSources() {
  sourceData.clear();
  for (let i = 0; i < spaces.length; i += 4) {
    await Promise.all(
      spaces.slice(i, i + 4).map(async (s) => {
        const prefix = "/spaces/" + segment(s.id);
        try {
          const [members, statuses, tags] = await Promise.all([
            pages<Member>(prefix + "/memberships"),
            read<Status[]>(prefix + "/statuses"),
            read<Tag[]>(prefix + "/tags"),
          ]);
          sourceData.set(s.id, {
            members,
            statuses: statuses.sort((a, b) => a.position - b.position),
            tags,
          });
        } catch (error) {
          if (!lostAccess(error)) throw error;
        }
      }),
    );
  }
}
function lanes(columns: BoardColumn[]) {
  const byId = new Map(tasks.map((t) => [t.id, t]));
  return (
    '<div class="board" style="--cols:' +
    columns.length +
    '">' +
    columns
      .map((c) => {
        const group = c.taskIds
          .map((id) => byId.get(id))
          .filter((t): t is TaskView => !!t);
        return (
          '<section class="lane" data-stage="' +
          html(c.key) +
          '"><div class="lanehead">' +
          html(c.name) +
          "<span>" +
          group.length +
          "</span></div>" +
          group.map(taskCard).join("") +
          "</section>"
        );
      })
      .join("") +
    "</div>"
  );
}
async function taskPage(retried = false) {
  if (space) await catalogs();
  else spaces = await pages<SpaceSummary>("/spaces");
  const params = new URLSearchParams();
  if (query) params.set("q", query);
  const mine = route === "Мои задачи";
  const assignee = mine ? await currentUserId() : whoFilter;
  if (assignee) params.set("assigneeId", assignee);
  if (tagFilter.length) params.set("tagIds", tagFilter.join(","));
  if (deadlinePeriod === "RANGE") {
    const bounds = periodBounds(deadlinePeriod, deadlineStart, deadlineEnd)!;
    params.set("deadlineFrom", bounds.from);
    params.set("deadlineUntil", bounds.to);
  } else if (deadlinePeriod) {
    params.set("deadlinePeriod", deadlinePeriod);
    params.set("zoneId", Intl.DateTimeFormat().resolvedOptions().timeZone);
  }
  if (sort) params.set("sort", sort);
  if (view === "Календарь") params.set("view", "CALENDAR");
  if (view === "Доска" && !space) params.set("view", "KANBAN");
  const url = (space ? base() : "") + "/tasks?" + params;
  let columns: BoardColumn[] = [];
  if (mine && !assignee) tasks = [];
  else if (!space && view === "Доска") {
    const data = await board(url);
    tasks = data.items;
    columns = data.columns;
  } else {
    tasks = await pages<TaskView>(url);
    if (view === "Доска")
      columns = statuses.map((s) => ({
        key: s.id,
        name: s.name,
        taskIds: tasks.filter((t) => t.statusId === s.id).map((t) => t.id),
      }));
  }
  if (!space) {
    // The accessible set can change while tasks are read one page at a time.
    const latest = await pages<SpaceSummary>("/spaces");
    const allowed = new Set(latest.map((s) => s.id));
    const changed =
      latest.length !== spaces.length || spaces.some((s) => !allowed.has(s.id));
    spaces = latest;
    if (changed && !retried) return taskPage(true);
    // Membership IDs can stay the same while the viewer's role changes.
    await loadSources();
    tasks = tasks.filter((t) => sourceData.has(t.spaceId));
  } else {
    await context();
  }
  let result = tasks.map(taskCard).join("") || empty("Задач пока нет.");
  if (view === "Доска" && columns.length) result = lanes(columns);
  if (view === "Календарь") result = calendar();
  const tools =
    '<div class="tools">' +
    ["Доска", "Список", "Календарь"]
      .map((v) => button("view", v, v, "tab " + (view === v ? "on" : "")))
      .join("") +
    button("filters", "Поиск и фильтры") +
    "</div>";
  frame(
    heading(
      space ? "Задачи команды" : "Задачи",
      space && isWriter()
        ? button("new-task", "Создать задачу", "", "btn primary")
        : "",
    ) +
      tools +
      result,
  );
}
function taskForm(t?: TaskView) {
  const { tags, statuses, members } = scope(t);
  const tagFields = tags
    .map((x) =>
      field(
        x.name,
        '<input type="checkbox" name="tag" value="' +
          html(x.id) +
          '" ' +
          (t?.tagIds?.includes(x.id) ? "checked" : "") +
          ">",
      ),
    )
    .join("");
  return form(
    "save-task",
    field("Название", input("title", "text", t?.title, true)) +
      field(
        "Описание",
        '<textarea name="description">' + html(t?.description) + "</textarea>",
      ) +
      field(
        "Срок",
        input("deadline", "datetime-local", localTime(t?.deadline || null)),
      ) +
      field(
        "Приоритет",
        select("priority", priorityNames, t?.priority || "MEDIUM"),
      ) +
      (!t
        ? field(
            "Статус",
            select(
              "status",
              statuses.map((s) => [s.id, s.name]),
            ),
          ) +
          field(
            "Исполнитель",
            select("assignee", [
              ["", "Свободна"],
              ...members
                .filter(
                  (m) =>
                    m.role !== "GUEST" &&
                    (isOwner() || m.userId === myMember()?.userId),
                )
                .map((m): [string, string] => [m.userId, m.displayName]),
            ]),
          )
        : "") +
      tagFields +
      (!t || manages(t)
        ? field(
            "Исполнитель может редактировать",
            '<input type="checkbox" name="edit" ' +
              (t?.assigneeCanEdit ? "checked" : "") +
              ">",
          )
        : ""),
    "Сохранить",
    t?.id,
  );
}
const historyLabels: Record<string, string> = {
  title: "Название",
  description: "Описание",
  deadline: "Срок",
  priority: "Приоритет",
  statusId: "Статус",
  assigneeId: "Исполнитель",
  creatorId: "Автор",
  assigneeCanEdit: "Исполнитель может редактировать",
  assignmentSource: "Назначение",
};
const historyField = (key: string) =>
  key.startsWith("tags.") ? "Тег" : historyLabels[key] || key;
function historyValue(key: string, value: unknown, t: TaskView) {
  if (value == null) return "—";
  if (typeof value === "boolean") return value ? "Да" : "Нет";
  const v = String(value);
  if (key === "statusId")
    return scope(t).statuses.find((s) => s.id === v)?.name || v;
  if (key === "assigneeId" || key === "creatorId") return memName(v, t);
  if (key === "priority") return priorityLabel(v);
  if (key === "deadline") return timestamp(v);
  if (key === "assignmentSource")
    return v === "SELF_CLAIM" ? "Взята самостоятельно" : "Назначена напрямую";
  return v;
}
async function detail(id: string) {
  const row = tasks.find((t) => t.id === id);
  if (!row) return;
  const t = await read<TaskView>(taskUrl(row));
  tasks = tasks.map((x) => (x.id === id ? t : x));
  const changes = await pages<Change>(taskUrl(t) + "/changes");
  const source = scope(t);
  const roster = await pages<Member>(
    "/spaces/" + segment(t.spaceId) + "/memberships",
  );
  if (space) members = roster;
  else source.members = roster;
  const { statuses, members: taskMembers, tags } = scope(t);
  const status = canChange(t)
    ? form(
        "status",
        field(
          "Статус",
          select(
            "status",
            statuses.map((s) => [s.id, s.name]),
            t.statusId,
          ),
        ),
        "Изменить статус",
        t.id,
      )
    : panel("Статус", html(statuses.find((s) => s.id === t.statusId)?.name));
  const manage = manages(t);
  const assignment = isOwner(t)
    ? form(
        "assignment",
        field(
          "Исполнитель",
          select(
            "member",
            [
              ["", "Свободна"],
              ...taskMembers
                .filter((m) => m.role !== "GUEST")
                .map((m): [string, string] => [m.userId, m.displayName]),
            ],
            t.assigneeId || "",
          ),
        ),
        "Сохранить назначение",
        id,
      )
    : "";
  modal(
    t.title,
    "<p>" +
      html(t.description) +
      "</p>" +
      panel(
        "Пространство",
        html(spaces.find((s) => s.id === t.spaceId)?.name),
      ) +
      panel(
        "Автор",
        html(t.creatorId ? memName(t.creatorId, t) : "Удалённый пользователь"),
      ) +
      panel("Приоритет", html(priorityLabel(t.priority))) +
      panel(
        "Теги",
        html(
          t.tagIds
            ?.map((id) => tags.find((tag) => tag.id === id)?.name || id)
            .join(", ") || "Без тегов",
        ),
      ) +
      panel("Срок", html(t.deadline ? timestamp(t.deadline) : "Без срока")) +
      panel("Создана", html(timestamp(t.createdAt))) +
      panel("Обновлена", html(timestamp(t.updatedAt))) +
      panel("Исполнитель", html(memName(t.assigneeId, t))) +
      (t.assignmentSource
        ? panel(
            "Назначение",
            t.assignmentSource === "SELF_CLAIM"
              ? "Взята самостоятельно"
              : "Назначена напрямую",
          )
        : "") +
      status +
      assignment +
      (isWriter(t) && !t.assigneeId ? button("claim", "Взять себе", id) : "") +
      (isWriter(t) &&
      t.assigneeId === myMember(t)?.userId &&
      t.assignmentSource === "SELF_CLAIM"
        ? button("release", "Вернуть задачу", id)
        : "") +
      (manage ||
      (isWriter(t) && t.assigneeCanEdit && t.assigneeId === myMember(t)?.userId)
        ? button("edit-task", "Редактировать", id)
        : "") +
      (manage ? button("delete-task", "Удалить", id, "btn danger") : "") +
      "<details><summary>История (" +
      changes.length +
      ")</summary>" +
      changes
        .map((c) =>
          panel(
            timestamp(c.createdAt) +
              " · " +
              (c.actorId ? memName(c.actorId, t) : "Автор недоступен") +
              " · " +
              (c.kind === "CREATED"
                ? "Создание"
                : c.kind === "UPDATED"
                  ? "Изменение"
                  : c.kind),
            html(
              Object.entries(c.changedFields)
                .map(
                  ([k, v]) =>
                    historyField(k) +
                    " · " +
                    historyValue(k, v.old, t) +
                    " → " +
                    historyValue(k, v.new, t),
                )
                .join(", "),
            ),
          ),
        )
        .join("") +
      "</details>",
  );
}

async function reloadAfter(perform: Promise<unknown>) {
  await perform;
  dialog.close();
  await show();
}
function setRoute(next: string) {
  reset();
  route = next;
  if (!tabs.includes(next)) {
    space = null;
    view = "Список";
  }
  document.body.classList.remove("menu");
}
async function openSpace(id: string) {
  const next = await read<SpaceSummary>("/spaces/" + segment(id));
  setRoute("Задачи");
  space = next;
  view = "Доска";
  await show();
}
const checked = (question: string) => window.confirm(question);
async function action(key: string, id: string) {
  const task = tasks.find((t) => t.id === id);
  switch (key) {
    case "menu":
      document.body.classList.toggle("menu");
      return;
    case "refresh":
      if (connectionFailed) await start();
      else await show();
      return;
    case "route":
      setRoute(id);
      frame(empty("Загрузка…"));
      await show();
      return;
    case "space":
      await openSpace(id);
      return;
    case "view":
      view = id;
      await show();
      return;
    case "month":
      month = new Date(month.getFullYear(), month.getMonth() + Number(id), 1);
      await show();
      return;
    case "filters": {
      const sources = space ? [[space.id, scope()] as const] : [...sourceData];
      const people = new Map(
        sources.flatMap(([, s]) =>
          s.members
            .filter((m) => m.role !== "GUEST")
            .map((m) => [m.userId, m.displayName] as const),
        ),
      );
      const choices = sources.flatMap(([id, s]) =>
        s.tags.map((tag) => {
          const name = space
            ? tag.name
            : (spaces.find((s) => s.id === id)?.name || "") + " · " + tag.name;
          return field(
            name,
            '<input type="checkbox" name="tag" value="' +
              html(tag.id) +
              '"' +
              (tagFilter.includes(tag.id) ? " checked" : "") +
              ">",
          );
        }),
      );
      modal(
        "Поиск и фильтры",
        form(
          "filters",
          field("Название или описание", input("query", "search", query)) +
            (route === "Мои задачи"
              ? ""
              : field(
                  "Исполнитель",
                  select("who", [["", "Все"], ...people], whoFilter),
                )) +
            (choices.length
              ? "<fieldset><legend>Теги</legend>" +
                choices.join("") +
                "</fieldset>"
              : "") +
            periodFields(deadlinePeriod, deadlineStart, deadlineEnd) +
            field(
              "Сортировка",
              select(
                "sort",
                [
                  ["", "По умолчанию"],
                  ["DEADLINE", "По сроку"],
                  ["STATUS", "По статусу"],
                ],
                sort,
              ),
            ),
          "Применить",
        ),
      );
      return;
    }
    case "new-space":
    case "rename":
      modal(
        "Название пространства",
        form(
          key,
          field(
            "Название",
            input("name", "text", key === "rename" ? space!.name : "", true),
          ),
          "Сохранить",
        ),
      );
      return;
    case "new-task":
      modal("Новая задача", taskForm());
      return;
    case "task":
      await detail(id);
      return;
    case "edit-task":
      if (task) modal("Редактировать задачу", taskForm(task));
      return;
    case "release":
    case "claim": {
      if (!task) return;
      try {
        await write(
          taskUrl(task) + "/claim",
          key === "claim" ? "POST" : "DELETE",
          key === "claim" ? {} : undefined,
        );
      } catch (error) {
        if (!(
          error instanceof ApiError &&
          error.status === 409 &&
          key === "claim"
        ))
          throw error;
        await detail(id);
        const latest = tasks.find((t) => t.id === id);
        if (!latest?.assigneeId) throw error;
        throw new Error(
          "Задачу уже взял другой участник · " +
            memName(latest.assigneeId, latest),
        );
      }
      dialog.close();
      await show();
      return;
    }
    case "delete-task":
      if (task && checked("Удалить задачу «" + task.title + "» и её историю?"))
        await reloadAfter(write(taskUrl(task) + "?confirm=true", "DELETE"));
      return;
    case "invite":
      modal(
        "Пригласить участника",
        form(
          "invite",
          field("Имя пользователя", input("username", "text", "", true)) +
            field("Роль", select("role", roleOptions, "MEMBER")),
          "Пригласить",
        ),
      );
      return;
    case "decide": {
      const [invite, decision] = id.split("/");
      const current = await read<Invitation>("/invitations/" + segment(invite));
      if (current.state !== "PENDING")
        throw new Error("Приглашение уже обработано. Обновите список.");
      await write("/invitations/" + segment(invite), "PATCH", { decision });
      spaces = await pages("/spaces");
      await show();
      return;
    }
    case "member": {
      const m = members.find((x) => x.userId === id)!;
      modal(
        m.displayName,
        form(
          "role",
          field("Роль", select("role", roleOptions, m.role)),
          "Сохранить",
          id,
        ) +
          (id !== myMember()?.userId
            ? button("exclude", "Исключить", id, "btn danger")
            : ""),
      );
      return;
    }
    case "exclude": {
      const m = members.find((x) => x.userId === id)!;
      const path = base() + "/memberships/" + segment(id);
      const impact = await read<{ affectedCount: number }>(
        path + "/assignment-impact",
      );
      if (
        checked(
          "Исключить " +
            m.displayName +
            "? Назначенных задач: " +
            impact.affectedCount,
        )
      )
        await reloadAfter(write(path, "DELETE"));
      return;
    }
    case "catalog-edit":
    case "catalog-add": {
      const [kind, item] = id.split("/");
      const list = kind === "tags" ? tags : statuses;
      modal(
        kind === "tags" ? "Тег" : "Статус",
        form(
          "catalog",
          field(
            "Название",
            input("name", "text", list.find((x) => x.id === item)?.name, true),
          ),
          "Сохранить",
          id,
        ),
      );
      return;
    }
    case "catalog-delete": {
      const [kind, item] = id.split("/");
      const path = base() + "/" + kind + "/" + segment(item);
      const impact = await read<{ affectedCount: number }>(
        path + "/deletion-impact",
      );
      const effect =
        kind === "statuses"
          ? "Задачи перейдут в «" +
            statuses.find((s) => s.kind === "INITIAL")?.name +
            "»."
          : "Тег будет снят с задач.";
      if (
        checked(
          "Удалить? Затронуто задач: " + impact.affectedCount + ". " + effect,
        )
      )
        await reloadAfter(
          write(path + "?affectedCount=" + impact.affectedCount, "DELETE"),
        );
      return;
    }
    case "stage-up": {
      const order = statuses.map((s) => s.id);
      const i = order.indexOf(id);
      if (i < 2 || i === order.length - 1) return;
      [order[i], order[i - 1]] = [order[i - 1], order[i]];
      await reloadAfter(
        write(base() + "/status-order", "PUT", { orderedIds: order }),
      );
      return;
    }
    case "leave": {
      const successors = members.filter(
        (m) => m.role === "MEMBER" && m.userId !== myMember()?.userId,
      );
      const lastOwner =
        isOwner() && members.filter((m) => m.role === "OWNER").length === 1;
      let decision =
        "<p>После выхода ваши задачи останутся в пространстве без исполнителя.</p>";
      if (lastOwner && successors.length) {
        decision = field(
          "После выхода",
          select("next", [
            ["", "Выберите действие"],
            ...successors.map((m): [string, string] => [
              m.userId,
              "Передать владение · " + m.displayName,
            ]),
            ["delete", "Удалить пространство и все его задачи"],
          ]),
        );
      } else if (lastOwner) {
        decision = field(
          "Я понимаю, что пространство и все его задачи будут удалены",
          '<input type="checkbox" name="autoDelete" required>',
        );
      }
      modal(
        "Выход из пространства",
        form("leave", decision, "Покинуть пространство"),
      );
      return;
    }
    case "delete-space":
      if (
        checked("Удалить «" + space!.name + "» вместе с задачами и историей?")
      ) {
        await write(base() + "?confirmed=true", "DELETE");
        setRoute("Пространства");
        await show();
      }
      return;
    case "delete-account":
      modal(
        "Удаление аккаунта",
        form(
          key,
          "<p>Назначения будут сняты. Владение пространствами перейдёт участникам согласно правилам сервера. Удаление необратимо.</p>" +
            field("Текущий пароль", input("password", "password", "", true)),
          "Удалить аккаунт",
        ),
      );
      return;
    case "logout":
      await write("/auth/logout", "POST");
      signedOut();
      return;
  }
}
function signedOut() {
  reset();
  connectionFailed = false;
  spaces = [];
  self = space = null;
  route = "Аккаунт";
  dialog.close();
  frame(loginForm());
}
function requestKey(f: HTMLFormElement) {
  return (f.dataset.requestKey ||= crypto.randomUUID());
}
document.addEventListener("input", (event) => {
  const el = event.target;
  if (el instanceof HTMLElement) {
    const f = el.closest("form");
    if (f) delete f.dataset.requestKey;
  }
});
async function submit(f: HTMLFormElement) {
  const data = new FormData(f);
  const g = (k: string) => String(data.get(k) ?? "");
  const id = f.dataset.id || "";
  const task = tasks.find((t) => t.id === id);
  switch (f.dataset.form) {
    case "login":
      await write("/auth/login", "POST", {
        identifier: g("identifier"),
        password: g("password"),
      });
      await start();
      return;
    case "delete-account":
      if (checked("Окончательно удалить свой аккаунт?")) {
        await write("/users/me/deletion", "POST", { password: g("password") });
        signedOut();
      }
      return;
    case "space-search":
      spaceSearch = g("name").trim();
      await show();
      return;
    case "new-space": {
      const s = await write<SpaceSummary>(
        "/spaces",
        "POST",
        { name: g("name") },
        requestKey(f),
      );
      dialog.close();
      setRoute("Пространства");
      await show();
      await openSpace(s.id);
      return;
    }
    case "rename": {
      space = await write<SpaceSummary>(base(), "PATCH", { name: g("name") });
      spaces = spaces.map((s) => (s.id === space!.id ? space! : s));
      dialog.close();
      await show();
      return;
    }
    case "save-task": {
      const deadline = g("deadline");
      const body = {
        title: g("title"),
        description: g("description") || null,
        deadline: deadline ? new Date(deadline).toISOString() : null,
        priority: g("priority"),
        ...(!task
          ? {
              statusId: g("status") || undefined,
              assigneeId: g("assignee") || undefined,
            }
          : {}),
        tagIds: data.getAll("tag").map(String),
        ...(!task || manages(task)
          ? { assigneeCanEdit: data.has("edit") }
          : {}),
      };
      await reloadAfter(
        write(
          task ? taskUrl(task) : base() + "/tasks",
          task ? "PATCH" : "POST",
          body,
        ),
      );
      return;
    }
    case "status":
      if (task)
        await reloadAfter(
          write(taskUrl(task) + "/status", "PUT", { statusId: g("status") }),
        );
      return;
    case "assignment":
      if (task)
        await reloadAfter(
          write(
            taskUrl(task) + "/assignment",
            g("member") ? "PUT" : "DELETE",
            g("member") ? { assigneeId: g("member") } : undefined,
          ),
        );
      return;
    case "invite":
      await reloadAfter(
        write(
          base() + "/invitations",
          "POST",
          { username: g("username"), role: g("role") },
          requestKey(f),
        ),
      );
      return;
    case "metrics": {
      periodBounds(g("period"), g("from"), g("to"));
      metricPeriod = g("period");
      from = g("from");
      to = g("to");
      selectedMember = g("member");
      await show();
      return;
    }
    case "filters":
      periodBounds(g("period"), g("from"), g("to"));
      deadlinePeriod = g("period");
      deadlineStart = g("from");
      deadlineEnd = g("to");
      query = g("query").trim();
      whoFilter = g("who");
      tagFilter = data.getAll("tag").map(String);
      sort = g("sort");
      dialog.close();
      await show();
      return;
    case "role": {
      const path = base() + "/memberships/" + segment(id);
      const role = g("role");
      let affectedCount: number | undefined;
      if (role === "GUEST") {
        ({ affectedCount } = await read<{ affectedCount: number }>(
          path + "/assignment-impact",
        ));
        if (
          !checked("Сменить роль на гостя? Освободится задач: " + affectedCount)
        )
          return;
      }
      await reloadAfter(write(path, "PATCH", { role, affectedCount }));
      return;
    }
    case "catalog": {
      const [kind, item] = id.split("/");
      await reloadAfter(
        write(
          base() + "/" + kind + (item ? "/" + segment(item) : ""),
          item ? "PATCH" : "POST",
          { name: g("name") },
        ),
      );
      return;
    }
    case "leave": {
      const next = g("next");
      if (data.has("next") && !next)
        throw new Error("Выберите преемника или удаление пространства.");
      const remove = next === "delete" || data.has("autoDelete");
      if (
        !checked(
          remove
            ? "Удалить пространство вместе со всеми задачами и историей?"
            : "Подтвердить выход из пространства?",
        )
      )
        return;
      await write(
        base() + "/departures",
        "POST",
        {
          successorId: next && next !== "delete" ? next : undefined,
          deleteSpace: next === "delete",
          allowAutomaticDeletion: data.has("autoDelete"),
        },
        requestKey(f),
      );
      dialog.close();
      setRoute("Пространства");
      await show();
      return;
    }
  }
}
async function run(fn: () => Promise<void>) {
  if (busy) return;
  busy = true;
  document.body.setAttribute("aria-busy", "true");
  notice("");
  try {
    await fn();
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) {
      signedOut();
      notice(message(e));
      return;
    }
    if (lostAccess(e) && self) {
      dialog.close();
      content.replaceChildren();
      spaces = [];
      setRoute("Пространства");
      frame(empty("Обновляем доступные пространства…"));
      try {
        await show();
      } catch (recovery) {
        if (recovery instanceof ApiError && recovery.status === 401)
          signedOut();
        else frame(empty("Не удалось загрузить доступные пространства."));
      }
      notice(message(e));
      return;
    }
    if (dialog.open) {
      let error = content.querySelector<HTMLElement>("[role=alert]");
      if (!error) {
        error = document.createElement("p");
        error.setAttribute("role", "alert");
        content.prepend(error);
      }
      error.textContent = message(e);
    } else {
      if (page.textContent?.includes("Загрузка…") || !page.innerHTML)
        frame(empty("Не удалось загрузить данные."));
      notice(message(e));
    }
  } finally {
    busy = false;
    document.body.removeAttribute("aria-busy");
  }
}
async function start() {
  setRoute("Пространства");
  space = null;
  frame(empty("Подключение к серверу…"));
  connectionFailed = true;
  try {
    self = await read("/users/me");
    await show();
    connectionFailed = false;
  } catch (error) {
    frame(
      empty(
        "Подключение не установлено. Проверьте доступность backend или откройте деморежим.",
      ) + '<a class="btn" href="?mode=demo">Открыть демо</a>',
    );
    throw error;
  }
}
document.addEventListener("click", (e) => {
  if (!(e.target instanceof Element)) return;
  if (e.target.closest("[data-act=close]")) {
    dialog.close();
    return;
  }
  if (e.target.id === "shade") {
    document.body.classList.remove("menu");
    return;
  }
  const b = e.target.closest<HTMLElement>("[data-action]");
  if (b) void run(() => action(b.dataset.action!, b.dataset.id || ""));
});
document.addEventListener("submit", (e) => {
  if (e.target instanceof HTMLFormElement) {
    e.preventDefault();
    const f = e.target;
    void run(() => submit(f));
  }
});
page.addEventListener("dragstart", (e) => {
  const el =
    e.target instanceof Element
      ? e.target.closest<HTMLElement>(".task[draggable=true]")
      : null;
  if (el && e.dataTransfer) {
    dragId = el.dataset.id!;
    e.dataTransfer.setData("text/plain", dragId);
    e.dataTransfer.effectAllowed = "move";
  }
});
page.addEventListener("dragover", (e) => {
  if (dragId && e.target instanceof Element && e.target.closest("[data-stage]"))
    e.preventDefault();
});
page.addEventListener("dragend", () => {
  dragId = "";
});
page.addEventListener("drop", (e) => {
  e.preventDefault();
  const t = tasks.find((t) => t.id === dragId);
  dragId = "";
  const status =
    e.target instanceof Element
      ? e.target.closest<HTMLElement>("[data-stage]")?.dataset.stage
      : null;
  if (!t || !status || !canChange(t)) return;
  const stages = scope(t).statuses;
  const current = stages.find((s) => s.id === t.statusId);
  if (!current) return;
  if (!space && (current.kind === "FINAL" ? "DONE" : "OPEN") === status) return;
  const destination = space
    ? stages.find((s) => s.id === status)
    : stages.find((s) => s.kind === (status === "DONE" ? "FINAL" : "INITIAL"));
  if (destination && destination.id !== t.statusId)
    void run(() =>
      reloadAfter(
        write(taskUrl(t) + "/status", "PUT", { statusId: destination.id }),
      ),
    );
});
void run(start);
