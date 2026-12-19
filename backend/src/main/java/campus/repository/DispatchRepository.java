package campus.repository;

import campus.domain.CampusLocation;
import campus.ai.DispatchService.Job;
import campus.ai.DispatchService.Worker;
import campus.ai.DispatchTools.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DispatchRepository {
    private final JdbcTemplate db;

    public DispatchRepository(JdbcTemplate db) { this.db = db; }

    private String dates(Period period) {
        return switch (period) {
            case today -> " and created_time >= curdate()";
            case month -> " and created_time >= curdate() - interval 29 day";
            case week -> " and created_time >= curdate() - interval 6 day";
            case all -> "";
        };
    }

    public List<Job> jobs(Scope scope, String building) {
        String sql = "select * from (" + OrderRepository.VIEW + ") q where 1=1" + dates(scope.period());
        List<Object> args = new ArrayList<>();
        if (scope.status() == State.ACTIVE) {
            sql += " and status in ('PENDING','RETURNED','ASSIGNED','IN_PROGRESS')";
        } else if (scope.status() != State.ALL) {
            sql += " and status=?";
            args.add(scope.status().name());
        }
        if (scope.risk()) sql += " and attention is not null";
        if (!"全部".equals(scope.category())) {
            sql += " and category=?";
            args.add(scope.category());
        }
        if (scope.priority() != Urgency.ALL) {
            sql += " and priority=?";
            args.add(scope.priority().name());
        }
        if (building != null) {
            sql += CampusLocation.isCampus(building) ? " and building like ?" : " and building=?";
            args.add(CampusLocation.filterValue(building));
        }
        return db.query(sql + " order by priority,dueAt,id limit 21", (r,i) -> new Job(r.getLong("id"),
                r.getString("orderNo"), r.getString("building") + " · " + r.getString("room"),
                r.getString("description"), r.getString("category"), r.getString("priority"),
                r.getString("status"), r.getString("attention"), r.getInt("version")), args.toArray());
    }

    public List<Worker> workers() {
        return db.query("""
                select u.id,u.name,count(if(o.status in ('ASSIGNED','IN_PROGRESS'),1,null)) active,
                count(o.completed_at) finished,round(avg(timestampdiff(minute,o.created_time,o.completed_at))/60,1) hoursAvg,
                round(avg(r.rating),1) rating
                from users u left join repair_orders o on o.assignee_id=u.id
                left join order_reviews r on r.order_id=o.id where u.role='ADMIN' and exists(select 1 from staff_availability s where s.user_id=u.id and s.enabled)
                group by u.id,u.name order by active,u.id
                """, (r,i) -> new Worker(r.getLong(1),r.getString(2),r.getInt(3),r.getInt(4),
                r.getObject(5,Double.class),r.getObject(6,Double.class)));
    }

    public Map<String,Map<Long,Integer>> experience() {
        var result = new HashMap<String,Map<Long,Integer>>();
        db.query("""
                select category,assignee_id,count(*) from repair_orders
                where status='COMPLETED' group by category,assignee_id
                """, r -> {
            result.computeIfAbsent(r.getString(1), k -> new HashMap<>()).put(r.getLong(2),r.getInt(3));
        });
        return result;
    }

    public List<Map<String,Object>> stats(Period period) {
        return db.queryForList("select category,count(*) total,count(completed_at) completed,"
                + "count(if(status='PENDING',1,null)) pending from repair_orders where 1=1"
                + dates(period) + " group by category order by total desc");
    }

    public record Case(long id, String number, String fault, String solution) {}

    public List<Case> history(String category) {
        return db.query("""
                select id,concat('BX',date_format(created_time,'%Y%m%d'),'-',lpad(id,greatest(4,length(id)),'0')),
                description,result_desc from repair_orders where status='COMPLETED' and category=?
                and result_desc is not null order by completed_at desc,id desc limit 20
                """, (r,i) -> new Case(r.getLong(1),r.getString(2),r.getString(3),r.getString(4)), category);
    }
}
