export interface Space {
  id: string;
  name: string;
  desc: string;
  color: string;
  members: Record<string, string>;
  stages: string[];
  tags: string[];
}
export interface Task {
  id: string;
  sid: string;
  title: string;
  desc: string;
  tags: string[];
  status: string;
  who: string;
  creator: string;
  self: boolean;
  edit: boolean;
  priority: string;
  due: string;
  history: { at: number; by: string; text: string }[];
}
export interface DemoStore {
  signed: boolean;
  deleted?: boolean;
  profile: {
    name: string;
    user: string;
    email: string;
    verified: boolean;
    avatar?: string;
    passHash?: string;
  };
  people: Record<string, string>;
  spaces: Space[];
  tasks: Task[];
  inbox: { id: string; sid: string; role: string; to: string }[];
}
export const iso = (d: Date) =>
  [
    d.getFullYear(),
    String(d.getMonth() + 1).padStart(2, "0"),
    String(d.getDate()).padStart(2, "0"),
  ].join("-");
export function offset(n: number) {
  const d = new Date();
  d.setDate(d.getDate() + n);
  return iso(d);
}
export function space(
  id: string,
  name: string,
  role: string | null,
  desc: string,
  color: string,
): Space {
  return {
    id,
    name,
    desc,
    color,
    members: { ...(role ? { me: role } : {}), lena: "owner", max: "member" },
    stages: ["Планы", "В работе", "Готово"],
    tags: ["Дизайн", "Текст", "Команда"],
  };
}
export function seed(): DemoStore {
  const spaces = [
    space(
      "studio",
      "Мастерская",
      "owner",
      "Командная доска студии. Собираем материалы к выпуску.",
      "#5986cc",
    ),
    space("own", "Личное", "owner", "Личные планы и идеи.", "#efac79"),
    space(
      "print",
      "Редакция",
      null,
      "Готовим следующий номер журнала.",
      "#69a18a",
    ),
    space(
      "archive",
      "Медиатека",
      "guest",
      "Материалы команды для просмотра.",
      "#7b9bad",
    ),
  ];
  spaces[1].members = { me: "owner" };
  spaces[2].members.max = "member";
  const rows: [string, string, string, number, string, number, string][] = [
    [
      "studio",
      "Сверстать афишу",
      "Дизайн",
      0,
      "",
      1,
      "Подготовить афишу для печати и версию для соцсетей.",
    ],
    [
      "studio",
      "Собрать референсы",
      "Дизайн",
      0,
      "max",
      3,
      "Собрать примеры типографики для обложки.",
    ],
    [
      "studio",
      "Выбрать бумагу для тиража",
      "Команда",
      0,
      "",
      5,
      "Сравнить два образца при дневном свете.",
    ],
    [
      "studio",
      "Нарисовать обложку",
      "Дизайн",
      1,
      "me",
      0,
      "Подготовить цветной эскиз обложки и показать команде.",
    ],
    [
      "studio",
      "Отредактировать интервью",
      "Текст",
      1,
      "lena",
      2,
      "Проверить расшифровку и сократить вступление.",
    ],
    [
      "studio",
      "Утвердить формат",
      "Команда",
      2,
      "lena",
      -2,
      "Зафиксировать размеры и количество страниц.",
    ],
    [
      "own",
      "Разобрать заметки",
      "Текст",
      0,
      "me",
      2,
      "Разложить заметки после встречи.",
    ],
    [
      "print",
      "Подобрать снимок для статьи",
      "Дизайн",
      0,
      "",
      1,
      "Выбрать один кадр из редакционной подборки.",
    ],
    [
      "archive",
      "Собрать архив обложек",
      "Дизайн",
      2,
      "max",
      -1,
      "Обложки прошлых выпусков.",
    ],
  ];
  const tasks = rows.map(([sid, title, tag, stage, who, days, desc], i) => ({
    id: "t" + i,
    sid,
    title,
    desc,
    tags: [tag],
    status: spaces.find((s) => s.id === sid)!.stages[stage],
    who,
    creator: "lena",
    self: false,
    edit: false,
    priority: i === 0 ? "Высокий" : "Средний",
    due: offset(days),
    history: [{ at: Date.now(), by: "lena", text: "Создана задача" }],
  }));
  return {
    signed: true,
    profile: {
      name: "Аня",
      user: "anya",
      email: "anya@example.test",
      verified: false,
      avatar: "",
    },
    people: { lena: "Лена", max: "Макс" },
    spaces,
    tasks,
    inbox: [{ id: "i1", sid: "print", role: "member", to: "me" }],
  };
}
