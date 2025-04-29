package com.wangpan.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.wangpan.entity.pojo.User;
import org.apache.ibatis.annotations.Param;

public interface UserService extends IService<User> {

    boolean updateUserSpace(String userId,  Long useSpace, Long totalSpace);
}
