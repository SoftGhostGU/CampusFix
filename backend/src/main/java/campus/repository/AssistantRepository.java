package campus.repository;

import campus.domain.CampusLocation;
import campus.ai.DispatchTools.Period;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class AssistantRepository {
    private final JdbcTemplate db;
    private final NamedParameterJdbcTemplate named;

    public AssistantRepository(JdbcTemplate db) {
        this.db = db;
        this.named = new NamedParameterJdbcTemplate(db);
    }

    // Always bind the reporter. The UI may supply a ticket number, never a user ID.
    public List<Map<String,Object>> personal(long owner, String filter, Long id, String number) {
        String where = switch (filter) {
            case "working" -> " and status='IN_PROGRESS'";
            case "active" -> " and status not in ('COMPLETED','CANCELED')";
            case "review" -> " and status='COMPLETED' and rating is null";
            case "done" -> " and status='COMPLETED'";
            case "returned" -> " and status='RETURNED'";
            default -> "";
        };
        return db.queryForList("""
                select id,orderNo,description,status,assignee,building,room,rating,created_time,result_desc,
                   (select note from order_logs where order_id=q.id order by id desc limit 1) lastNote
                from (
                """ + OrderRepository.VIEW + """
                ) q where reporter_id=? and (? is null or id=?) and (? is null or orderNo=?)
                """ + where + " order by created_time desc,id desc limit 6",owner,id,id,number,number);
    }

    public List<Map<String,Object>> stock(String name,boolean low) {
        return db.queryForList("""
                select id,name,unit,stock,threshold,price,enabled from materials
                where instr(name,?)>0 and (?=false or (enabled and stock<=threshold))
                order by enabled desc,stock<=threshold desc,stock-threshold,id limit 21
                """,name,low);
    }

    public List<Map<String,Object>> equipment(String match) {
        return db.queryForList("""
                select a.id,a.name,a.code,a.state,a.building,a.room,a.category,count(o.id) tickets,
                       count(o.completed_at) finished,max(o.completed_at) lastRepair,
                       count(if(o.status not in ('COMPLETED','CANCELED'),1,null)) openCount,
                       coalesce(sum(m.cost),0) cost
                from assets a left join order_assets l on a.id=l.asset_id
                left join repair_orders o on o.id=l.order_id
                left join (select order_id,sum(price*quantity) cost from order_materials group by order_id) m
                    on m.order_id=o.id
                where instr(a.code,?)>0 or instr(a.name,?)>0
                group by a.id order by (a.code=?) desc,tickets desc,openCount desc,a.id limit 11
                """,match,match,match);
    }

    public List<Map<String,Object>> recent(long asset) {
        return db.queryForList("""
                select o.id,o.created_time,o.description,o.status,o.result_desc from order_assets l
                join repair_orders o on o.id=l.order_id where l.asset_id=?
                order by o.created_time desc,o.id desc limit 4
                """,asset);
    }

    // Aggregate usage before joining inventory. Historical usage is evidence, not a forecast.
    private List<Map<String,Object>> parts(String scope,Map<String,?> args) {
        return named.queryForList("""
                select m.id,m.name,m.unit,m.stock,m.threshold,m.enabled,sum(x.quantity) used,
                       count(distinct x.order_id) ordersCount
                from order_materials x join materials m on m.id=x.material_id
                join repair_orders o on o.id=x.order_id left join order_assets l on l.order_id=o.id
                where
                """ + scope + " group by m.id order by used desc,m.id limit 10",args);
    }

    public Map<String,Object> materialsFor(long id,String category) {
        var rows = parts("l.asset_id=:id",Map.of("id",id));
        boolean sameDevice = !rows.isEmpty();
        if (!sameDevice) rows = parts("o.category=:category",Map.of("category",category));
        return Map.of("basis",sameDevice ? "本设备历次领用" : "同类工单历次领用","rows",rows);
    }

    public Map<String,Object> report(Period period,String category,String building) {
        var end = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        var start = switch (period) {
            case today -> end;
            case week -> end.minusDays(6);
            case month -> end.minusDays(29);
            case all -> LocalDate.of(1970,1,1);
        };
        var args = Map.of("start",start,"until",end.plusDays(1),"category",category,"building",CampusLocation.filterValue(building));
        String scope = """
                o.created_time>=:start and o.created_time<:until
                and (:category='全部' or o.category=:category)
                """ + (CampusLocation.isCampus(building) ? " and o.building like :building"
                        : " and (:building='全部' or o.building=:building)");
        var totals = named.queryForMap("""
                select count(*) total,count(o.completed_at) finished,
                       count(if(o.status='PENDING',1,null)) pending,
                       count(if(o.status not in ('COMPLETED','CANCELED'),1,null)) active,
                       count(if(o.attention='overdue',1,null)) overdue,
                       count(l.child_id) reworks,coalesce(sum(m.cost),0) cost
                from (
                """ + OrderRepository.VIEW + """
                ) o left join repair_links l on l.child_id=o.id
                left join (select order_id,sum(quantity*price) cost from order_materials group by order_id) m on m.order_id=o.id
                where
                """ + scope,args);
        var buildings = named.queryForList("select o.building label,count(*) n from repair_orders o where "
                + scope + " group by o.building order by n desc,label limit 8",args);
        var types = named.queryForList("select o.category label,count(*) n from repair_orders o where "
                + scope + " group by o.category order by n desc,label limit 8",args);
        return Map.of("totals",totals, "buildings",buildings,"types",types,
                "start",start,"end",end,"category",category,"building",building,
                "materials",parts(scope,args));
    }
}
