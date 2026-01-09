package com.wangpan.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wangpan.annotation.GlobalInterceptor;
import com.wangpan.constants.ResponseCodeEnum;
import com.wangpan.entity.dto.FileShareDto;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.pojo.FileShare;
import com.wangpan.entity.vo.PageResultVO;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.exception.BusinessException;
import com.wangpan.service.FileService;
import com.wangpan.service.FileShareService;
import com.wangpan.utils.SessionUtil;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@RestController()
@RequestMapping("/share")
public class ShareController {

    @Resource
    FileService fileService;

    @Resource
    private FileShareService fileShareService;

    @PostMapping("/loadShareList")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO loadShareList(HttpSession session,@RequestBody Map<String,String> params) {
        int pageSize = params.get("pageSize")==null? 15:Integer.parseInt(params.get("pageSize"));
        int pageNo = params.get("pageNo")==null? 0:Integer.parseInt(params.get("pageNo"));
        SessionWebUserDto sessionWebUserDto=SessionUtil.getSessionUser(session);
        LambdaQueryWrapper<FileShare> wp = new LambdaQueryWrapper<>();
        wp.orderByDesc(FileShare::getShareTime);
        wp.eq(FileShare::getUserId, sessionWebUserDto.getUserId());
        Page<FileShare> page = fileShareService.page(new Page<>(pageNo, pageSize), wp);
        List<FileShare> records = page.getRecords();
        List<FileShareDto> fileShares = new ArrayList<>();
//        System.out.println(records.size());
//        System.out.println("--------------");
        for (FileShare fileShare : records) {
            LambdaQueryWrapper<File> wp1 = new LambdaQueryWrapper<>();
            wp1.eq(File::getFileId, fileShare.getFileId());
            File file = fileService.getOne(wp1);
            if(file==null) continue;
            FileShareDto fileShareDto = new FileShareDto(fileShare,file.getFileName());
            fileShares.add(fileShareDto);
        }
        PageResultVO<FileShareDto> pageResultVO = new PageResultVO<>();
        pageResultVO.setList(fileShares);
        pageResultVO.setTotalCount(page.getTotal());
        pageResultVO.setPageNo(pageNo);
        pageResultVO.setPageSize(pageSize);
        pageResultVO.setPageTotal(page.getTotal());
        return ResponseVO.success(pageResultVO);
    }

    @PostMapping("/shareFile")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO shareFile(HttpSession session, @RequestBody Map<String, String> param ) {
        String fileId=param.get("fileId");
        String validType=param.get("validType");
        String code=param.get("code");//如果用户自定义分享码
        SessionWebUserDto userDto = SessionUtil.getSessionUser(session);
        FileShare share = new FileShare();
        share.setFileId(fileId);
        share.setValidType(Integer.valueOf(validType));
        share.setCode(code);
        share.setUserId(userDto.getUserId());
        fileShareService.saveShare(share);
        return ResponseVO.success(share);
    }

    @PostMapping("/cancelShare")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO cancelShare(HttpSession session, @RequestBody Map<String, String> param) {

        String shareIds=param.get("shareIds");
        String[] shareIdArray=shareIds.split(",");
        String userId = SessionUtil.getSessionUser(session).getUserId();
        LambdaQueryWrapper<FileShare> wp = new LambdaQueryWrapper<>();
        wp.eq(FileShare::getUserId, userId);
        wp.in(FileShare::getShareId, shareIdArray);
        long cnt=fileShareService.count(wp);
        boolean remove = fileShareService.remove(wp);
        if(cnt!=shareIdArray.length||!remove){
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        return ResponseVO.success(null);
    }
}
