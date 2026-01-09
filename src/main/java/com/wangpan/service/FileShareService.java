package com.wangpan.service;

import com.wangpan.entity.dto.SessionShareDto;
import com.wangpan.entity.pojo.FileShare;
import com.baomidou.mybatisplus.extension.service.IService;

public interface FileShareService extends IService<FileShare> {

    //保存分享记录
    void saveShare(FileShare share);

    SessionShareDto checkShareCode(String shareId, String code);

}
