package campus.ai;

import campus.exception.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.ai.tool.annotation.Tool;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

/** Request-local tool selection. There is deliberately no tool for committing a plan. */
public class DispatchTools {
    public enum Period { all, today, week }
    public enum Category { 全部, 水暖, 电气, 门窗, 家具, 其他 }
    public enum Urgency { ALL, P0, P1, P2, P3 }
    public enum State { PENDING, ASSIGNED, IN_PROGRESS, COMPLETED, CANCELED, ACTIVE, ALL }
    public record Scope(String tool, Period period, Category category, Urgency priority, State status,
                        boolean risk, String building, boolean propose) {}
    private Scope selected;
    public Scope selected() { return selected; }

    @Tool(description="查询工单及推荐派单。risk仅筛选即将或已经超时。building只选松园 1 栋、松园 3 栋、竹园 1 栋、竹园 2 栋、明德楼或全部。propose只生成待派单方案。")
    public Scope queue(Period period, Category category, Urgency priority, State status, boolean risk,
                       String building, boolean propose) {
        return selected = new Scope("queue", period, category, priority, propose ? State.PENDING : status,
                risk, building, propose);
    }

    @Tool(description="查询各处理人当前工作量、历史完成量、评价与平均处理时长")
    public Scope workload() {
        return selected = new Scope("workload", Period.all, Category.全部, Urgency.ALL, State.ALL, false, "全部", false);
    }

    @Tool(description="统计指定时间范围内的工单量、完成量、分类分布")
    public Scope statistics(Period period) {
        return selected = new Scope("statistics", period, Category.全部, Urgency.ALL, State.ALL, false, "全部", false);
    }

    public void invoke(String name, JsonNode args) {
        try {
            switch (name) {
                case "workload" -> workload();
                case "statistics" -> statistics(Period.valueOf(args.path("period").asText()));
                case "queue" -> {
                    require(args.path("propose").isBoolean() && args.path("risk").isBoolean(), BAD_REQUEST, "请明确工单范围");
                    queue(Period.valueOf(args.path("period").asText()), Category.valueOf(args.path("category").asText()),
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
