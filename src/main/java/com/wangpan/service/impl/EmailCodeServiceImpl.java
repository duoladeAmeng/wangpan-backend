package com.wangpan.service.impl;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wangpan.config.AppConfig;
import com.wangpan.entity.dto.SysSettingsDto;
import com.wangpan.entity.pojo.EmailCode;
import com.wangpan.entity.pojo.User;
import com.wangpan.exception.BusinessException;
import com.wangpan.service.EmailCodeService;
import com.wangpan.mapper.EmailCodeMapper;
import com.wangpan.service.UserService;
import com.wangpan.utils.RedisComponent;
import com.wangpan.utils.StringUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import javax.mail.internet.MimeMessage;
import java.util.Date;

/**
* @author 86156
* @description 针对表【email_code(邮箱验证码)】的数据库操作Service实现
* @createDate 2025-04-17 11:17:55
*/
@Service
public class EmailCodeServiceImpl extends ServiceImpl<EmailCodeMapper, EmailCode>
    implements EmailCodeService{

    private static final Logger logger = LoggerFactory.getLogger(EmailCodeServiceImpl.class);

    @Resource
    private JavaMailSender javaMailSender;

    @Resource
    private AppConfig appConfig;

    @Resource
    private UserService userService;

    @Resource
    private RedisComponent redisComponent;

    @Override
    public void disableEmailCode(String email) {
        LambdaUpdateWrapper<EmailCode> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(EmailCode::getEmail, email)
                .set(EmailCode::getStatus, 1);//1失效
        update(updateWrapper);
    }


    private void sendEmailCode(String toEmail, String code) {
        try {
            MimeMessage message = javaMailSender.createMimeMessage();

            MimeMessageHelper helper = new MimeMessageHelper(message, true);
            //邮件发件人
            helper.setFrom(appConfig.getSendUserName());
            //邮件收件人 1或多个
            helper.setTo(toEmail);

            SysSettingsDto sysSettingsDto = redisComponent.getSysSettingsDto();
            //邮件主题
            helper.setSubject(sysSettingsDto.getRegisterEmailTitle());
            //邮件内容
            helper.setText(String.format( sysSettingsDto.getRegisterEmailContent(), code));
            //邮件发送时间
            helper.setSentDate(new Date());
            javaMailSender.send(message);
        } catch (Exception e) {
            logger.error("邮件发送失败", e);
            throw new BusinessException("邮件发送失败");
        }
    }



    @Override
    @Transactional(rollbackFor = Exception.class)
    public void sendEmailCode(String toEmail, Integer type) {
        //如果是注册，校验邮箱是否已存在
        if (type == 0) {
            LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
            wp.eq(User::getEmail, toEmail);
            long count = userService.count(wp);
            if (count != 0) {
                throw new BusinessException("邮箱已经存在");
            }
        }

        String code = StringUtil.getRandomNumber(5);
        sendEmailCode(toEmail, code);
        disableEmailCode(toEmail);

        EmailCode emailCode = new EmailCode();
        emailCode.setCode(code);
        emailCode.setEmail(toEmail);
        emailCode.setStatus(0);//0未失效
        emailCode.setCreateTime(new Date());
        save(emailCode);
    }
}




