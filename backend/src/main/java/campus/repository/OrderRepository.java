package campus.repository;

import campus.domain.Actor;
import campus.domain.OrderImage;
import campus.domain.OrderStatus;
import campus.domain.Priority;
import campus.dto.OrderForm;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {
    // Keep the existing API aliases, including orderNo and hasImage.
    static final String VIEW = """
            select detail.*,
                case when status in ('PENDING','ASSIGNED','IN_PROGRESS') then
                    case when now() >= dueAt then 'overdue'
                         when timestampdiff(second,now(),dueAt) <= targetMinutes * 12 then 'soon'
                    end
                end attention
            from (
            select o.*, concat('BX',date_format(o.created_time,'%Y%m%d'),'-',
                   lpad(o.id,greatest(4,length(o.id)),'0')) orderNo,
                   a.name assignee,u.name reporter,r.rating,r.content,
                   exists(select 1 from order_images i where i.order_id=o.id) hasImage,
                   coalesce(t.priority,'P2') priority,
                   if(o.status in ('PENDING','ASSIGNED'),coalesce(t.response_minutes,1440),
                        coalesce(t.completion_minutes,2880)) targetMinutes,
                   timestampadd(minute,if(o.status in ('PENDING','ASSIGNED'),coalesce(t.response_minutes,1440),
                        coalesce(t.completion_minutes,2880)),o.created_time) dueAt,
                   timestampadd(minute,coalesce(t.response_minutes,1440),o.created_time) respondBy,
                   timestampadd(minute,coalesce(t.completion_minutes,2880),o.created_time) finishBy
            from repair_orders o
            left join order_targets t on t.order_id=o.id
            join users u on o.reporter_id=u.id
            left join users a on o.assignee_id=a.id
            left join order_reviews r on r.order_id=o.id
            ) detail
            """;
    private final JdbcTemplate db;

    public OrderRepository(JdbcTemplate db) {
        this.db = db;
    }

    public Optional<Map<String, Object>> detail(Actor actor, long id) {
        var result = db.queryForList(VIEW + " where detail.id=? and (? or detail.reporter_id=?)",
                id, actor.admin(), actor.id()).stream().findFirst();
        result.ifPresent(order -> order.put("logs", db.queryForList("""
                select l.action,l.note,l.created_at,u.name from order_logs l
                join users u on u.id=l.operator_id where l.order_id=? order by l.id desc
                """, id)));
        result.ifPresent(order -> {
            var counts = db.queryForMap("""
                    select count(if(stage='before',1,null)) extra, count(if(stage='after',1,null)) finished
                    from order_photos where order_id=?
                    """, id);
            int first = order.get("hasImage") instanceof Number n ? n.intValue()
                    : Boolean.TRUE.equals(order.get("hasImage")) ? 1 : 0;
            order.put("beforeCount", first + ((Number) counts.get("extra")).intValue());
            order.put("afterCount", counts.get("finished"));
        });
        return result;
    }

    public record State(OrderStatus status, Long assigneeId) {}

    public Optional<State> state(Actor actor, long id) {
        return db.query("select status,assignee_id from repair_orders where id=? and (? or reporter_id=?)",
                (rs, i) -> new State(OrderStatus.valueOf(rs.getString("status")),
                        rs.getObject("assignee_id", Long.class)),
                id, actor.admin(), actor.id()).stream().findFirst();
    }

    public Optional<OrderImage> image(Actor actor, long id, String stage, int index) {
        boolean cover = stage.equals("before") && index == 0;
        String sql = """
                select i.mime,i.content from %s i join repair_orders o on o.id=i.order_id
                where o.id=? and (? or o.reporter_id=?)
                """.formatted(cover ? "order_images" : "order_photos");
        if (!cover) sql += " and i.stage=? and i.position_no=?";
        Object[] args = cover ? new Object[]{id, actor.admin(), actor.id()}
                : new Object[]{id, actor.admin(), actor.id(), stage, index};
        return db.query(sql, (rs, i) -> new OrderImage(rs.getString(1), rs.getBytes(2)), args)
                .stream().findFirst();
    }

    // The unique (reporter_id,request_id) key serializes retries on this connection.
    public long insertOrFind(long userId, OrderForm form) {
        db.update("""
                insert into repair_orders(reporter_id,request_id,category,building,room,description,status)
                values(?,?,?,?,?,?,'PENDING') on duplicate key update id=last_insert_id(id)
                """, userId, form.requestId(), form.category(), form.building(), form.room(), form.description());
        return db.queryForObject("select last_insert_id()", Long.class);
    }

    public void saveImages(long id, String stage, List<OrderImage> photos) {
        for (int i = 0; i < photos.size(); i++) {
            var image = photos.get(i);
            if (i == 0 && stage.equals("before")) {
                db.update("insert into order_images(order_id,mime,content) values(?,?,?)",
                        id, image.mime(), image.content());
            } else {
                db.update("insert into order_photos(order_id,stage,position_no,mime,content) values(?,?,?,?,?)",
                        id, stage, i, image.mime(), image.content());
            }
        }
    }

    public void saveTargets(long id, Priority priority) {
        db.update("insert into order_targets(order_id,priority,response_minutes,completion_minutes) values(?,?,?,?)",
                id, priority.name(), priority.responseMinutes, priority.completionMinutes);
    }

    public boolean update(long id, int version, OrderStatus previous, OrderStatus next,
                          Long assigneeId, String result) {
        return db.update("""
                update repair_orders set status=?,assignee_id=?,result_desc=?,
                completed_at=if(?='COMPLETED',now(),null),version=version+1
                where id=? and version=? and status=?
                """, next.name(), assigneeId, result, next.name(), id, version, previous.name()) == 1;
    }

    public void log(long id, long userId, String action, String note) {
        db.update("insert into order_logs(order_id,operator_id,action,note) values(?,?,?,?)",
                id, userId, action, note);
    }

    public boolean review(long id, long userId, int rating, String content) {
        return db.update("insert ignore into order_reviews(order_id,reviewer_id,rating,content) values(?,?,?,?)",
                id, userId, rating, content) == 1;
    }
}
