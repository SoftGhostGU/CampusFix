package campus.repository;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import campus.dto.AssetForm;

@Repository
public class AssetRepository {
    private final JdbcTemplate db;
    public AssetRepository(JdbcTemplate db) { this.db = db; }

    public List<Map<String,Object>> list() {
        return db.queryForList("""
                select a.*,coalesce(h.finished,0) finished,coalesce(h.openCount,0) openCount,
                       coalesce(h.cost,0) cost,h.lastRepair
                from assets a left join (
                  select link.asset_id,count(if(o.status='COMPLETED',1,null)) finished,
                    count(if(o.status not in ('COMPLETED','CANCELED'),1,null)) openCount,
                    max(o.completed_at) lastRepair, sum(m.cost) cost
                  from order_assets link join repair_orders o on o.id=link.order_id
                  left join (select order_id,sum(quantity*price) cost from order_materials group by order_id) m
                    on m.order_id=o.id group by link.asset_id
                ) h on h.asset_id=a.id order by a.id
                """);
    }

    public List<Map<String,Object>> history(long id) {
        return db.queryForList("""
                select o.id,o.description,o.status,o.created_time,o.completed_at,o.result_desc,o.building,o.room,
                       u.name assignee,coalesce((select sum(quantity*price) from order_materials where order_id=o.id),0) cost
                from order_assets l join repair_orders o on l.order_id=o.id
                left join users u on u.id=o.assignee_id where l.asset_id=? order by o.created_time desc,o.id desc
                """, id);
    }

    public record Label(long id,String code,String name,String building,String room,String category) {}

    public Optional<Label> available(String code, boolean lock) {
        return db.query("""
                select a.id,a.code,a.name,a.building,a.room,a.category from assets a
                join repair_dictionary b on b.kind='building' and b.label=a.building and b.enabled
                join repair_dictionary c on c.kind='category' and c.label=a.category and c.enabled
                where a.code=? and a.state='ACTIVE'
                """ + (lock ? " for share" : ""),
                (r,i) -> new Label(r.getLong(1), r.getString(2), r.getString(3),
                        r.getString(4), r.getString(5), r.getString(6)),code).stream().findFirst();
    }

    public void link(long order, long asset) {
        db.update("insert into order_assets(order_id,asset_id) values(?,?)",order,asset);
    }

    public void inherit(long parent, long child) {
        db.update("insert into order_assets(order_id,asset_id) select ?,asset_id from order_assets where order_id=?",
                child,parent);
    }

    public long create(AssetForm form) {
        db.update("insert into assets(code,name,building,room,category) values(?,?,?,?,?)",
                form.code(),form.name(),form.building(),form.room(),form.category());
        return db.queryForObject("select last_insert_id()",Long.class);
    }

    public boolean edit(long id, AssetForm form) {
        return db.update("""
                update assets set name=?,building=?,room=?,category=?,state=?,version=version+1
                where id=? and code=? and version=? and state<>'RETIRED'
                """,form.name(),form.building(),form.room(),form.category(),form.state(),id,form.code(),form.version()) == 1;
    }
}
