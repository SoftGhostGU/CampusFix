package campus;

import campus.dto.OrderChange;
import campus.exception.ApiException;
import campus.service.OrderService;
import java.util.List;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
@org.junit.jupiter.api.TestMethodOrder(org.junit.jupiter.api.MethodOrderer.OrderAnnotation.class)
@SpringBootTest(properties={"campus.redis=false","ECNU_API_KEY=","campus.qdrant=false"})
@AutoConfigureMockMvc
class CampusFixIT {
    @Container
    static final MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.4")
            .withEnv("TZ","Asia/Shanghai").withUrlParam("allowPublicKeyRetrieval","true")
            .withStartupAttempts(1);

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url",() -> mysql.getJdbcUrl()+"&connectionTimeZone=%2B08:00&forceConnectionTimeZoneToSession=true");
        properties.add("spring.datasource.username",mysql::getUsername);
        properties.add("spring.datasource.password",mysql::getPassword);
    }

    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;
    @Autowired OrderService orders;

    @Autowired campus.repository.OrderQueryRepository queries;

    @Test
    // Run the synthetic dataset last. Testcontainers removes the entire database on exit.
    @org.junit.jupiter.api.Order(Integer.MAX_VALUE)
    @org.springframework.transaction.annotation.Transactional
    void benchmarkBuildingQueue() {
        db.update("""
                insert into repair_orders(reporter_id,request_id,category,building,room,description,status,created_time)
                select 1,concat('perf-',n),'水暖',concat('T',mod(n,40)),'502','测试管道漏水',
                    if(mod(n,3)=0,'PENDING','COMPLETED'),timestampadd(minute,n,'2025-01-01')
                from (
                    select a.id-1 + (b.id-1)*24 + (c.id-1)*576 + (d.id-1)*13824 n
                    from repair_orders a cross join repair_orders b cross join repair_orders c cross join repair_orders d
                    where a.id<=24 and b.id<=24 and c.id<=24 and d.id<=3
                ) seq where n<30000
                """);
        var filter = new campus.dto.OrderFilter(null,null,"T1","PENDING","desc",null,null,null,null);
        var actor = new campus.domain.Actor(3,true);
        long[] samples = new long[7];
        for (int i=-2;i<samples.length;i++) {
            long start = System.nanoTime();
            var result = queries.list(actor,filter,1,10);
            if (i>=0) samples[i] = (System.nanoTime()-start)/1000;
            assertThat(result.get("total")).isEqualTo(250);
            assertThat(result.get("riskCount")).isEqualTo(250);
            assertThat((List<?>) result.get("items")).hasSize(10);
        }
        java.util.Arrays.sort(samples);
        System.out.println("CF_BENCH list median_us="+samples[3]+" samples_us="+java.util.Arrays.toString(samples));
        // Refresh estimates only after timing, then inspect the steady-state access path.
        db.execute("analyze table repair_orders");
        for (String hint : List.of(" ignore index (idx_queue_building_status_time,idx_queue_created)", "")) {
            System.out.println("CF_BENCH "+(hint.isEmpty() ? "V3 indexes" : "without V3 indexes"));
            db.queryForList("explain analyze select id from repair_orders" + hint
                    + " where building='T1' and status='PENDING' order by created_time desc,id desc limit 10",
                    String.class).stream().flatMap(String::lines).forEach(line -> System.out.println("CF_BENCH "+line));
        }
    }

    @Test
    void docsAndMonitoringAreAdminOnly() throws Exception {
        for (String path : List.of("/api/ops/campus","/api/docs","/api/ops/metrics")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).with(user("student01"))).andExpect(status().isForbidden());
        }
        var admin = user("admin01").roles("ADMIN");
        mvc.perform(get("/api/docs").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/repair_orders/{id}/{action}'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['/api/repair_orders'].post.requestBody.content['multipart/form-data'].schema.properties.requestId").exists())
                .andExpect(jsonPath("$.paths['/api/ai/draft'].post.requestBody.content['multipart/form-data'].schema.properties.image").exists())
                .andExpect(jsonPath("$.components.schemas.ApiError.properties.traceId").exists());
        mvc.perform(get("/api/repair_orders").with(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/ops/campus").with(admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.slowest[0].operation").exists());
    }

    @Test
    void readProgressIsScopedMonotonicAndRequiresCsrf() throws Exception {
        db.update("insert into order_notices(order_id,actor_id,kind) values(1,3,'test-a'),(1,3,'test-b'),(2,3,'test-c')");
        Long first = db.queryForObject("select id from order_notices where kind='test-a'",Long.class);
        Long last = db.queryForObject("select id from order_notices where kind='test-b'",Long.class);
        Long other = db.queryForObject("select id from order_notices where kind='test-c'",Long.class);
        var student = user("student01");
        mvc.perform(put("/api/notices/read?through="+last).with(student)).andExpect(status().isForbidden());
        mvc.perform(put("/api/notices/read?through="+other).with(student).with(csrf())).andExpect(status().isNotFound());
        for (long id : List.of(last,first,last))
            mvc.perform(put("/api/notices/read?through="+id).with(student).with(csrf()))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.readThrough").value(last.intValue()));
        mvc.perform(get("/api/notices").with(user("teacher01"))).andExpect(jsonPath("$[0].readThrough").value(0));
        mvc.perform(get("/api/notices").with(student)).andExpect(jsonPath("$[0].readThrough").value(last.intValue()));
    }

    @Test
    void listFiltersPreserveCountsAndOwnership() {
        var actor = new campus.domain.Actor(1,false);
        var filter = new campus.dto.OrderFilter("洗衣房",null,null,"COMPLETED,completed,CANCELED","asc",null,null,null,null);
        var page = queries.list(actor,filter,1,1);
        assertThat(page.get("total")).isEqualTo(1);
        assertThat((List<?>) page.get("items")).hasSize(1);
        assertThat((List<?>) queries.list(actor,filter,2,1).get("items")).isEmpty();
        assertThat(queries.list(new campus.domain.Actor(2,false),filter,1,1).get("total")).isEqualTo(0);
        var empty = new campus.dto.OrderFilter(null,null,null,"UNKNOWN",null,null,null,null,null);
        assertThat(queries.list(actor,empty,1,10).get("total")).isEqualTo(0);
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void stagedPhotosArePrivateOrderedAndConsumedOnlyAtCommit() throws Exception {
        var jpeg = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2,2,1),"jpg",jpeg);
        var file = new org.springframework.mock.web.MockMultipartFile("image","test.jpg","image/jpeg",jpeg.toByteArray());
        mvc.perform(multipart("/api/repair_orders/photos").file(file).with(user("admin01").roles("ADMIN")).with(csrf()))
                .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/repair_orders/photos").file(file).with(user("student01")).with(csrf()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.token").isString());
        String token = db.queryForObject("select token from report_uploads where owner_id=1",String.class);
        var form = new campus.dto.OrderForm("upload-123","水暖","闵行·剑川路6号楼","305","水龙头关不紧",null,null);
        var staged = List.of(token,token);
        assertThatThrownBy(() -> orders.create("teacher01",form,null,staged))
                .isInstanceOf(ApiException.class).hasMessageContaining("过期");
        var first = orders.create("student01",form,null,staged);
        assertThat(first.get("beforeCount")).isEqualTo(2);
        assertThat(db.queryForObject("select count(*) from report_uploads",Integer.class)).isZero();
        assertThat(orders.create("student01",form,null,staged).get("id")).isEqualTo(first.get("id"));
    }

    @Test
    void campusDirectoryMatchesMapAndKeepsUnverifiedBuildingsOutOfNewOrders() {
        var options = orders.options();
        var active = options.get("activeBuildings");
        assertThat(active).contains("闵行·青年教师公寓15号楼","闵行·虹梅南路17号楼","闵行·剑川路22号楼",
                "闵行·夏雨厅","闵行·实验楼D座","普陀·中北21舍","普陀·同普路12号楼","普陀·体育馆","普陀·教育发展大楼")
                .doesNotContain("普陀·中北6舍","闵行·剑川路17号楼","闵行·虹梅南路10号楼","闵行·剑川路23号楼");
        assertThat(options.get("buildings")).contains("普陀·中北6舍","闵行·剑川路23号楼");
        assertThat(((java.util.Map<?,?>) orders.formOptions().get("buildingGroups")).keySet())
                .hasSameSizeAs(options.get("buildings"));
        for (String label : active)
            assertThat(campus.domain.CampusLocation.find(label+"305室",active))
                    .isEqualTo(new campus.domain.CampusLocation.Match(label,"305室"));
    }

    @Test
    void campusFiltersAgreeAcrossQueueStatsAndQrLabels() {
        var actor = new campus.domain.Actor(3,true);
        int count = 0;
        for (String campus : List.of("闵行","普陀")) {
            var filter = new campus.dto.OrderFilter(null,null,campus+"校区",null,null,null,null,null,null);
            var page = queries.list(actor,filter,1,50);
            var rows = (List<?>)page.get("items");
            assertThat(rows).isNotEmpty();
            for (var row : rows)
                assertThat(((java.util.Map<?,?>)row).get("building").toString()).startsWith(campus+"·");
            assertThat(((Number)queries.statistics(actor,filter).get("total")).intValue()).isEqualTo(rows.size());
            count+=rows.size();
        }
        assertThat(count).isEqualTo(24);
        assertThat(db.queryForObject("""
                select count(*) from order_assets l join repair_orders o on o.id=l.order_id
                join assets a on a.id=l.asset_id where a.building=o.building and a.room=o.room and a.category=o.category
                """,Integer.class)).isEqualTo(12);
    }

    @Test
    void anotherReporterCannotViewOrCancel() throws Exception {
        mvc.perform(get("/api/repair_orders/1").with(user("teacher01"))).andExpect(status().isNotFound());
        mvc.perform(post("/api/repair_orders/1/cancel").with(user("teacher01")).with(csrf())
                .contentType("application/json").content("{\"version\":0}")).andExpect(status().isNotFound());
        mvc.perform(get("/api/repair_orders/1").with(user("student01"))).andExpect(status().isOk());
        assertThat(db.queryForObject("select status from repair_orders where id=1",String.class)).isEqualTo("PENDING");
    }

    @Test
    void insufficientSecondItemRollsBackEntireCompletion() {
        int stock = db.queryForObject("select stock from materials where id=1",Integer.class);
        var change = new OrderChange(0,null,"已修复并检验完毕",null,null,
                List.of(new OrderChange.Usage(1,1), new OrderChange.Usage(2,10000)));
        assertThatThrownBy(() -> orders.change("admin02",3,"complete",change))
                .isInstanceOf(ApiException.class).hasMessageContaining("#2");
        assertThat(db.queryForObject("select stock from materials where id=1",Integer.class)).isEqualTo(stock);
        assertThat(db.queryForObject("select count(*) from repair_orders where id=3 and status='IN_PROGRESS' and version=0",Integer.class)).isOne();
        for (String table : List.of("order_materials","inventory_records"))
            assertThat(db.queryForObject("select count(*) from "+table+" where order_id=3",Integer.class)).isZero();
        assertThat(db.queryForObject("select count(*) from order_notices where order_id=3 and kind='complete'",Integer.class)).isZero();
        assertThat(db.queryForObject("select count(*) from order_logs where order_id=3 and action='complete'",Integer.class)).isZero();
    }

    @Test
    void competingAssignmentsCommitExactlyOnce() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var barrier = new CyclicBarrier(2);
        try {
            var first = pool.submit(() -> assign(barrier,"admin01",3L));
            var second = pool.submit(() -> assign(barrier,"admin02",4L));
            assertThat(List.of(first.get(15,TimeUnit.SECONDS),second.get(15,TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200,409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(db.queryForObject("select version from repair_orders where id=5",Integer.class)).isOne();
        assertThat(db.queryForObject("select count(*) from order_logs where order_id=5 and action='assign'",Integer.class)).isOne();
        assertThat(db.queryForObject("select count(*) from order_notices where order_id=5 and kind='assign'",Integer.class)).isOne();
    }

    private int assign(CyclicBarrier barrier,String name,long assignee) throws Exception {
        barrier.await(5,TimeUnit.SECONDS);
        return mvc.perform(post("/api/repair_orders/5/assign").with(user(name).roles("ADMIN")).with(csrf())
                .contentType("application/json").content("{\"version\":0,\"assigneeId\":"+assignee+"}"))
                .andReturn().getResponse().getStatus();
    }
}
