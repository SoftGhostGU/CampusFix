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

    private static final String VISIBLE = """
            where (n.actor_id is null or n.actor_id<>?)
              and (? or (o.reporter_id=? and n.actor_id is not null))
            """;

    public List<Map<String, Object>> recent(Actor actor) {
        return db.queryForList("""
                select n.id,n.order_id,substring_index(n.kind, ':', 1) kind,n.created_at,o.description,o.status,
                       coalesce(r.through_id,0) readThrough
                from order_notices n join repair_orders o on o.id=n.order_id
                left join notice_reads r on r.user_id=?
                """ + VISIBLE + " order by n.id desc limit 30", actor.id(),actor.id(),actor.admin(),actor.id());
    }

    public long markRead(Actor actor,long through) {
        // Only advance to a visible notice. A slower device cannot move the cursor backwards.
        if (db.queryForList("""
                select n.id from order_notices n join repair_orders o on o.id=n.order_id
                """ + VISIBLE + " and n.id=?",Long.class,actor.id(),actor.admin(),actor.id(),through).isEmpty())
            throw new campus.exception.ApiException(org.springframework.http.HttpStatus.NOT_FOUND,"未找到通知");
        db.update("""
                insert into notice_reads(user_id,through_id) values(?,?)
                on duplicate key update through_id=greatest(through_id,?)
                """,actor.id(),through,through);
        return db.queryForObject("select through_id from notice_reads where user_id=?",Long.class,actor.id());
    }

    public boolean insert(long orderId, Long actorId, String kind) {
        // Repeated user actions are unique per committed order revision. Timers remain once per deadline.
        if (List.of("return", "resubmit", "reassign").contains(kind)) {
            kind += ":" + db.queryForObject("select version from repair_orders where id=?", Integer.class, orderId);
        }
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
                """ + OrderRepository.SUMMARY + """
                    ) q where attention is not null
                ) risks left join order_notices n on n.order_id=risks.id and n.kind=risks.kind
                where n.id is null
                """, (rs, i) -> new Alert(rs.getLong(1), rs.getString(2)));
    }
}
