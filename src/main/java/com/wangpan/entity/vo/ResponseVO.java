package com.wangpan.entity.vo;

import com.wangpan.constants.ResponseCodeEnum;
import lombok.Data;

@Data
public class ResponseVO<T> {
    private String status;
    private Integer code;
    private String info;
    private T data;

    public static <T> ResponseVO<T> success(T data){
        ResponseVO<T> responseVO = new ResponseVO<>();
        responseVO.setStatus("success");
        responseVO.setCode(ResponseCodeEnum.CODE_200.getCode());
        responseVO.setInfo(ResponseCodeEnum.CODE_200.getMsg());
        responseVO.setData(data);
        return responseVO;
    }
    public static <T> ResponseVO<T> fail(ResponseCodeEnum codeEnum){
        ResponseVO<T> responseVO=new ResponseVO<>();
        responseVO.setStatus("fail");
        responseVO.setCode(codeEnum.getCode());
        responseVO.setInfo(codeEnum.getMsg());
        responseVO.setData(null);
        return responseVO;
    }


}
