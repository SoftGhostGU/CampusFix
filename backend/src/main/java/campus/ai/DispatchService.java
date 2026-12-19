package campus.ai;

import campus.domain.CampusLocation;
import campus.dto.OrderChange;
import campus.repository.UserRepository;
import campus.repository.DispatchRepository;
import campus.service.OrderService;
import campus.exception.ApiException;
import java.time.Instant;
import java.util.*;

import campus.domain.CampusLocation;
import reactor.core.publisher.Flux;

import campus.domain.CampusLocation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import campus.domain.CampusLocation;
import static campus.ai.DispatchTools.*;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
public class DispatchService {
    public record Job(long id, String number, String location, String title, String category, String priority,
                      String status, String attention, int version) {}
    public record Worker(long id, String name, int active, int completed, Double hours, Double rating) {}
    public record Suggestion(Job job, Worker worker, int load, int similar) {}
    public record Plan(String token, long owner, Instant expiry, List<Suggestion> items) {}
    public record Confirmation(String token, List<Long> ids) {}
    private final DispatchPlans plans;
    private final CampusModel model;
    private final DispatchRepository data;
    private final OrderService orders;
    private final UserRepository users;

    public DispatchService(CampusModel model, DispatchRepository data, OrderService orders, UserRepository users, DispatchPlans plans) {
        this.plans = plans;
        this.model = model;
        this.data = data;
        this.orders = orders;
        this.users = users;
    }

    public Map<String,Object> ask(String name, String question, String preset) {
        var actor = users.actor(name);
        require(actor.admin(), FORBIDDEN, "仅管理员可使用调度助手");
        var tools = new DispatchTools();
        switch (Objects.toString(preset, "")) {
            case "workload" -> tools.workload();
            case "week" -> tools.statistics(Period.week);
            case "pending", "risk" -> tools.queue(Period.all, "全部", Urgency.ALL,
                    preset.equals("risk") ? State.ACTIVE : State.PENDING, preset.equals("risk"), "全部", false);
            case "suggest" -> tools.queue(Period.all, "全部", Urgency.ALL, State.PENDING, false, "全部", true);
            case "" -> {
                require(question != null && !question.isBlank() && question.length() <= 240, BAD_REQUEST, "请输入 1–240 字的问题");
                model.dispatch(CampusModel.clean(question), tools);
            }
            default -> throw new ApiException(BAD_REQUEST, "无效查询");
        }
        require(tools.selected()!=null && List.of("queue","workload","statistics").contains(tools.selected().tool()),
                BAD_REQUEST,"请在跨页面助手中查询设备、库存或周报");
        return execute(name,tools.selected(),preset == null || preset.isBlank() ? "ecnu-max" : "工单数据库");
    }

    Map<String,Object> execute(String name, Scope scope, String source) {
        var actor = users.actor(name);
        require(actor.admin(), FORBIDDEN, "仅管理员可使用调度助手");
        var result = new LinkedHashMap<String,Object>();
        result.put("scope", scope);
        result.put("source",source);
        if ("statistics".equals(scope.tool())) {
            result.put("stats", data.stats(scope.period()));
            return result;
        }
        List<Worker> staff = data.workers();
        if ("workload".equals(scope.tool())) {
            result.put("workers", staff);
            return result;
        }
        var options = orders.options();
        require("全部".equals(scope.category()) || options.get("categories").contains(scope.category()),
                BAD_REQUEST, "请指定系统中已有的故障类型");
        String building = CampusLocation.resolve(scope.building(),options.get("buildings"));
        var matches = data.jobs(scope, "全部".equals(building) ? null : building);
        result.put("more", matches.size() > 20);
        List<Job> jobs = matches.stream().limit(20).toList();
        if (!scope.propose() || jobs.isEmpty()) {
            result.put("jobs", jobs);
            return result;
        }
        require(!staff.isEmpty(), CONFLICT, "暂无可指派人员");
        result.put("workers", staff);
        var history = data.experience();
        var load = new HashMap<Long,Integer>();
        staff.forEach(w -> load.put(w.id(), w.active()));
        var items = new ArrayList<Suggestion>();
        for (Job job : jobs) {
            var same = history.getOrDefault(job.category(), Map.of());
            Worker best = staff.stream().min(Comparator
                    .comparingInt((Worker w) -> load.get(w.id()))
                    .thenComparingInt(w -> -same.getOrDefault(w.id(), 0))
                    .thenComparingLong(Worker::id)).orElseThrow();
            items.add(new Suggestion(job, best, load.get(best.id()), same.getOrDefault(best.id(), 0)));
            load.merge(best.id(), 1, Integer::sum);
        }
        var plan = new Plan(UUID.randomUUID().toString(), actor.id(), Instant.now().plusSeconds(300), List.copyOf(items));
        plans.save(plan);
        result.put("plan", plan);
        return result;
    }

    @Transactional
    public int confirm(String name, Confirmation input) {
        var actor = users.actor(name);
        require(actor.admin(), FORBIDDEN, "仅管理员可派单");
        Plan plan = input.token() == null ? null : plans.get(input.token());
        require(plan != null && plan.owner() == actor.id() && plan.expiry().isAfter(Instant.now()),
                CONFLICT, "方案已失效，请重新生成");
        require(input.ids() != null && !input.ids().isEmpty() && input.ids().size() <= 20,
                BAD_REQUEST, "请选择要派发的工单");
        var selected = plan.items().stream().filter(s -> input.ids().contains(s.job().id()))
                .sorted(Comparator.comparingLong(s -> s.job().id())).toList();
        require(selected.size() == input.ids().size(), BAD_REQUEST, "工单不在本次方案内或被重复选择");
        require(plans.consume(plan), CONFLICT, "方案已使用，请刷新");
        for (var item : selected) {
            orders.change(name, item.job().id(), "assign",
                    new OrderChange(item.job().version(), item.worker().id(), null, null, null));
        }
        return selected.size();
    }

    public Flux<Map<String,String>> brief(String name, Period period) {
        require(users.actor(name).admin(), FORBIDDEN, "仅管理员可查看统计");
        return model.summary("提交范围 " + period + "，按类型汇总的工单数、完工数和待派数 " + data.stats(period));
    }
}
