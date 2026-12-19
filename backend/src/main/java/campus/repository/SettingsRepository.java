package campus.repository;

import campus.domain.CampusLocation;
import java.util.*;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.*;

@Repository
public class SettingsRepository {
    private final JdbcTemplate db;
    public SettingsRepository(JdbcTemplate db) { this.db = db; }

    @Cacheable(cacheNames="dictionary-ecnu-v5",key="#kind + ':' + #active")
    public List<String> labels(String kind, boolean active) {
        return db.queryForList("select label from repair_dictionary where kind=?"
                + (active ? " and enabled" : "") + " order by label='其他',id", String.class, kind);
    }

    @Cacheable(cacheNames="dictionary-ecnu-v5",key="'buildingGroups'")
    public Map<String,String> buildingGroups() {
        var groups = new LinkedHashMap<String,String>();
        db.query("select label,building_group from repair_dictionary where kind='building' and building_group is not null order by id",
                rs -> { groups.put(rs.getString(1),rs.getString(2)); });
        return groups;
    }

    public List<Map<String,Object>> rules() {
        return db.queryForList("select * from priority_rules order by priority");
    }

    public Map<String,Object> settings() {
        return Map.of("entries", db.queryForList("select * from repair_dictionary order by id"),
                "staff", db.queryForList("""
                    select u.id,u.name,s.enabled from users u join staff_availability s on u.id=s.user_id
                    where u.role='ADMIN' order by u.id
                    """), "rules", rules());
    }

    @CacheEvict(cacheNames="dictionary-ecnu-v5",allEntries=true)
    public void add(String kind, String label) {
        require(Set.of("building","category").contains(kind), BAD_REQUEST, "字典类型无效");
        require(label != null && !label.isBlank() && !label.strip().equals("全部") && !CampusLocation.isCampus(label.strip())
                && label.length() <= (kind.equals("category") ? 20 : 32)
                && !label.matches("(?s).*[|\\p{Cntrl}].*"), BAD_REQUEST, "请检查名称和长度");
        require(db.update("insert ignore into repair_dictionary(kind,label) values(?,?)",kind,label.strip()) == 1,
                CONFLICT, "名称已存在，请检查已停用的选项");
    }

    @Transactional
    @CacheEvict(cacheNames="dictionary-ecnu-v5",allEntries=true)
    public void toggle(String kind, long id, boolean enabled) {
        boolean staff = "staff".equals(kind);
        require(staff || "building".equals(kind) || "category".equals(kind), BAD_REQUEST, "配置类型无效");
        var active = staff
                ? db.queryForList("select user_id from staff_availability where enabled order by user_id for update",Long.class)
                : db.queryForList("select id from repair_dictionary where kind=? and enabled order by id for update",Long.class,kind);
        require(enabled || active.size() > 1 || !active.contains(id), CONFLICT, "至少保留一个可用选项");
        int changed = staff
                ? db.update("update staff_availability set enabled=? where user_id=?", enabled,id)
                : db.update("update repair_dictionary set enabled=? where id=? and kind=?", enabled,id,kind);
        require(changed == 1, NOT_FOUND, "未找到配置");
    }

    public void setRule(String priority, int response, int completion) {
        require(response > 0 && completion >= response && completion <= 525600, BAD_REQUEST,
                "接单期限须为正数，完工期限不得早于接单期限或超过一年");
        require(db.update("update priority_rules set response_minutes=?,completion_minutes=? where priority=?",
                response,completion,priority) == 1, NOT_FOUND, "优先级无效");
    }
}
