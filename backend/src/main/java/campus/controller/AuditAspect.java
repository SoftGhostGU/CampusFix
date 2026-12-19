package campus.controller;

import campus.exception.ApiException;
import campus.repository.AuditRepository;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerMapping;

@Aspect
@Component
public class AuditAspect {
    private final HttpServletRequest request;
    private final AuditRepository audit;
    private static final Map<String,String> ACTIONS = Map.of(
            "assign","审核派单","accept","接单","complete","完工","cancel","撤回","review","评价",
            "return","退回补充","resubmit","补充提交","reassign","改派","rework","申请返修");

    public AuditAspect(HttpServletRequest request, AuditRepository audit) {
        this.request = request;
        this.audit = audit;
    }

    // The controller surrounds the transactional service, so business rollbacks are visible here.
    @Around("@annotation(log)")
    public Object capture(ProceedingJoinPoint call, OperationLog log) throws Throwable {
        long start = System.nanoTime();
        String outcome = "失败";
        Object result = null;
        try {
            result = call.proceed();
            outcome = "成功";
            return result;
        } catch (ApiException e) {
            outcome = "失败 " + e.status().value();
            throw e;
        } finally {
            long elapsed = (System.nanoTime()-start)/1_000_000;
            try {
                var path = (Map<?,?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
                String action = log.value();
                String target = "";
                if (path != null) {
                    if (path.containsKey("action")) action = ACTIONS.getOrDefault(path.get("action"),action);
                    if (path.containsKey("id")) target = "#" + path.get("id");
                    if (String.valueOf(path.get("priority")).matches("P[0-3]")) target = path.get("priority").toString();
                    if (path.containsKey("kind")) {
                        String prefix = switch (path.get("kind").toString()) {
                            case "category" -> "故障类型";
                            case "building" -> "楼栋";
                            case "staff" -> "维修人员";
                            default -> "";
                        };
                        target = prefix + target;
                        if (path.containsKey("id")) action = Boolean.parseBoolean(request.getParameter("enabled"))
                                ? "启用" : "停用";
                    }
                }
                if (target.isEmpty() && result instanceof Map<?,?> data && data.get("id") instanceof Number id)
                    target = "#" + id;
                audit.append(request.getUserPrincipal().getName(),log.module(),action,target,outcome,elapsed);
            } catch (RuntimeException e) {
                LoggerFactory.getLogger(AuditAspect.class).warn("Audit write failed: {}",e.getClass().getSimpleName());
            }
        }
    }
}
