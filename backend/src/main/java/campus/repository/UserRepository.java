package campus.repository;

import campus.domain.Actor;
import campus.dto.ProfileUpdate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class UserRepository {
    private final JdbcTemplate db;

    public UserRepository(JdbcTemplate db) {
        this.db = db;
    }

    public record Credentials(String username, String hash, String role) {}

    public Optional<Credentials> credentials(String username) {
        return db.query("select username,password_hash,role from users where username=?",
                (rs, i) -> new Credentials(rs.getString(1), rs.getString(2), rs.getString(3)), username)
                .stream().findFirst();
    }

    public Actor actor(String username) {
        return db.queryForObject("select id,role from users where username=?",
                (rs, i) -> new Actor(rs.getLong(1), "ADMIN".equals(rs.getString(2))), username);
    }

    public Map<String, Object> profile(String username) {
        return db.queryForMap("select id,username,name,role,phone,email from users where username=?", username);
    }

    public void update(String username, ProfileUpdate profile) {
        db.update("update users set name=?,phone=?,email=? where username=?",
                profile.name(), profile.phone(), profile.email(), username);
    }

    public List<Map<String, Object>> admins() {
        return db.queryForList("""
                select u.id,u.name,(select count(*) from repair_orders o where o.assignee_id=u.id
                    and o.status in ('ASSIGNED','IN_PROGRESS')) active
                from users u join staff_availability sa on sa.user_id=u.id
                where u.role='ADMIN' and sa.enabled order by u.id
                """);
    }

    public Optional<String> adminName(Long id) {
        return db.queryForList("select name from users join staff_availability on user_id=id where id=? and role='ADMIN' and enabled for share", String.class, id)
                .stream().findFirst();
    }
}
