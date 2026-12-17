package campus.service;

import campus.domain.Actor;
import campus.domain.OrderImage;
import campus.dto.OrderFilter;
import campus.exception.ApiException;
import campus.repository.*;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional(readOnly = true)
public class OrderQueryService {
    private final UserRepository users;
    private final OrderRepository orders;
    private final OrderQueryRepository queries;

    public OrderQueryService(UserRepository users, OrderRepository orders, OrderQueryRepository queries) {
        this.users = users;
        this.orders = orders;
        this.queries = queries;
    }

    public Map<String, Object> list(String username, OrderFilter filter, int page, int size) {
        require(page > 0 && page <= 100000 && size > 0 && size <= 50, BAD_REQUEST, "分页参数无效");
        require(!filter.reversedDates(), BAD_REQUEST, "结束日期不能早于开始日期");
        return queries.list(users.actor(username), filter, page, size);
    }

    public Map<String, Object> statistics(String username, OrderFilter filter) {
        Actor actor = users.actor(username);
        require(actor.admin(), FORBIDDEN, "仅管理员可查看维修统计");
        require(!filter.reversedDates(), BAD_REQUEST, "结束日期不能早于开始日期");
        return queries.statistics(actor, filter);
    }

    public Map<String, Object> detail(String username, long id) {
        return orders.detail(users.actor(username), id)
                .orElseThrow(() -> new ApiException(NOT_FOUND, "未找到工单"));
    }

    public Map<String, Object> duplicates(String username, String building, String room, String category) {
        return queries.duplicates(users.actor(username), building, room.strip(), category);
    }

    public OrderImage image(String username, long id, String stage, int index) {
        require(("before".equals(stage) || "after".equals(stage)) && index >= 0 && index < 5,
                BAD_REQUEST, "照片序号无效");
        return orders.image(users.actor(username), id, stage, index)
                .orElseThrow(() -> new ApiException(NOT_FOUND, "未找到现场照片"));
    }
}
