package com.wangpan.service.impl;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wangpan.entity.pojo.User;
import com.wangpan.mapper.UserMapper;
import com.wangpan.service.UserService;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;


@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService{

    @Override
    public boolean updateUserSpace(String userId, Long fileSize) {
        //fileSize:当前新添加的文件的大小
        LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
        wp.eq(User::getUserId, userId);
        User user = getOne(wp);
        Long useSpace = user.getUseSpace();//已经使用的空间大小
        Long totalSpace = user.getTotalSpace();//总空间大小
        if(fileSize+useSpace>totalSpace){
            return false;
        }
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(User::getUserId, userId);
        updateWrapper.set(User::getUseSpace, fileSize+useSpace);
        return update(updateWrapper);
    }
}




