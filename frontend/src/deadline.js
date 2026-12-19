import { stamp } from "./shared";
export function deadline(o, now = Date.now()) {
  if (o.status === "COMPLETED")
    return o.completed_at &&
      o.finishBy &&
      Date.parse(o.completed_at) > Date.parse(o.finishBy)
      ? "超时完成"
      : o.finishBy && o.completed_at
        ? "按时完成"
        : "已完成";
  if (!o.dueAt || !["PENDING", "ASSIGNED", "IN_PROGRESS"].includes(o.status))
    return "—";
  const delta = Date.parse(o.dueAt) - now;
  if (delta > 2 * 3600000) return stamp(o.dueAt);
  const minutes = Math.ceil(Math.abs(delta) / 60000);
  const duration =
    minutes >= 1440
      ? Math.floor(minutes / 1440) + " 天"
      : minutes >= 60
        ? Math.floor(minutes / 60) + " 小时 " + (minutes % 60) + " 分"
        : minutes + " 分钟";
  return (delta <= 0 ? "超时 " : "剩 ") + duration;
}
