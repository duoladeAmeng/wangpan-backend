package com.wangpan.entity.vo;

import com.wangpan.constants.ResponseCodeEnum;
import lombok.Data;

@Data
public class ResponseVO<T> {
    //status: success或fail
    private String status;
    //状态码,定义在ResponseCodeEnum
    private Integer code;
    //信息,定义在ResponseCodeEnum
    private String info;
    //附带数据
    private T data;

    //成功响应
    public static <T> ResponseVO<T> success(T data){
        ResponseVO<T> responseVO = new ResponseVO<>();
        responseVO.setStatus("success");
        responseVO.setCode(ResponseCodeEnum.CODE_200.getCode());
        responseVO.setInfo(ResponseCodeEnum.CODE_200.getInfo());
        responseVO.setData(data);
        return responseVO;
    }
    //失败响应
    public static <T> ResponseVO<T> fail(ResponseCodeEnum codeEnum){
        ResponseVO<T> responseVO=new ResponseVO<>();
        responseVO.setStatus("fail");
        responseVO.setCode(codeEnum.getCode());
        responseVO.setInfo(codeEnum.getInfo());
        responseVO.setData(null);
        return responseVO;
    }

}
