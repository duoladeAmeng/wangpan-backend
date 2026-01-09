package com.wangpan.entity.dto;

import com.baomidou.mybatisplus.annotation.TableId;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.wangpan.entity.pojo.File;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.util.Date;

@Data
public class AdminViewFileDto {


    public AdminViewFileDto() {

    }
    public AdminViewFileDto(File file,String nickName) {
        this.nickName = nickName;
        fileId=file.getFileId();
        userId=file.getUserId();
        fileMd5=file.getFileMd5();
        filePid=file.getFilePid();
        fileSize=file.getFileSize();
        fileName=file.getFileName();
        fileCover=file.getFileCover();
        filePath=file.getFilePath();
        createTime=file.getCreateTime();
        lastUpdateTime=file.getLastUpdateTime();
        folderType=file.getFolderType();
        fileType=file.getFileType();
        fileCategory=file.getFileCategory();
        status=file.getStatus();
        recoveryTime=file.getRecoveryTime();
        delFlag=file.getDelFlag();
    }

    private String fileId;

    /**
     * 用户ID
     */
    private String userId;

    //用户名
    private String nickName;

    /**
     * md5值，第一次上传记录
     */
    private String fileMd5;

    /**
     * 父级ID
     */
    private String filePid;

    /**
     * 文件大小
     */
    private Long fileSize;

    /**
     * 文件名称
     */
    private String fileName;

    /**
     * 封面
     */
    private String fileCover;

    /**
     * 文件路径
     */
    private String filePath;

    /**
     * 创建时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date createTime;

    /**
     * 最后更新时间
     */
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    @DateTimeFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private Date lastUpdateTime;

    /**
     * 0:文件 1:目录
     */
    private Integer folderType;

    /**
     * 1:视频 2:音频  3:图片 4:文档 5:其他
     */
    private Integer fileCategory;

    /**
     *  1:视频 2:音频  3:图片 4:pdf 5:doc 6:excel 7:txt 8:code 9:zip 10:其他
     */
    private Integer fileType;

    /**
     * 0:转码中 1转码失败 2:转码成功
     */
    private Integer status;

    /**
     * 回收站时间
     */
    private Date recoveryTime;

    /**
     * 删除标记 0:删除  1:回收站  2:正常
     */
    private Integer delFlag;
}
