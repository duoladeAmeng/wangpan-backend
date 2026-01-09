package com.wangpan;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.wangpan.entity.dto.CheckCode;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.pojo.User;
import com.wangpan.service.FileService;
import com.wangpan.service.UserService;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.junit4.SpringRunner;

import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.List;


@SpringBootTest(classes = WangPanApplicaton.class)
@RunWith(SpringRunner.class)
public class T1 {
    @Autowired
    private UserService userService;
    @Autowired
    private FileService fileService;
    @Test
    public void test1(){
        LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
        List<User> list = userService.list(wp);
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        for (User user : list) {
            Long userId = user.getUserId();
            System.out.println(userId);
            Long useSpace = fileService.getUseSpace(String.valueOf(userId));
            updateWrapper.eq(User::getUserId, user.getUserId());
            updateWrapper.set(User::getUseSpace, useSpace);
            userService.update(updateWrapper);
            updateWrapper.clear();
        }



    }

    @Test

    public void test2() throws IOException {
        CheckCode checkCode = new CheckCode();
        checkCode.write(new FileOutputStream("./aa.png"));
    }
}
