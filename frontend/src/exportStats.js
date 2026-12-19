import write from "write-excel-file/browser";

function sheet(sheet, headers, rows) {
  return {
    sheet,
    columns: headers.map(() => ({ width: 21 })),
    data: [
      headers.map((value) => ({
        value,
        fontWeight: "bold",
        backgroundColor: "#244B3B",
        color: "#FFFFFF",
      })),
      ...rows,
    ],
  };
}

export async function exportStats({
  data,
  range,
  daily,
  matrix,
  categories,
  service,
}) {
  const summary = {
    学校: "华东师范大学（课程演示）",
    开始日期: range.from,
    结束日期: range.to,
    报修范围: range.building || "全部楼栋",
    提交工单: data.total,
    已完成: data.completed,
    领用材料费: data.materialCost,
    上期提交工单: daily.reduce((sum, d) => sum + d.prior, 0),
    评价数量: data.reviewCount,
    平均评分: data.averageRating ?? "—",
    ...service,
    即将超时: data.service.soon,
    已超时: data.service.overdue,
  };
  const sheets = [
    sheet("统计概览", ["统计项", "结果"], Object.entries(summary)),
    sheet(
      "每日提交量",
      ["日期", "提交量", "上期日期", "上期提交量"],
      daily.map((r) => [r.d, r.n, r.previousDate, r.prior]),
    ),
    sheet(
      "楼栋明细",
      ["楼栋", "总计", "未完结", "已完成", "已取消"],
      data.byBuilding.map((r) => [
        r.building,
        r.total,
        r.active,
        r.completed,
        r.canceled,
      ]),
    ),
    sheet(
      "人员工作量",
      ["处理人", "待接单", "维修中", "已完成", "均分"],
      data.byAssignee.map((r) => [
        r.assignee,
        r.assigned,
        r.working,
        r.completed,
        r.rating ?? "—",
      ]),
    ),
    sheet(
      "楼栋故障分布",
      ["楼栋", ...categories],
      matrix.map((row) => [row.building, ...row.values]),
    ),
  ];
  await write(sheets).toFile(
    "维修统计_" + range.from + "_" + range.to + ".xlsx",
  );
}
