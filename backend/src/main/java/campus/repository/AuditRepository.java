package campus.repository;

import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Repository
public class AuditRepository {
    private final JdbcTemplate db;
    public AuditRepository(JdbcTemplate db) { this.db = db; }

    public void append(String username,String module,String action,String target,String outcome,long elapsed) {
        db.update("""
            insert into operation_logs(operator_id,module,action,target,outcome,duration_ms)
            select id,?,?,?,?,? from users where username=?
            """,module,action,target,outcome,elapsed,username);
    }

    public Map<String,Object> list(String q, int page) {
        require(page > 0 && page <= 100000 && q.length()<=64, BAD_REQUEST, "查询条件无效");
        String filter = """
                 from operation_logs l join users u on u.id=l.operator_id
                 where instr(concat_ws(' ',u.name,u.username,l.module,l.action,l.target,l.outcome),?)>0
                """;
        return Map.of("items",db.queryForList("select l.*,u.name,u.username " + filter +
                " order by l.id desc limit 20 offset ?",q.strip(),(page-1)*20),
                "total",db.queryForObject("select count(*) " + filter,Integer.class,q.strip()));
    }
}
