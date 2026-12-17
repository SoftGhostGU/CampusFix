package campus;

import java.io.*;
import java.security.Principal;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api")
class Orders {
    static final List<String> CATS=List.of("水暖","电气","门窗","家具","其他");
    static final List<String> BUILDINGS=List.of("松园 1 栋","松园 3 栋","竹园 1 栋","竹园 2 栋","明德楼");
    private final JdbcTemplate db;
    Orders(JdbcTemplate db){this.db=db;}
    record Actor(long id,boolean admin){}
    Actor actor(Principal p){
        return db.queryForObject("select id,role from users where username=?",(r,i)->new Actor(r.getLong(1),"ADMIN".equals(r.getString(2))),p.getName());
    }
    static void check(boolean ok,HttpStatus error){if(!ok)throw new ResponseStatusException(error);}
    static final String SELECT="""
        select o.*,concat('BX',date_format(o.created_time,'%Y%m%d'),'-',lpad(o.id,greatest(4,length(o.id)),'0')) orderNo,
        a.name assignee,u.name reporter,r.rating,r.content,exists(select 1 from order_images i where i.order_id=o.id) hasImage
        from repair_orders o join users u on o.reporter_id=u.id left join users a on o.assignee_id=a.id
        left join order_reviews r on r.order_id=o.id
        """;
    Map<String,Object> read(Actor actor,long id) {
        return db.queryForList(SELECT+" where o.id=? and (? or o.reporter_id=?)",id,actor.admin(),actor.id())
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }
    @GetMapping("/repair_orders/{id}")
    public Map<String,Object> detail(Principal p,@PathVariable long id) {
        var o=read(actor(p),id);
        o.put("logs",db.queryForList("select l.action,l.note,l.created_at,u.name from order_logs l join users u on u.id=l.operator_id where l.order_id=? order by l.id desc",id));
        return o;
    }
    @GetMapping("/repair_orders/{id}/image")
    public ResponseEntity<byte[]> image(Principal p,@PathVariable long id){
        read(actor(p),id);
        return db.query("select mime,content from order_images where order_id=?", (rs,i)->
            ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.parseMediaType(rs.getString(1))).body(rs.getBytes(2)),id)
            .stream().findFirst().orElseThrow(()->new ResponseStatusException(NOT_FOUND));
    }
    @GetMapping({"/repair_orders","/stats/repairs"})
    public Map<String,Object> list(Principal p,@RequestParam Map<String,String> params,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="10") int size,
            jakarta.servlet.http.HttpServletRequest request){
        Actor user=actor(p);
        check(page>0 && page<=100000 && size>0 && size<=50,BAD_REQUEST);
        String where=" where 1=1 ";
        List<Object> args=new ArrayList<>();
        if(!user.admin()){where+=" and reporter_id=?";args.add(user.id());}
        if("true".equals(params.get("assignedToMe"))){where+=" and assignee_id=?";args.add(user.id());}
        for(String col:List.of("category","building"))if(!params.getOrDefault(col,"").isBlank()){
            where+=" and "+col+"=?";args.add(params.get(col));
        }
        if(!params.getOrDefault("from","").isBlank()){where+=" and created_time>=?";args.add(params.get("from"));}
        if(!params.getOrDefault("to","").isBlank()){where+=" and created_time<date_add(?,interval 1 day)";args.add(params.get("to"));}
        String from=" from ("+SELECT+") as orders"+where;
        String q=params.getOrDefault("q","").strip();
        if(!q.isBlank()){from+=" and (instr(description,?)>0 or instr(orderNo,?)>0)";args.add(q);args.add(q);}
        if(request.getRequestURI().equals("/api/stats/repairs")){
            check(user.admin(),FORBIDDEN);
            var result=db.queryForMap("select count(*) total, count(if(status='COMPLETED',1,null)) completed,round(avg(rating),1) averageRating,count(rating) reviewCount"+from,args.toArray());
            result.put("daily",db.queryForList("select date_format(created_time,'%Y-%m-%d') dayKey,count(*) n"+from+" group by dayKey order by dayKey",args.toArray()));
            result.put("byCategory",db.queryForList("select category,count(*) n"+from+" group by category order by n desc",args.toArray()));
            return result;
        }
        Map<String,Integer> counts=new HashMap<>();
        db.query("select status,count(*) n"+from+" group by status",rs->{counts.put(rs.getString(1),rs.getInt(2));},args.toArray());
        if(!params.getOrDefault("status","").isBlank()){from+=" and find_in_set(status,?)";args.add(params.get("status"));}
        int total=db.queryForObject("select count(*)"+from,Integer.class,args.toArray());
        String dir="asc".equals(params.get("sort"))?" asc":" desc";
        args.add(size);args.add((page-1)*size);
        return Map.of("items",db.queryForList("select *"+from+" order by created_time"+dir+",id"+dir+" limit ? offset ?",args.toArray()),
            "statusCounts",counts,"total",total,"page",page,"size",size);
    }
    void log(long id,long uid,String action,String note) {
        db.update("insert into order_logs(order_id,operator_id,action,note) values(?,?,?,?)",id,uid,action,note);
    }
    @PostMapping("/repair_orders") @Transactional
    @ResponseStatus(CREATED)
    public Map<String,Object> create(Principal p,@RequestParam String requestId,@RequestParam String category,@RequestParam String building,
            @RequestParam String room,@RequestParam String description,@RequestParam MultipartFile image) throws IOException {
        Actor user=actor(p);
        check(!user.admin(),FORBIDDEN);
        room=room.strip();description=description.strip();
        check(CATS.contains(category)&&BUILDINGS.contains(building)&&!room.isEmpty()&&room.length()<=20&&description.length()>=5&&description.length()<=500
            && requestId.matches("[A-Za-z0-9-]{8,64}")&&!image.isEmpty(),BAD_REQUEST);
        byte[] bytes=image.getBytes();
        String mime;
        try(var in=ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))){
            var readers=ImageIO.getImageReaders(in);
            check(readers.hasNext(),UNSUPPORTED_MEDIA_TYPE);
            var reader=readers.next();
            try{
                reader.setInput(in);
                mime="image/"+reader.getFormatName().toLowerCase(Locale.ROOT);
                check(Set.of("image/jpeg","image/png").contains(mime),UNSUPPORTED_MEDIA_TYPE);
                check((long)reader.getWidth(0)*reader.getHeight(0)<=25000000,PAYLOAD_TOO_LARGE);
                reader.read(0);
            }finally{reader.dispose();}
        }catch(IOException e){throw new ResponseStatusException(UNSUPPORTED_MEDIA_TYPE);}
        db.update("insert into repair_orders(reporter_id,request_id,category,building,room,description,status) values(?,?,?,?,?,?,'PENDING') on duplicate key update id=last_insert_id(id)",
            user.id(),requestId,category,building,room,description);
        long id=db.queryForObject("select last_insert_id()",Long.class);
        var prior=db.queryForList("select content from order_images where order_id=?",id);
        if(prior.isEmpty()){
            db.update("insert into order_images(order_id,mime,content) values(?,?,?)",id,mime,bytes);
            log(id,user.id(),"create","提交报修");
        }else{
            var o=read(user,id);
            check(o.get("building").equals(building)&&o.get("room").equals(room)&&o.get("category").equals(category)
                &&o.get("description").equals(description)&&Arrays.equals((byte[])prior.get(0).get("content"),bytes),CONFLICT);
        }
        return detail(p,id);
    }
    record Change(int version,Long assigneeId,String resultDesc,Integer rating,String content){}
    @PostMapping("/repair_orders/{id}/{action}") @Transactional
    public Map<String,Object> change(Principal p,@PathVariable long id,@PathVariable String action,@RequestBody Change change){
        Actor user=actor(p);
        var o=read(user,id);
        String old=(String)o.get("status");
        Long assignee=(Long)o.get("assignee_id");
        String result=null,next,note;
        if(action.equals("review")){
            check(!user.admin(),FORBIDDEN);
            check("COMPLETED".equals(old),CONFLICT);
            check(change.rating()!=null&&change.rating()>=1&&change.rating()<=5&&(change.content()==null||change.content().length()<=300),BAD_REQUEST);
            check(db.update("insert ignore into order_reviews(order_id,reviewer_id,rating,content) values(?,?,?,?)",id,user.id(),change.rating(),change.content())==1,CONFLICT);
            return detail(p,id);
        }
        switch(action){
            case "cancel" -> {
                check(!user.admin(),FORBIDDEN);check(old.equals("PENDING"),CONFLICT);
                next="CANCELED";note="已撤回报修";
            }
            case "assign" -> {
                check(user.admin(),FORBIDDEN);check(old.equals("PENDING"),CONFLICT);
                assignee=change.assigneeId();
                String name=db.queryForList("select name from users where id=? and role='ADMIN'",String.class,assignee)
                    .stream().findFirst().orElseThrow(()->new ResponseStatusException(BAD_REQUEST));
                next="ASSIGNED";note="已派给"+name;
            }
            case "accept" -> {
                check(user.admin()&&Objects.equals(assignee,user.id()),FORBIDDEN);check(old.equals("ASSIGNED"),CONFLICT);
                next="IN_PROGRESS";note="已接单";
            }
            case "complete" -> {
                check(user.admin()&&Objects.equals(assignee,user.id()),FORBIDDEN);check(old.equals("IN_PROGRESS"),CONFLICT);
                result=Objects.toString(change.resultDesc(),"").strip();
                check(result.length()>=5&&result.length()<=500,BAD_REQUEST);
                next="COMPLETED";note="已完成维修";
            }
            default -> throw new ResponseStatusException(NOT_FOUND);
        }
        int updated=db.update("update repair_orders set status=?,assignee_id=?,result_desc=?,completed_at=if(?='COMPLETED',now(),null),version=version+1 where id=? and version=? and status=?",
            next,assignee,result,next,id,change.version(),old);
        check(updated==1,CONFLICT);
        log(id,user.id(),action,note);
        return detail(p,id);
    }
}
