package com.wangpan.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.wangpan.entity.pojo.EmailCode;

/**
* @author 86156
* @description 针对表【email_code(邮箱验证码)】的数据库操作Service
* @createDate 2025-04-17 11:17:55
*/
public interface EmailCodeService extends IService<EmailCode> {

    void disableEmailCode(String email);
    void sendEmailCode(String toEmail, Integer type);

}
