package com.wangpan;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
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
//        User user = new User();
//        user.setEmail("wangpan@gmail.com");
//        userService.save(user);
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, 1);
        List<File> list = fileService.list(wp);
        for (File file : list) {
            System.out.println(file.getCreateTime());
            System.out.println(file.getLastUpdateTime());
        }

    }

    @Test

    public void test2() throws IOException {
        CheckCode checkCode = new CheckCode();
        checkCode.write(new FileOutputStream("./aa.png"));
    }
}
