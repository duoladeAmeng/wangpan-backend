package com.wangpan.controller;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wangpan.annotation.GlobalInterceptor;
import com.wangpan.config.AppConfig;
import com.wangpan.constants.Constants;
import com.wangpan.constants.ResponseCodeEnum;
import com.wangpan.constants.UserStatusEnum;
import com.wangpan.entity.dto.CheckCode;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.dto.UserSpaceDto;
import com.wangpan.entity.pojo.Admin;
import com.wangpan.entity.pojo.EmailCode;
import com.wangpan.entity.pojo.User;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.exception.BusinessException;
import com.wangpan.service.AdminService;
import com.wangpan.service.EmailCodeService;
import com.wangpan.service.FileService;
import com.wangpan.service.UserService;
import com.wangpan.utils.RedisComponent;
import com.wangpan.utils.SessionUtil;
import com.wangpan.utils.StringUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static com.wangpan.utils.FileUtil.readFile;

@RestController
@RequestMapping("/account")
public class AccountController {

    private static final Logger logger = LoggerFactory.getLogger(AccountController.class);

    @Resource
    private UserService userService;

    @Resource
    private FileService fileService;

    @Resource
    private RedisComponent redisComponent;

    @Resource
    private EmailCodeService emailCodeService;

    @Resource
    private AdminService adminService;

    @Resource
    private AppConfig appConfig;

    //发送图形验证码
    @GetMapping("/checkCode")
    // type=0 是普通的图形验证码
    // 否则 是发送邮箱验证码时的图型验证码
    public void checkCode(HttpServletResponse response,HttpSession session,Integer type) throws IOException {
        CheckCode checkCode = new CheckCode(130, 38, 5, 10);
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Cache-Control", "no-cache");
        response.setDateHeader("Expires", 0);
        response.setContentType("image/jpeg");
        String code = checkCode.getCode();
        if (type == null || type == 0) {
            session.setAttribute("check_code_key", code);
        } else {
            session.setAttribute("check_code_key_email",code);
        }
        checkCode.write(response.getOutputStream());
    }


    //登录
    @GlobalInterceptor(checkLogin = false)
    @PostMapping("/login")
    public ResponseVO login(HttpSession session,@RequestBody Map<String, String> params){
        //拿到参数，数以password已经是md5加密形式
        String email = params.get("email");
        String password = params.get("password");
        String checkCode = params.get("checkCode");
        String isAdmin=params.get("isAdmin");
        if(isAdmin!=null&&isAdmin.equals("true")){
            System.out.println("管理员登录");
            LambdaQueryWrapper<Admin> wp = new LambdaQueryWrapper<>();
            wp.eq(Admin::getAdminEmail,email);
            Admin admin = adminService.getOne(wp);
            if(admin==null){
                return ResponseVO.fail(ResponseCodeEnum.CODE_300);
            }
            if(!admin.getAdminPassword().equals(password)){
                return ResponseVO.fail(ResponseCodeEnum.CODE_301);
            }else{
                return ResponseVO.success(null);
            }
        }
        else {
            System.out.println("不是管理员登录");
        }
        //图片验证码错误
        if (!checkCode.equalsIgnoreCase((String) session.getAttribute("check_code_key")))
            throw new BusinessException(ResponseCodeEnum.CODE_302);
        session.removeAttribute("check_code_key");
        //在数据库查找用户
        LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
        //邮箱,找不到就是没注册
        wp.eq(User::getEmail, email);
        int count1 = (int) userService.count(wp);
        if(count1==0)
            return  ResponseVO.fail(ResponseCodeEnum.CODE_300);
        //密码
        wp.eq(User::getPassword, password);
        User user = userService.getOne(wp);
        Integer status = user.getStatus();
        if(status!=null&&status==UserStatusEnum.DISABLE.getStatus())
            return ResponseVO.fail(ResponseCodeEnum.CODE_306);
        if(user!=null){
            //把用户信息存到session里
            SessionWebUserDto sessionWebUserDto = new SessionWebUserDto(user);
            session.setAttribute(Constants.SESSION_KEY,sessionWebUserDto);
            //把使用的空间信息存到redis里
            UserSpaceDto userSpaceDto = new UserSpaceDto();
            userSpaceDto.setUseSpace(fileService.getUseSpace(String.valueOf(user.getUserId())));
            userSpaceDto.setTotalSpace(user.getTotalSpace());
            redisComponent.saveUserSpaceUse(String.valueOf(user.getUserId()), userSpaceDto);
            LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.eq(User::getEmail, email);
            updateWrapper.set(User::getLastLoginTime,new Date());
            userService.update(updateWrapper);
            return ResponseVO.success(sessionWebUserDto);
        }
        return ResponseVO.fail(ResponseCodeEnum.CODE_301);
    }

    //发送邮箱验证码
    @PostMapping("/sendEmailCode")
    public ResponseVO sendEmailCode(HttpSession session,@RequestBody Map<String, String> params){


        //检查图片验证码是否正确
        String email = params.get("email");
        String checkCode = params.get("checkCode");
        String type = params.get("type");

        System.out.println(email);

        if (!checkCode.equalsIgnoreCase((String) session.getAttribute("check_code_key_email")))
            return ResponseVO.fail(ResponseCodeEnum.CODE_302);
        session.removeAttribute("check_code_key_email");

        emailCodeService.sendEmailCode(email, Integer.valueOf(type));

        return ResponseVO.success(null);

    }

    //注册
    @PostMapping("/register")
    public ResponseVO register(HttpSession session,@RequestBody Map<String, String> params) {
        String checkCode = params.get("checkCode");
        if (!checkCode.equalsIgnoreCase((String) session.getAttribute("check_code_key")))
            return ResponseVO.fail(ResponseCodeEnum.CODE_302);
        session.removeAttribute("check_code_key");
        String email = params.get("email");
        LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
        wp.eq(User::getEmail, email);
        long count = userService.count(wp);
        if (count != 0) throw new BusinessException("用户已经注册");
        String emailCode = params.get("emailCode");
        LambdaQueryWrapper<EmailCode> wp1 = new LambdaQueryWrapper<>();
        wp1.eq(EmailCode::getEmail, email);
        wp1.eq(EmailCode::getCode, emailCode);
        EmailCode email_code = emailCodeService.getOne(wp1);
        if (email_code.getStatus() == 1 || System.currentTimeMillis() - email_code.getCreateTime().getTime() > 15 * 1000 * 60) {
            throw new BusinessException("邮箱验证码已失效");
        }
            emailCodeService.disableEmailCode(email);
            String password = params.get("password");
            String nickName = params.get("nickName");
            User user = new User();
            user.setEmail(email);
            user.setPassword(StringUtil.encodeByMD5(password));
            user.setNickName(nickName);
            user.setStatus(UserStatusEnum.ENABLE.getStatus());
            user.setTotalSpace(redisComponent.getSysSettingsDto().getUserInitUseSpace()*Constants.MB);
            user.setUseSpace(0L);
            user.setJoinTime(new Date());
            userService.save(user);
            return ResponseVO.success(null);
    }

    //重置密码
    @PostMapping("/resetPwd")
    public ResponseVO resetPwd(HttpSession session,@RequestBody Map<String, String> params){
        String checkCode = params.get("checkCode");
        if (!checkCode.equalsIgnoreCase((String) session.getAttribute("check_code_key")))
            throw new BusinessException("图片验证码不正确");
        session.removeAttribute("check_code_key");
        String email = params.get("email");
        String emailCode = params.get("emailCode");
        LambdaQueryWrapper<EmailCode> wp1 = new LambdaQueryWrapper<>();
        wp1.eq(EmailCode::getEmail, email);
        wp1.eq(EmailCode::getCode, emailCode);
        EmailCode email_code = emailCodeService.getOne(wp1);
        if (email_code.getStatus() == 1 || System.currentTimeMillis() - email_code.getCreateTime().getTime() > 15 * 1000 * 60) {
            throw new BusinessException("邮箱验证码已失效");
        }
        emailCodeService.disableEmailCode(email);
        String password = params.get("password");
        LambdaUpdateWrapper<User> wp = new LambdaUpdateWrapper<>();
        wp.eq(User::getEmail, email);
        wp.set(User::getPassword, StringUtil.encodeByMD5(password));
        userService.update(wp);
        return ResponseVO.success(null);
    }


    //登出
    @GlobalInterceptor(checkLogin = false)
    @PostMapping("/logout")
    public ResponseVO logout(HttpSession session){
        session.invalidate();
        return ResponseVO.success(null);
    }



    //更新头像
    @RequestMapping("/updateUserAvatar")
    @GlobalInterceptor
    public ResponseVO updateUserAvatar(HttpSession session, MultipartFile avatar) {
        SessionWebUserDto webUserDto = SessionUtil.getSessionUser(session);
        String baseFolder = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE;
        File targetFileFolder = new File(baseFolder + Constants.FILE_FOLDER_AVATAR_NAME);
        if (!targetFileFolder.exists()) {
            targetFileFolder.mkdirs();
        }
        File targetFile = new File(targetFileFolder.getPath() + "/" + webUserDto.getUserId() + Constants.AVATAR_SUFFIX);
        System.out.println(avatar==null?"null":avatar.getOriginalFilename());
        try {
            avatar.transferTo(targetFile);
        } catch (Exception e) {
            logger.error("上传头像失败", e);
        }

        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(User::getUserId, webUserDto.getUserId());
        updateWrapper.set(User::getAvatar, targetFile.getPath());
        userService.update(updateWrapper);
        webUserDto.setAvatar(targetFile.getPath());
        session.setAttribute(Constants.SESSION_KEY, webUserDto);
        return ResponseVO.success(null);
    }

    //获取头像
    @RequestMapping("/getAvatar/{userId}")
    @GlobalInterceptor(checkLogin = false)
    public void getAvatar(HttpServletResponse response, @PathVariable("userId") String userId) {
        String avatarFolderName = Constants.FILE_FOLDER_FILE + Constants.FILE_FOLDER_AVATAR_NAME;
        File folder = new File(appConfig.getProjectFolder() + avatarFolderName);
        if (!folder.exists()) {
            folder.mkdirs();
        }
        String avatarPath = appConfig.getProjectFolder() + avatarFolderName + userId + Constants.AVATAR_SUFFIX;
        File file = new File(avatarPath);
        if (!file.exists()) {
            if (!new File(appConfig.getProjectFolder() + avatarFolderName + Constants.AVATAR_DEFUALT).exists()) {
                printNoDefaultImage(response);
                return;
            }
            avatarPath = appConfig.getProjectFolder() + avatarFolderName + Constants.AVATAR_DEFUALT;
        }
        response.setContentType("image/jpg");
        readFile(response, avatarPath);
    }
    private void printNoDefaultImage(HttpServletResponse response) {
        String CONTENT_TYPE = "Content-Type";
        String CONTENT_TYPE_VALUE = "application/json;charset=UTF-8";
        response.setHeader(CONTENT_TYPE, CONTENT_TYPE_VALUE);
        response.setStatus(HttpStatus.OK.value());
        PrintWriter writer = null;
        try {
            writer = response.getWriter();
            writer.print("请在头像目录下放置默认头像default_avatar.jpg");
            writer.close();
        } catch (Exception e) {
            logger.error("输出无默认图失败", e);
        } finally {
            writer.close();
        }
    }


}
