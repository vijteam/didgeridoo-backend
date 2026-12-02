import "./styles.css";
import mascot from "./assets/didi.webp";
import { brand } from "./brand";
import {
  ApiError,
  read,
  write,
  pages,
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
  tagFilter = "",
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
const memName = (id: string | null) =>
  members.find((m) => m.userId === id)?.displayName || id || "Свободна";
const myMember = () =>
  members.find(
    (m) => (self?.id && m.userId === self.id) || m.username === self?.username,
  );
const isOwner = () => myMember()?.role === "OWNER";
const isWriter = () => ["OWNER", "MEMBER"].includes(myMember()?.role || "");
const manages = (t: TaskView) =>
  isOwner() || myMember()?.userId === t.creatorId;
const canChange = (t: TaskView) =>
  isWriter() &&
  (manages(t) || !t.assigneeId || t.assigneeId === myMember()?.userId);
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
    ["Пространства", "Все задачи", "Приглашения", "Аккаунт"]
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
  query = whoFilter = tagFilter = sort = selectedMember = from = to = "";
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
    frame(
      heading(
        "Доступные пространства",
        button("new-space", "Создать пространство", "", "btn primary"),
      ) +
        (spaces
          .map((s) => panel(s.name, button("space", "Открыть", s.id)))
          .join("") || empty("Пространств пока нет.")),
    );
    return;
  }
  if (route === "Приглашения") {
    const inbox = await pages<Invitation>("/users/me/invitations");
    frame(invitations(inbox, false));
    return;
  }
  if (route === "Все задачи") {
    await taskPage();
    return;
  }
  if (!space) return;
  await context();
  if (route === "Задачи") {
    await taskPage();
    return;
  }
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
              isOwner() && m.userId !== myMember()?.userId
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
        .filter((m) => isOwner() || m.userId === ownId)
        .map((m): [string, string] => [m.userId, m.displayName]),
    ];
    const filters = form(
      "metrics",
      field("Показатели", select("member", options, selectedMember)) +
        field("С", input("from", "datetime-local", from)) +
        field("До", input("to", "datetime-local", to)),
      "Применить",
    );
    frame(heading("Аналитика") + filters + '<section id="metrics"></section>');
    const range =
      from && to
        ? "?" +
          new URLSearchParams({
            from: new Date(from).toISOString(),
            to: new Date(to).toISOString(),
          })
        : "";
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
    Boolean(space && canChange(t)) +
    '">' +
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
    html(memName(t.assigneeId)) +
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
    heading("Без срока") +
    tasks
      .filter((t) => !t.deadline)
      .map(taskCard)
      .join("")
  );
}
async function taskPage() {
  if (space) await catalogs();
  const params = new URLSearchParams();
  if (query) params.set("q", query);
  if (whoFilter) params.set("assigneeId", whoFilter);
  if (tagFilter) params.set("tagId", tagFilter);
  if (sort) params.set("sort", sort);
  if (view === "Календарь") params.set("view", "CALENDAR");
  tasks = await pages<TaskView>((space ? base() : "") + "/tasks?" + params);
  let result = tasks.map(taskCard).join("") || empty("Задач пока нет.");
  if (space && view === "Доска")
    result =
      '<div class="board" style="--cols:' +
      statuses.length +
      '">' +
      statuses
        .map((s) => {
          const group = tasks.filter((t) => t.statusId === s.id);
          return (
            '<section class="lane" data-stage="' +
            html(s.id) +
            '"><div class="lanehead">' +
            html(s.name) +
            "<span>" +
            group.length +
            "</span></div>" +
            group.map(taskCard).join("") +
            "</section>"
          );
        })
        .join("") +
      "</div>";
  if (view === "Календарь") result = calendar();
  const tools =
    '<div class="tools">' +
    (space ? ["Доска", "Список", "Календарь"] : ["Список", "Календарь"])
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
        select(
          "priority",
          [
            ["LOW", "Низкий"],
            ["MEDIUM", "Средний"],
            ["HIGH", "Высокий"],
            ["URGENT", "Срочный"],
          ],
          t?.priority || "MEDIUM",
        ),
      ) +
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
async function detail(id: string) {
  const row = tasks.find((t) => t.id === id);
  if (!row) return;
  if (space?.id !== row.spaceId) {
    space = await read<SpaceSummary>("/spaces/" + segment(row.spaceId));
    route = "Задачи";
    await show();
  }
  const t = await read<TaskView>(taskUrl(row));
  tasks = tasks.map((x) => (x.id === id ? t : x));
  const changes = await pages<Change>(taskUrl(t) + "/changes");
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
  const assignment = manage
    ? form(
        "assignment",
        field(
          "Исполнитель",
          select(
            "member",
            [
              ["", "Свободна"],
              ...members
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
      panel("Срок", html(dateLabel(t.deadline))) +
      panel("Исполнитель", html(memName(t.assigneeId))) +
      status +
      assignment +
      (isWriter() && !t.assigneeId ? button("claim", "Взять себе", id) : "") +
      (t.assigneeId === myMember()?.userId &&
      t.assignmentSource === "SELF_CLAIM"
        ? button("release", "Вернуть задачу", id)
        : "") +
      (manage ||
      (isWriter() && t.assigneeCanEdit && t.assigneeId === myMember()?.userId)
        ? button("edit-task", "Редактировать", id)
        : "") +
      (manage ? button("delete-task", "Удалить", id, "btn danger") : "") +
      "<details><summary>История (" +
      changes.length +
      ")</summary>" +
      changes
        .map((c) =>
          panel(
            dateLabel(c.createdAt) + " · " + c.kind,
            html(
              Object.entries(c.changedFields)
                .map(
                  ([k, v]) =>
                    k +
                    ": " +
                    JSON.stringify(v.old) +
                    " → " +
                    JSON.stringify(v.new),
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
    case "filters":
      modal(
        "Поиск и фильтры",
        form(
          "filters",
          field("Название или описание", input("query", "search", query)) +
            (space
              ? field(
                  "Исполнитель",
                  select(
                    "who",
                    [
                      ["", "Все"],
                      ...members.map((m): [string, string] => [
                        m.userId,
                        m.displayName,
                      ]),
                    ],
                    whoFilter,
                  ),
                ) +
                field(
                  "Тег",
                  select(
                    "tag",
                    [
                      ["", "Все"],
                      ...tags.map((t): [string, string] => [t.id, t.name]),
                    ],
                    tagFilter,
                  ),
                )
              : "") +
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
    case "claim":
      if (task)
        await reloadAfter(
          write(
            taskUrl(task) + "/claim",
            key === "claim" ? "POST" : "DELETE",
            key === "claim" ? {} : undefined,
          ),
        );
      return;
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
        ) + button("exclude", "Исключить", id, "btn danger"),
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
      if (checked("Удалить? Затронуто задач: " + impact.affectedCount))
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
      modal(
        "Выход из пространства",
        form(
          "leave",
          field(
            "Преемник",
            select("next", [
              ["", "Без передачи"],
              ...successors.map((m): [string, string] => [
                m.userId,
                m.displayName,
              ]),
            ]),
          ) +
            field(
              "Разрешить удаление пространства, если оно останется без владельца",
              '<input type="checkbox" name="delete">',
            ),
          "Покинуть пространство",
        ),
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
      if (
        Boolean(g("from")) !== Boolean(g("to")) ||
        (g("from") && g("from") >= g("to"))
      )
        throw new Error(
          "Укажите обе границы периода в хронологическом порядке.",
        );
      from = g("from");
      to = g("to");
      selectedMember = g("member");
      await show();
      return;
    }
    case "filters":
      query = g("query");
      whoFilter = g("who");
      tagFilter = g("tag");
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
      const allow = data.has("delete");
      if (!checked("Подтвердить выход из пространства?")) return;
      await write(
        base() + "/departures",
        "POST",
        {
          successorId: g("next") || undefined,
          deleteSpace: allow && !g("next"),
          allowAutomaticDeletion: allow,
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
    if (e instanceof ApiError && e.status === 401) signedOut();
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
  if (t && status && t.statusId !== status && canChange(t))
    void run(() =>
      reloadAfter(write(taskUrl(t) + "/status", "PUT", { statusId: status })),
    );
});
void run(start);
