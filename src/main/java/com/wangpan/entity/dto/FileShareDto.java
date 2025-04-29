package com.wangpan.entity.dto;

import com.wangpan.entity.pojo.FileShare;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

@Data
public class FileShareDto  implements Serializable {

    /**
     * 分享ID
     */
    private String shareId;
    private String fileName;

    /**
     * 文件ID
     */
    private String fileId;

    /**
     * 用户ID
     */
    private String userId;

    /**
     * 有效期类型 0:1天 1:7天 2:30天 3:永久有效
     */
    private Integer validType;

    /**
     * 失效时间
     */
    private Date expireTime;

    /**
     * 分享时间
     */
    private Date shareTime;

    /**
     * 提取码
     */
    private String code;

    /**
     * 浏览次数
     */
    private Integer showCount;
    public FileShareDto() {}
    public FileShareDto(FileShare fileShare,String fileName) {
        this.shareId = fileShare.getShareId();
        this.fileId = fileShare.getFileId();
        this.fileName = fileName;
        this.shareTime = fileShare.getShareTime();
        this.code = fileShare.getCode();
        this.showCount = fileShare.getShowCount();
        this.expireTime = fileShare.getExpireTime();
        this.shareTime = fileShare.getShareTime();
    }
}
