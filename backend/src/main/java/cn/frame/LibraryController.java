package cn.frame;

import static cn.frame.Database.args;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
class LibraryController {
    private final Database db;
    private final LibraryService service;
    private final MediaStore media;
    LibraryController(Database db,LibraryService service,MediaStore media) { this.db=db; this.service=service; this.media=media; }
    private long owner(Jwt jwt) { return Long.parseLong(jwt.getSubject()); }

    @GetMapping("/catalog") Api catalog(@AuthenticationPrincipal Jwt jwt) {
        var p=args("owner",owner(jwt));
        return Api.ok(Map.of("projects",db.rows("projects",p),"tags",db.rows("tags",p)));
    }
    record Category(@NotBlank @Size(max=80) String name,@Size(max=500) String description) {}
    @PostMapping("/{kind:projects|tags}") Api createCategory(@AuthenticationPrincipal Jwt jwt,@PathVariable String kind,@Valid @RequestBody Category f) {
        return Api.ok(service.category(owner(jwt),kind,null,f.name(),Objects.toString(f.description(),""),false));
    }
    @PutMapping("/{kind:projects|tags}/{id}") Api editCategory(@AuthenticationPrincipal Jwt jwt,@PathVariable String kind,@PathVariable long id,@Valid @RequestBody Category f) {
        return Api.ok(service.category(owner(jwt),kind,id,f.name(),Objects.toString(f.description(),""),false));
    }
    @DeleteMapping("/{kind:projects|tags}/{id}") Api removeCategory(@AuthenticationPrincipal Jwt jwt,@PathVariable String kind,@PathVariable long id) {
        return Api.ok(service.category(owner(jwt),kind,id,"","",true));
    }
    @GetMapping("/assets") Api assets(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="") String q,
            @RequestParam(required=false) Long project,@RequestParam(defaultValue="") String tool,
            @RequestParam(required=false) List<Long> tags,@RequestParam(required=false) Double min,@RequestParam(required=false) Double max,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="12") int size,@RequestParam(defaultValue="newest") String sort) {
        if(page<1 || !Set.of(12,24).contains(size) || !Set.of("title","newest").contains(sort) ||
            (min!=null && (!Double.isFinite(min)||min<0)) || (max!=null && (!Double.isFinite(max)||max<0)) ||
            (min!=null && max!=null && min>max) || q.length()>500 || (tags!=null && tags.size()>50)) throw new Problem(400,"请检查时长、筛选条件及分页参数");
        var p=args("owner",owner(jwt),"q",q.strip(),"project",project,"tool",tool.strip(),"tags",tags==null?List.of():tags,
            "min",min,"max",max,"size",size,"offset",(page-1L)*size,"sort",sort);
        long total=db.one("count",p);
        return Api.ok(Map.of("items",db.rows("search",p),"total",total,"page",page,"size",size));
    }
    @PostMapping(value="/assets",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    Api upload(@AuthenticationPrincipal Jwt jwt,@RequestPart MultipartFile file,@Valid @RequestPart AssetForm metadata) throws IOException {
        try(var staged=media.stage(file)) { return Api.ok(Map.of("id",service.create(owner(jwt),metadata,staged))); }
    }
    @GetMapping("/assets/{id}") Api detail(@AuthenticationPrincipal Jwt jwt,@PathVariable long id) { return Api.ok(service.detail(owner(jwt),id)); }
    @PutMapping("/assets/{id}/documents/{kind:workflow|prompt|task}")
    Api document(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@PathVariable String kind,
                 @RequestBody com.fasterxml.jackson.databind.JsonNode json) {
        if(!json.isObject()) throw new Problem(400,"生成记录须为 JSON 对象");
        String body=json.toString();
        if(body.getBytes(StandardCharsets.UTF_8).length>2*1024*1024) throw new Problem(413,"单份生成记录超过 2 MiB");
        service.saveDocument(owner(jwt),id,kind,body); return Api.ok(null);
    }
    @GetMapping("/assets/{id}/documents/{kind:workflow|prompt|task}")
    ResponseEntity<String> downloadDocument(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@PathVariable String kind) {
        String body=db.one("document",args("owner",owner(jwt),"id",id,"kind",kind));
        if(body==null) throw Problem.missing();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.APPLICATION_JSON)
            .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\""+kind+"-"+id+".json\"").body(body);
    }
    @PutMapping("/assets/{id}") Api edit(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@Valid @RequestBody AssetForm f) {
        service.edit(owner(jwt),id,f); return Api.ok(null);
    }
    @DeleteMapping("/assets/{id}") Api delete(@AuthenticationPrincipal Jwt jwt,@PathVariable long id) throws IOException {
        service.remove(owner(jwt),id); return Api.ok(null);
    }
    @GetMapping("/assets/{id}/media") ResponseEntity<Resource> file(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestParam(defaultValue="false") boolean download) {
        var file=service.media(owner(jwt),id);
        var disposition=download?ContentDisposition.attachment():ContentDisposition.inline();
        return ResponseEntity.ok().contentType(MediaType.valueOf("video/mp4")).cacheControl(CacheControl.noStore())
            .header(HttpHeaders.CONTENT_DISPOSITION,disposition.filename(file.name(),StandardCharsets.UTF_8).build().toString()).body(file.resource());
    }
    @GetMapping(value="/assets/{id}/cover",produces=MediaType.IMAGE_JPEG_VALUE)
    ResponseEntity<byte[]> cover(@AuthenticationPrincipal Jwt jwt,@PathVariable long id) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.cover(owner(jwt),id));
    }
    @GetMapping("/stats") Api stats(@AuthenticationPrincipal Jwt jwt) {
        var p=args("owner",owner(jwt)); Map<String,Object> data=db.one("stats",p);
        data.put("projects",db.rows("projects",p)); data.put("pending",db.rows("pending",p)); return Api.ok(data);
    }
}
