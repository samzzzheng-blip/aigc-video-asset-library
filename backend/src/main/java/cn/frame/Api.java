package cn.frame;

import jakarta.validation.ConstraintViolationException;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

record Api(int code,String message,Object data) {
    static Api ok(Object data) { return new Api(0,"成功",data); }
}

class Problem extends RuntimeException {
    final int status;
    final Object data;
    Problem(int status,String message) { this(status,message,null); }
    Problem(int status,String message,Object data) { super(message); this.status=status; this.data=data; }
    static Problem missing() { return new Problem(404,"记录不存在或无权访问"); }
}

@RestControllerAdvice
class Errors {
    @ExceptionHandler(Problem.class)
    ResponseEntity<Api> problem(Problem e) {
        return ResponseEntity.status(e.status).contentType(MediaType.APPLICATION_JSON).body(new Api(e.status,e.getMessage(),e.data));
    }
    @ExceptionHandler(DuplicateKeyException.class)
    ResponseEntity<Api> conflict() { return problem(new Problem(409,"名称或文件已存在")); }
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<Api> tooLarge() { return problem(new Problem(413,"视频大小超过 200 MB")); }
    @ExceptionHandler({MethodArgumentNotValidException.class, ConstraintViolationException.class,
        HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
        org.springframework.web.multipart.support.MissingServletRequestPartException.class,
        MissingServletRequestParameterException.class})
    ResponseEntity<Api> invalid(Exception e) {
        String message = "输入格式或字段长度有误";
        if (e instanceof MethodArgumentNotValidException x && x.getBindingResult().getFieldError()!=null)
            message = x.getBindingResult().getFieldError().getField()+" 字段无效";
        return problem(new Problem(400,message));
    }
    @ExceptionHandler({java.io.IOException.class,org.springframework.dao.DataAccessException.class})
    ResponseEntity<Api> storage(Exception e) {
        LoggerFactory.getLogger(Errors.class).error("Storage operation failed: {}",e.getClass().getSimpleName());
        return problem(new Problem(503,"存储暂时不可用，请稍后重试"));
    }
}
