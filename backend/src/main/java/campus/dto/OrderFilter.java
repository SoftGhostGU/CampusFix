package campus.dto;

import java.time.LocalDate;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.format.annotation.DateTimeFormat;

public record OrderFilter(@Schema(description="描述、工单号、设备编号、楼栋或房间号") String q,
                          String category,
                          @Schema(description="闵行校区、普陀校区或字典中的完整楼栋名",example="普陀·中北18舍") String building,
                          @Schema(description="多个状态用逗号分隔，普通用户可选 REVIEW 查看待评价",example="PENDING,ASSIGNED") String status,
                          @Schema(allowableValues={"asc","desc"},defaultValue="desc") String sort,
                          Boolean assignedToMe,
                          @Schema(description="管理员传 risk 仅查看即将超时或已超时工单") String attention,
                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
    public boolean reversedDates() {
        return from != null && to != null && from.isAfter(to);
    }
}
