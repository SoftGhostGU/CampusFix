export const campuses = ["闵行校区", "普陀校区"];
export function campusOf(building) {
  return (
    campuses.find((c) => building.startsWith(c.slice(0, 2) + "·")) || "其他地点"
  );
}

export function groups(buildings) {
  return [...campuses, "其他地点"]
    .map((name) => ({
      name,
      buildings: buildings.filter((b) => campusOf(b) === name),
    }))
    .filter((g) => g.buildings.length);
}

const byName = new Intl.Collator("zh-CN", { numeric: true });
export const compareLocations = byName.compare;

// Keep native selects and stable historical values. Custom locations have no group.
export function locationSections(buildings, groupByLabel = {}) {
  return groups(buildings).flatMap(({ name, buildings }) => {
    const sections = new Map();
    for (const label of buildings) {
      const section = groupByLabel[label] || "其他楼栋";
      if (!sections.has(section)) sections.set(section, []);
      sections.get(section).push(label);
    }
    const rank = (section) =>
      /学生公寓|学生宿舍/.test(section)
        ? 0
        : section.includes("待核实")
          ? 2
          : 1;
    return [...sections]
      .sort(([a], [b]) => rank(a) - rank(b) || compareLocations(a, b))
      .map(([section, labels]) => ({
        name: name + " · " + section,
        buildings: labels.sort(compareLocations),
      }));
  });
}

export function matchesBuilding(building, scope) {
  return (
    !scope ||
    building === scope ||
    (campuses.includes(scope) && campusOf(building) === scope)
  );
}

export const projects = {
  水暖: ["盥洗室水龙头漏水", "洗衣房地漏堵塞", "公共浴室花洒损坏"],
  电气: ["走廊感应灯不亮", "寝室插座松动", "卫生间排气扇不转"],
  门窗: ["寝室门锁卡住", "窗户锁扣损坏", "阳台推拉门脱轨"],
  家具: ["床铺护栏松动", "衣柜合页脱落", "课桌抽屉滑轨损坏"],
  空调: ["室内机滴水", "空调无法制冷", "空调启动后有异响"],
  门禁: ["入口读卡器无响应", "门禁闭门器损坏", "门禁对讲机无声"],
  多媒体: ["投影仪无信号", "讲台话筒断音", "投影幕布无法升降"],
  其他: ["饮水机出水异常", "楼道指示牌脱落"],
};

// A QR label already identifies the object. Avoid suggesting unrelated equipment of the same type.
export function equipmentProjects(name) {
  const faults = [
    [/水槽|洗手池/, ["下水管接头漏水", "水槽排水缓慢", "水龙头无法关闭"]],
    [/花洒/, ["花洒软管破损", "花洒接口漏水"]],
    [/地漏/, ["地漏排水缓慢", "地漏向外返水"]],
    [/投影/, ["投影仪无信号", "投影画面闪烁"]],
    [/话筒/, ["话筒声音断续", "话筒无法开机"]],
    [/空调/, projects.空调],
    [/读卡器/, ["刷卡无响应", "读卡器指示灯不亮"]],
    [/排气扇/, ["排气扇无法启动", "排气扇运行时异响"]],
    [/感应灯/, ["感应灯不亮", "感应灯长时间不熄灭"]],
    [/推拉门/, ["推拉门卡住", "推拉门滑轮脱轨"]],
    [/书桌/, ["书桌抽屉滑轨损坏", "桌腿连接处松动"]],
  ];
  return faults.find(([match]) => match.test(name))?.[1] || [];
}
