package campus.service;

import campus.domain.*;
import campus.dto.OrderChange;
import campus.dto.OrderForm;
import campus.exception.ApiException;
import campus.repository.OrderRepository;
import campus.repository.SettingsRepository;
import campus.repository.UserRepository;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import static campus.domain.OrderStatus.*;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
public class OrderService {
    private static final String CONFLICT_MESSAGE = "工单已更新，请核对最新状态";
    private final UserRepository users;
    private final OrderRepository orders;
    private final ImageService images;
    private final NoticeService notices;
    private final SettingsRepository settings;
    private final InventoryService inventory;
    private final AssetService assets;
    private final ReportUploads uploads;

    public OrderService(UserRepository users, OrderRepository orders, ImageService images, NoticeService notices,
                        SettingsRepository settings, InventoryService inventory, AssetService assets, ReportUploads uploads) {
        this.users = users;
        this.orders = orders;
        this.images = images;
        this.notices = notices;
        this.settings = settings;
        this.inventory = inventory;
        this.assets = assets;
        this.uploads = uploads;
    }

    public Map<String, List<String>> options() {
        return Map.of("categories", settings.labels("category", false), "buildings", settings.labels("building", false),
                "activeCategories",settings.labels("category",true), "activeBuildings",settings.labels("building",true));
    }

    public Map<String,Object> formOptions() {
        var options = options();
        var result = new HashMap<String,Object>(options);
        result.put("buildingGroups",settings.buildingGroups());
        result.put("buildingAliases",CampusLocation.aliases(options.get("buildings")));
        result.put("rules",settings.rules());
        return result;
    }

    // A concurrent retry may wait for the first insert. Read its committed photo and log afterwards.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> create(String username, OrderForm form, List<MultipartFile> files) {
        return create(username,form,files,null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String,Object> create(String username, OrderForm form, List<MultipartFile> files, List<String> tokens) {
        Actor actor = users.actor(username);
        require(!actor.admin(), FORBIDDEN, "仅普通用户可以提交报修");
        require(form.requestId() != null && form.requestId().matches("[A-Za-z0-9-]{8,64}"),
                BAD_REQUEST, "提交标识无效，请重新提交");
        require(form.building()!=null && form.category()!=null && form.category().length()<=20
                && form.building().length()<=32, BAD_REQUEST, "请选择有效的楼栋和类型");
        require(!form.room().isEmpty() && form.room().length() <= 20, BAD_REQUEST, "请填写有效的房间号");
        require(form.description().length() >= 5 && form.description().length() <= 500,
                BAD_REQUEST, "故障描述请填写 5–500 个字");
        if (tokens != null) require((files == null || files.isEmpty()) && !tokens.isEmpty() && tokens.size() <= 5
                && tokens.stream().allMatch(t -> t.matches("[a-f0-9]{64}")), BAD_REQUEST, "请上传 1–5 张现场照片");
        var photos = tokens == null ? images.decodeAll(files) : null;
        long id = orders.insertOrFind(actor.id(), form);
        var prior = detail(actor, id);
        if ((int) prior.get("beforeCount") > 0) {
            require(form.building().equals(prior.get("building")) && form.room().equals(prior.get("room"))
                    && form.category().equals(prior.get("category")) && form.description().equals(prior.get("description"))
                    && Objects.equals(form.assetCode(),prior.get("assetCode"))
                    && form.priority().name().equals(prior.get("priority"))
                    && (int) prior.get("beforeCount") == (tokens == null ? photos.size() : tokens.size()), CONFLICT, "提交内容已变化，请核对原工单");
            for (int i = 0; i < (int) prior.get("beforeCount"); i++) {
                var old = orders.image(actor, id, "before", i);
                require(old.isPresent() && (tokens == null ? Arrays.equals(old.get().content(), photos.get(i).content())
                        : tokens.get(i).equals(ReportUploads.digest(old.get()))),
                        CONFLICT, "照片已变化，请核对原工单");
            }
            return prior;
        }
        require(settings.labels("category",true).contains(form.category()), BAD_REQUEST, "故障类型已停用或无效");
        require(settings.labels("building",true).contains(form.building()), BAD_REQUEST, "楼栋已停用或无效");
        if (form.assetCode()!=null) assets.link(id,form);
        orders.saveTargets(id, form.priority());
        orders.saveImages(id, "before", tokens == null ? photos : uploads.consume(actor.id(),tokens));
        orders.log(id, actor.id(), "create", "提交报修");
        notices.record(id, actor.id(), "create");
        return detail(actor, id);
    }

    @Transactional
    public Map<String, Object> change(String username, long id, String action, OrderChange change) {
        return change(username, id, action, change, List.of());
    }

    @Transactional
    public Map<String, Object> change(String username, long id, String action, OrderChange change,
                                       List<MultipartFile> files) {
        Actor actor = users.actor(username);
        var state = orders.state(actor, id).orElseThrow(() -> new ApiException(NOT_FOUND, "未找到工单"));
        if ("review".equals(action)) {
            review(actor, id, state.status(), change);
            notices.record(id, actor.id(), "review");
            return detail(actor, id);
        }

        Long assignee = state.assigneeId();
        String result = null;
        String note;
        OrderStatus next;
        switch (action) {
            case "cancel" -> {
                require(!actor.admin(), FORBIDDEN, "只有报修人可以撤回");
                next = CANCELED;
                note = "已撤回报修";
            }
            case "return" -> {
                require(actor.admin(), FORBIDDEN, "只有管理员可以退回");
                next = RETURNED;
                note = "退回补充：" + reason(change);
            }
            case "resubmit" -> {
                require(!actor.admin(), FORBIDDEN, "只有报修人可以补充");
                next = PENDING;
                note = "补充说明：" + reason(change);
            }
            case "rework" -> {
                require(!actor.admin(), FORBIDDEN, "只有报修人可以申请返修");
                String description = reason(change);
                require(description.length() >= 5, BAD_REQUEST, "返修原因至少 5 个字");
                require(change.version()!=null && orders.reserveRework(id,change.version()),CONFLICT,CONFLICT_MESSAGE);
                var original = detail(actor,id);
                long child = orders.rework(id,description);
                assets.inherit(id,child);
                orders.saveTargets(child,Priority.valueOf(original.get("priority").toString()));
                orders.log(id,actor.id(),"rework","已申请返修，关联工单 #" + child);
                orders.log(child,actor.id(),"create","返修申请，原工单 #" + id);
                notices.record(child,actor.id(),"rework");
                return detail(actor,id);
            }
            case "assign", "reassign" -> {
                require(actor.admin(), FORBIDDEN, "仅管理员可以派单");
                boolean redirect = "reassign".equals(action);
                require(state.status() == (redirect ? ASSIGNED : PENDING), CONFLICT, CONFLICT_MESSAGE);
                next = ASSIGNED;
                assignee = change.assigneeId();
                require(assignee != null, BAD_REQUEST, "请选择处理人");
                require(!Objects.equals(state.assigneeId(),assignee), BAD_REQUEST, "请选择其他处理人");
                String name = users.adminName(assignee)
                        .orElseThrow(() -> new ApiException(BAD_REQUEST, "处理人无效，请重新选择"));
                note = redirect ? "由" + detail(actor,id).get("assignee") + "改派给" + name + "，原因：" + reason(change)
                        : "已派给" + name;
            }
            case "accept" -> {
                requireAssigned(actor, assignee);
                next = IN_PROGRESS;
                note = "已接单";
            }
            case "complete" -> {
                requireAssigned(actor, assignee);
                next = COMPLETED;
                result = Objects.toString(change.resultDesc(), "").strip();
                require(result.length() >= 5 && result.length() <= 500, BAD_REQUEST, "维修结果请填写 5–500 个字");
                note = "已完成维修";
            }
            default -> throw new ApiException(NOT_FOUND, "未知工单操作");
        }
        require(state.status().canMoveTo(next), CONFLICT, CONFLICT_MESSAGE);
        require(change.version() != null, BAD_REQUEST, "缺少工单版本，请刷新");
        var photos = files.isEmpty() ? List.<OrderImage>of() : images.decodeAll(files);
        require(orders.update(id, change.version(), state.status(), next, assignee, result),
                CONFLICT, CONFLICT_MESSAGE);
        if (next == COMPLETED) {
            if (change.materials()!=null && !change.materials().isEmpty())
                inventory.consume(id,change.materials(),actor.id());
            if (!photos.isEmpty()) orders.saveImages(id, "after", photos);
        } else if (next == PENDING && !photos.isEmpty()) {
            int start = (int) detail(actor,id).get("beforeCount");
            require(start + photos.size() <= 5, BAD_REQUEST, "现场照片合计不能超过 5 张");
            orders.appendImages(id,"before",photos,start);
            note += "（新增 " + photos.size() + " 张照片）";
        }
        orders.log(id, actor.id(), action, note);
        notices.record(id, actor.id(), action);
        return detail(actor, id);
    }

    private String reason(OrderChange change) {
        String reason = Objects.toString(change.content(),"").strip();
        require(!reason.isEmpty() && reason.length()<=300, BAD_REQUEST, "请填写 1–300 字说明");
        return reason;
    }

    private void requireAssigned(Actor actor, Long assignee) {
        require(actor.admin() && Objects.equals(assignee, actor.id()), FORBIDDEN, "仅被指派人可以处理");
    }

    private void review(Actor actor, long id, OrderStatus status, OrderChange change) {
        require(!actor.admin(), FORBIDDEN, "仅报修人可以评价");
        require(status == COMPLETED, CONFLICT, "请在维修完成后评价");
        require(change.rating() != null && change.rating() >= 1 && change.rating() <= 5,
                BAD_REQUEST, "请选择 1–5 星");
        require(change.content() == null || change.content().length() <= 300, BAD_REQUEST, "评价不能超过 300 字");
        require(orders.review(id, actor.id(), change.rating(), change.content()), CONFLICT, "该工单已经评价过了");
    }

    private Map<String, Object> detail(Actor actor, long id) {
        return orders.detail(actor, id).orElseThrow(() -> new ApiException(NOT_FOUND, "未找到工单"));
    }
}
