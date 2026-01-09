package com.wangpan.constants;

public class Constants {


    public static final int LENGTH_150 = 150;

    public static final String IMAGE_PNG_SUFFIX = ".png";
    public static final String AVATAR_SUFFIX = ".jpg";
    public static final String FILE_FOLDER_AVATAR_NAME = "avatar/";
    public static final String AVATAR_DEFUALT = "defaultAvatar.png";

    public static final String SESSION_KEY = "session_key";
    public static final String SESSION_SHARE_KEY = "session_share_key_";
    /**
     * 用户初始化空间大小
     **/
//    public static final Integer userInitUseSpace = 500;//单位是B
    public static final Long MB = 1024 * 1024L;

    //临时目录
    public static final String FILE_FOLDER_TEMP = "/temp/";

    public static final String FILE_FOLDER_FILE = "/file/";

    public static final String TS_NAME = "index.ts";

    public static final String M3U8_NAME = "index.m3u8";


    /**
     * redis key 相关
     */
    //过期时间 1分钟
    public static final Integer REDIS_KEY_EXPIRES_ONE_MIN = 60;
    //过期时间 1天
    public static final Integer REDIS_KEY_EXPIRES_DAY = REDIS_KEY_EXPIRES_ONE_MIN * 60 * 24;
    //过期时间1小时
    public static final Integer REDIS_KEY_EXPIRES_ONE_HOUR = REDIS_KEY_EXPIRES_ONE_MIN * 60;
    // 过期时间5分钟
    public static final Integer REDIS_KEY_EXPIRES_FIVE_MIN = REDIS_KEY_EXPIRES_ONE_MIN * 5;
    public static final String REDIS_KEY_DOWNLOAD = "wangpan:download:";
    public static final String REDIS_KEY_USER_SPACE_USE = "wangpan:user:spaceuse:";
    public static final String REDIS_KEY_USER_FILE_TEMP_SIZE = "wangpan:user:file:temp:";
    public static final String REDIS_KEY_SYS_SETTING = "wangpan:syssetting:";


}
