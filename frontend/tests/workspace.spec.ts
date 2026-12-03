import { expect, test, type Page } from "@playwright/test";
import { periodBounds } from "../src/period";

const studio = { id: "studio", name: "Студия" };
const archive = { id: "archive", name: "Архив" };
const stamp = "2026-09-06T15:00:00Z";
const row = (n: number) => ({
  id: "task-" + n,
  spaceId: n === 50 ? archive.id : studio.id,
  creatorId: "me",
  title: "Задача " + n,
  statusId: n === 50 ? "archive-final" : "studio-start",
  createdAt: stamp,
  updatedAt: stamp,
  deadline: null,
  priority: "LOW",
  tagIds: [],
  assigneeId: null,
});
const action = (p: Page, key: string, id: string) =>
  p.locator('[data-action="' + key + '"][data-id="' + id + '"]').first();
async function workspace(page: Page) {
  const state = {
    revoked: false,
    revokeMidpage: false,
    downgradeMidpage: false,
    downgraded: false,
    denyDetail: false,
    conflict: false,
    writes: [] as string[],
    queries: [] as URLSearchParams[],
  };
  const rows = Array.from({ length: 51 }, (_, i) => row(i));
  await page.route("**/api/v1/**", async (route) => {
    const url = new URL(route.request().url()),
      path = url.pathname.slice("/api/v1".length);
    const reply = (json: unknown, status = 200) =>
      route.fulfill({ json, status });
    const pageOf = (items: unknown[]) => ({
      items,
      totalElements: items.length,
      page: 0,
      size: 50,
    });
    if (path === "/users/me") return reply({ username: "ana" });
    if (path === "/auth/csrf") return reply({ token: "test" });
    if (path === "/spaces") {
      const match = url.searchParams.get("name") || "";
      return reply(
        pageOf(
          (state.revoked ? [archive] : [studio, archive]).filter((s) =>
            s.name.includes(match),
          ),
        ),
      );
    }
    const [, , sid, resource, id, operation] = path.split("/");
    if (path.startsWith("/spaces/") && state.revoked && sid === studio.id)
      return reply({}, 404);
    if (path === "/spaces/" + sid)
      return reply(sid === studio.id ? studio : archive);
    if (resource === "memberships")
      return reply(
        pageOf([
          {
            userId: "me",
            username: "ana",
            displayName: "Аня",
            role: sid === studio.id && !state.downgraded ? "MEMBER" : "GUEST",
          },
          {
            userId: "other",
            username: "lena",
            displayName: "Лена",
            role: "OWNER",
          },
        ]),
      );
    if (resource === "tags")
      return reply([{ id: sid + "-tag", name: "Дизайн" }]);
    if (resource === "statuses")
      return reply([
        { id: sid + "-start", kind: "INITIAL", position: 0, name: "Начало" },
        { id: sid + "-final", kind: "FINAL", position: 1, name: "Конец" },
      ]);
    if (resource === "analytics") {
      const weekly = url.searchParams.has("from") && url.searchParams.has("to");
      return reply({
        total: weekly ? 2 : 5,
        overdue: weekly ? 1 : 3,
        statuses: [{ name: "В работе", count: 5 }],
      });
    }
    if (resource === "tasks" && id) {
      if (state.denyDetail) {
        state.revoked = true;
        return reply({}, 404);
      }
      const task = rows.find((t) => t.id === id)!;
      if (operation === "claim" && state.conflict) {
        Object.assign(task, {
          assigneeId: "other",
          assignmentSource: "SELF_CLAIM",
        });
        return reply({ message: "Task is already assigned" }, 409);
      }
      if (operation === "changes")
        return reply(
          pageOf([
            {
              kind: "CREATED",
              createdAt: stamp,
              actorId: "other",
              changedFields: { title: { old: null, new: task.title } },
            },
          ]),
        );
      if (operation === "status") {
        task.statusId = route.request().postDataJSON().statusId;
        state.writes.push(sid + "/" + task.statusId);
      }
      return reply(task);
    }
    if (path === "/tasks" || resource === "tasks") {
      state.queries.push(url.searchParams);
      const n = Number(url.searchParams.get("page"));
      if (state.downgradeMidpage && n === 1) state.downgraded = true;
      if (state.revokeMidpage && n === 1) state.revoked = true;
      const visible = rows.filter(
        (t) =>
          (!sid || t.spaceId === sid) &&
          (!state.revoked || t.spaceId !== studio.id),
      );
      const items = visible.slice(n * 50, n * 50 + 50);
      return reply({
        items,
        totalElements: visible.length,
        page: n,
        size: 50,
        columns: ["OPEN", "DONE"].map((key) => ({
          key,
          name: key === "DONE" ? "Выполнено" : "Не выполнено",
          taskIds: items
            .filter((t) => t.statusId.endsWith("final") === (key === "DONE"))
            .map((t) => t.id),
        })),
      });
    }
    return reply({ message: "Unexpected test request " + path }, 500);
  });
  await page.goto("/?mode=server");
  await expect(page.getByText("Доступные пространства")).toBeVisible();
  return state;
}
test("Общий канбан объединяет страницы и применяет роль исходного пространства", async ({
  page,
}) => {
  const state = await workspace(page);
  await action(page, "route", "Все задачи").click();
  await action(page, "view", "Доска").click();
  await expect(page.locator("[data-stage=OPEN] .task")).toHaveCount(50);
  await expect(page.locator("[data-stage=DONE] .task")).toHaveCount(1);
  const guest = action(page, "task", "task-50");
  await expect(guest).toHaveAttribute("draggable", "false");
  await guest.click();
  await expect(
    page.locator(
      "dialog [data-action=edit-task],dialog [data-form=assignment],dialog [data-form=status]",
    ),
  ).toHaveCount(0);
  await page.locator("summary").click();
  await expect(page.locator("details")).toContainText("Лена");
  await page.locator("[data-act=close]").click();
  await action(page, "task", "task-0").dragTo(
    page.locator("[data-stage=DONE]"),
  );
  await expect.poll(() => state.writes).toEqual(["studio/studio-final"]);
  await expect(page.locator("[data-stage=DONE] .task")).toHaveCount(2);
});
test("При потере доступа между страницами задачи исключённого пространства исчезают", async ({
  page,
}) => {
  const state = await workspace(page);
  await action(page, "route", "Все задачи").click();
  await expect(page.locator("#page .task")).toHaveCount(51);
  state.revokeMidpage = true;
  await action(page, "view", "Доска").click();
  await expect(page.locator("[data-stage=DONE] .task")).toHaveCount(1);
  await expect(page.locator("[data-stage=OPEN] .task")).toHaveCount(0);
  await expect(page.locator("#side")).not.toContainText(studio.name);
});
test("Отказ при открытии карточки убирает ранее видимые задачи и действия", async ({
  page,
}) => {
  const state = await workspace(page);
  await action(page, "space", "studio").click();
  await expect(page.locator("#page .task")).toHaveCount(50);
  state.denyDetail = true;
  await action(page, "task", "task-0").click();
  await expect(page.getByText("Доступные пространства")).toBeVisible();
  await expect(page.locator("#page .task,dialog[open]")).toHaveCount(0);
  await expect(page.locator("#side")).not.toContainText(studio.name);
});
test("Поиск, несколько тегов и границы дня в запросе", async ({ page }) => {
  const state = await workspace(page);
  await page.locator("[data-form=space-search] input").fill("Арх");
  await page.getByRole("button", { name: "Найти" }).click();
  await expect(page.locator("#page .entry")).toHaveCount(1);
  await expect(page.locator("#page .entry")).toContainText("Архив");
  await action(page, "route", "Все задачи").click();
  await action(page, "filters", "").click();
  const dialog = page.locator("dialog");
  await dialog.getByLabel("Название или описание").fill("плакат");
  for (const tag of await dialog.locator("[name=tag]").all()) await tag.check();
  await dialog.locator("[name=period]").selectOption("RANGE");
  await dialog.locator("[name=from]").fill("2026-09-06");
  await dialog.locator("[name=to]").fill("2026-09-06");
  await dialog.getByRole("button", { name: "Применить" }).click();
  await expect.poll(() => state.queries.at(-1)?.get("q")).toBe("плакат");
  const params = state.queries.at(-1)!;
  expect(params.get("tagIds")!.split(",").sort()).toEqual([
    "archive-tag",
    "studio-tag",
  ]);
  expect(params.get("deadlineFrom")).toBe("2026-09-06T04:00:00.000Z");
  expect(params.get("deadlineUntil")).toBe("2026-09-07T03:00:00.000Z");
});
test("День и неделя завершаются в местную полночь после перевода часов", () => {
  const prior = process.env.TZ;
  try {
    process.env.TZ = "America/Santiago";
    const day = new Date(stamp);
    expect(periodBounds("TODAY", "", "", day)?.to).toBe(
      "2026-09-07T03:00:00.000Z",
    );
    expect(periodBounds("WEEK", "", "", day)?.from).toBe(
      "2026-08-31T04:00:00.000Z",
    );
    expect(periodBounds("WEEK", "", "", day)?.to).toBe(
      "2026-09-07T03:00:00.000Z",
    );
  } finally {
    if (prior === undefined) delete process.env.TZ;
    else process.env.TZ = prior;
  }
});

test("При одновременном взятии карточка остаётся открытой с именем исполнителя", async ({
  page,
}) => {
  const state = await workspace(page);
  await action(page, "space", "studio").click();
  await action(page, "task", "task-0").click();
  state.conflict = true;
  await action(page, "claim", "task-0").click();
  await expect(page.locator("dialog [role=alert]")).toContainText("Лена");
  await expect(page.locator("dialog [data-action=claim]")).toHaveCount(0);
  await expect(page.locator("dialog [data-form=assignment]")).toHaveCount(0);
});
test("В демо период меняет счётчики и сохраняет текущее распределение статусов", async ({
  page,
}) => {
  await page.goto("/");
  await page.locator("[data-act=local][data-val=stats]").click();
  const stats = page.locator(".stats .panel strong");
  await expect(stats.first()).not.toHaveText("0");
  const widths = await page
    .locator(".meter i")
    .evaluateAll((els) => els.map((el) => el.getAttribute("style")));
  const form = page.locator("[data-form=metrics]");
  await form.locator("[name=period]").selectOption("RANGE");
  await form.locator("[name=from]").fill("2001-01-01");
  await form.locator("[name=to]").fill("2001-01-01");
  await form.getByRole("button").click();
  await expect(stats.first()).toHaveText("0");
  expect(
    await page
      .locator(".meter i")
      .evaluateAll((els) => els.map((el) => el.getAttribute("style"))),
  ).toEqual(widths);
});

test("Понижение роли между страницами оставляет доску доступной только для чтения", async ({
  page,
}) => {
  const state = await workspace(page);
  await action(page, "route", "Все задачи").click();
  await expect(page.locator(".task[draggable=true]")).toHaveCount(50);
  state.downgradeMidpage = true;
  await action(page, "view", "Доска").click();
  await expect(page.locator("[data-stage=OPEN] .task")).toHaveCount(50);
  await expect(page.locator(".task[draggable=true]")).toHaveCount(0);
  await action(page, "task", "task-0").click();
  await expect(
    page.locator("dialog [data-form=status],dialog [data-action=edit-task]"),
  ).toHaveCount(0);
  expect(state.writes).toEqual([]);
});

test("Недельная аналитика запрашивает местную неделю и обновляет показатели", async ({
  page,
}) => {
  await page.clock.setFixedTime(new Date("2026-09-06T15:00:00Z"));
  await workspace(page);
  await action(page, "space", "studio").click();
  await action(page, "route", "Аналитика").click();
  const metrics = page.locator("#metrics");
  await expect(metrics).toContainText("Всего задач: 5");
  await page.getByLabel("Период").selectOption("WEEK");
  const weekly = page.waitForResponse(
    (r) =>
      new URL(r.url()).pathname.endsWith("/analytics") &&
      new URL(r.url()).searchParams.has("from"),
  );
  await page.locator("[data-form=metrics]").getByRole("button").click();
  const response = await weekly;
  expect(response.status()).toBe(200);
  const query = new URL(response.url()).searchParams;
  expect(query.get("from")).toBe("2026-08-31T04:00:00.000Z");
  expect(query.get("to")).toBe("2026-09-07T03:00:00.000Z");
  await expect(metrics).toContainText("Всего задач: 2");
  await expect(metrics).toContainText("Просрочено: 1");
  await expect(metrics.locator(".entry").last()).toContainText("В работе5");
});
