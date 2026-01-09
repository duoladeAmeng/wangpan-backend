
package com.wangpan.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.wangpan.config.AppConfig;
import com.wangpan.constants.*;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.dto.UploadResultDto;
import com.wangpan.constants.FileDelFlagEnums;
import com.wangpan.entity.dto.UserSpaceDto;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.pojo.User;
import com.wangpan.exception.BusinessException;
import com.wangpan.service.FileService;
import com.wangpan.mapper.FileMapper;
import com.wangpan.service.UserService;
import com.wangpan.utils.*;
import org.apache.commons.collections.ListUtils;
import org.apache.commons.collections.Transformer;
import org.apache.commons.io.FileUtils;
import org.apache.tomcat.jni.FileInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;


@Service
public class FileServiceImpl extends ServiceImpl<FileMapper, File> implements FileService{

    private static final Logger logger = LoggerFactory.getLogger(FileServiceImpl.class);

    @Resource
    private FileMapper fileMapper;

    @Resource
    private HadoopTemplate hadoopTemplate;
    @Resource
    private AppConfig appConfig;

    @Resource
    private RedisComponent redisComponent;
    @Autowired
    private UserService userService;

    // 不允许重名
    private void checkFileName(String filePid, String userId, String fileName, Integer folderType) {
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getFilePid, filePid);
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFileName, fileName);
        wp.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        wp.eq(File::getFolderType, folderType);
        long cnt = count(wp);
        if (cnt > 0) {
            throw new BusinessException(ResponseCodeEnum.CODE_305);
        }
    }

// 相同目录下存在同名文件则重命名
    private String autoRename(String filePid, String userId, String fileName) {
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFilePid,filePid);
        wp.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        wp.eq(File::getFileName, fileName);
        long count1 = count(wp);
        if (count1 > 0) {
            return  FileUtil.rename(fileName);
        }
        return fileName;
    }


// 更新使用的空间大小
    private void updateUserSpace(SessionWebUserDto webUserDto, Long fileSize) {
        //fileSize是当前新添加的文件的大小
        boolean flag = userService.updateUserSpace(webUserDto.getUserId(),fileSize);
        if (!flag) {
            throw new BusinessException(ResponseCodeEnum.CODE_904);
        }
        UserSpaceDto spaceDto = redisComponent.getUserSpaceUse(webUserDto.getUserId());
        spaceDto.setUseSpace(spaceDto.getUseSpace() + fileSize);
        redisComponent.saveUserSpaceUse(webUserDto.getUserId(), spaceDto);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public File newFolder(String filePid, String userId, String folderName) {
        checkFileName(filePid, userId, folderName, FileFolderTypeEnums.FOLDER.getType());
        Date curDate = new Date();
        File file = new File();
        file.setFileId(StringUtil.getRandomString(10));
        file.setUserId(userId);
        file.setFilePid(filePid);
        file.setFileName(folderName);
        file.setFolderType(FileFolderTypeEnums.FOLDER.getType());
        file.setCreateTime(curDate);
        file.setLastUpdateTime(curDate);
        file.setStatus(FileStatusEnums.USING.getStatus());
        file.setDelFlag(FileDelFlagEnums.USING.getFlag());
        save(file);
        return file;
    }

    //根据用户名获取用户使用的总空间
    @Override
    public Long getUseSpace(String userId) {
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.ne(File::getDelFlag, FileDelFlagEnums.DEL.getFlag());
        List<File> list = list(wp);
        long useSpace = 0L;
        for (File file : list) {
            if(file.getFileSize()!=null)
                useSpace+=file.getFileSize();
        }
        return useSpace;
    }

    //移动文件
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void changeFileFolder(String fileIds, String filePid, String userId) {
        //fileIds 是要移动的文件的id列表，用逗号分隔
        //filePid 是要移动到的目录
        if (fileIds.equals(filePid)) {
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        if ("0".equals(filePid)) {
            LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
            wp.eq(File::getUserId, userId);
            wp.eq(File::getFilePid, filePid);
            File fileInfo = getOne(wp);
            if (fileInfo == null || !FileDelFlagEnums.USING.getFlag().equals(fileInfo.getDelFlag())) {
                throw new BusinessException(ResponseCodeEnum.CODE_600);
            }
        }
        String[] fileIdArray = fileIds.split(",");

        //查询父目录下的所有文件
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getFilePid, filePid);
        wp.eq(File::getUserId, userId);
        List<File> dbFileList = list(wp);
        //把父目录下的所有文件放到一个Map里，键是文件名，值是文件对象
        Map<String, File> dbFileNameMap = dbFileList.stream().collect(Collectors.toMap(File::getFileName, Function.identity(), (file1, file2) -> file2));

        //查询要移动的文件
        wp.clear();
        wp.eq(File::getUserId, userId);//用户id
        wp.in(File::getFileId, fileIdArray);//要移动的文件的id列表
        List<File> selectFileList = list(wp);//查出的要移动的文件
        //将要移动的文件的信息更新
        for (File item : selectFileList) {
            File rootFileInfo = dbFileNameMap.get(item.getFileName());
            File updateInfo = new File();
            //文件名已经存在，重命名要移动的文件
            if (rootFileInfo != null) {
                String fileName =  FileUtil.rename(item.getFileName());
                updateInfo.setFileName(fileName);
            }
            //更新父目录id
            updateInfo.setFilePid(filePid);
            //更新操作
            LambdaUpdateWrapper<File> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.eq(File::getFileId, item.getFileId());
            updateWrapper.eq(File::getUserId, userId);
            updateWrapper.set(File::getFilePid, updateInfo.getFilePid());
            if (rootFileInfo != null) {
                updateWrapper.set(File::getFileName, updateInfo.getFileName());
            }
            update(updateWrapper);
        }
    }

    //把文件放入回收站
    @Transactional(rollbackFor = Exception.class)
    @Override
    public void removeFile2RecycleBatch(String userId, String[] fileIdArray){
        //fileIdArray 是顶层要放入回收站的文件(包括目录)的id列表
        //把这些顶层文件(包括目录)查出来
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.in(File::getFileId, fileIdArray);
        wp.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        //要放入回收站的顶层文件(包括目录)的列表
        List<File> fileInfoList = list(wp);
        //空直接返回
        if (fileInfoList.isEmpty()) {
            return;
        }

        System.out.println("-----------------");
        for (File item : fileInfoList) {
            System.out.println(item.getFileName());
        }

        //delFilePidList存放所有要删除的目录，包括顶层目录
        List<String> delFilePidList = new ArrayList<>();
        //遍历要放入回收站的所有文件的列表,递归操作得到delFilePidList
        for (File fileInfo : fileInfoList) {
            if(fileInfo.getFolderType().equals(FileFolderTypeEnums.FOLDER.getType()))
                findAllSubFolderFileIdList(delFilePidList, userId, fileInfo.getFileId(), FileDelFlagEnums.USING.getFlag());
        }
        System.out.println("-------------------------");
        for (String delFilePid : delFilePidList) {
            System.out.println(delFilePid);
        }
        //将所有要删除目录下的所有文件[包括目录]更新为已放入回收站
        System.out.println("$$$$$$$$$$$$$$$$$$$$$$$$");
        if (!delFilePidList.isEmpty()) {
            LambdaQueryWrapper<File> wp1 = new LambdaQueryWrapper<>();
            wp1.eq(File::getUserId, userId);
            wp1.in(File::getFilePid, delFilePidList);
            wp1.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
            List<File> list = list(wp1);
            for (File fileInfo : list) {
                System.out.println(fileInfo.getFileName());
            }
            LambdaUpdateWrapper<File> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.eq(File::getUserId, userId);
            updateWrapper.in(File::getFilePid, delFilePidList);
            updateWrapper.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
            //设为放入回收站
            updateWrapper.set(File::getDelFlag, FileDelFlagEnums.RECYCLE.getFlag());
            //设置放入回收站的时间
            updateWrapper.set(File::getRecoveryTime,new Date());
            update(updateWrapper);
        }
        //将顶层文件[包括顶层目录]更新为放入回收站
        for (File item : fileInfoList) {
            LambdaUpdateWrapper<File> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.eq(File::getUserId, userId);
            updateWrapper.eq(File::getFileId,item.getFileId());
            updateWrapper.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
            updateWrapper.set(File::getDelFlag, FileDelFlagEnums.RECYCLE.getFlag());
            updateWrapper.set(File::getRecoveryTime,new Date());
            update(updateWrapper);
        }

    }


    @Override
    public void checkRootFilePid(String rootFilePid, String userId, String fileId) {
        if (StringUtil.isEmpty(fileId)) {
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        if (rootFilePid.equals(fileId)) {
            return;
        }
        checkFilePid(rootFilePid, fileId, userId);
    }

    private void checkFilePid(String rootFilePid, String fileId, String userId) {
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getFileId, fileId);
        wp.eq(File::getUserId, userId);
        File fileInfo = this.getOne(wp);
        if (fileInfo == null) {
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        if ("".equals(fileInfo.getFilePid())) {
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        if (fileInfo.getFilePid().equals(rootFilePid)) {
            return;
        }
        checkFilePid(rootFilePid, fileInfo.getFilePid(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UploadResultDto uploadFile(SessionWebUserDto webUserDto, String fileId, MultipartFile file, String fileName, String filePid, String fileMd5, Integer chunkIndex, Integer chunks){
        java.io.File tempFileFolder = null;
        boolean uploadSuccess = true;
        try {
            UploadResultDto resultDto = new UploadResultDto();
            if (StringUtil.isEmpty(fileId)) {
                fileId = StringUtil.getRandomString(10);
            }
            resultDto.setFileId(fileId);
            Date curDate = new Date();
            //获取用户的空间信息
            UserSpaceDto spaceDto = redisComponent.getUserSpaceUse(webUserDto.getUserId());
            System.out.println("userId"+webUserDto.getUserId()+"的总空间:"+spaceDto.getTotalSpace()+","+"已使用空间:"+spaceDto.getUseSpace());

            //chunkIndex==0 第一个分片，判断是否需要秒传
            if (chunkIndex == 0) {
                //找md5相同的，实现秒传
                LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
                wp.eq(File::getFileMd5, fileMd5);
                wp.eq(File::getStatus, FileStatusEnums.USING.getStatus());
                List<File> dbFileList = list(wp);
                // 存在md5相同的，可以秒传
                if(!dbFileList.isEmpty()){
                    File dbFile = dbFileList.get(0);
                    //判断空间是否还够
                    if (dbFile.getFileSize() + spaceDto.getUseSpace() > spaceDto.getTotalSpace()) {
                        throw new BusinessException(ResponseCodeEnum.CODE_904);
                    }
                    dbFile.setFileId(fileId);
                    dbFile.setFilePid(filePid);
                    dbFile.setUserId(webUserDto.getUserId());
                    dbFile.setCreateTime(curDate);
                    dbFile.setLastUpdateTime(curDate);
                    dbFile.setStatus(FileStatusEnums.USING.getStatus());
                    dbFile.setDelFlag(FileDelFlagEnums.USING.getFlag());
                    dbFile.setFileMd5(fileMd5);
                    fileName = autoRename(filePid, webUserDto.getUserId(), fileName);
                    dbFile.setFileName(fileName);
                    save(dbFile);
                    //更新用户空间使用
                    updateUserSpace(webUserDto, dbFile.getFileSize());
                    resultDto.setStatus(UploadStatusEnums.UPLOAD_SECONDS.getCode());
                    return resultDto;
                }
            }
            //暂存在临时目录: /temp
            String tempFolderName = appConfig.getProjectFolder() + Constants.FILE_FOLDER_TEMP;
            //创建一个当前文件的临时目录:/userId+fileId
            String currentUserFolderName = webUserDto.getUserId() + fileId;
            //当前文件的临时目录是:/temp/userId+fileId
            tempFileFolder = new java.io.File(tempFolderName + currentUserFolderName);
            if (!tempFileFolder.exists()) {
                tempFileFolder.mkdirs();
            }
            //判断空间
            Long currentTempSize = redisComponent.getFileTempSize(webUserDto.getUserId(), fileId);
            if (file.getSize() + currentTempSize + spaceDto.getUseSpace() > spaceDto.getTotalSpace()) {
                throw new BusinessException(ResponseCodeEnum.CODE_904);
            }

            //索引为chunkIndex的分片文件对应的文件:/temp/userId+fileId/chunkIndex
            java.io.File newFile = new java.io.File(tempFileFolder.getPath() + "/" + chunkIndex);
            //将上传的分片文件内容转到临时目标文件 /temp/userId+fileId/chunkIndex 中
            file.transferTo(newFile);
            //保存临时大小
            redisComponent.saveFileTempSize(webUserDto.getUserId(), fileId, file.getSize());
            //不是最后一个分片，直接返回
            if (chunkIndex < chunks - 1) {
                resultDto.setStatus(UploadStatusEnums.UPLOADING.getCode());
                return resultDto;
            }
            //最后一个分片上传完成，记录数据库，异步合并分片
            //月份
            String month = DateUtil.format(curDate, DateTimePatternEnum.YYYYMM.getPattern());
            //文件后缀
            String fileSuffix = FileUtil.getFileSuffix(fileName);
            //真实文件名,指文件路径下实际的： /userId+fileId+.文件后缀
            String realFileName = currentUserFolderName + fileSuffix;
            //文件类型
            FileTypeEnums fileTypeEnum = FileTypeEnums.getFileTypeBySuffix(fileSuffix);
            //自动重命名,这个名是数据库里存的filename
            fileName = autoRename(filePid, webUserDto.getUserId(), fileName);
            //保存到数据库
            File fileInfo = new File();
            fileInfo.setFileId(fileId);
            fileInfo.setUserId(webUserDto.getUserId());
            fileInfo.setFileMd5(fileMd5);
            fileInfo.setFileName(fileName);
            fileInfo.setFilePath(month + "/" + realFileName);
            fileInfo.setFilePid(filePid);
            fileInfo.setCreateTime(curDate);
            fileInfo.setLastUpdateTime(curDate);
            fileInfo.setFileCategory(fileTypeEnum.getCategory().getCategory());
            fileInfo.setFileType(fileTypeEnum.getType());
            fileInfo.setStatus(FileStatusEnums.TRANSFER.getStatus());//状态是转码中
            fileInfo.setFolderType(FileFolderTypeEnums.FILE.getType());
            fileInfo.setDelFlag(FileDelFlagEnums.USING.getFlag());
            save(fileInfo);

            Long totalSize = redisComponent.getFileTempSize(webUserDto.getUserId(), fileId);
            updateUserSpace(webUserDto, totalSize);

            //事务提交后调用异步方法
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    transferFile(fileInfo.getFileId(), webUserDto);
                }
            });
            resultDto.setStatus(UploadStatusEnums.UPLOAD_FINISH.getCode());
            return resultDto;
        } catch (BusinessException e) {
            uploadSuccess = false;
            logger.error("文件上传失败", e);
            throw e;
        } catch (Exception e) {
            uploadSuccess = false;
            logger.error("文件上传失败", e);
            throw new BusinessException("文件上传失败");
        } finally {
            //如果上传失败，清除临时目录
            if (tempFileFolder != null && !uploadSuccess) {
                try {
                    FileUtils.deleteDirectory(tempFileFolder);
                } catch (IOException e) {
                    logger.error("删除临时目录失败");
                }
            }
        }

    }



//    @Async
//    public void transferFile(String fileId, SessionWebUserDto webUserDto) {
//        boolean transferSuccess = true;
//        String targetFilePath = null;
//        String cover = null;
//        FileTypeEnums fileTypeEnum = null;
//        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
//        wp.eq(File::getFileId, fileId);
//        wp.eq(File::getUserId, webUserDto.getUserId());
//        File fileInfo = getOne(wp);
//        try {
//            if (fileInfo == null || !FileStatusEnums.TRANSFER.getStatus().equals(fileInfo.getStatus())) {
//                return;
//            }
//            //临时目录 /temp
//            String tempFolderName = appConfig.getProjectFolder() + Constants.FILE_FOLDER_TEMP;
//            String currentUserFolderName = webUserDto.getUserId() + fileId;//文件名是 userId+fileId
//            java.io.File fileFolder = new java.io.File(tempFolderName + currentUserFolderName);
//            if (!fileFolder.exists()) {
//                fileFolder.mkdirs();
//            }
//            //文件后缀
//            String fileSuffix = FileUtil.getFileSuffix(fileInfo.getFileName());
//            String month = DateUtil.format(fileInfo.getCreateTime(), DateTimePatternEnum.YYYYMM.getPattern());
//            //目标目录： /file/月份
//            String targetFolderName = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE;
//            java.io.File targetFolder = new java.io.File(targetFolderName + "/" + month);
//            if (!targetFolder.exists()) {
//                targetFolder.mkdirs();
//            }
//            //真实文件名： userId+fileId.后缀
//            String realFileName = currentUserFolderName + fileSuffix;
//            //真实文件路径  /file/月份/userId+fileId.后缀
//            targetFilePath = targetFolder.getPath() + "/" + realFileName;
//            //合并文件
//            union(fileFolder.getPath(), targetFilePath, fileInfo.getFileName(), true);
//            //视频文件切割
//            fileTypeEnum = FileTypeEnums.getFileTypeBySuffix(fileSuffix);
//            if (FileTypeEnums.VIDEO == fileTypeEnum) {
//                cutFile4Video(fileId, targetFilePath);
//                //视频生成缩略图
//                cover = month + "/" + currentUserFolderName + Constants.IMAGE_PNG_SUFFIX;
//                String coverPath = targetFolderName + "/" + cover;
//                ScaleFilter.createCover4Video(new java.io.File(targetFilePath), Constants.LENGTH_150, new java.io.File(coverPath));
//            } else if (FileTypeEnums.IMAGE == fileTypeEnum) {
//                //生成缩略图
//                cover = month + "/" + realFileName.replace(".", "_.");
//                String coverPath = targetFolderName + "/" + cover;
//                Boolean created = ScaleFilter.createThumbnailWidthFFmpeg(new java.io.File(targetFilePath), Constants.LENGTH_150, new java.io.File(coverPath), false);
//                if (!created) {
//                    FileUtils.copyFile(new java.io.File(targetFilePath), new java.io.File(coverPath));
//                }
//            }
//        } catch (Exception e) {
//            logger.error("文件转码失败，文件Id:{},userId:{}", fileId, webUserDto.getUserId(), e);
//            transferSuccess = false;
//        } finally {
//            File updateInfo = new File();
//            updateInfo.setFileSize(new java.io.File(targetFilePath).length());
//            updateInfo.setFileCover(cover);
//            updateInfo.setStatus(transferSuccess ? FileStatusEnums.USING.getStatus() : FileStatusEnums.TRANSFER_FAIL.getStatus());
//            LambdaUpdateWrapper<File> updateWrapper = new LambdaUpdateWrapper<>();
//            updateWrapper.eq(File::getFileId, fileId);
//            updateWrapper.eq(File::getUserId, webUserDto.getUserId());
//            updateWrapper.eq(File::getStatus, FileStatusEnums.TRANSFER.getStatus());
//            updateWrapper.set(File::getFileSize, updateInfo.getFileSize());
//            updateWrapper.set(File::getFileCover, updateInfo.getFileCover());
//            updateWrapper.set(File::getStatus, updateInfo.getStatus());
//            update(updateWrapper);
//        }
//    }


    @Async
    public void transferFile(String fileId, SessionWebUserDto webUserDto) {
        boolean transferSuccess = true; // 转码成功标志
        String localFilePath = null;   // 本地合并后的文件路径
        String hdfsFilePath = null;    // HDFS上的文件路径
        String cover = null;           // 封面图路径
        FileTypeEnums fileTypeEnum = null; // 文件类型枚举

        // 1. 查询文件信息
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getFileId, fileId);
        wp.eq(File::getUserId, webUserDto.getUserId());
        File fileInfo = getOne(wp);

        try {
            if (fileInfo == null || !FileStatusEnums.TRANSFER.getStatus().equals(fileInfo.getStatus())) {
                return;
            }

            // 2. 准备临时目录（本地）：
            String tempFolderName = appConfig.getProjectFolder() + Constants.FILE_FOLDER_TEMP;
            String currentUserFolderName = webUserDto.getUserId() + fileId;
            //临时分片文件就保存在fileFolder: /temp/userId+fileId
            java.io.File fileFolder = new java.io.File(tempFolderName + currentUserFolderName);

            // 3. 获取文件信息
            String fileSuffix = FileUtil.getFileSuffix(fileInfo.getFileName());
            String month = DateUtil.format(fileInfo.getCreateTime(), DateTimePatternEnum.YYYYMM.getPattern());

            // 4. 准备本地目标目录（用于合并文件）: /file/月份
            String localTargetFolderName = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE;
            java.io.File localTargetFolder = new java.io.File(localTargetFolderName + "/" + month);
            if (!localTargetFolder.exists()) {
                localTargetFolder.mkdirs();
            }

            // 5. 合并文件到本地
            //真实的文件名 userId+fileId+.后缀
            String realFileName = currentUserFolderName + fileSuffix;
            // 文件路径： /file/月份/userId+fileId+.后缀
            localFilePath = localTargetFolder.getPath() + "/" + realFileName;

            //临时分片文件都保存在fileFolder: /temp/userId+fileId
            //合并后的文件路径localFilePath： /file/月份/userId+fileId+.后缀
            //union是把fileFolder下的所有分片进行合并，合并为/file/月份/userId+fileId+.后缀
            union(fileFolder.getPath(), localFilePath, fileInfo.getFileName(), true);

            // 6. 上传合并后的文件到HDFS
            hdfsFilePath = appConfig.getHadoopNameSpace() + month + "/" + realFileName;
            hadoopTemplate.uploadFile(localFilePath, hdfsFilePath);

            // 7. 特殊文件处理（视频/图片）
            fileTypeEnum = FileTypeEnums.getFileTypeBySuffix(fileSuffix);

            if (FileTypeEnums.VIDEO == fileTypeEnum) {
                // 视频处理逻辑 localFilePath是： /file/月份/userId+fileId+.后缀
                cutFile4Video(fileId, localFilePath);

                // 生成封面并上传到HDFS
                String coverLocalPath = localTargetFolder.getPath() + "/" + currentUserFolderName + Constants.IMAGE_PNG_SUFFIX;
                ScaleFilter.createCover4Video(new java.io.File(localFilePath), Constants.LENGTH_150, new java.io.File(coverLocalPath));

                String hdfsCoverPath = appConfig.getHadoopNameSpace() + month + "/" + currentUserFolderName + Constants.IMAGE_PNG_SUFFIX;
                hadoopTemplate.uploadFile(coverLocalPath, hdfsCoverPath);
                cover = month + "/" + currentUserFolderName + Constants.IMAGE_PNG_SUFFIX;

                // 删除本地封面文件
                new java.io.File(coverLocalPath).delete();
            }
            else if (FileTypeEnums.IMAGE == fileTypeEnum) {
                // 图片处理逻辑
                String coverLocalPath = localTargetFolder.getPath() + "/" + realFileName.replace(".", "_.");
                Boolean created = ScaleFilter.createThumbnailWidthFFmpeg(
                        new java.io.File(localFilePath),
                        Constants.LENGTH_150,
                        new java.io.File(coverLocalPath),
                        false
                );

                if (!created) {
                    FileUtils.copyFile(new java.io.File(localFilePath), new java.io.File(coverLocalPath));
                }

                String hdfsCoverPath = appConfig.getHadoopNameSpace() + month + "/" + realFileName.replace(".", "_.");
                hadoopTemplate.uploadFile(coverLocalPath, hdfsCoverPath);
                cover = month + "/" + realFileName.replace(".", "_.");

                // 删除本地封面文件
                new java.io.File(coverLocalPath).delete();
            }



        } catch (Exception e) {
            logger.error("文件转码失败，文件Id:{},userId:{}", fileId, webUserDto.getUserId(), e);
            transferSuccess = false;
        } finally {
            // 8. 更新文件状态
            File updateInfo = new File();
            updateInfo.setFileSize(new java.io.File(localFilePath).length()); // 文件大小

            LambdaUpdateWrapper<File> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.eq(File::getFileId, fileId);
            updateWrapper.eq(File::getUserId, webUserDto.getUserId());
            updateWrapper.eq(File::getStatus, FileStatusEnums.TRANSFER.getStatus());

            updateWrapper.set(File::getFileSize, updateInfo.getFileSize());
            updateWrapper.set(File::getFileCover, cover);
            updateWrapper.set(File::getStatus,
                    transferSuccess ? FileStatusEnums.USING.getStatus()
                            : FileStatusEnums.TRANSFER_FAIL.getStatus());

            update(updateWrapper);
            // 9. 删除本地合并后的文件
            new java.io.File(localFilePath).delete();
        }
    }


    /**
     * 将指定目录中的分片文件合并为一个完整文件
     * @param dirPath 分片文件所在的目录路径
     * @param toFilePath 合并后目标文件的完整路径
     * @param fileName 原始文件名（仅用于日志记录）
     * @param delSource 是否在合并后删除源分片文件
     * @throws BusinessException 合并过程中发生错误时抛出
     */
    public static void union(String dirPath, String toFilePath, String fileName, boolean delSource) throws BusinessException {
        // 1. 检查源目录是否存在
        java.io.File dir = new java.io.File(dirPath);
        if (!dir.exists()) {
            throw new BusinessException("目录不存在");
        }

        // 获取目录下所有文件（预期是按顺序排列的分片文件）
        java.io.File fileList[] = dir.listFiles();

        // 2. 准备目标文件
        java.io.File targetFile = new java.io.File(toFilePath);
        RandomAccessFile writeFile = null; // 用于写入目标文件的流

        try {
            // 以读写模式打开目标文件
            writeFile = new RandomAccessFile(targetFile, "rw");

            // 设置10KB的缓冲区提高读写效率
            byte[] b = new byte[1024 * 10];

            // 3. 遍历并合并所有分片文件
            for (int i = 0; i < fileList.length; i++) {
                int len = -1; // 实际读取的字节数

                // 构建预期中的分片文件名（按数字顺序：0,1,2...）
                java.io.File chunkFile = new java.io.File(dirPath + java.io.File.separator + i);
                RandomAccessFile readFile = null;

                try {
                    // 以只读模式打开当前分片文件
                    readFile = new RandomAccessFile(chunkFile, "r");

                    // 读取分片内容并写入目标文件
                    while ((len = readFile.read(b)) != -1) {
                        writeFile.write(b, 0, len); // 将读取到的数据写入目标文件
                    }
                } catch (Exception e) {
                    logger.error("合并分片失败", e);
                    throw new BusinessException("合并文件失败");
                } finally {
                    // 确保关闭当前分片文件的流
                    if (readFile != null) {
                        readFile.close();
                    }
                }
            }
        } catch (Exception e) {
            logger.error("合并文件:{}失败", fileName, e);
            throw new BusinessException("合并文件" + fileName + "出错了");
        } finally {
            try {
                // 4. 确保关闭目标文件的流
                if (null != writeFile) {
                    writeFile.close();
                }
            } catch (IOException e) {
                logger.error("关闭流失败", e);
            }

            // 5. 根据参数决定是否删除源分片文件
            if (delSource) {
                if (dir.exists()) {
                    try {
                        // 使用工具类删除整个目录（包括所有分片文件）
                        FileUtils.deleteDirectory(dir);
                    } catch (IOException e) {
                        e.printStackTrace(); // 删除失败仅打印日志，不中断流程
                    }
                }
            }
        }
    }


    //   videoFilePath是： /file/月份/userId+fileId+.后缀
    private void cutFile4Video(String fileId, String videoFilePath) {
        //创建同名切片目录：/file/月份/userId+fileId
        java.io.File tsFolder = new java.io.File(videoFilePath.substring(0, videoFilePath.lastIndexOf(".")));
        if (!tsFolder.exists()) {
            tsFolder.mkdirs();
        }
        final String CMD_TRANSFER_2TS = "ffmpeg -y -i %s  -vcodec copy -acodec copy -vbsf h264_mp4toannexb %s";
        final String CMD_CUT_TS = "ffmpeg -i %s -c copy -map 0 -f segment -segment_list %s -segment_time 30 %s/%s_%%4d.ts";

        //tsPath:/file/月份/userId+fileId.ts
        String tsPath = tsFolder + "/" + Constants.TS_NAME;
        //生成.ts
        String cmd = String.format(CMD_TRANSFER_2TS, videoFilePath, tsPath);
        ProcessUtil.executeCommand(cmd, false);
        //生成索引文件.m3u8 和切片.ts
        cmd = String.format(CMD_CUT_TS, tsPath, tsFolder.getPath() + "/" + Constants.M3U8_NAME, tsFolder.getPath(), fileId);
        ProcessUtil.executeCommand(cmd, false);
        //删除index.ts
        new java.io.File(tsPath).delete();

        String hdfsFilePath = appConfig.getHadoopNameSpace() + videoFilePath.substring(videoFilePath.lastIndexOf("file") + 5);
        hdfsFilePath=hdfsFilePath.substring(0,hdfsFilePath.lastIndexOf("."));

        try{
            hadoopTemplate.uploadDirectory(videoFilePath.substring(0, videoFilePath.lastIndexOf(".")), hdfsFilePath);
            new java.io.File(videoFilePath.substring(0, videoFilePath.lastIndexOf("."))).delete();
        }catch(Exception e){
            e.printStackTrace();
        }finally {

        }

    }


    //这是个递归函数，作用是找到id为fileId的目录的子目录，将其id，和其所有子目录id 放到fileIdList
    private void findAllSubFolderFileIdList(List<String> fileIdList, String userId, String fileId, Integer delFlag) {
        fileIdList.add(fileId);
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFilePid, fileId);
        wp.eq(File::getDelFlag, delFlag);
        wp.eq(File::getFolderType, FileFolderTypeEnums.FOLDER.getType());
        List<File> fileInfoList = this.list(wp);
        for (File fileInfo : fileInfoList) {
            findAllSubFolderFileIdList(fileIdList, userId, fileInfo.getFileId(), delFlag);
        }
    }

    @Override
    public void recoverFileBatch(String userId, String fileIds) {
        //fileIds是所有要恢复的文件id的列表，用逗号分隔，将所有要恢复的文件id放fileIdArray
        String[] fileIdArray = fileIds.split(",");
        //查出所有要恢复的文件
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getDelFlag,FileDelFlagEnums.RECYCLE.getFlag());
        wp.in(File::getFileId, fileIdArray);
        List<File> fileInfoList = list(wp);

        //delFileSubFolderFileIdList 存放了所有要恢复的目录
        List<String> delFileSubFolderFileIdList = new ArrayList<>();
         // 递归填充delFileSubFolderFileIdList
        for (File fileInfo : fileInfoList) {
            if (FileFolderTypeEnums.FOLDER.getType().equals(fileInfo.getFolderType())) {
                findAllSubFolderFileIdList(delFileSubFolderFileIdList, userId, fileInfo.getFileId(), FileDelFlagEnums.RECYCLE.getFlag());
            }
        }
        // 恢复 要恢复的目录下的 所有文件
        for (String delFileSubFolderFileId : delFileSubFolderFileIdList) {
            LambdaUpdateWrapper<File> wp1 = new LambdaUpdateWrapper<>();
            wp1.eq(File::getFilePid, delFileSubFolderFileId);
            wp1.set(File::getDelFlag,FileDelFlagEnums.USING.getFlag());
            update(wp1);
        }

        for (String fileId : fileIdArray) {
            LambdaUpdateWrapper<File> updateWrapper = new LambdaUpdateWrapper<>();
            updateWrapper.eq(File::getFileId, fileId);
            updateWrapper.set(File::getDelFlag,FileDelFlagEnums.USING.getFlag());
            update(updateWrapper);
        }
        //还有个小bug没处理，比如A目录下的ss.img放进回收站后，A目录下又放了个同名的ss.img,此时恢复回收站里的ss.img到A目录就重名了
    }


    //从回收站彻底删除
    @Override
    public void delFileBatch(String userId, String fileIds) {
        //所有要删除的顶层文件的id
        String[] fileIdArray = fileIds.split(",");
        //查出所有要删除的顶层文件放进 fileInfoList
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.in(File::getFileId, fileIdArray);
        wp.eq(File::getDelFlag, FileDelFlagEnums.RECYCLE.getFlag());
        List<File> fileInfoList = list(wp);
        //delFileSubFolderFileIdList 是所有要删除的目录的id
        List<String> delFileSubFolderFileIdList = new ArrayList<>();
        //递归填delFileSubFolderFileIdList
        for (File fileInfo : fileInfoList) {
            if (FileFolderTypeEnums.FOLDER.getType().equals(fileInfo.getFolderType())) {
                findAllSubFolderFileIdList(delFileSubFolderFileIdList, userId, fileInfo.getFileId(), FileDelFlagEnums.RECYCLE.getFlag());
            }
        }

        LambdaUpdateWrapper<File> wp1 = new LambdaUpdateWrapper<>();
        //删除所选文件，子目录中的文件
        if (!delFileSubFolderFileIdList.isEmpty()) {
            wp1.eq(File::getUserId,userId);
            wp1.eq(File::getDelFlag, FileDelFlagEnums.RECYCLE.getFlag()) ;
            wp1.in(File::getFilePid, delFileSubFolderFileIdList);
            wp1.set(File::getDelFlag,FileDelFlagEnums.DEL.getFlag());
            update(wp1);
        }

        wp1.clear();
        wp1.eq(File::getUserId,userId);
        wp1.eq(File::getDelFlag, FileDelFlagEnums.RECYCLE.getFlag()) ;
        wp1.in(File::getFileId, fileIdArray);
        wp1.set(File::getDelFlag,FileDelFlagEnums.DEL.getFlag());
        //删除所选文件
        update(wp1);

        Long useSpace =getUseSpace(userId);
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(User::getUserId, userId);
        updateWrapper.set(User::getUseSpace, useSpace);
        userService.update(updateWrapper);
        //设置缓存
        UserSpaceDto userSpaceDto = redisComponent.getUserSpaceUse(userId);
        userSpaceDto.setUseSpace(useSpace);
        redisComponent.saveUserSpaceUse(userId, userSpaceDto);
    }




    /**
     * 获取包括今天在内往前30天每天的文件数量
     * @return 文件数量列表
     */
    public List<Integer> getFileCountForLast30Days() {
        // 获取当前日期
        LocalDate today = LocalDate.now();
        ArrayList<Integer> fileCountList = new ArrayList<>();
        Map<LocalDate, Integer> fileCountMap = new HashMap<>();

        // 查询数据库，获取过去30天内的文件创建时间
        QueryWrapper<File> queryWrapper = new QueryWrapper<>();
        queryWrapper.ge("create_time", today.minusDays(29).atStartOfDay());
        queryWrapper.le("create_time", today.atTime(23, 59, 59));
        List<File> fileList = fileMapper.selectList(queryWrapper);

        // 统计每天的文件数量
        for (File file : fileList) {
            // 将 Date 转换为 LocalDateTime
            LocalDateTime createTime = file.getCreateTime().toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
            LocalDate date = createTime.toLocalDate();
            fileCountMap.put(date, fileCountMap.getOrDefault(date, 0) + 1);
        }

        // 构造结果列表
        for (int i = 0; i < 30; i++) {
            LocalDate date = today.minusDays(i);
            fileCountList.add(fileCountMap.getOrDefault(date, 0));
        }
        Collections.reverse(fileCountList);
        return fileCountList;
    }




    @Override
    public void saveShare(String shareRootFilePid, String shareFileIds, String myFolderId, String shareUserId, String cureentUserId){
        //要保存的分享的文件的id的数组
        String[] shareFileIdArray = shareFileIds.split(",");
        //目标目录文件列表，指的是要保存到的目录下的所有文件
        LambdaUpdateWrapper<File> wp = new LambdaUpdateWrapper<>();
        wp.eq(File::getUserId, cureentUserId);
        wp.eq(File::getFilePid,myFolderId);
        List<File> currentFileList =list();
        //得到<文件名，文件对象>的哈希表
        Map<String, File> currentFileMap = currentFileList.stream().collect(Collectors.toMap(File::getFileName, Function.identity(), (file1, file2) -> file2));
        //得到要保存的分享的文件的列表
        wp.clear();
        wp.eq(File::getUserId,shareUserId);
        wp.in(File::getFileId, shareFileIdArray);
        List<File> shareFileList=list(wp);
        //重命名选择的文件
        List<File> copyFileList = new ArrayList<>();
        Date curDate = new Date();
        for (File item : shareFileList) {
            File haveFile = currentFileMap.get(item.getFileName());
            if (haveFile != null) {
                item.setFileName(FileUtil.rename(item.getFileName()));
            }
            findAllSubFile(copyFileList, item, shareUserId, cureentUserId, curDate, myFolderId);
        }
        saveBatch(copyFileList);

        //更新空间
        Long useSpace = getUseSpace(cureentUserId);
//        Long useSpace = this.fileInfoMapper.selectUseSpace(cureentUserId);
        LambdaQueryWrapper<User> userLambdaQueryWrapper = new LambdaQueryWrapper<>();
        userLambdaQueryWrapper.eq(User::getUserId,cureentUserId);
        Long totalSpace = userService.getOne(userLambdaQueryWrapper).getTotalSpace();
        if (useSpace > totalSpace) {
            throw new BusinessException(ResponseCodeEnum.CODE_904);
        }
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(User::getUserId,cureentUserId);
        updateWrapper.set(User::getUseSpace, useSpace);
        userService.update(updateWrapper);
        //设置缓存
        UserSpaceDto userSpaceDto = redisComponent.getUserSpaceUse(cureentUserId);
        userSpaceDto.setUseSpace(useSpace);
        redisComponent.saveUserSpaceUse(cureentUserId, userSpaceDto);

    }

    private void findAllSubFile(List<File> copyFileList, File fileInfo, String sourceUserId, String currentUserId, Date curDate, String newFilePid) {
        String sourceFileId = fileInfo.getFileId();
        fileInfo.setCreateTime(curDate);
        fileInfo.setLastUpdateTime(curDate);
        fileInfo.setFilePid(newFilePid);
        fileInfo.setUserId(currentUserId);
        String newFileId = StringUtil.getRandomString(10);
        fileInfo.setFileId(newFileId);
        copyFileList.add(fileInfo);
        if (FileFolderTypeEnums.FOLDER.getType().equals(fileInfo.getFolderType())) {
            LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
            wp.eq(File::getFilePid, sourceFileId);
            wp.eq(File::getUserId, sourceUserId);
            List<File> sourceFileList = list(wp);
            for (File item : sourceFileList) {
                findAllSubFile(copyFileList, item, sourceUserId, currentUserId, curDate, newFileId);
            }
        }
    }



}




