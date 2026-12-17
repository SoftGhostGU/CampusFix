package campus.repository;

import campus.domain.Actor;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class NoticeRepository {
    private final JdbcTemplate db;

    public NoticeRepository(JdbcTemplate db) {
        this.db = db;
    }

    public List<Map<String, Object>> recent(Actor actor) {
        return db.queryForList("""
                select n.id,n.order_id,n.kind,n.created_at,o.description,o.status
                from order_notices n join repair_orders o on o.id=n.order_id
                where (n.actor_id is null or n.actor_id<>?)
                  and (? or (o.reporter_id=? and n.actor_id is not null))
                order by n.id desc limit 30
                """, actor.id(), actor.admin(), actor.id());
    }

    public boolean insert(long orderId, Long actorId, String kind) {
        return db.update("insert ignore into order_notices(order_id,actor_id,kind) values(?,?,?)",
                orderId, actorId, kind) == 1;
    }

    public long reporter(long id) {
        return db.queryForObject("select reporter_id from repair_orders where id=?", Long.class, id);
    }

    public record Alert(long id, String kind) {}

    public List<Alert> due() {
        return db.query("""
                select risks.id,risks.kind from (
                    select id, concat(if(status='IN_PROGRESS','repair_','response_'),attention) kind
                    from (
                """ + OrderRepository.VIEW + """
                    ) q where attention is not null
                ) risks left join order_notices n on n.order_id=risks.id and n.kind=risks.kind
                where n.id is null
                """, (rs, i) -> new Alert(rs.getLong(1), rs.getString(2)));
    }
}
