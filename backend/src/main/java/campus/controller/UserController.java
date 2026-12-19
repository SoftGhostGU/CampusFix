package campus.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import campus.dto.ProfileUpdate;
import campus.service.UserService;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@Tag(name="登录与个人资料")
@RestController
@RequestMapping("/api")
public class UserController {
    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @Operation(summary="获取 CSRF 令牌")
    @GetMapping("/auth/csrf")
    public CsrfToken token(CsrfToken csrf) {
        return csrf;
    }

    @Operation(summary="读取个人资料")
    @GetMapping("/me")
    public Map<String, Object> me(Principal principal) {
        return users.profile(principal.getName());
    }

    @Operation(summary="更新个人资料")
    @PatchMapping("/me")
    public Map<String, Object> edit(Principal principal, @RequestBody ProfileUpdate profile) {
        return users.update(principal.getName(), profile);
    }

    @Operation(summary="查询维修人员和当前负载（管理员）")
    @GetMapping("/admins")
    public List<Map<String, Object>> admins() {
        return users.admins();
    }
}
