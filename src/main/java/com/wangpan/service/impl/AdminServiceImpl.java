package com.wangpan.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wangpan.entity.pojo.Admin;
import com.wangpan.service.AdminService;
import com.wangpan.mapper.AdminMapper;
import org.springframework.stereotype.Service;


@Service
public class AdminServiceImpl extends ServiceImpl<AdminMapper, Admin>
    implements AdminService{

}




