package campus.ai;

import campus.domain.CampusLocation;
import campus.domain.Actor;
import campus.exception.ApiException;
import campus.repository.AssistantRepository;
import campus.service.OrderService;
import java.util.*;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import static campus.ai.AssistantChat.*;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
public class StudentAssistant {
    private static final Pattern NUMBER=Pattern.compile("(?i)BX[0-9]{8}-[0-9]{4,18}");
    private static final Pattern ROOM=Pattern.compile("(?i)(?<![a-z0-9])([A-Z]?[0-9]{3,5}[A-Z]?)(?![a-z0-9])");
    private final AssistantRepository data;
    private final OrderService orders;
    private final CampusModel model;

    public StudentAssistant(AssistantRepository data,OrderService orders,CampusModel model) {
        this.data=data;
        this.orders=orders;
        this.model=model;
    }

    Map<String,Object> ask(Actor actor,String question,String preset,Turn last,Long current) {
        require(!actor.admin(),FORBIDDEN,"仅供报修人使用");
        require(Set.of("","mine","active","review","draft","current").contains(preset),FORBIDDEN,"没有此工具的使用权限");
        var result=new LinkedHashMap<String,Object>();
        result.put("source","我的报修");
        var number=NUMBER.matcher(question);
        String orderNo=number.find()?number.group().toUpperCase(Locale.ROOT):null;
        boolean pendingReview=question.matches("(?s).*(待评价|未评价|没(?:有)?评价|没评过).*");
        boolean status=pendingReview || question.matches("(?s).*(进度|未完成|这张|最新工单|哪一单|第.[张单个]|第一单|最新一单|已完成|还没修|维修中|催单|谁接|到哪|什么时候|工单号|待补充|我的工单|我的报修|处理人|这单|那单|怎么评价|怎么撤回).*");
        if(preset.equals("draft") || preset.isEmpty() && !status && orderNo==null
                && (last!=null && last.draft()!=null || question.matches("(?s).*(报修|坏了|漏水|断电|故障|不亮|损坏|堵塞|没水|漏电|异响|不通|没电|不制冷|打不开).*"))) {
            return draft(question,preset.isEmpty() && last!=null ? last.draft():null);
        }
        if(preset.isEmpty() && !status && orderNo==null) {
            result.put("note","我可以查询你自己的工单，或逐步帮你填写报修。请描述故障，或选择下方的查询。");
            return result;
        }
        String filter=preset;
        if(preset.isBlank()) {
            if(question.contains("维修中"))filter="working";
            else if(pendingReview)filter="review";
            else if(question.contains("待补充"))filter="returned";
            else if(question.contains("已完成"))filter="done";
            else if(question.matches(".*(还没修|未完成).*"))filter="active";
        }
        Long target=null;
        if(preset.equals("current") || preset.isEmpty() && orderNo==null && question.matches(".*(当前|这单|这张|这个|那单|刚才|谁接|处理人|什么时候).*"))
            target=current!=null ? current : last!=null ? last.orderId() : null;
        if(preset.equals("current"))require(target!=null,BAD_REQUEST,"请先打开工单详情");
        var index=Pattern.compile("第([一二三四五1-5])(?:张|单|个)").matcher(question);
        if(index.find() && last!=null && !last.visible().isEmpty() && orderNo==null) {
            String digit=index.group(1);
            int i="一二三四五".indexOf(digit);
            if(i<0)i=Integer.parseInt(digit)-1;
            require(i<last.visible().size(),BAD_REQUEST,"上次列表没有这条记录，请核对序号");
            target=last.visible().get(i);
        }
        var rows=data.personal(actor.id(),filter,target,orderNo);
        if(question.matches(".*(第一张|第一单|最新一单|最新工单).*"))rows=rows.stream().limit(1).toList();
        result.put("personal",rows.stream().limit(5).toList());
        result.put("more",rows.size()>5);
        if(rows.isEmpty())result.put("note","没有匹配的本人报修记录。");
        else if(rows.size()==1) {
            var order=rows.get(0);
            result.put("orderId",((Number)order.get("id")).longValue());
            result.put("note",switch(order.get("status").toString()) {
                case "PENDING" -> "正在等待审核。派单之前可在详情中撤回。";
                case "RETURNED" -> "请按退回原因补充说明或照片，再提交审核。";
                case "ASSIGNED" -> "已派给"+order.get("assignee")+"，正在等待接单。";
                case "IN_PROGRESS" -> order.get("assignee")+"已接单，维修完成后你会收到通知。";
                case "COMPLETED" -> order.get("rating")==null?"维修已完成，可在详情页核对结果并评价。":"已完成维修并评价。";
                default -> "工单已撤回。";
            });
        } else result.put("note","以下为你最近的匹配记录。点开工单后可以继续问「这单进度如何」。");
        return result;
    }

    private Map<String,Object> draft(String question,Draft prior) {
        var result=new LinkedHashMap<String,Object>();
        var options=orders.options();
        var categories=options.get("activeCategories");
        var location=CampusLocation.find(question,options.get("activeBuildings"));
        String building=CampusLocation.isCampus(location.building()) ? "" : location.building();
        String category=match(question,categories);
        var matcher=Pattern.compile("[0-9一二三四五六七八九]+[层楼][东西南北]?(?:公共)?(?:盥洗室|洗漱间|卫生间|浴室|洗衣房|自习室|走廊|楼梯间|入口|茶水间)")
                .matcher(location.remaining());
        String room=matcher.find()?matcher.group():"";
        if(room.isEmpty()) {
            matcher=ROOM.matcher(location.remaining());
            if(matcher.find())room=matcher.group();
        }
        String detail=room.isEmpty() ? location.remaining() : location.remaining().replace(room+"室","").replace(room,"");
        detail=detail
                .replaceAll("我要报修|我想报修|帮我报修|帮我提交|我要申请|故障类型|房间号|报修|在此|^[，。 、：]+|[，。 、：]+$","").strip();
        if(prior!=null) {
            if(building.isBlank() && location.building().isBlank())building=prior.building();
            if(room.isBlank() && building.equals(prior.building()))room=prior.room();
            if(category.isBlank())category=prior.category();
        }
        String description=prior==null?"":prior.description();
        if(detail.length()>=2 && !detail.equals(category) && !detail.matches(".*(改成|改为|换成|更正为).{0,6}")) {
            String fault=CampusModel.clean(detail.replaceFirst("^[，。 、：]+",""));
            if(!fault.isBlank())description=description.isBlank()?fault:description+"，"+fault;
        }
        String source="报修表单";
        if(!description.isBlank() && model.available() && !detail.isBlank() && !detail.equals(category)) {
            try {
                var answer=model.generate("将故障描述整理成一句话，保留原有细节。返回 description 和 category。"
                        +"故障分类从以下名称选，无法确定填空字符串："+String.join("、",categories)
                        +"。不输出地点、姓名、电话、维修操作或已提交的声明。",description,null,false);
                String refined=CampusModel.clean(answer.path("description").asText());
                if(refined.length()>=5 && refined.length()<=500)description=refined;
                String proposed=answer.path("category").asText();
                if(category.isBlank() && categories.contains(proposed))category=proposed;
                source="ecnu-plus · 待核对草稿";
            } catch (ApiException e) { source="本地草稿 · 模型暂不可用"; }
        }
        if(category.isBlank()) {
            if(description.matches("(?s).*(水管|水槽|漏水|龙头|排水|下水道|水池|淋浴|地漏|洗手池|花洒|盥洗).*") && categories.contains("水暖"))category="水暖";
            if(description.matches("(?s).*(灯|电线|插座|开关|漏电).*") && categories.contains("电气"))category="电气";
        }
        if(category.isBlank()) {
            if(description.matches(".*(投影|话筒|幕布|讲台电脑).*") && categories.contains("多媒体"))category="多媒体";
            else if(description.matches(".*(门锁|门把手|窗户|窗框).*") && categories.contains("门窗"))category="门窗";
            else if(description.matches(".*(桌|椅|床板|护栏|衣柜).*") && categories.contains("家具"))category="家具";
            else if(description.matches(".*(读卡器|刷卡).*") && categories.contains("门禁"))category="门禁";
        }
        require(description.length()<=500,BAD_REQUEST,"描述较长，请精简后再补充");
        var missing=new ArrayList<String>();
        if(description.length()<5)missing.add("具体故障（至少 5 个字）");
        if(building.isEmpty())missing.add("校区和楼栋（如普陀·中北18舍）");
        if(room.isEmpty())missing.add("房间号或公共区域");
        if(category.isEmpty())missing.add("故障类型");
        result.put("source",source);
        result.put("draft",new Draft(building,room,category,description));
        result.put("note",missing.isEmpty()?"草稿已整理好。请核对后带入报修页，上传照片并亲自提交。"
                :"还需要"+String.join("、",missing)+"。可以分几次告诉我。");
        return result;
    }
}
