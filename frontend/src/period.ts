export const periods: [string, string][] = [
  ["", "За всё время"],
  ["TODAY", "Сегодня"],
  ["WEEK", "Эта неделя"],
  ["RANGE", "Выбрать даты"],
];

export function periodBounds(
  period: string,
  from: string,
  to: string,
  today = new Date(),
) {
  if (!period) return;
  const midnight = (date: Date, days: number) =>
    new Date(date.getFullYear(), date.getMonth(), date.getDate() + days);
  let start = midnight(today, 0);
  let end: Date;
  if (period === "RANGE") {
    if (!from || !to || from > to)
      throw new Error(
        "Укажите начало и конец периода. Можно выбрать один день.",
      );
    start = new Date(from + "T00:00:00");
    end = midnight(new Date(to + "T00:00:00"), 1);
  } else if (period === "WEEK") {
    start = midnight(today, -((today.getDay() + 6) % 7));
    end = midnight(start, 7);
  } else {
    end = midnight(start, 1);
  }
  return { from: start.toISOString(), to: end.toISOString() };
}
