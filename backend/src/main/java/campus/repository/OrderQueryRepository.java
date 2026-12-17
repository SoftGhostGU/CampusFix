package campus.repository;

import campus.domain.Actor;
import campus.dto.OrderFilter;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

@Repository
public class OrderQueryRepository {
    private final NamedParameterJdbcTemplate db;

    public OrderQueryRepository(NamedParameterJdbcTemplate db) {
        this.db = db;
    }

    private String scope(Actor actor, OrderFilter filter, Map<String, Object> args) {
        String sql = " from (" + OrderRepository.VIEW + ") as orders where 1=1";
        args.put("userId", actor.id());
        if (!actor.admin()) sql += " and reporter_id=:userId";
        if (actor.admin() && "risk".equals(filter.attention())) sql += " and attention is not null";
        if (Boolean.TRUE.equals(filter.assignedToMe())) sql += " and assignee_id=:userId";
        if (StringUtils.hasText(filter.category())) {
            sql += " and category=:category";
            args.put("category", filter.category());
        }
        if (StringUtils.hasText(filter.building())) {
            sql += " and building=:building";
            args.put("building", filter.building());
        }
        if (filter.from() != null) {
            sql += " and created_time>=:start";
            args.put("start", filter.from());
        }
        if (filter.to() != null) {
            sql += " and created_time<date_add(:end,interval 1 day)";
            args.put("end", filter.to());
        }
        if (StringUtils.hasText(filter.q())) {
            sql += " and (instr(description,:keyword)>0 or instr(orderNo,:keyword)>0)";
            args.put("keyword", filter.q().strip());
        }
        return sql;
    }

    public Map<String, Object> duplicates(Actor actor, String building, String room, String category) {
        var args = Map.of("building", building, "room", room, "category", category, "uid", actor.id());
        // Report only whether a match exists. Never return another reporter's identity or ticket.
        var matches = db.queryForList("""
                select id from repair_orders where reporter_id=:uid and building=:building and room=:room
                and category=:category and status in ('PENDING','ASSIGNED','IN_PROGRESS')
                order by id desc limit 1
                """, args);
        return matches.isEmpty() ? Map.of("found", false)
                : Map.of("found", true, "id", matches.get(0).get("id"));
    }

    public Map<String, Object> list(Actor actor, OrderFilter filter, int page, int size) {
        Map<String, Object> args = new HashMap<>();
        String from = scope(actor, filter, args);
        // The status tabs count all matches before the selected status filter.
        Map<String, Integer> counts = new HashMap<>();
        db.query("select status,count(*) n" + from + " group by status", args, rs -> {
            counts.put(rs.getString("status"), rs.getInt("n"));
        });
        if (StringUtils.hasText(filter.status())) {
            from += " and find_in_set(status,:states)";
            args.put("states", filter.status());
        }
        int total = db.queryForObject("select count(*)" + from, args, Integer.class);
        String sort = "asc".equals(filter.sort()) ? " asc" : " desc";
        args.put("size", size);
        args.put("offset", (page - 1) * size);
        var items = db.queryForList("select *" + from + " order by created_time" + sort +
                ",id" + sort + " limit :size offset :offset", args);
        return Map.of("items", items, "statusCounts", counts, "total", total, "page", page, "size", size);
    }

    public Map<String, Object> statistics(Actor actor, OrderFilter filter) {
        Map<String, Object> args = new HashMap<>();
        String from = scope(actor, filter, args);
        var result = db.queryForMap("""
                select count(*) total,count(if(status='COMPLETED',1,null)) completed,
                round(avg(rating),1) averageRating,count(rating) reviewCount
                """ + from, args);
        result.put("daily", db.queryForList("select date_format(created_time,'%Y-%m-%d') dayKey,count(*) n"
                + from + " group by dayKey order by dayKey", args));
        result.put("byCategory", db.queryForList("select category,count(*) n"
                + from + " group by category order by n desc, category='其他', category", args));
        result.put("byBuilding", db.queryForList("""
                select building, count(*) total,
                       count(if(status in ('PENDING','ASSIGNED','IN_PROGRESS'),1,null)) active,
                       count(if(status='COMPLETED',1,null)) completed,
                       count(if(status='CANCELED',1,null)) canceled
                """ + from + " group by building order by total desc, building", args));
        result.put("byAssignee", db.queryForList("""
                select assignee_id, assignee,
                       count(if(status='ASSIGNED',1,null)) assigned,
                       count(if(status='IN_PROGRESS',1,null)) working,
                       count(if(status='COMPLETED',1,null)) completed,
                       round(avg(rating),1) rating
                """ + from + " and assignee_id is not null group by assignee_id,assignee"
                + " order by working desc, assigned desc, assignee_id", args));
        result.put("oldestPending", db.queryForList("""
                select id,orderNo,description,building,room,created_time,status,
                       greatest(0,timestampdiff(minute,created_time,now())) waitingMinutes
                """ + from + " and status='PENDING' order by created_time,id limit 5", args));
        result.put("heatmap", db.queryForList("select building,category,count(*) n" + from
                + " group by building,category order by building,category", args));
        result.put("service", db.queryForMap("""
                select count(if(attention='overdue',1,null)) overdue,
                       count(if(attention='soon',1,null)) soon,
                       round(avg(timestampdiff(second,created_time,accepted)/60),1) averageMinutes,
                       count(if(accepted<=respondBy,1,null)) onTime, count(accepted) responded,
                       count(if(status='COMPLETED' and completed_at<=finishBy,1,null)) finishedOnTime
                from (select *
                """ + from + ") filtered left join (select order_id,min(created_at) accepted from order_logs"
                + " where action='accept' group by order_id) responses on responses.order_id=filtered.id", args));
        return result;
    }
}
