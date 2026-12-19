package campus;

import java.util.TimeZone;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@OpenAPIDefinition(info=@Info(title="CampusFix 华东师范大学报修演示 API", version="2.2.0",
        description="管理员只读参考。先 GET /api/auth/csrf，写请求按返回的 headerName 携带 token。POST /api/auth/login 用表单 username 和 password 登录，登录后重新获取令牌，POST /api/auth/logout 退出。"))
@SpringBootApplication
@EnableScheduling
public class Application {
    public static void main(String[] args) {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
        SpringApplication.run(Application.class, args);
    }
}
