package cn.frame;

import static cn.frame.Database.args;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class LibraryService {
    private final Database db;
    private final MediaStore media;
    private final TransactionTemplate tx;
    LibraryService(Database db, MediaStore media, TransactionTemplate tx) { this.db=db; this.media=media; this.tx=tx; }

    static void kind(String kind) { if(!Set.of("projects","tags").contains(kind)) throw Problem.missing(); }
    @Transactional
    public Object category(long owner,String kind,Long id,String name,String description,boolean remove) {
        kind(kind); db.lock(owner);
        var p=args("owner",owner,"kind",kind,"id",id,"name",name.strip(),"description",description);
        if(id!=null && db.one("category",p)==null) throw Problem.missing();
        db.write(remove?"removeCategory":id==null?"addCategory":"rename",p);
        return p.get("id");
    }
    private Map<String,Object> file(long owner,long id,boolean requireReady) {
        Map<String,Object> row=db.one("file",args("owner",owner,"id",id));
        if(row==null || (requireReady && !"ready".equals(row.get("state")))) throw Problem.missing();
        return row;
    }
    private void validate(long owner,Long id,AssetForm f) {
        if(f.project()!=null && db.one("category",args("owner",owner,"kind","projects","id",f.project()))==null) throw new Problem(400,"项目不可用");
        for(Long tag:f.tags()) if(db.one("category",args("owner",owner,"kind","tags","id",tag))==null) throw new Problem(400,"标签不可用");
        Set<Long> seen=new HashSet<>();
        if(id!=null) seen.add(id);
        Long parent=f.parent();
        while(parent!=null) {
            if(!seen.add(parent)) throw new Problem(400,"衍生关系不能形成循环");
            Number next=(Number) file(owner,parent,true).get("parent");
            parent=next==null?null:next.longValue();
        }
    }
    private void metadata(Map<String,Object> p,AssetForm f) {
        db.write("origin",p); db.write("clearTags",p);
        for(Long tag:f.tags()) { p.put("tag",tag); db.write("linkTag",p); }
    }
    long create(long owner,AssetForm form,MediaStore.Staged staged) throws IOException {
        var p=new HashMap<>(staged.info());
        p.putAll(args("owner",owner,"f",form));
        Path destination=media.directory.resolve((String)p.get("key"));
        try {
            return tx.execute(status->{
                db.lock(owner);
                Long duplicate=db.one("duplicate",p);
                if(duplicate!=null) throw new Problem(409,"相同视频已入库",Map.of("id",duplicate));
                validate(owner,null,form);
                db.write("addAsset",p); metadata(p,form);
                try { Files.move(staged.path(),destination); } catch(IOException e){ throw new UncheckedIOException(e); }
                return ((Number)p.get("id")).longValue();
            });
        } catch(RuntimeException e) {
            if(!(e instanceof org.springframework.transaction.TransactionSystemException)) Files.deleteIfExists(destination);
            if(e instanceof UncheckedIOException io) throw io.getCause();
            throw e;
        }
    }
    @Transactional
    public void edit(long owner,long id,AssetForm f) {
        db.lock(owner); file(owner,id,true); validate(owner,id,f);
        var p=args("owner",owner,"id",id,"f",f);
        db.write("editAsset",p); metadata(p,f);
    }
    void remove(long owner,long id) throws IOException {
        var p=args("owner",owner,"id",id);
        String key=tx.execute(s->{ db.lock(owner); var row=file(owner,id,false); db.write("markDeleting",p); return (String)row.get("fileKey"); });
        try {
            Files.deleteIfExists(media.directory.resolve(key+".jpg"));
            Files.deleteIfExists(media.directory.resolve(key));
        }
        catch(IOException e) {
            LoggerFactory.getLogger(getClass()).warn("Delete pending owner={} asset={} reason={}",owner,id,e.getClass().getSimpleName());
            throw new Problem(503,"文件清理失败，可从统计页重试删除");
        }
        tx.executeWithoutResult(s->{db.lock(owner);db.write("purge",p);});
    }
    Map<String,Object> detail(long owner,long id) {
        var p=args("owner",owner,"id",id);
        Map<String,Object> row=db.one("detail",p);
        if(row==null || !"ready".equals(row.get("state"))) throw Problem.missing();
        row.put("tags",db.rows("assetTags",p));
        row.put("documents",db.rows("documentKinds",p)); return row;
    }
    @Transactional
    public void saveDocument(long owner,long id,String kind,String body) {
        db.lock(owner); file(owner,id,true);
        db.write("saveDocument",args("owner",owner,"id",id,"kind",kind,"body",body));
    }
    record MediaFile(FileSystemResource resource,String name) {}
    @Transactional
    public byte[] cover(long owner,long id) throws IOException {
        db.lock(owner);
        var resource=media(owner,id).resource();
        return media.cover(resource.getFilename());
    }
    MediaFile media(long owner,long id) {
        var row=file(owner,id,true);
        var resource=new FileSystemResource(media.directory.resolve((String)row.get("fileKey")));
        if(!resource.isReadable()) throw new Problem(410,"视频原文件缺失，请联系维护者恢复备份");
        return new MediaFile(resource,(String)row.get("originalName"));
    }
}
