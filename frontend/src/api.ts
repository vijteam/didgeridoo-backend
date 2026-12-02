export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
}
export interface SpaceSummary {
  id: string;
  name: string;
}
export interface Status {
  id: string;
  name: string;
  position: number;
  kind: string;
}
export interface Tag {
  id: string;
  name: string;
}
export interface Member {
  userId: string;
  username: string;
  displayName: string;
  role: string;
}
export interface Invitation {
  id: string;
  spaceName: string;
  inviteeId: string;
  role: string;
  state: string;
}
export interface TaskView {
  id: string;
  spaceId: string;
  creatorId: string | null;
  createdAt: string;
  updatedAt: string;
  title: string;
  description: string | null;
  deadline: string | null;
  priority: string;
  statusId: string;
  assigneeId: string | null;
  assigneeCanEdit: boolean;
  tagIds?: string[];
  assignmentSource: string | null;
}
export interface Analytics {
  total: number;
  overdue: number;
  statuses: { name: string; count: number }[];
}
export interface Change {
  actorId: string | null;
  kind: string;
  createdAt: string;
  changedFields: Record<string, { old: unknown; new: unknown }>;
}
export class ApiError extends Error {
  constructor(
    public status: number,
    message: string,
  ) {
    super(message);
  }
}
const base = "/api/v1";
export async function read<T>(
  path: string,
  init: RequestInit = {},
): Promise<T> {
  const response = await fetch(base + path, {
    ...init,
    credentials: "same-origin",
    headers: { Accept: "application/json", ...init.headers },
  });
  if (!response.ok) {
    const payload = await response.json().catch(() => null);
    const fields = Array.isArray(payload?.fieldErrors)
      ? payload.fieldErrors
          .map(
            (f: { field: string; message: string }) =>
              f.field + " — " + f.message,
          )
          .join(", ")
      : "";
    const hints: Record<number, string> = {
      401: "Войдите в аккаунт.",
      403: "Операция запрещена.",
      404: "Ресурс или маршрут недоступен.",
      409: "Данные изменились. Обновите страницу.",
      503: "Сервис недоступен.",
    };
    throw new ApiError(
      response.status,
      [
        hints[response.status],
        fields || payload?.message || response.statusText,
      ]
        .filter(Boolean)
        .join(" "),
    );
  }
  if (response.status === 204) return undefined as T;
  const body = await response.text();
  if (!body.trim()) return undefined as T;
  if (!response.headers.get("content-type")?.includes("json"))
    throw new Error(
      "Вместо JSON сервер вернул страницу. Проверьте адрес backend и доступность маршрута.",
    );
  return JSON.parse(body);
}
export async function write<T = void>(
  path: string,
  method: string,
  body?: unknown,
  key?: string,
): Promise<T> {
  const csrf = await read<{ token: string }>("/auth/csrf");
  if (!csrf?.token) throw new Error("Сервер не выдал CSRF-токен.");
  const headers: Record<string, string> = { "X-CSRF-TOKEN": csrf.token };
  if (key) headers["Idempotency-Key"] = key;
  if (body !== undefined) headers["Content-Type"] = "application/json";
  return read<T>(path, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });
}
export interface BoardColumn {
  key: string;
  name: string;
  taskIds: string[];
}
export async function* batches<T>(path: string) {
  let count = 0;
  for (let page = 0; ; page++) {
    const batch = await read<Page<T> & { columns?: BoardColumn[] }>(
      path +
        (path.includes("?") ? "&" : "?") +
        new URLSearchParams({ page: String(page), size: "50" }),
    );
    if (!Array.isArray(batch.items))
      throw new Error("Сервер вернул неизвестный формат списка.");
    yield batch;
    count += batch.items.length;
    if (!batch.items.length || count >= batch.totalElements) return;
  }
}
export async function pages<T>(path: string): Promise<T[]> {
  const result: T[] = [];
  for await (const batch of batches<T>(path)) result.push(...batch.items);
  return result;
}
export async function board(path: string) {
  const items: TaskView[] = [];
  const columns = new Map<string, BoardColumn>();
  for await (const batch of batches<TaskView>(path)) {
    items.push(...batch.items);
    if (!Array.isArray(batch.columns))
      throw new Error("Сервер не передал колонки доски.");
    for (const column of batch.columns) {
      const current = columns.get(column.key);
      if (current) current.taskIds.push(...column.taskIds);
      else columns.set(column.key, { ...column, taskIds: [...column.taskIds] });
    }
  }
  return { items, columns: [...columns.values()] };
}
export const segment = encodeURIComponent;
