package com.zhitu.common;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestControllerAdvice public class GlobalExceptionHandler {
 @ExceptionHandler(IllegalArgumentException.class) @ResponseStatus(HttpStatus.BAD_REQUEST)
 public ApiResponse<Map<String,Object>> bad(IllegalArgumentException e){ return ApiResponse.fail(e.getMessage()); }
 @ExceptionHandler(Exception.class) @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
 public ApiResponse<Map<String,Object>> error(Exception e){ return ApiResponse.fail("系统处理失败："+e.getMessage()); }
}
