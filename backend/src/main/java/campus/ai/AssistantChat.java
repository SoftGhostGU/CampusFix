package campus.ai;

import campus.domain.CampusLocation;
import campus.domain.Actor;
import campus.exception.ApiException;
import campus.repository.AssistantRepository;
import campus.repository.UserRepository;
import campus.service.OrderService;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import static campus.ai.DispatchTools.*;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
public class AssistantChat {
    public record Request(String question,String preset,String context,String assetCode,Long orderId) {}
    public record Draft(String building,String room,String category,String description) implements Serializable {}
    record Turn(long owner,String id,Instant expires,Scope scope,String keyword,Draft draft,Long orderId,List<Long> visible,String facts) implements Serializable {}
    private static final String KEY = AssistantChat.class.getName();
    private static final Pattern DEVICE = Pattern.compile("(?i)(?<![A-Z0-9])[A-Z][A-Z0-9]*-[A-Z0-9-]{1,20}(?![A-Z0-9])");
    private final CampusModel model;
    private final UserRepository users;
    private final DispatchService dispatch;
    private final AssistantRepository data;
    private final OrderService orders;
    private final StudentAssistant student;

    public AssistantChat(CampusModel model,UserRepository users,DispatchService dispatch,
                         AssistantRepository data,OrderService orders,StudentAssistant student) {
        this.model=model;
        this.users=users;
        this.dispatch=dispatch;
        this.data=data;
        this.orders=orders;
        this.student=student;
    }

    public Map<String,Object> chat(String username,Request request,HttpSession session) {
        Actor actor=users.actor(username);
        String q=Objects.toString(request.question(),"").strip();
        String preset=Objects.toString(request.preset(),"");
        require(q.length()<=240 && (!q.isBlank() || !preset.isEmpty()),BAD_REQUEST,"请输入 1–240 字的问题");
        // The client gets an opaque continuation ID. Never reuse a context from another user or tab.
        Turn last = session.getAttribute(KEY) instanceof Turn t && t.owner()==actor.id()
                && t.id().equals(request.context()) && t.expires().isAfter(Instant.now()) ? t : null;
        if (last==null && request.context()!=null && !request.context().isBlank() && preset.isEmpty())
            throw new ApiException(CONFLICT,"上轮上下文已过期，请开始新对话并重新说明条件");
        Map<String,Object> answer=actor.admin() ? admin(username,q,preset,last,request.assetCode())
                : student.ask(actor,q,preset,last,request.orderId());
        String id=UUID.randomUUID().toString();
        var visible=answer.get("personal") instanceof List<?> rows ? rows.stream()
                .map(row->((Number)((Map<?,?>)row).get("id")).longValue()).toList() : List.<Long>of();
        session.setAttribute(KEY,new Turn(actor.id(),id,Instant.now().plusSeconds(900),
                (Scope)answer.get("scope"),Objects.toString(answer.get("keyword"),""),
                (Draft)answer.get("draft"),(Long)answer.get("orderId"),visible,actor.admin()?facts(answer):""));
        answer.put("context",id);
        return answer;
    }

    // Only retain the displayed snapshot. No photos, people, room numbers or raw order text enter the summary.
    private String facts(Map<String,Object> answer) {
        if (answer.get("report") instanceof Map<?,?> report) {
            return "按提交日期统计 "+report.get("start")+" 至 "+report.get("end")
                    +"，范围 "+report.get("building")+" / "+report.get("category")
                    +"。total提交，finished已完成，active未结，pending待派单，overdue当前超时，reworks返修，cost材料费（元）。"
                    +report.get("totals")+" 楼栋前8 "+report.get("buildings")+" 类型前8 "+report.get("types")
                    +" 历史领用和当前库存前10 "+report.get("materials");
        }
        if(answer.containsKey("history") && answer.get("devices") instanceof List<?> devices) {
            var asset=(Map<?,?>)devices.get(0);
            return "设备类型 "+asset.get("category")+"，累计完工 "+asset.get("finished")
                    +"，未结 "+asset.get("openCount")+"，材料费（元） "+asset.get("cost")
                    +"。材料参考 "+answer.get("parts")+"。仅提出核查建议，不推断更换、故障原因或实际所需材料。";
        }
        return "";
    }

    public Flux<Map<String,String>> interpret(String username,String id,HttpSession session) {
        Actor actor=users.actor(username);
        require(actor.admin(),FORBIDDEN,"仅管理员可解读");
        Turn last=session.getAttribute(KEY) instanceof Turn turn ? turn:null;
        require(last!=null && last.owner()==actor.id() && last.id().equals(id) && last.expires().isAfter(Instant.now())
                && !last.facts().isBlank(),CONFLICT,"数据快照已失效，请重新查询");
        return model.summary(last.facts());
    }

    private Map<String,Object> admin(String name,String q,String preset,Turn last,String current) {
        var tools=new DispatchTools();
        String device=current!=null && current.matches("[A-Z0-9-]{3,24}") ? current : "";
        String previous=last==null ? "" : last.keyword();
        if (preset.isEmpty() && (device.isBlank() || q.matches(".*(它|刚才|上一台).*")) && !previous.isBlank()
                && last!=null && last.scope()!=null && List.of("ASSET","PARTS").contains(last.scope().tool()))
            device=previous;
        String source="业务数据库";
        if (!preset.isEmpty()) {
            switch(preset) {
                case "asset" -> tools.inspect(Topic.ASSET,device,Period.all,"全部","全部");
                case "parts" -> tools.inspect(Topic.PARTS,device,Period.all,"全部","全部");
                case "low" -> tools.inspect(Topic.LOW,"",Period.all,"全部","全部");
                case "weekly" -> tools.inspect(Topic.REPORT,"",Period.week,"全部","全部");
                default -> { return dispatch.ask(name,"",preset); }
            }
        } else {
            if (model.available()) {
                try {
                    String hints=last==null ? "无" : last.scope()+", keyword="+last.keyword();
                    model.dispatch(CampusModel.clean("上轮筛选："+hints+"；当前设备："+device+"；本轮问题："+q),tools);
                    source="ecnu-max · 业务数据库";
                } catch (ApiException e) {
                    if(e.status()==TOO_MANY_REQUESTS)throw e;
                    source="本地规则 · 业务数据库";
                }
            }
            if(tools.selected()==null) {
                source="本地规则 · 业务数据库";
                local(tools,q,device,last);
            }
        }
        var scope=tools.selected();
        require(scope!=null,BAD_REQUEST,"请说明要查询的工单、设备编号或物资名称");
        if (preset.isEmpty() && List.of("queue","REPORT","statistics").contains(scope.tool())) {
            var buildings=orders.options().get("buildings");
            String requested=CampusLocation.find(q,buildings).building();
            String place=requested.isEmpty() ? CampusLocation.resolve(scope.building(),buildings) : requested;
            if ("queue".equals(scope.tool()))
                scope=tools.queue(scope.period(),scope.category(),scope.priority(),scope.status(),scope.risk(),place,scope.propose());
            else if ("REPORT".equals(scope.tool()) || !"全部".equals(place))
                scope=tools.inspect(Topic.REPORT,"",scope.period(),scope.category(),place);
        }
        if ("queue".equals(scope.tool()) && scope.propose() && preset.isBlank()
                && !q.matches("(?s).*(派单|改派|分配|调度|派给|分给|安排|推荐).*"))
            scope=tools.queue(scope.period(),scope.category(),scope.priority(),scope.status(),scope.risk(),scope.building(),false);
        if(List.of("queue","statistics","workload").contains(scope.tool()))return dispatch.execute(name,scope,source);
        var result=new LinkedHashMap<String,Object>();
        result.put("source",source);
        String term=tools.keyword().strip();
        if(Set.of("全部","无","null").contains(term))term="";
        require(term.length()<=48,BAD_REQUEST,"名称过长，请输入设备编号或物资简称");
        switch(Topic.valueOf(scope.tool())) {
            case ASSET,PARTS -> {
                var matcher=DEVICE.matcher(q);
                if(matcher.find())term=matcher.group().toUpperCase(Locale.ROOT);
                else if(!device.isBlank() && (term.isBlank() || q.matches(".*(这台|它|该设备|刚才).*")))term=device;
                var devices=data.equipment(term);
                result.put("devices",devices.stream().limit(10).toList());
                result.put("moreDevices",devices.size()>10);
                if(devices.size()==1 || (!devices.isEmpty() && term.equalsIgnoreCase(devices.get(0).get("code").toString()))) {
                    var a=devices.get(0);
                    long id=((Number)a.get("id")).longValue();
                    term=a.get("code").toString();
                    result.put("devices",List.of(a));
                    result.put("moreDevices",false);
                    result.put("history",data.recent(id));
                    result.put("parts",data.materialsFor(id,a.get("category").toString()));
                    result.put("note",assessment(a));
                } else result.put("note",devices.isEmpty()?"没有找到设备，请核对编号。":"选择设备或继续输入完整编号，可核对维修履历、费用与备料。");
            }
            case STOCK,LOW -> {
                var stock=data.stock(term,scope.tool().equals("LOW"));
                result.put("stock",stock.stream().limit(20).toList());
                result.put("moreStock",stock.size()>20);
            }
            case REPORT -> {
                var options=orders.options();
                String category=choice(scope.category(),options.get("categories"));
                String building=CampusLocation.resolve(scope.building(),options.get("buildings"));
                Period period=scope.period()==Period.all ? Period.week : scope.period();
                scope=tools.inspect(Topic.REPORT,"",period,category,building);
                result.put("report",data.report(period,category,building));
                term="";
            }
        }
        result.put("scope",scope);
        result.put("keyword",term);
        return result;
    }

    private String assessment(Map<String,Object> a) {
        int open=((Number)a.get("openCount")).intValue();
        int finished=((Number)a.get("finished")).intValue();
        if(open>1)return "有 "+open+" 张未结单，派工前请先比对描述，排查重复报修。";
        if(finished>=2)return "已有 "+finished+" 次完工记录，建议对照历次结果，确认是否为同一故障复发。";
        if(open==1)return "仍有一张工单未结，请先核对当前处理进度，再决定是否另行派工。";
        return "暂无未结工单，现有履历不足以判断是否存在反复故障。";
    }

    private String choice(String name,List<String> options) {
        if(name.isBlank() || "全部".equals(name))return "全部";
        return options.stream().filter(v->v.replace(" ","").equals(name.replace(" ",""))).findFirst()
                .orElseThrow(()->new ApiException(BAD_REQUEST,"未找到对应的楼栋或类型，请核对查询条件"));
    }

    static String match(String text,List<String> options) {
        return options.stream().filter(s->text.replace(" ","").contains(s.replace(" ","")))
                .max(Comparator.comparingInt(String::length)).orElse("");
    }

    private void local(DispatchTools tools,String q,String device,Turn last) {
        var options=orders.options();
        var prior=last==null ? null : last.scope();
        String building=CampusLocation.find(q,options.get("buildings")).building(), category=match(q,options.get("categories"));
        boolean follow=prior!=null && !q.contains("全部") && q.matches("(?s).*(那|呢|这些|只看|其中|改成|再看|刚才|换成).*");
        if(building.isBlank())building=follow ? prior.building() : "全部";
        if(category.isBlank())category=follow ? prior.category() : "全部";
        Period time=q.contains("今天") ? Period.today : q.matches(".*(月|30天|三十天).*") ? Period.month :
                q.matches(".*(周|七天|7天).*") ? Period.week : follow ? prior.period() : Period.all;
        var code=DEVICE.matcher(q);
        if(code.find())device=code.group().toUpperCase(Locale.ROOT);
        if(q.matches(".*(周报|月报|楼栋排名|哪.*楼|故障分布|报修量|维修统计|工单统计).*") || follow && prior.tool().equals("REPORT") && !q.matches(".*(设备|余量|库存预警|低库存).*"))
            tools.inspect(Topic.REPORT,"",time,category,building);
        else if(q.matches(".*(低库存|库存预警|缺货|库存不足).*"))tools.inspect(Topic.LOW,"",Period.all,"全部","全部");
        else if(!device.isBlank() && q.matches(".*(物资|材料|领用|备料|库存|耗材|配件).*") && (DEVICE.matcher(q).find() || q.matches(".*(这台|该设备|刚才|它|备料|领用|耗材|配件).*")))
            tools.inspect(Topic.PARTS,device,Period.all,"全部","全部");
        else if(q.contains("设备") || DEVICE.matcher(q).find() || !device.isBlank() && q.matches(".*(它|履历|历史|花费|修过).*"))
            tools.inspect(Topic.ASSET,device,Period.all,"全部","全部");
        else if(q.matches(".*(库存|物资|余量|还剩|多少个).*")) {
            String keyword=q.replaceAll("请问|帮我查|查一下|一下|的|库存|物资|还有|剩余|余量|还剩|有多少个|多少个|有多少|多少|几个|[？?，。 ]","").strip();
            tools.inspect(Topic.STOCK,keyword,Period.all,"全部","全部");
        } else if(q.matches(".*(工作量|负载|忙闲).*") && !q.matches(".*(分给|派单|安排|分配).*"))tools.workload();
        else if(q.matches(".*(工单|派单|超时|报修|分配|分给).*") || follow && prior.tool().equals("queue")) {
            boolean propose=q.matches(".*(推荐派单|派给|分给|分配|安排派单).*");
            State state=q.contains("待派单") ? State.PENDING : q.contains("待接单") ? State.ASSIGNED :
                    q.contains("维修中") ? State.IN_PROGRESS : q.contains("已完成") ? State.COMPLETED : follow?prior.status():State.ALL;
            Urgency urgency=q.matches(".*(紧急|P0).*")?Urgency.P0:follow?prior.priority():Urgency.ALL;
            tools.queue(time,category,urgency,state,q.contains("超时") || follow && prior.risk(),building,propose);
        }
    }
}
