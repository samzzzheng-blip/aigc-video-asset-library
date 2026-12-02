package cn.frame;

import static cn.frame.Database.args;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
class MediaStore {
    final Path directory;
    private final String probe;
    private final String ffmpeg;
    private final ObjectMapper json;
    MediaStore(@Value("${frame.storage}") String directory,@Value("${frame.ffprobe}") String probe,
               @Value("${frame.ffmpeg}") String ffmpeg,ObjectMapper json) throws IOException {
        this.directory=Files.createDirectories(Path.of(directory).toAbsolutePath().normalize());
        this.probe=probe; this.ffmpeg=ffmpeg; this.json=json;
    }
    record Staged(Path path,Map<String,Object> info) implements AutoCloseable {
        public void close() throws IOException { Files.deleteIfExists(path); }
    }
    byte[] cover(String key) throws IOException {
        Path image=directory.resolve(key+".jpg");
        if(Files.isRegularFile(image)) return Files.readAllBytes(image);
        Path temp=Files.createTempFile(directory,"frame-",".jpg");
        try {
            var process=new ProcessBuilder(ffmpeg,"-nostdin","-v","error","-protocol_whitelist","file",
                "-f","mov","-i",directory.resolve(key).toString(),"-map","0:V:0","-frames:v","1",
                "-vf","scale=640:360:force_original_aspect_ratio=decrease","-q:v","3","-y",temp.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            try {
                if(!process.waitFor(15,TimeUnit.SECONDS) || process.exitValue()!=0 || Files.size(temp)==0)
                    throw new Problem(422,"无法读取视频封面");
            } catch(InterruptedException e){ Thread.currentThread().interrupt(); throw new IOException(e); }
            finally {process.destroyForcibly();}
            Files.move(temp,image,StandardCopyOption.REPLACE_EXISTING);
            return Files.readAllBytes(image);
        } finally {Files.deleteIfExists(temp);}
    }
    Staged stage(MultipartFile file) throws IOException {
        String name=Objects.toString(file.getOriginalFilename(),"").replace('\\','/');
        name=name.substring(name.lastIndexOf('/')+1);
        if (name.length()>255 || !name.toLowerCase(Locale.ROOT).endsWith(".mp4") ||
            !Set.of("video/mp4","application/mp4","application/octet-stream").contains(Objects.toString(file.getContentType(),"")))
            throw new Problem(415,"请选择 MP4 视频文件");
        if(file.isEmpty() || file.getSize()>200L*1024*1024) throw new Problem(400,"文件为空或超过 200 MB");
        Path temp=Files.createTempFile(directory,"upload-",".part");
        try {
            MessageDigest sha;
            try { sha=MessageDigest.getInstance("SHA-256"); } catch(NoSuchAlgorithmException e){ throw new IllegalStateException(e); }
            try(var in=new DigestInputStream(file.getInputStream(),sha)) { Files.copy(in,temp,StandardCopyOption.REPLACE_EXISTING); }
            byte[] header;
            try(var in=Files.newInputStream(temp)){ header=in.readNBytes(12); }
            if(header.length<12 || !new String(header,4,4,StandardCharsets.US_ASCII).equals("ftyp") ||
                new String(header,8,4,StandardCharsets.US_ASCII).equals("qt  ")) throw new Problem(415,"文件内容不是受支持的 MP4");
            var info=inspect(temp);
            info.putAll(args("name",name,"key",UUID.randomUUID()+".mp4","digest",HexFormat.of().formatHex(sha.digest()),"bytes",Files.size(temp)));
            return new Staged(temp,info);
        } catch(Exception e) { Files.deleteIfExists(temp); throw e; }
    }
    private Map<String,Object> inspect(Path temp) throws IOException {
        var process=new ProcessBuilder(probe,"-v","error","-protocol_whitelist","file","-f","mov",
            "-select_streams","V:0","-show_entries","stream=codec_name,width,height:format=duration",
            "-of","json",temp.toString()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            if(!process.waitFor(20,TimeUnit.SECONDS)) throw new Problem(422,"媒体解析超时");
            if(process.exitValue()!=0) throw new Problem(415,"无法解析视频，请检查文件是否完整");
            var result=json.readTree(process.getInputStream());
            var stream=result.path("streams").path(0);
            double duration=result.path("format").path("duration").asDouble();
            int width=stream.path("width").asInt(), height=stream.path("height").asInt();
            if(width<=0 || height<=0 || duration<=0 || !Double.isFinite(duration)) throw new Problem(415,"缺少有效视频轨道或时长");
            return args("width",width,"height",height,"seconds",duration,"codec",stream.path("codec_name").asText());
        } catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("媒体解析被中断",e); }
        finally { process.destroyForcibly(); }
    }
}
