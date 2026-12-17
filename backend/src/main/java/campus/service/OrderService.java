package campus.service;

import campus.domain.*;
import campus.dto.OrderChange;
import campus.dto.OrderForm;
import campus.exception.ApiException;
import campus.repository.OrderRepository;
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
    private static final List<String> CATEGORIES = List.of("水暖", "电气", "门窗", "家具", "其他");
    private static final List<String> BUILDINGS = List.of("松园 1 栋", "松园 3 栋", "竹园 1 栋", "竹园 2 栋", "明德楼");
    private static final String CONFLICT_MESSAGE = "工单已更新，请核对最新状态";
    private final UserRepository users;
    private final OrderRepository orders;
    private final ImageService images;
    private final NoticeService notices;

    public OrderService(UserRepository users, OrderRepository orders, ImageService images, NoticeService notices) {
        this.users = users;
        this.orders = orders;
        this.images = images;
        this.notices = notices;
    }

    public Map<String, List<String>> options() {
        return Map.of("categories", CATEGORIES, "buildings", BUILDINGS);
    }

    // A concurrent retry may wait for the first insert. Read its committed photo and log afterwards.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> create(String username, OrderForm form, List<MultipartFile> files) {
        Actor actor = users.actor(username);
        require(!actor.admin(), FORBIDDEN, "仅普通用户可以提交报修");
        require(form.requestId() != null && form.requestId().matches("[A-Za-z0-9-]{8,64}"),
                BAD_REQUEST, "提交标识无效，请重新提交");
        require(form.category() != null && CATEGORIES.contains(form.category()), BAD_REQUEST, "请选择故障类型");
        require(form.building() != null && BUILDINGS.contains(form.building()), BAD_REQUEST, "请选择楼栋");
        require(!form.room().isEmpty() && form.room().length() <= 20, BAD_REQUEST, "请填写有效的房间号");
        require(form.description().length() >= 5 && form.description().length() <= 500,
                BAD_REQUEST, "故障描述请填写 5–500 个字");
        var photos = images.decodeAll(files);
        long id = orders.insertOrFind(actor.id(), form);
        var prior = detail(actor, id);
        if ((int) prior.get("beforeCount") > 0) {
            require(form.building().equals(prior.get("building")) && form.room().equals(prior.get("room"))
                    && form.category().equals(prior.get("category")) && form.description().equals(prior.get("description"))
                    && form.priority().name().equals(prior.get("priority"))
                    && (int) prior.get("beforeCount") == photos.size(), CONFLICT, "提交内容已变化，请核对原工单");
            for (int i = 0; i < photos.size(); i++) {
                var old = orders.image(actor, id, "before", i);
                require(old.isPresent() && Arrays.equals(old.get().content(), photos.get(i).content()),
                        CONFLICT, "照片已变化，请核对原工单");
            }
            return prior;
        }
        orders.saveTargets(id, form.priority());
        orders.saveImages(id, "before", photos);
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
            case "assign" -> {
                require(actor.admin(), FORBIDDEN, "仅管理员可以派单");
                next = ASSIGNED;
                assignee = change.assigneeId();
                require(assignee != null, BAD_REQUEST, "请选择处理人");
                note = "已派给" + users.adminName(assignee)
                        .orElseThrow(() -> new ApiException(BAD_REQUEST, "处理人无效，请重新选择"));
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
        if (!photos.isEmpty()) orders.saveImages(id, "after", photos);
        orders.log(id, actor.id(), action, note);
        notices.record(id, actor.id(), action);
        return detail(actor, id);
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
