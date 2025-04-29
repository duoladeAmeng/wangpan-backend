package com.wangpan.controller;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wangpan.annotation.GlobalInterceptor;
import com.wangpan.constants.FileDelFlagEnums;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.vo.PageResultVO;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.service.FileService;
import com.wangpan.utils.SessionUtil;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/recycle")
public class RecycleController {
    @Resource
    private FileService fileService;

    //加载放入回收站的所有文件
    @RequestMapping("/loadRecycleList")
    @GlobalInterceptor
    public ResponseVO loadRecycleList(HttpSession session, @RequestBody Map<String, String> map) {
        int pageSize =map.get("pageSize")  == null ? 15 : Integer.parseInt(map.get("pageSize"));
        int pageNo = map.get("pageNo")  == null ? 1 : Integer.parseInt(map.get("pageNo"));
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, SessionUtil.getSessionUser(session).getUserId());
        wp.eq(File::getDelFlag, FileDelFlagEnums.RECYCLE.getFlag());
        wp.orderByDesc(File::getRecoveryTime);
        Page<File> page = fileService.page(new Page<>(pageNo, pageSize), wp);
        List<File> records = page.getRecords();
        ArrayList<File> records_ = new ArrayList<>();
        for(File file : records){
            String filePid = file.getFilePid();
            //顶层文件【没父目录】
            if(filePid == null||filePid.equals("0")){
                records_.add(file);
                continue;
            }
           //有父目录
            LambdaQueryWrapper<File> wp1 = new LambdaQueryWrapper<>();
            wp1.eq(File::getFileId, filePid);
            Integer delFlag = fileService.getOne(wp1).getDelFlag();
            // 如果父目录也被放入回收站，不必显示，显示父目录即可
            if(delFlag.equals(FileDelFlagEnums.RECYCLE.getFlag())){
                continue;
            }
            //否则就显示
            else if (delFlag.equals(FileDelFlagEnums.USING.getFlag())) {
                records_.add(file);
            }
        }

        PageResultVO<File> pageResultVO = new PageResultVO<>();
        pageResultVO.setList(records_);
        pageResultVO.setTotalCount(page.getTotal());
        pageResultVO.setPageNo(pageNo);
        pageResultVO.setPageSize(pageSize);
        pageResultVO.setPageTotal(page.getTotal());
        return ResponseVO.success(pageResultVO);
    }

    //从回收站移除
    @RequestMapping("/recoverFile")
    @GlobalInterceptor
    public ResponseVO recoverFile(HttpSession session, @RequestBody Map<String, String> map) {
        String fileIds=map.get("fileIds");
        String userId = SessionUtil.getSessionUser(session).getUserId();
        fileService.recoverFileBatch(userId, fileIds);
        return ResponseVO.success(null);
    }

    //从回收站删除【彻底删除】
    @RequestMapping("/delFile")
    @GlobalInterceptor
    public ResponseVO delFile(HttpSession session,@RequestBody Map<String, String> params) {
        String fileIds=params.get("fileIds");
        String userId = SessionUtil.getSessionUser(session).getUserId();
        fileService.delFileBatch(userId, fileIds);
        return ResponseVO.success(null);
    }


}
