package com.wangpan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wangpan.constants.ResponseCodeEnum;
import com.wangpan.constants.ShareValidTypeEnums;
import com.wangpan.entity.dto.SessionShareDto;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.pojo.FileShare;
import com.wangpan.exception.BusinessException;
import com.wangpan.service.FileService;
import com.wangpan.service.FileShareService;
import com.wangpan.mapper.FileShareMapper;
import com.wangpan.utils.DateUtil;
import com.wangpan.utils.FileUtil;
import com.wangpan.utils.StringUtil;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class FileShareServiceImpl extends ServiceImpl<FileShareMapper, FileShare>
    implements FileShareService{

    @Resource
    private FileService fileService;

    public FileShareServiceImpl(FileService fileService) {
        this.fileService = fileService;
    }

    @Override
    public void saveShare(FileShare share) {
        ShareValidTypeEnums typeEnum = ShareValidTypeEnums.getByType(share.getValidType());
        if (null == typeEnum) {
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        if (typeEnum != ShareValidTypeEnums.FOREVER) {
            share.setExpireTime(DateUtil.getAfterDate(typeEnum.getDays()));
        }
        Date curDate = new Date();
        share.setShareTime(curDate);
        if (StringUtil.isEmpty(share.getCode())) {
            share.setCode(StringUtil.getRandomString(5));
        }
        share.setShareId(StringUtil.getRandomString(20));
        boolean save = this.save(share);
    }

    @Override
    public SessionShareDto checkShareCode(String shareId, String code) {
        FileShare share = getById(shareId);
        if (null == share || (share.getExpireTime() != null && new Date().after(share.getExpireTime()))) {
            throw new BusinessException(ResponseCodeEnum.CODE_902);
        }
        if (!share.getCode().equals(code)) {
            throw new BusinessException(ResponseCodeEnum.CODE_905);
        }
        //更新浏览次数
        LambdaUpdateWrapper<FileShare> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(FileShare::getShareId, shareId);
        updateWrapper.set(FileShare::getShowCount, share.getShowCount()+1);
        update(updateWrapper);
        SessionShareDto shareSessionDto = new SessionShareDto();
        shareSessionDto.setShareId(shareId);
        shareSessionDto.setShareUserId(share.getUserId());
        shareSessionDto.setFileId(share.getFileId());
        shareSessionDto.setExpireTime(share.getExpireTime());
        return shareSessionDto;
    }




}




