package campus.ai;

import campus.domain.Actor;
import campus.repository.DispatchRepository;
import campus.repository.DispatchRepository.Case;
import campus.repository.OrderRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import static campus.ai.CampusModel.*;

@Service
public class CaseSearch {
    public record Result(List<Case> cases, String method) {}
    private final CampusModel model;
    private final DispatchRepository data;
    private final OrderRepository orders;
    private final RestClient qdrant;

    public CaseSearch(CampusModel model, DispatchRepository data, OrderRepository orders,
                      @Value("${CAMPUS_QDRANT:false}") boolean enabled,
                      @Value("${CAMPUS_VECTOR_KEY:}") String key,
                      @Value("${CAMPUS_VECTOR_URL:http://127.0.0.1:6333}") String endpoint) {
        this.model = model;
        this.data = data;
        this.orders = orders;
        var http = new SimpleClientHttpRequestFactory();
        http.setConnectTimeout(1200);
        http.setReadTimeout(2500);
        qdrant = enabled ? RestClient.builder().requestFactory(http)
                .defaultHeaders(h -> { if (!key.isBlank()) h.set("api-key", key); })
                .baseUrl(endpoint + "/collections/campusfix_v1").build() : null;
    }

    public Result find(Actor actor, String category, String query, byte[] photo) {
        var cases = data.history(category).stream().map(c -> new Case(c.id(), c.number(),
                clean(c.fault()), clean(c.solution()))).toList();
        if (cases.isEmpty()) return new Result(List.of(), "暂无同类完工案例");
        try {
            return model.run(() -> rank(actor, query, photo, cases));
        } catch (RuntimeException unavailable) {
            return new Result(cases.stream().limit(3).toList(), "向量检索不可用，按同类完工时间排序");
        }
    }

    private Object input(String text, byte[] photo) {
        return photo == null ? text : Map.of("text", text, "image",
                "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(photo));
    }

    private Result rank(Actor actor, String query, byte[] photo, List<Case> cases) {
        boolean vision = photo != null;
        List<Object> inputs = new ArrayList<>();
        inputs.add(input(query, photo));
        int attached = 0;
        for (var c : cases) {
            byte[] image = null;
            if (vision && attached < 4) {
                image = orders.image(actor, c.id(), "before", 0).map(CampusModel::thumbnail).orElse(null);
                if (image != null) attached++;
            }
            inputs.add(input(c.fault() + "。" + c.solution(), image));
        }
        var request = new HashMap<String,Object>();
        request.put("model", vision ? "ecnu-embedding-vl" : "ecnu-embedding-small");
        request.put("input", inputs);
        if (vision) request.put("dimensions", 1024);
        var vectors = model.post("/embeddings", request).path("data");
        if (vectors.size() != inputs.size()) throw new IllegalStateException();
        double[][] values = new double[inputs.size()][1024];
        for (var item : vectors) {
            var coords = item.path("embedding");
            if (coords.size() != 1024) throw new IllegalStateException();
            var row = values[item.path("index").asInt()];
            for (int i=0; i<row.length; i++) row[i] = coords.get(i).asDouble();
        }
        List<Integer> shortlist = List.of();
        if (qdrant != null) {
            try { shortlist = nearest(values, inputs); }
            catch (RuntimeException offline) { /* Exact local search remains available. */ }
        }
        String store = shortlist.isEmpty() ? "本机" : "Qdrant";
        if (shortlist.isEmpty()) {
            shortlist = IntStream.range(0, cases.size()).boxed()
                    .sorted(Comparator.comparingDouble(i -> -cosine(values[0], values[i+1]))).limit(6).toList();
        }
        String method = store + (vision ? "图文向量" : "文本向量");
        List<Case> candidates = shortlist.stream().map(cases::get).toList();
        if (candidates.size() == 1) return new Result(candidates, method);
        try {
            var ranking = model.post("/rerank", Map.of("model", vision ? "ecnu-rerank-vl" : "ecnu-rerank",
                    "query", inputs.get(0), "documents", shortlist.stream().map(i -> inputs.get(i+1)).toList(),
                    "top_n", Math.min(3, candidates.size()))).path("results");
            var top = new LinkedHashSet<Case>();
            for (var r : ranking) top.add(candidates.get(r.path("index").asInt()));
            if (!top.isEmpty()) return new Result(top.stream().limit(3).toList(), method + " · 已重排");
        } catch (RuntimeException unavailable) { /* keep vector ranking */ }
        return new Result(candidates.stream().limit(3).toList(), method);
    }

    static double cosine(double[] a, double[] b) {
        double dot=0, na=0, nb=0;
        for (int i=0; i<a.length; i++) {
            dot += a[i]*b[i];
            na += a[i]*a[i];
            nb += b[i]*b[i];
        }
        return na*nb == 0 ? 0 : dot / Math.sqrt(na*nb);
    }

    // Only anonymous vectors are stored. Filter every lookup to the current candidate set.
    private List<Integer> nearest(double[][] values, List<Object> inputs) {
        var state = qdrant.get().uri("/exists").retrieve().body(JsonNode.class);
        if (!state.path("result").path("exists").asBoolean()) {
            qdrant.put().body(Map.of("vectors", Map.of("size", 1024, "distance", "Cosine")))
                    .retrieve().toBodilessEntity();
        }
        var points = new ArrayList<Map<String,Object>>();
        var ids = new HashMap<String,Integer>();
        for (int i=1; i<values.length; i++) {
            String id = UUID.nameUUIDFromBytes((inputs.get(i).toString() + ":" + (inputs.get(0) instanceof String ? "text" : "vl"))
                    .getBytes(StandardCharsets.UTF_8)).toString();
            if (ids.containsKey(id)) continue;
            ids.put(id, i-1);
            points.add(Map.of("id", id, "vector", values[i]));
        }
        qdrant.put().uri("/points?wait=true").body(Map.of("points", points)).retrieve().toBodilessEntity();
        var result = qdrant.post().uri("/points/query").body(Map.of("query", values[0], "limit", 6,
                "filter", Map.of("must", List.of(Map.of("has_id", ids.keySet())))))
                .retrieve().body(JsonNode.class);
        var indices = new ArrayList<Integer>();
        for (var p : result.path("result").path("points")) {
            Integer index = ids.get(p.path("id").asText());
            if (index != null) indices.add(index);
        }
        return indices;
    }
}
