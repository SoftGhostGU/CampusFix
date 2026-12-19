package campus.domain;

import campus.exception.ApiException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import static org.springframework.http.HttpStatus.BAD_REQUEST;

/** The stored building is the complete historical label. Only filters may specify a campus alone. */
public final class CampusLocation {
    private CampusLocation() {}
    public static final String MINHANG = "闵行校区", PUTUO = "普陀校区";
    public static boolean isCampus(String label) {
        return MINHANG.equals(label) || PUTUO.equals(label);
    }

    public static String filterValue(String label) {
        return isCampus(label) ? label.substring(0,2)+"·%" : label;
    }

    public record Match(String building,String remaining) {}

    // Aliases enrich existing dictionary entries but never add selectable buildings.
    private static final Map<String,String> ALIASES = Map.ofEntries(
            Map.entry("普陀·物理楼","格致楼"),
            Map.entry("普陀·文史楼","群贤堂"),
            Map.entry("普陀·思群堂","大礼堂"),
            Map.entry("普陀·老图书馆","老图书馆甲幢"),
            Map.entry("普陀·海汇楼","河口大楼"),
            Map.entry("普陀·自然地理馆","自然地理楼"),
            Map.entry("普陀·电化教学楼","电化楼"),
            Map.entry("普陀·三馆地理馆","地理馆"),
            Map.entry("普陀·三馆生物馆","生物馆"),
            Map.entry("普陀·三馆物理馆","物理馆"),
            Map.entry("普陀·丽娃餐厅","丽娃食堂"),
            Map.entry("普陀·学术交流中心逸夫楼","逸夫楼"),
            Map.entry("普陀·田家炳教学楼","田家炳书院"),
            Map.entry("闵行·行政楼","办公楼"),
            Map.entry("闵行·图书馆","图文信息中心"),
            Map.entry("闵行·第一教学楼","一教"),
            Map.entry("闵行·第二教学楼","二教"),
            Map.entry("闵行·第三教学楼","三教"),
            Map.entry("闵行·第四教学楼","四教"),
            Map.entry("闵行·数统楼","数学统计楼"),
            Map.entry("闵行·生科楼","生物楼"),
            Map.entry("闵行·艺传楼","艺术传播楼"),
            Map.entry("闵行·河口海岸大楼","河口海岸楼"),
            Map.entry("闵行·大零号湾文化艺术中心","文化艺术中心"),
            Map.entry("闵行·SPF实验动物中心","动物房"),
            Map.entry("闵行·夏雨厅","华闵餐厅"),
            Map.entry("闵行·春华阁","秋林阁"),
            Map.entry("闵行·实验楼A座","实验A楼"),
            Map.entry("闵行·实验楼B座","实验B楼"),
            Map.entry("闵行·实验楼C座","实验C楼"),
            Map.entry("闵行·实验楼D座","实验D楼"));
    private static final Pattern DORM = Pattern.compile("^(?:中北|.+路)([0-9]+(?:号楼|舍))$");

    public static Map<String,String> aliases(List<String> buildings) {
        var result = new LinkedHashMap<String,String>();
        for (String label : buildings)
            if (ALIASES.containsKey(label)) result.put(label,ALIASES.get(label));
        return result;
    }

    public static Match find(String question,List<String> buildings) {
        String compact = question.replaceAll("\\s+","").replace("·","");
        boolean putuo = compact.matches(".*(普陀|中山北路|中北).*");
        if (putuo && compact.contains("闵行"))
            throw new ApiException(BAD_REQUEST,"请一次选择一个校区，或使用全校范围");
        String campus = compact.contains("闵行") ? MINHANG : putuo ? PUTUO : "";
        String text = compact.replaceAll("中北校区|(闵行|普陀|中山北路)(校区)?","")
                .replaceAll("(剑川路|虹梅南路|同普路)(研究生|本科生|学生)?公寓","$1")
                .replaceAll("本科生公寓(?=[0-9]+号楼)","剑川路")
                .replaceAll("研究生公寓(?=[0-9]+号楼)",MINHANG.equals(campus) ? "虹梅南路" : PUTUO.equals(campus) ? "同普路" : "研究生公寓")
                .replaceAll("中北(?![0-9]+舍)","")
                .replace("田家炳教育书院楼","田家炳教学楼").replace("田家炳楼","田家炳教学楼");
        // Match the most specific name before filtering by campus. "老图书馆" must
        // never turn into "图书馆" on another campus, even if returned first by SQL.
        Map<String,String> matches = new LinkedHashMap<>();
        int longest = 0;
        for (String label : buildings) {
            String name = label.substring(label.indexOf('·')+1).replace(" ","");
            var dorm = DORM.matcher(name);
            String alias = dorm.matches() ? dorm.group(1) : ALIASES.getOrDefault(label,"");
            for (String candidate : List.of(name,alias)) {
                if (candidate.isEmpty() || candidate.length()<longest) continue;
                int at = text.indexOf(candidate);
                if (at<0) continue;
                if (Character.isDigit(candidate.charAt(0)) && at>0) {
                    char before = text.charAt(at-1);
                    // A missing/disabled road + number may not match a different road.
                    if (Character.isDigit(before) || before=='路' || before=='寓') continue;
                }
                if (candidate.length()>longest) {
                    matches.clear();
                    longest=candidate.length();
                }
                matches.put(label,text.substring(0,at)+text.substring(at+longest));
            }
        }
        if (matches.isEmpty()) {
            if (text.matches(".*研究生公寓[0-9]+号楼.*"))
                throw new ApiException(BAD_REQUEST,"请注明研究生公寓所在校区或路名");
            if (text.matches(".*[0-9]+(号楼|舍).*"))
                throw new ApiException(BAD_REQUEST,"暂未收录该宿舍，请核对楼号或联系管理员添加");
            return new Match(campus,text);
        }
        if (!campus.isEmpty())
            matches.keySet().removeIf(label -> label.contains("·") && !label.startsWith(campus.substring(0,2)+"·"));
        if (matches.isEmpty()) throw new ApiException(BAD_REQUEST,"楼栋和校区不一致，请核对报修位置");
        if (matches.size()>1)
            throw new ApiException(BAD_REQUEST,"请补充校区或公寓路名，可选 "+String.join("、",matches.keySet()));
        var match=matches.entrySet().iterator().next();
        return new Match(match.getKey(),match.getValue());
    }

    public static String resolve(String value,List<String> buildings) {
        if (value==null || value.isBlank() || "全部".equals(value)) return "全部";
        if (buildings.contains(value) || isCampus(value)) return value;
        var match = find(value,buildings);
        if (match.building().isEmpty() || !match.remaining().isBlank())
            throw new ApiException(BAD_REQUEST,"请指定已收录的校区或楼栋");
        return match.building();
    }
}
