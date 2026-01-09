package com.wangpan.constants;

public enum ResponseCodeEnum {
    CODE_200(200, "请求成功"),
    CODE_300(300,"用户未注册"),
    CODE_301(301,"密码错误"),
    CODE_302(302,"图片验证码错误"),
    CODE_303(303,"用户已经注册"),
    CODE_304(304,"邮箱验证码已失效"),
    CODE_305(305,"此目录下已存在同名文件，请修改名称"),
    CODE_306(306,"账号被禁用"),
    CODE_404(404, "请求地址不存在"),
    CODE_600(600, "请求参数错误"),
    CODE_601(601, "信息已经存在"),
    CODE_500(500, "服务器返回错误，请联系管理员"),
    CODE_901(901, "登录超时，请重新登录"),
    CODE_902(902, "分享连接不存在，或者已失效"),
    CODE_903(903, "分享验证失效，请重新验证"),
    CODE_904(904, "网盘空间不足，请扩容"),
    CODE_905(905,"验证码错误！");

    //状态码
    private Integer code;
    //状态信息
    private String info;

    ResponseCodeEnum(Integer code, String info) {
        this.code = code;
        this.info = info;
    }

    public Integer getCode() {
        return code;
    }

    public String getInfo() {
        return info;
    }
}
