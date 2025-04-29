package com.wangpan.exception;

import com.wangpan.entity.vo.ResponseVO;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ExceptionHandle {
    //除了自定义的异常处理器，保留对Exception类型的异常处理，用于处理非预期的异常
    @ExceptionHandler(BusinessException.class)
    public ResponseVO doException(BusinessException ex){

        return ResponseVO.fail(ex.getCodeEnum());

    }
}
