package com.wangpan.controller;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wangpan.constants.FileCategoryEnums;
import com.wangpan.constants.FileDelFlagEnums;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.pojo.User;
import com.wangpan.entity.vo.PageResultVO;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.service.UserService;
import com.wangpan.utils.SessionUtil;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/admin")
public class AdminController {
    @Resource
    private UserService userService;


    @PostMapping("/loadUserList")
    public ResponseVO loadUserList(@RequestBody Map<String, String> map) {
        LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
        int pageSize =map.get("pageSize")  == null ? 15 : Integer.parseInt(map.get("pageSize"));
        int pageNo = map.get("pageNo")  == null ? 1 : Integer.parseInt(map.get("pageNo"));
        Page<User> page = userService.page(new Page<>(pageNo, pageSize), wp);
        PageResultVO<User> pageResultVO = new PageResultVO<>();
        pageResultVO.setList(page.getRecords());
        pageResultVO.setTotalCount(page.getTotal());
        pageResultVO.setPageNo(pageNo);
        pageResultVO.setPageSize(pageSize);
        pageResultVO.setPageTotal(page.getTotal());
        return ResponseVO.success(pageResultVO);
    }



    @PostMapping("/loadFileList")
    public ResponseVO loadFileList(@RequestBody Map<String, String> map) {

        return ResponseVO.success(null);


    }




}
