package campus.ai;

import campus.exception.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.ai.tool.annotation.Tool;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

/** Request-local tool selection. There is deliberately no tool for committing a plan. */
public class DispatchTools {
    public enum Period { all, today, week, month }
    public enum Topic { ASSET, PARTS, STOCK, LOW, REPORT }
    public enum Urgency { ALL, P0, P1, P2, P3 }
    public enum State { PENDING, RETURNED, ASSIGNED, IN_PROGRESS, COMPLETED, CANCELED, ACTIVE, ALL }
    public record Scope(String tool, Period period, String category, Urgency priority, State status,
                        boolean risk, String building, boolean propose) implements java.io.Serializable {}
    private Scope selected;
    private String keyword = "";
    public String keyword() { return keyword; }

    @Tool(description="查询设备履历和费用 ASSET、某设备可能用的材料及库存 PARTS、库存 STOCK、低库存 LOW、维修周报或楼栋故障与耗材综合分析 REPORT。keyword 仅填设备编号、设备名或物资名称，无指定填空串。周报 period=week。")
    public Scope inspect(Topic topic, String keyword, Period period, String category, String building) {
        this.keyword = keyword;
        return selected = new Scope(topic.name(),period,category,Urgency.ALL,State.ALL,false,building,false);
    }

    public Scope selected() { return selected; }

    @Tool(description="查询工单及推荐派单。risk仅筛选即将或已经超时。building和category使用用户指定的楼栋、分类原名，未指定填全部。propose只生成待派单方案。")
    public Scope queue(Period period, String category, Urgency priority, State status, boolean risk,
                       String building, boolean propose) {
        return selected = new Scope("queue", period, category, priority, propose ? State.PENDING : status,
                risk, building, propose);
    }

    @Tool(description="查询各处理人当前工作量、历史完成量、评价与平均处理时长")
    public Scope workload() {
        return selected = new Scope("workload", Period.all, "全部", Urgency.ALL, State.ALL, false, "全部", false);
    }

    @Tool(description="统计指定时间范围内的工单量、完成量、分类分布")
    public Scope statistics(Period period) {
        return selected = new Scope("statistics", period, "全部", Urgency.ALL, State.ALL, false, "全部", false);
    }

    // Some providers split a single request for history and parts into two calls.
    // PARTS already includes history. Collapse only the same, explicitly named device.
    void inspectDevicePair(JsonNode a, JsonNode b) {
        JsonNode parts = "PARTS".equals(a.path("topic").asText()) ? a : b;
        JsonNode asset = parts == a ? b : a;
        String code = parts.path("keyword").asText("").strip();
        require("PARTS".equals(parts.path("topic").asText()) && "ASSET".equals(asset.path("topic").asText())
                && !code.isEmpty() && code.equalsIgnoreCase(asset.path("keyword").asText("").strip()),
                BAD_REQUEST, "请一次查询同一台设备的履历和备料");
        invoke("inspect", parts);
    }

    public void invoke(String name, JsonNode args) {
        try {
            switch (name) {
                case "workload" -> workload();
                case "inspect" -> inspect(Topic.valueOf(args.path("topic").asText()),args.path("keyword").asText(""),
                        Period.valueOf(args.path("period").asText("week")),args.path("category").asText("全部"),
                        args.path("building").asText("全部"));
                case "statistics" -> statistics(Period.valueOf(args.path("period").asText()));
                case "queue" -> {
                    require(args.path("propose").isBoolean() && args.path("risk").isBoolean(), BAD_REQUEST, "请明确工单范围");
                    queue(Period.valueOf(args.path("period").asText()), args.path("category").asText(),
                            Urgency.valueOf(args.path("priority").asText()), State.valueOf(args.path("status").asText()),
                            args.get("risk").booleanValue(), args.path("building").asText(), args.get("propose").booleanValue());
                }
                default -> throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException ex) {
            throw new ApiException(BAD_REQUEST, "请明确时间、类型和工单状态，再试一次");
        }
    }
}
