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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    private static final Logger logger = LoggerFactory.getLogger(FileController.class);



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
            throw new BusinessException(ResponseCodeEnum.CODE_902.getMsg());
        }
        ShareInfoVO shareInfoVO = CopyUtil.copy(share, ShareInfoVO.class);

        LambdaQueryWrapper<File> wp1 = new LambdaQueryWrapper<>();
        wp1.eq(File::getFileId,share.getFileId());
        wp1.eq(File::getUserId,share.getUserId());
        File file = fileService.getOne(wp1);

        if (file == null || !FileDelFlagEnums.USING.getFlag().equals(file.getDelFlag())) {
            throw new BusinessException(ResponseCodeEnum.CODE_902.getMsg());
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
        String filePath = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE + downloadFileDto.getFilePath();
        String fileName = downloadFileDto.getFileName();
        response.setContentType("application/x-msdownload; charset=UTF-8");
        if (request.getHeader("User-Agent").toLowerCase().indexOf("msie") > 0) {//IE浏览器
            fileName = URLEncoder.encode(fileName, "UTF-8");
        } else {
            fileName = new String(fileName.getBytes("UTF-8"), "ISO8859-1");
        }
        response.setHeader("Content-Disposition", "attachment;filename=\"" + fileName + "\"");
        readFile(response, filePath);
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
    /**
     * 保存分享
     *
     * @param session
     * @param shareId
     * @param shareFileIds
     * @param myFolderId
     * @return
     */
//    @RequestMapping("/saveShare")
//    @GlobalInterceptor(checkParams = true)
//    public ResponseVO saveShare(HttpSession session,
//                                @VerifyParam(required = true) String shareId,
//                                @VerifyParam(required = true) String shareFileIds,
//                                @VerifyParam(required = true) String myFolderId) {
//        SessionShareDto shareSessionDto = checkShare(session, shareId);
//        SessionWebUserDto webUserDto = SessionUtil.getSessionUser(session);
//        if (shareSessionDto.getShareUserId().equals(webUserDto.getUserId())) {
//            throw new BusinessException("自己分享的文件无法保存到自己的网盘");
//        }
//        fileInfoService.saveShare(shareSessionDto.getFileId(), shareFileIds, myFolderId, shareSessionDto.getShareUserId(), webUserDto.getUserId());
//        return getSuccessResponseVO(null);
//    }
}
