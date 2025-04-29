package com.wangpan.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wangpan.annotation.GlobalInterceptor;
import com.wangpan.config.AppConfig;
import com.wangpan.constants.Constants;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.dto.UserSpaceDto;
import com.wangpan.entity.pojo.User;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.service.UserService;
import com.wangpan.utils.RedisComponent;
import com.wangpan.utils.SessionUtil;
import com.wangpan.utils.StringUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import javax.servlet.http.HttpSession;
import java.io.File;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/user")
public class UserController {

    private static final Logger logger = LoggerFactory.getLogger(UserController.class);
    @Autowired
    private UserService userService;

    @Resource
    RedisComponent redisComponent;

    @Resource
    private AppConfig appConfig;

    @PostMapping("/getInfo")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO getInfo( @RequestBody Map<String, String> params){
        String email = params.get("email");
        LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
        wp.eq(User::getEmail,email);
        User one = userService.getOne(wp);
        HashMap<String,String> info=new HashMap<>();
        info.put("nickName",one.getNickName());
        info.put("userId", String.valueOf(one.getUserId()));
        return ResponseVO.success(info);
    }

    @PostMapping("/getUseSpace")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO getUseSpace( HttpSession session){
        //登录时在session里存了
        SessionWebUserDto sessionWebUserDto = SessionUtil.getSessionUser(session);
        //登陆时在redis里存了
        UserSpaceDto userSpaceUse = redisComponent.getUserSpaceUse(sessionWebUserDto.getUserId());
        return ResponseVO.success(userSpaceUse);
    }


    @GlobalInterceptor(checkLogin = true)
    @PostMapping("/updatePassword")
    public ResponseVO updatePassword(HttpSession session,@RequestBody Map<String,String> map){
        SessionWebUserDto sessionWebUserDto  = (SessionWebUserDto) session.getAttribute(Constants.SESSION_KEY);
        User user = new User();
        user.setUserId(Long.valueOf(sessionWebUserDto.getUserId()));
        user.setPassword(StringUtil.encodeByMD5(map.get("password")));
        System.out.println(user.getPassword());
        LambdaUpdateWrapper<User> wp = new LambdaUpdateWrapper<>();
        wp.eq(User::getUserId,user.getUserId());
        wp.set(User::getPassword,user.getPassword());
        userService.update(wp);
        return ResponseVO.success(null);
    }

//    @GlobalInterceptor(checkLogin = true)
//    @PostMapping("/updateUserAvatar")
//    public ResponseVO updateUserAvatar(HttpSession session, MultipartFile avatar) {
//        SessionWebUserDto webUserDto = (SessionWebUserDto) session.getAttribute(Constants.SESSION_KEY);
//        String baseFolder = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE;
//        File targetFileFolder = new File(baseFolder + Constants.FILE_FOLDER_AVATAR_NAME);
//        if (!targetFileFolder.exists()) {
//            targetFileFolder.mkdirs();
//        }
//        File targetFile = new File(targetFileFolder.getPath() + "/" + webUserDto.getUserId() + Constants.AVATAR_SUFFIX);
//        try {
//            avatar.transferTo(targetFile);
//        } catch (Exception e) {
//            logger.error("上传头像失败", e);
//        }
//
//        User user = new User();
//        user.setUserId(Long.valueOf(webUserDto.getUserId()));
//
//        webUserDto.setAvatar(null);
//        session.setAttribute(Constants.SESSION_KEY, webUserDto);
//        return ResponseVO.success(null);
//    }

}
