package campus.controller;

import campus.dto.ProfileUpdate;
import campus.service.UserService;
import java.security.Principal;
import java.util.List;
import java.util.Map;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class UserController {
    private final UserService users;

    public UserController(UserService users) {
        this.users = users;
    }

    @GetMapping("/auth/csrf")
    public CsrfToken token(CsrfToken csrf) {
        return csrf;
    }

    @GetMapping("/me")
    public Map<String, Object> me(Principal principal) {
        return users.profile(principal.getName());
    }

    @PatchMapping("/me")
    public Map<String, Object> edit(Principal principal, @RequestBody ProfileUpdate profile) {
        return users.update(principal.getName(), profile);
    }

    @GetMapping("/admins")
    public List<Map<String, Object>> admins() {
        return users.admins();
    }
}
