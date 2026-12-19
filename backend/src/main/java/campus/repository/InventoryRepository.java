package campus.repository;

import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class InventoryRepository {
    private final JdbcTemplate db;
    public InventoryRepository(JdbcTemplate db) { this.db = db; }

    public List<Map<String,Object>> materials() {
        return db.queryForList("""
                select m.*,coalesce(t.used,0) used,coalesce(t.cost,0) cost from materials m
                left join (select material_id,sum(quantity) used,sum(quantity*price) cost
                           from order_materials group by material_id) t on t.material_id=m.id
                order by m.id
                """);
    }

    public List<Map<String,Object>> records(int offset) {
        return db.queryForList("""
                select r.*,m.name,m.unit,u.name operatorName from inventory_records r
                join materials m on m.id=r.material_id join users u on u.id=r.operator_id
                order by r.id desc limit 20 offset ?
                """,offset);
    }

    public int count() {
        return db.queryForObject("select count(*) from inventory_records",Integer.class);
    }

    public boolean create(String name, String unit, BigDecimal price, int threshold) {
        return db.update("insert ignore into materials(name,unit,price,threshold) values(?,?,?,?)",
                name,unit,price,threshold) == 1;
    }

    public boolean configure(long id, BigDecimal price, int threshold, boolean enabled) {
        return db.update("update materials set price=?,threshold=?,enabled=? where id=?",
                price,threshold,enabled,id) == 1;
    }

    // The guarded update locks the row until the order transaction commits or rolls back.
    public boolean move(long id, int delta, Long order, long actor) {
        if (db.update("""
                update materials set stock=stock+? where id=? and enabled and stock+? between 0 and 1000000000
                """,delta,id,delta) != 1) return false;
        db.update("""
                insert into inventory_records(material_id,order_id,operator_id,delta,balance,price)
                select id,?,?,?,stock,price from materials where id=?
                """,order,actor,delta,id);
        if (order != null) db.update("""
                insert into order_materials(order_id,material_id,quantity,price)
                select ?,id,?,price from materials where id=?
                """,order,-delta,id);
        return true;
    }
}
