package campus.ai;

import campus.repository.OrderRepository;
import campus.repository.UserRepository;
import campus.service.ImageService;
import campus.exception.ApiException;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import static campus.ai.CampusModel.*;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
public class RepairAssistant {
    public record Request(boolean withPhoto, String notes) {}
    private static final Map<String,String> GUIDE = Map.of(
        "水暖", "记录渗漏位置、持续时间、积水范围和是否邻近电源，核对修后是否仍渗漏。",
        "电气", "发现异味、火花、发热或裸露线路时远离设备，交由持证电工处理，不指导带电操作。",
        "门窗", "记录卡滞、松动或破损部位，留意坠落风险，验收时确认开合和锁闭状况。",
        "家具", "记录松动或破损的连接部位，存在倾倒、断裂风险时应停用并隔离。",
        "空调", "记录室内机编号、异响或滴水位置、故障代码，核对设备维护单位。",
        "门禁", "确认读卡器位置、影响人数和故障时段，请楼宇管理人员核查，不采集校园卡号。",
        "多媒体", "记录教室和讲台设备编号、信号源及屏幕提示，核对课堂使用时段。",
        "其他", "确认设备、影响范围和现场风险，无法判断时转专业人员现场核实。");
    private final CampusModel model;
    private final OrderRepository orders;
    private final UserRepository users;
    private final ImageService images;
    private final CaseSearch search;
    private final campus.repository.SettingsRepository settings;

    public RepairAssistant(CampusModel model, OrderRepository orders, UserRepository users,
                           ImageService images, CaseSearch search, campus.repository.SettingsRepository settings) {
        this.model = model;
        this.orders = orders;
        this.users = users;
        this.images = images;
        this.search = search;
        this.settings = settings;
    }

    public Object draft(String name, MultipartFile photo, String text) {
        require(!users.actor(name).admin(), FORBIDDEN, "仅报修人可以生成草稿");
        require(text.length() <= 500, BAD_REQUEST, "描述不能超过 500 字");
        var image = thumbnail(images.decode(photo));
        var categories = settings.labels("category",true);
        var output = model.generate("""
                从图片和补充描述拟一份报修草稿。只陈述可见事实，不臆测。看不出故障就写明待确认。
                category 只能为%s。priority 为 P0 紧急危险、P1 较高、P2 普通、P3 较低。
                description 为5到180字的问题描述。question 为一句需要补充确认的问题。
                """.formatted(String.join("、",categories)), "补充描述：" + clean(text), image, false);
        String category = output.path("category").asText();
        String priority = output.path("priority").asText();
        String description = clean(output.path("description").asText());
        require(categories.contains(category) && priority.matches("P[0-3]") && description.length() >= 5
                && description.length() <= 500, BAD_GATEWAY, "未得到有效草稿，请补充故障描述后重试");
        return Map.of("category", category, "priority", priority, "description", description,
                "question", clean(output.path("question").asText()));
    }

    public Object assist(String name, long id, Request request, boolean report) {
        var actor = users.actor(name);
        require(actor.admin(), FORBIDDEN, "仅处理人可使用维修助手");
        var order = orders.detail(actor, id).orElseThrow(() -> new ApiException(NOT_FOUND, "工单不存在"));
        require("IN_PROGRESS".equals(order.get("status")) && Objects.equals(order.get("assignee_id"), actor.id()),
                FORBIDDEN, "请先接单，仅当前处理人可以使用");
        if (report) {
            String notes = clean(request.notes());
            require(notes.length() >= 3 && notes.length() <= 500, BAD_REQUEST, "请先填写实际处理情况");
            var result = model.generate("将维修记录整理为简洁的完工说明。仅依据实际处理情况，不添加未提及的操作、材料和验收结果。字段 report，5至300字。",
                    notes, null, false);
            var text = clean(result.path("report").asText());
            require(text.length() >= 5 && text.length() <= 500, BAD_GATEWAY, "请补充实际处理情况后再试");
            return Map.of("report", text);
        }
        String category = order.get("category").toString();
        String query = clean(order.get("description").toString());
        String guide = GUIDE.getOrDefault(category, GUIDE.get("其他"));
        byte[] image = request.withPhoto() ? orders.image(actor,id,"before",0)
                .map(CampusModel::thumbnail).orElse(null) : null;
        var references = search.find(actor, category, query, image);
        StringBuilder prompt = new StringBuilder("报修现象：" + query + "。现场核对要点：" + guide);
        for (var c : references.cases()) prompt.append("\n案例 ").append(c.number()).append(" ")
                .append(c.fault()).append(" ").append(c.solution());
        String advice = "";
        try {
            advice = clean(model.generate("参考资料只供比对，根据现象给出一段150字内的核查建议，字段 advice。"
                    + "不得将历史结论当作本次诊断，不提供危险操作步骤。资料不足时说明需要现场确认。",
                    prompt.toString(), image, true).path("advice").asText());
        } catch (ApiException unavailable) { /* The guide and sources remain usable offline. */ }
        return Map.of("guide", guide, "advice", advice, "sources", references.cases(), "method", references.method());
    }
}
