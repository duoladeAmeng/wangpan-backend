package com.wangpan.controller;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wangpan.annotation.GlobalInterceptor;
import com.wangpan.config.AppConfig;
import com.wangpan.constants.Constants;
import com.wangpan.constants.FileDelFlagEnums;
import com.wangpan.constants.FileFolderTypeEnums;
import com.wangpan.constants.ResponseCodeEnum;
import com.wangpan.entity.dto.DownloadFileDto;
import com.wangpan.entity.dto.SessionShareDto;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.pojo.FileShare;
import com.wangpan.entity.pojo.User;
import com.wangpan.entity.vo.PageResultVO;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.entity.vo.ShareInfoVO;
import com.wangpan.exception.BusinessException;
import com.wangpan.service.FileService;
import com.wangpan.service.FileShareService;
import com.wangpan.service.UserService;
import com.wangpan.utils.*;
import org.apache.commons.lang3.StringUtils;
import org.apache.hadoop.fs.FSDataInputStream;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.*;

@RestController("webShareController")
@RequestMapping("/showShare")
public class WebShareController {

    private static final Logger logger = LoggerFactory.getLogger(FileController.class);

    @Resource
    private FileShareService fileShareService;

    @Resource
    private FileService fileService;

    @Resource
    private UserService userService;

    @Resource
    private RedisComponent redisComponent;

    @Resource
    private AppConfig appConfig;



    @Autowired
    @Qualifier("fileSystem")
    private FileSystem fileSystem;

    /**
     * 获取分享登录信息
     */
    @PostMapping("/getShareLoginInfo")
    @GlobalInterceptor(checkLogin = false)
    public ResponseVO getShareLoginInfo(HttpSession session, @RequestBody Map<String, String> params) {
        String shareId=params.get("shareId");
        SessionShareDto shareSessionDto = SessionUtil.getSessionShareFromSession(session, shareId);
        if (shareSessionDto == null) {
            return ResponseVO.success(null);
        }
        ShareInfoVO shareInfoVO = getShareInfoCommon(shareId);
        //判断是否是当前用户分享的文件
        SessionWebUserDto userDto = SessionUtil.getSessionUser(session);
        if (userDto != null && userDto.getUserId().equals(shareSessionDto.getShareUserId())) {
            shareInfoVO.setCurrentUser(true);
        } else {
            shareInfoVO.setCurrentUser(false);
        }
        return ResponseVO.success(shareInfoVO);
    }
    /**
     * 校验分享码
     * @return
     */
    @RequestMapping("/checkShareCode")
    @GlobalInterceptor(checkLogin = false)
    public ResponseVO checkShareCode(HttpSession session,@RequestBody Map<String, String> params) {
        String shareId=params.get("shareId");
        String code=params.get("code");
        SessionShareDto shareSessionDto = fileShareService.checkShareCode(shareId, code);
        session.setAttribute(Constants.SESSION_SHARE_KEY + shareId, shareSessionDto);
        return ResponseVO.success(null);
    }
    /**
     * 获取分享信息
     */
    @PostMapping("/getShareInfo")
    @GlobalInterceptor(checkLogin = false)
    public ResponseVO getShareInfo(@RequestBody Map<String, String> params) {
        String shareId=params.get("shareId");
        return ResponseVO.success(getShareInfoCommon(shareId));
    }


    private ShareInfoVO getShareInfoCommon(String shareId) {
        LambdaQueryWrapper<FileShare> wp = new LambdaQueryWrapper<>();
        wp.eq(FileShare::getShareId, shareId);
        FileShare share = fileShareService.getOne(wp);
        System.out.println(shareId+"aasas");
        if (null == share || (share.getExpireTime() != null && new Date().after(share.getExpireTime()))) {
            throw new BusinessException(ResponseCodeEnum.CODE_902.getInfo());
        }
        ShareInfoVO shareInfoVO = CopyUtil.copy(share, ShareInfoVO.class);

        LambdaQueryWrapper<File> wp1 = new LambdaQueryWrapper<>();
        wp1.eq(File::getFileId,share.getFileId());
        wp1.eq(File::getUserId,share.getUserId());
        File file = fileService.getOne(wp1);

        if (file == null || !FileDelFlagEnums.USING.getFlag().equals(file.getDelFlag())) {
            throw new BusinessException(ResponseCodeEnum.CODE_902.getInfo());
        }
        shareInfoVO.setFileName(file.getFileName());
        User userInfo = userService.getById(share.getUserId());
        shareInfoVO.setNickName(userInfo.getNickName());
//        shareInfoVO.setAvatar(userInfo.get);
        shareInfoVO.setUserId(String.valueOf(userInfo.getUserId()));
        return shareInfoVO;
    }

    /**
     * 获取文件列表
     */
    @PostMapping("/loadFileList")
    @GlobalInterceptor(checkLogin = false)
    public ResponseVO loadFileList(HttpSession session, @RequestBody Map<String, String> params) {
        String shareId=params.get("shareId");
        String filePid=params.get("filePid");
        int pageSize = params.get("pageSize")==null? 15:Integer.parseInt(params.get("pageSize"));
        int pageNo = params.get("pageNo")==null? 0:Integer.parseInt(params.get("pageNo"));
        SessionShareDto shareSessionDto = checkShare(session, shareId);

        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        if (!StringUtil.isEmpty(filePid) && !"0".equals(filePid)) {
            fileService.checkRootFilePid(shareSessionDto.getFileId(), shareSessionDto.getShareUserId(), filePid);
            wp.eq(File::getFilePid, filePid);
        } else {
            wp.eq(File::getFileId, shareSessionDto.getFileId());
        }
        wp.eq(File::getUserId,shareSessionDto.getShareUserId());
        wp.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        wp.orderByDesc(File::getLastUpdateTime);
        Page<File> page = fileService.page(new Page<>(pageNo, pageSize), wp);
        PageResultVO<File> pageResultVO = new PageResultVO<>();
        pageResultVO.setList(page.getRecords());
        pageResultVO.setTotalCount(page.getTotal());
        pageResultVO.setPageNo(pageNo);
        pageResultVO.setPageSize(pageSize);
        pageResultVO.setPageTotal(page.getTotal());
        return ResponseVO.success(pageResultVO);
    }


    /**
     * 校验分享是否失效
     */
    private SessionShareDto checkShare(HttpSession session, String shareId) {
        SessionShareDto shareSessionDto = SessionUtil.getSessionShareFromSession(session, shareId);
        if (shareSessionDto == null) {
            throw new BusinessException(ResponseCodeEnum.CODE_903);
        }
        if (shareSessionDto.getExpireTime() != null && new Date().after(shareSessionDto.getExpireTime())) {
            throw new BusinessException(ResponseCodeEnum.CODE_902);
        }
        return shareSessionDto;
    }


    /**
     * 获取目录信息
     */
    @RequestMapping("/getFolderInfo")
    @GlobalInterceptor(checkLogin = false)
    public ResponseVO getFolderInfo(HttpSession session,@RequestBody Map<String, String> params) {
        String shareId=params.get("shareId");
        String path=params.get("path");
        SessionShareDto shareSessionDto = checkShare(session, shareId);
        String userId = shareSessionDto.getShareUserId();
        String[] pathArray = path.split("/");
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFolderType, FileFolderTypeEnums.FOLDER.getType());
        wp.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        if(pathArray.length > 0) {
            wp.in(File::getFileId, Arrays.asList(pathArray));
        }
        String orderBy = "field(file_id,\"" + StringUtils.join(pathArray, "\",\"") + "\")";
        wp.last("ORDER BY " + orderBy);
        List<File> list = fileService.list(wp);
        return ResponseVO.success(list);
    }

//    @RequestMapping("/getFile/{shareId}/{fileId}")
//    public void getFile(HttpServletResponse response, HttpSession session,
//                        @PathVariable("shareId") @VerifyParam(required = true) String shareId,
//                        @PathVariable("fileId") @VerifyParam(required = true) String fileId) {
//        SessionShareDto shareSessionDto = checkShare(session, shareId);
//        super.getFile(response, fileId, shareSessionDto.getShareUserId());
//    }

//    @RequestMapping("/ts/getVideoInfo/{shareId}/{fileId}")
//    public void getVideoInfo(HttpServletResponse response,
//                             HttpSession session,
//                             @PathVariable("shareId") @VerifyParam(required = true) String shareId,
//                             @PathVariable("fileId") @VerifyParam(required = true) String fileId) {
//        SessionShareDto shareSessionDto = checkShare(session, shareId);
//        super.getFile(response, fileId, shareSessionDto.getShareUserId());
//    }

    @PostMapping("/createDownloadUrl")
    @GlobalInterceptor(checkLogin = false)
    public ResponseVO createDownloadUrl(HttpSession session,@RequestBody Map<String, String> params) {
        String shareId=params.get("shareId");
        String fileId=params.get("fileId");
        SessionShareDto shareSessionDto = checkShare(session, shareId);
        String userId = shareSessionDto.getShareUserId();
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFileId, fileId);
        File fileInfo = fileService.getOne(wp);
        if (fileInfo == null) {
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        if (FileFolderTypeEnums.FOLDER.getType().equals(fileInfo.getFolderType())) {
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        String code = StringUtil.getRandomString(50);
        DownloadFileDto downloadFileDto = new DownloadFileDto();
        downloadFileDto.setDownloadCode(code);
        downloadFileDto.setFilePath(fileInfo.getFilePath());
        downloadFileDto.setFileName(fileInfo.getFileName());
        redisComponent.saveDownloadCode(code, downloadFileDto);
        return ResponseVO.success(code);
    }

    /**
     * 下载
     */
    @RequestMapping("/download/{code}")
    @GlobalInterceptor(checkLogin = false)
    public void download(HttpServletRequest request, HttpServletResponse response, @PathVariable("code")  String code) throws Exception {
        DownloadFileDto downloadFileDto = redisComponent.getDownloadCode(code);
        if (null == downloadFileDto) {
            return;
        }
//        String filePath = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE + downloadFileDto.getFilePath();
        String filePath = appConfig.getHadoopNameSpace() + downloadFileDto.getFilePath();

        String fileName = downloadFileDto.getFileName();
        response.setContentType("application/x-msdownload; charset=UTF-8");
        if (request.getHeader("User-Agent").toLowerCase().indexOf("msie") > 0) {//IE浏览器
            fileName = URLEncoder.encode(fileName, "UTF-8");
        } else {
            fileName = new String(fileName.getBytes("UTF-8"), "ISO8859-1");
        }
        response.setHeader("Content-Disposition", "attachment;filename=\"" + fileName + "\"");
//        readFile(response, filePath);
        readFileFromHdfs(response, filePath);
    }

    private void readFile(HttpServletResponse response, String filePath) {
        if (!FileUtil.pathIsOk(filePath)) {
            return;
        }
        OutputStream out = null;
        FileInputStream in = null;
        try {
            java.io.File file = new java.io.File(filePath);
            if (!file.exists()) {
                return;
            }
            in = new FileInputStream(file);
            byte[] byteData = new byte[1024];
            out = response.getOutputStream();
            int len = 0;
            while ((len = in.read(byteData)) != -1) {
                out.write(byteData, 0, len);
            }
            out.flush();
        } catch (Exception e) {
            logger.error("读取文件异常", e);
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException e) {
                    logger.error("IO异常", e);
                }
            }
            if (in != null) {
                try {
                    in.close();
                } catch (IOException e) {
                    logger.error("IO异常", e);
                }
            }
        }
    }
    private void readFileFromHdfs(HttpServletResponse response, String HdfsFilePath) {
        FSDataInputStream hdfsIn = null;
        OutputStream out = null;

        try {
            // 1. 准备HDFS文件路径
            Path path = new Path(HdfsFilePath);

            // 2. 打开HDFS文件输入流
            hdfsIn = fileSystem.open(path);

            // 3. 准备HTTP响应输出流
            out = response.getOutputStream();

            // 4. 设置缓冲区大小（可根据实际情况调整）
            byte[] buffer = new byte[1024 * 8]; // 8KB缓冲区
            int bytesRead;

            // 5. 流式传输数据
            while ((bytesRead = hdfsIn.read(buffer)) != -1) {
                out.write(buffer, 0, bytesRead);
            }

            // 6. 刷新输出流
            out.flush();

        } catch (Exception e) {
            logger.error("从HDFS读取文件异常，路径: {}", HdfsFilePath, e);
            try {
                // 发生错误时设置500状态码
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            } catch (Exception ex) {
                logger.error("设置响应状态码失败", ex);
            }
        } finally {
            // 7. 确保关闭所有流
            if (out != null) {
                try {
                    out.close();
                } catch (IOException e) {
                    logger.error("关闭输出流异常", e);
                }
            }
            if (hdfsIn != null) {
                try {
                    hdfsIn.close();
                } catch (IOException e) {
                    logger.error("关闭HDFS输入流异常", e);
                }
            }
        }
    }

    /**
     * 保存分享到自己的网盘
     */
    @RequestMapping("/saveShare")
    public ResponseVO saveShare(HttpSession session,@RequestBody HashMap<String,String> params) {
        String shareId=params.get("shareId");//分享id
        String shareFileIds=params.get("shareFileIds");//要保存文件的id
        String myFolderId=params.get("myFolderId");//保存在指定目录的id
        SessionShareDto shareSessionDto = checkShare(session, shareId);
        SessionWebUserDto webUserDto = SessionUtil.getSessionUser(session);
        if (shareSessionDto.getShareUserId().equals(webUserDto.getUserId())) {
            throw new BusinessException("自己分享的文件无法保存到自己的网盘");
        }
        //
        fileService.saveShare(shareSessionDto.getFileId(), shareFileIds, myFolderId, shareSessionDto.getShareUserId(), webUserDto.getUserId());
        return  ResponseVO.success(null);
    }
}
