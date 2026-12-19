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
    private static final String ATTENTION = """
                case when status in ('PENDING','ASSIGNED','IN_PROGRESS') then
                    case when now() >= dueAt then 'overdue'
                         when timestampdiff(second,now(),dueAt) <= targetMinutes * 12 then 'soon'
                    end
                end attention
            """;
    private static final String DEADLINES = """
                   coalesce(t.priority,'P2') priority,
                   if(o.status in ('PENDING','ASSIGNED'),coalesce(t.response_minutes,1440),
                        coalesce(t.completion_minutes,2880)) targetMinutes,
                   timestampadd(minute,if(o.status in ('PENDING','ASSIGNED'),coalesce(t.response_minutes,1440),
                        coalesce(t.completion_minutes,2880)),o.created_time) dueAt,
                   timestampadd(minute,coalesce(t.response_minutes,1440),o.created_time) respondBy,
                   timestampadd(minute,coalesce(t.completion_minutes,2880),o.created_time) finishBy
            """;
    // Counts and deadline checks do not need photos, staff names or asset details.
    static final String SUMMARY = "select detail.*, " + ATTENTION + """
            from (select o.id,o.status,o.created_time,o.reporter_id,o.assignee_id,o.category,o.building,o.completed_at,r.rating,
            """ + DEADLINES + """
            from repair_orders o left join order_targets t on t.order_id=o.id
            left join order_reviews r on r.order_id=o.id
            ) detail
            """;

    static final String VIEW = "select detail.*, " + ATTENTION + """
            from (
            select o.*, concat('BX',date_format(o.created_time,'%Y%m%d'),'-',
                   lpad(o.id,greatest(4,length(o.id)),'0')) orderNo,
                   a.name assignee,u.name reporter,r.rating,r.content,
                   device.code assetCode,device.name assetName,i.order_id is not null hasImage,
            """ + DEADLINES + """
            from repair_orders o
            left join order_images i on i.order_id=o.id
            left join order_assets binding on binding.order_id=o.id
            left join assets device on device.id=binding.asset_id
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
            order.put("parentId", db.queryForList("select parent_id from repair_links where child_id=?",Long.class,id)
                    .stream().findFirst().orElse(null));
            order.put("childId", db.queryForList("select child_id from repair_links where parent_id=?",Long.class,id)
                    .stream().findFirst().orElse(null));
            if (actor.admin()) order.put("materials", db.queryForList("""
                    select m.name,m.unit,a.quantity,a.price,a.quantity*a.price cost from order_materials a
                    join materials m on m.id=a.material_id where a.order_id=? order by a.material_id
                    """,id));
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
        appendImages(id, stage, photos, 0);
    }

    public void appendImages(long id, String stage, List<OrderImage> photos, int start) {
        for (int i = 0; i < photos.size(); i++) {
            var image = photos.get(i);
            if (start+i == 0 && stage.equals("before")) {
                db.update("insert into order_images(order_id,mime,content) values(?,?,?)",
                        id, image.mime(), image.content());
            } else {
                db.update("insert into order_photos(order_id,stage,position_no,mime,content) values(?,?,?,?,?)",
                        id, stage, start+i, image.mime(), image.content());
            }
        }
    }

    public void saveTargets(long id, Priority priority) {
        db.update("""
                insert into order_targets(order_id,priority,response_minutes,completion_minutes)
                select ?,priority,response_minutes,completion_minutes from priority_rules where priority=?
                """,id,priority.name());
    }

    public boolean reserveRework(long id, int version) {
        return db.update("""
                update repair_orders set version=version+1 where id=? and version=? and status='COMPLETED'
                and not exists(select 1 from repair_links where parent_id=?)
                """,id,version,id) == 1;
    }

    public long rework(long id, String reason) {
        db.update("""
                insert into repair_orders(reporter_id,request_id,category,building,room,description,status)
                select reporter_id,uuid(),category,building,room,?,'PENDING' from repair_orders where id=?
                """,reason,id);
        long child = db.queryForObject("select last_insert_id()", Long.class);
        db.update("insert into repair_links(parent_id,child_id) values(?,?)",id,child);
        return child;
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
