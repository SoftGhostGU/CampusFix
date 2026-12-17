package campus.repository;

import campus.domain.Actor;
import campus.domain.OrderImage;
import campus.domain.OrderStatus;
import campus.dto.OrderForm;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {
    // Keep the existing API aliases, including orderNo and hasImage.
    static final String VIEW = """
            select o.*, concat('BX',date_format(o.created_time,'%Y%m%d'),'-',
                   lpad(o.id,greatest(4,length(o.id)),'0')) orderNo,
                   a.name assignee,u.name reporter,r.rating,r.content,
                   exists(select 1 from order_images i where i.order_id=o.id) hasImage
            from repair_orders o
            join users u on o.reporter_id=u.id
            left join users a on o.assignee_id=a.id
            left join order_reviews r on r.order_id=o.id
            """;
    private final JdbcTemplate db;

    public OrderRepository(JdbcTemplate db) {
        this.db = db;
    }

    public Optional<Map<String, Object>> detail(Actor actor, long id) {
        var result = db.queryForList(VIEW + " where o.id=? and (? or o.reporter_id=?)",
                id, actor.admin(), actor.id()).stream().findFirst();
        result.ifPresent(order -> order.put("logs", db.queryForList("""
                select l.action,l.note,l.created_at,u.name from order_logs l
                join users u on u.id=l.operator_id where l.order_id=? order by l.id desc
                """, id)));
        return result;
    }

    public record State(OrderStatus status, Long assigneeId) {}

    public Optional<State> state(Actor actor, long id) {
        return db.query("select status,assignee_id from repair_orders where id=? and (? or reporter_id=?)",
                (rs, i) -> new State(OrderStatus.valueOf(rs.getString("status")),
                        rs.getObject("assignee_id", Long.class)),
                id, actor.admin(), actor.id()).stream().findFirst();
    }

    public Optional<OrderImage> image(Actor actor, long id) {
        return db.query("""
                select i.mime,i.content from order_images i join repair_orders o on o.id=i.order_id
                where o.id=? and (? or o.reporter_id=?)
                """, (rs, i) -> new OrderImage(rs.getString(1), rs.getBytes(2)),
                id, actor.admin(), actor.id()).stream().findFirst();
    }

    // The unique (reporter_id,request_id) key serializes retries on this connection.
    public long insertOrFind(long userId, OrderForm form) {
        db.update("""
                insert into repair_orders(reporter_id,request_id,category,building,room,description,status)
                values(?,?,?,?,?,?,'PENDING') on duplicate key update id=last_insert_id(id)
                """, userId, form.requestId(), form.category(), form.building(), form.room(), form.description());
        return db.queryForObject("select last_insert_id()", Long.class);
    }

    public void saveImage(long id, OrderImage image) {
        db.update("insert into order_images(order_id,mime,content) values(?,?,?)",
                id, image.mime(), image.content());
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
