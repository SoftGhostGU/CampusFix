package campus.config;

import campus.exception.ApiError;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.media.*;
import io.swagger.v3.oas.models.responses.ApiResponse;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ApiDocumentation {
    @Bean
    OpenApiCustomizer documentApi() {
        return api -> {
            ModelConverters.getInstance().read(ApiError.class).forEach(api.getComponents()::addSchemas);
            api.getPaths().forEach((path,item) -> item.readOperationsMap().forEach((method,op) -> {
                if (path.equals("/api/auth/csrf")) return;
                if (op.getRequestBody()!=null && op.getRequestBody().getContent()!=null) {
                    var form = op.getRequestBody().getContent().get("multipart/form-data");
                    if (form!=null) describeUpload(op,form,api.getComponents().getSchemas().get("OrderForm"));
                }
                var responses = op.getResponses();
                responses.addApiResponse("401",error("需要登录或会话已过期"));
                responses.addApiResponse("403",error("角色或操作权限不足，或 CSRF 令牌无效"));
                if (path.contains("{id}") || path.equals("/api/notices/read"))
                    responses.addApiResponse("404",error("记录不存在或对当前账号不可见"));
                if (method == io.swagger.v3.oas.models.PathItem.HttpMethod.POST &&
                        (path.startsWith("/api/repair_orders") || path.equals("/api/ai/admin/confirm")))
                    responses.addApiResponse("409",error("工单状态、版本、重复提交或库存冲突"));
            }));
        };
    }

    // Vue sends ordinary fields alongside image parts. Springdoc groups @ModelAttribute into one object.
    private void describeUpload(io.swagger.v3.oas.models.Operation op,MediaType form,Schema<?> orderForm) {
        var body = form.getSchema();
        if (body.getProperties().remove("form")!=null && orderForm!=null) {
            body.getProperties().putAll(orderForm.getProperties());
            for (String name : java.util.List.of("requestId","category","building","room","description"))
                body.addRequiredItem(name);
        }
        if (op.getParameters()!=null) op.getParameters().removeIf(param -> {
            if (!"query".equals(param.getIn())) return false;
            body.addProperty(param.getName(),param.getSchema());
            if (Boolean.TRUE.equals(param.getRequired())) body.addRequiredItem(param.getName());
            return true;
        });
        if (body.getProperties().containsKey("materials"))
            form.addEncoding("materials",new Encoding().contentType("application/json"));
    }

    private ApiResponse error(String description) {
        return new ApiResponse().description(description).content(new Content()
                .addMediaType("application/json",new MediaType().schema(new Schema<>().$ref("#/components/schemas/ApiError"))));
    }
}
