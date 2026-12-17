package campus.service;

import campus.dto.ProfileUpdate;
import campus.repository.UserRepository;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static campus.exception.ApiException.require;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

@Service
public class UserService {
    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    public Map<String, Object> profile(String username) {
        return users.profile(username);
    }

    @Transactional
    public Map<String, Object> update(String username, ProfileUpdate profile) {
        require(!profile.name().isBlank() && profile.name().length() <= 40, BAD_REQUEST, "姓名请填写 1–40 个字");
        require(profile.phone().matches("([0-9]{11})?"), BAD_REQUEST, "请填写 11 位手机号");
        require(profile.email().length() <= 120 && profile.email().matches("([^@ ]+@[^@ ]+[.][^@ ]+)?"),
                BAD_REQUEST, "请检查邮箱格式");
        users.update(username, profile);
        return users.profile(username);
    }

    public List<Map<String, Object>> admins() {
        return users.admins();
    }
}
