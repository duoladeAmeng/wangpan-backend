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
    public boolean updateUserSpace(String userId, Long useSpace, Long totalSpace) {

        LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
        wp.eq(User::getUserId, userId);
        User user = getOne(wp);
        if(useSpace!=null&&totalSpace!=null&&useSpace>totalSpace){
            return false;
        }
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();

        if (useSpace != null){
            if(user.getTotalSpace()!=null&&useSpace> user.getTotalSpace()){
                return false;
            }
            updateWrapper.set(User::getUseSpace, useSpace);
        }

        if (totalSpace != null) {
            if(user.getUseSpace()!=null&&totalSpace<user.getUseSpace()){
                return false;
            }
            updateWrapper.set(User::getTotalSpace, totalSpace);
        }
        return update(updateWrapper);

    }
}




