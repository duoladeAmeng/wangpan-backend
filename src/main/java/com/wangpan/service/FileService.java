package com.wangpan.service;

import com.wangpan.constants.UploadStatusEnums;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.dto.UploadResultDto;
import com.wangpan.entity.pojo.File;
import com.baomidou.mybatisplus.extension.service.IService;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
* @author 86156
* @description 针对表【file(文件信息)】的数据库操作Service
* @createDate 2025-04-18 15:29:36
*/
public interface FileService extends IService<File> {

    File newFolder(String filePid, String userId, String folderName);

    public UploadResultDto uploadFile(SessionWebUserDto webUserDto, String fileId, MultipartFile file, String fileName, String filePid, String fileMd5, Integer chunkIndex, Integer chunks);

    Long getUseSpace(String userId);

    void changeFileFolder(String fileIds, String filePid, String userId);

    void checkRootFilePid(String fileId, String shareUserId, String filePid);

    void recoverFileBatch(String userId, String fileIds);

    void delFileBatch(String userId, String fileIds);

    //放入回收站
    void removeFile2RecycleBatch(String userId, String[] fileIdArray);

    public List<Integer> getFileCountForLast30Days();


    //保存分享的文件到自己的网盘
    void saveShare(String shareRootFilePid, String shareFileIds, String myFolderId, String shareUserId, String cureentUserId);
}
