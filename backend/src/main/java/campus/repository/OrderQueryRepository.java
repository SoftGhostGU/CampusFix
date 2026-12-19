package campus.repository;

import campus.domain.CampusLocation;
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

    private static final String FULL = " from (" + OrderRepository.VIEW + ") orders";
    private static final String SUMMARY = " from (" + OrderRepository.SUMMARY + ") orders";

    private String scope(Actor actor, OrderFilter filter, Map<String, Object> args) {
        String sql = " where 1=1";
        args.put("userId", actor.id());
        if (!actor.admin()) sql += " and reporter_id=:userId";
        if (actor.admin() && "risk".equals(filter.attention())) sql += " and attention is not null";
        if (Boolean.TRUE.equals(filter.assignedToMe())) sql += " and assignee_id=:userId";
        if (StringUtils.hasText(filter.category())) {
            sql += " and category=:category";
            args.put("category", filter.category());
        }
        if (StringUtils.hasText(filter.building())) {
            sql += CampusLocation.isCampus(filter.building()) ? " and building like :building" : " and building=:building";
            args.put("building", CampusLocation.filterValue(filter.building()));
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
            sql += " and (instr(description,:keyword)>0 or instr(orderNo,:keyword)>0 or instr(assetCode,:keyword)>0"
                    + " or instr(building,:keyword)>0 or instr(room,:keyword)>0)";
            args.put("keyword", filter.q().strip());
        }
        return sql;
    }

    public Map<String, Object> duplicates(Actor actor, String building, String room, String category) {
        var args = Map.of("building", building, "room", room, "category", category, "uid", actor.id());
        // Report only whether a match exists. Never return another reporter's identity or ticket.
        var matches = db.queryForList("""
                select id from repair_orders where reporter_id=:uid and building=:building and room=:room
                and category=:category and status in ('PENDING','RETURNED','ASSIGNED','IN_PROGRESS')
                order by id desc limit 1
                """, args);
        return matches.isEmpty() ? Map.of("found", false)
                : Map.of("found", true, "id", matches.get(0).get("id"));
    }

    public Map<String, Object> list(Actor actor, OrderFilter filter, int page, int size) {
        Map<String, Object> args = new HashMap<>();
        String where = scope(actor, filter, args);
        String from = FULL + where;
        String summary = StringUtils.hasText(filter.q()) ? from : SUMMARY + where;
        // The status tabs count all matches before the selected status filter.
        Map<String, Integer> counts = new HashMap<>();
        int reviews = 0, risk = 0;
        for (var row : db.queryForList("select status,count(*) n,count(attention) risks,count(*)-count(rating) unrated"
                + summary + " group by status", args)) {
            String status = row.get("status").toString();
            counts.put(status, ((Number) row.get("n")).intValue());
            risk += ((Number) row.get("risks")).intValue();
            if ("COMPLETED".equals(status)) reviews = ((Number) row.get("unrated")).intValue();
        }
        var result = new HashMap<String,Object>();
        if (actor.admin()) {
            result.put("riskCount", risk);
        } else {
            result.put("reviewCount", reviews);
            if (page == 1 && !StringUtils.hasText(filter.status())) {
                db.queryForList("select id,description,status,assignee,building,room,hasImage" + from
                        + " and status in ('PENDING','ASSIGNED','IN_PROGRESS','RETURNED')"
                        + " order by status='RETURNED' desc,created_time desc,id desc limit 1", args)
                        .stream().findFirst().ifPresent(item -> result.put("featured",item));
            }
        }
        int total = counts.values().stream().mapToInt(Integer::intValue).sum();
        String source = StringUtils.hasText(filter.q()) || (actor.admin() && "risk".equals(filter.attention()))
                ? summary : " from repair_orders" + where;
        if (!actor.admin() && "REVIEW".equals(filter.status())) {
            source = summary + " and status='COMPLETED' and rating is null";
            total = reviews;
        } else if (StringUtils.hasText(filter.status())) {
            var states = java.util.Arrays.stream(filter.status().toUpperCase(java.util.Locale.ROOT).split(","))
                    .distinct().filter(counts::containsKey).toList();
            total = states.stream().mapToInt(counts::get).sum();
            source += " and status in (:states)";
            args.put("states",states);
        }
        String sort = "asc".equals(filter.sort()) ? " asc" : " desc";
        args.put("size", size);
        args.put("offset", (page - 1) * size);
        // Apply LIMIT to IDs before fetching the display fields. Retain stable order for tied times.
        String ids = "select id" + source + " order by created_time" + sort + ",id" + sort
                + " limit :size offset :offset";
        var items = total <= (page-1)*size ? java.util.List.of() : db.queryForList(
                "select orders.*" + FULL + " join (" + ids + ") page_ids on page_ids.id=orders.id"
                + " order by orders.created_time" + sort + ",orders.id" + sort, args);
        result.putAll(Map.of("items", items, "statusCounts", counts, "total", total, "page", page, "size", size));
        return result;
    }

    public Map<String, Object> statistics(Actor actor, OrderFilter filter) {
        Map<String, Object> args = new HashMap<>();
        String where = scope(actor, filter, args);
        String from = FULL + where;
        String summary = StringUtils.hasText(filter.q()) ? from : SUMMARY + where;
        var result = db.queryForMap("""
                select count(*) total,count(if(status='COMPLETED',1,null)) completed,
                round(avg(rating),1) averageRating,count(rating) reviewCount
                """ + summary, args);
        String base = StringUtils.hasText(filter.q()) || "risk".equals(filter.attention())
                ? summary : " from repair_orders" + where;
        String daily = "select date_format(created_time,'%Y-%m-%d') dayKey,count(*) n"
                + base + " group by dayKey order by dayKey";
        result.put("daily", db.queryForList(daily, args));
        if (filter.from() != null && filter.to() != null) {
            long days = java.time.temporal.ChronoUnit.DAYS.between(filter.from(), filter.to()) + 1;
            var previous = new HashMap<>(args);
            previous.put("start", filter.from().minusDays(days));
            previous.put("end", filter.from().minusDays(1));
            result.put("previousDaily", db.queryForList(daily, previous));
        }
        result.put("materialCost", db.queryForObject("select coalesce(sum(m.quantity*m.price),0)"
                + " from order_materials m join (select id" + base + ") tickets on tickets.id=m.order_id",
                args, java.math.BigDecimal.class));
        result.put("risks", db.queryForList("select id,description,status,dueAt,attention" + from
                + " and attention is not null order by dueAt,id limit 2",args));
        result.put("byCategory", db.queryForList("select category,count(*) n"
                + base + " group by category order by n desc, category='其他', category", args));
        result.put("byBuilding", db.queryForList("""
                select building, count(*) total,
                       count(if(status in ('PENDING','RETURNED','ASSIGNED','IN_PROGRESS'),1,null)) active,
                       count(if(status='COMPLETED',1,null)) completed,
                       count(if(status='CANCELED',1,null)) canceled
                """ + base + " group by building order by total desc, building", args));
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
        result.put("heatmap", db.queryForList("select building,category,count(*) n" + base
                + " group by building,category order by building,category", args));
        result.put("service", db.queryForMap("""
                select count(if(attention='overdue',1,null)) overdue,
                       count(if(attention='soon',1,null)) soon,
                       round(avg(timestampdiff(second,created_time,accepted)/60),1) averageMinutes,
                       count(if(accepted<=respondBy,1,null)) onTime, count(accepted) responded,
                       count(if(status='COMPLETED' and completed_at<=finishBy,1,null)) finishedOnTime
                from (select *
                """ + summary + ") filtered left join (select order_id,min(created_at) accepted from order_logs"
                + " where action='accept' group by order_id) responses on responses.order_id=filtered.id", args));
        return result;
    }
}
