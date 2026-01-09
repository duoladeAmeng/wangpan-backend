package com.wangpan.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wangpan.annotation.GlobalInterceptor;
import com.wangpan.config.AppConfig;
import com.wangpan.constants.*;
import com.wangpan.entity.dto.DownloadFileDto;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.dto.UploadResultDto;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.vo.PageResultVO;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.exception.BusinessException;
import com.wangpan.service.FileService;
import com.wangpan.utils.*;
import org.apache.commons.compress.compressors.FileNameUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.hadoop.fs.FSDataInputStream;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/file")
public class FileController {

    private static final Logger logger = LoggerFactory.getLogger(FileController.class);
    @Resource
    RedisComponent redisComponent;
    @Resource
    HadoopTemplate hadoopTemplate;
    @Resource
    private AppConfig appConfig;
    @Resource
    private FileService fileService;

    @Autowired
    @Qualifier("fileSystem")
    private FileSystem fileSystem;

    //获取目录信息
    @GlobalInterceptor
    @PostMapping("/getFolderInfo")
    public ResponseVO getFolderInfo(HttpSession session, @RequestBody Map<String, String> params) {

        String userId= SessionUtil.getSessionUser(session).getUserId();
        String path = params.get("path");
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


    //加载文件列表
    @GlobalInterceptor
    @PostMapping("/loadFileList")
    public ResponseVO loadFileList(HttpSession session, @RequestBody Map<String, String> map) {
//                pageNo: tableData.value.pageNo,
//                pageSize: tableData.value.pageSize,
//                fileNameFuzzy: fileNameFuzzy.value,
//                category: category.value,
//                filePid: currentFolder.value.fileId,
        //category 1:视频 2:音频  3:图片 4:文档 5:其他
        String category = map.get("category");
        FileCategoryEnums categoryEnum = FileCategoryEnums.getByCode(category);
        // 文件父目录的id
        String filePid=map.get("filePid");
        // 文件名(模糊查询)
        String fileNameFuzzy=map.get("fileNameFuzzy");
        //分页的参数
        int pageSize =map.get("pageSize")  == null ? 15 : Integer.parseInt(map.get("pageSize"));
        int pageNo = map.get("pageNo")  == null ? 1 : Integer.parseInt(map.get("pageNo"));

        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();

        //模糊查询
        if(!StringUtil.isEmpty(fileNameFuzzy)){
            wp.like(File::getFileName, fileNameFuzzy);
        }

        if (null != categoryEnum) {
            wp.eq(File::getFileCategory, categoryEnum.getCategory());
        }
        if(Objects.equals(category, "all"))
            wp.eq(File::getFilePid, filePid);
        wp.eq(File::getUserId,SessionUtil.getSessionUser(session).getUserId());
        wp.orderByDesc(File::getLastUpdateTime);
        wp.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        Page<File> page = fileService.page(new Page<>(pageNo, pageSize), wp);
        PageResultVO<File> pageResultVO = new PageResultVO<>();
        pageResultVO.setList(page.getRecords());
        pageResultVO.setTotalCount(page.getTotal());
        pageResultVO.setPageNo(pageNo);
        pageResultVO.setPageSize(pageSize);
        pageResultVO.setPageTotal(page.getTotal());

        if (null != categoryEnum) {
            for (File file : page.getRecords()) {
                System.out.println(categoryEnum.getCode());
                System.out.println(file.getFileName());
            }
        }

        return ResponseVO.success(pageResultVO);
    }

    //新建目录
    @PostMapping("/newFolder")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO newFolder(HttpSession session, @RequestBody Map<String, String> map) {
        String filePid=map.get("filePid");
        String fileName=map.get("fileName");
        SessionWebUserDto webUserDto= (SessionWebUserDto) session.getAttribute(Constants.SESSION_KEY);
        File file = fileService.newFolder(filePid, webUserDto.getUserId(),fileName );
        return ResponseVO.success(file);
    }

    //重命名文件
    @PostMapping("/rename")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO rename(HttpSession session, @RequestBody Map<String, String> map) {
        SessionWebUserDto sessionUser = SessionUtil.getSessionUser(session);
        String userId = sessionUser.getUserId();
        String fileId = map.get("fileId");
        String fileName = map.get("fileName");
        LambdaQueryWrapper<File> wp1 = new LambdaQueryWrapper<>();
        wp1.eq(File::getUserId, userId);
        wp1.eq(File::getFileId, fileId);
        wp1.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        File targetFile = fileService.getOne(wp1);
        //文件需要单独处理后缀名
        if(targetFile.getFolderType().equals(FileFolderTypeEnums.FILE.getType())){
            String fileName_old = targetFile.getFileName();
            String[] split = fileName_old.split("\\.");
            String fileSuffix=split[split.length-1];
            fileName = fileName + "." + fileSuffix;
        }
        LambdaUpdateWrapper<File> wp = new LambdaUpdateWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFileId, fileId);
        wp.eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        wp.set(File::getFileName, fileName);
        fileService.update(wp);

        LambdaQueryWrapper<File> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(File::getUserId, userId)
                .eq(File::getFileId, fileId)
                .eq(File::getDelFlag, FileDelFlagEnums.USING.getFlag());
        File updatedFile = fileService.getOne(queryWrapper);

        return ResponseVO.success(updatedFile);
    }

    //删除文件【这里指的是把文件放进回收站】
    @PostMapping("/delFile")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO delFile(HttpSession session, @RequestBody Map<String, String> map) {
        //要删除的文件的id列表,用,分隔
        String  fileIds = map.get("fileIds");
        //要删除的文件的id列表放到fileIdArray
        String[] fileIdArray = fileIds.split(",");
        //得到当前用户的id
        String userId= SessionUtil.getSessionUser(session).getUserId();
        //传给Service层写好的方法，该方法实现了把文件放入回收站
        fileService.removeFile2RecycleBatch(userId, fileIdArray);

        return ResponseVO.success(null );

    }


    //上传文件
    @PostMapping("/uploadFile")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO uploadFile(HttpSession session, String fileId, MultipartFile file, String fileName, String filePid, String fileMd5, Integer chunkIndex, Integer chunks) {
        SessionWebUserDto sessionUser = SessionUtil.getSessionUser(session);
        UploadResultDto uploadResultDto = fileService.uploadFile(sessionUser, fileId, file, fileName, filePid, fileMd5, chunkIndex, chunks);
        return  ResponseVO.success(uploadResultDto);
    }


    @GetMapping("/getImage/{imageFolder}/{imageName}")
    public void  getImage(HttpServletResponse response,@PathVariable String imageFolder, @PathVariable String imageName) {
        if (StringUtil.isEmpty(imageFolder) || StringUtils.isBlank(imageName)) {
            return;
        }
        String imageSuffix = FileUtil.getFileSuffix(imageName);
//        String filePath = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE + imageFolder + "/" + imageName;
        String HdfsFilePath=appConfig.getHadoopNameSpace()+ imageFolder + "/" + imageName;
        System.out.println("*********************");
        imageSuffix = imageSuffix.replace(".", "");
        String contentType = "image/" + imageSuffix;
        response.setContentType(contentType);
        response.setHeader("Cache-Control", "max-age=2592000");
//        readFile(response, filePath);
        readFileFromHdfs(response,HdfsFilePath);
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

    //下载文件
    @RequestMapping("/createDownloadUrl")
    public ResponseVO createDownloadUrl(HttpSession session, @RequestBody Map<String, String> map) {
        String fileId=map.get("fileId");
        String userId=SessionUtil.getSessionUser(session).getUserId();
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

    //其实和上面的一样
    @RequestMapping("/createDownloadUrl/{fileId}")
    public ResponseVO createDownloadUrl(HttpSession session, @PathVariable("fileId") String fileId) {
        String userId=SessionUtil.getSessionUser(session).getUserId();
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



    @GetMapping("/download/{code}")
    public void download(HttpServletRequest request, HttpServletResponse response, @PathVariable String code) throws UnsupportedEncodingException {
        DownloadFileDto downloadFileDto = redisComponent.getDownloadCode(code);
        if (null == downloadFileDto) {
            return;
        }
//        String filePath = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE + downloadFileDto.getFilePath();
        String filePath=appConfig.getHadoopNameSpace()+downloadFileDto.getFilePath();
        String fileName = downloadFileDto.getFileName();
        response.setContentType("application/x-msdownload; charset=UTF-8");
        if (request.getHeader("User-Agent").toLowerCase().indexOf("msie") > 0) {//IE浏览器
            fileName = URLEncoder.encode(fileName, "UTF-8");
        } else {
            fileName = new String(fileName.getBytes("UTF-8"), "ISO8859-1");
        }
        response.setHeader("Content-Disposition", "attachment;filename=\"" + fileName + "\"");
        readFileFromHdfs(response, filePath);
    }


    //移动文件时的对话框，要把目录传给它，以选择移动到哪里
    @PostMapping("/loadAllFolder")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO loadAllFolder(HttpSession session,@RequestBody Map<String, String> params) {
        String filePid=params.get("filePid");
        String currentFileIds=params.get("currentFileIds");
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, SessionUtil.getSessionUser(session).getUserId());
        wp.eq(File::getFilePid, filePid);
        wp.eq(File::getFolderType, FileFolderTypeEnums.FOLDER.getType());
        wp.eq(File::getDelFlag,FileDelFlagEnums.USING.getFlag());
        String[] split = null;
        if (!StringUtil.isEmpty(currentFileIds)) {
            split= currentFileIds.split(",");
            wp.notIn(File::getFileId, split);
        }
        List<File> fileList = fileService.list(wp);
        return ResponseVO.success(fileList);
    }

    //移动文件
    @RequestMapping("/changeFileFolder")
    @GlobalInterceptor(checkLogin = true)
    public ResponseVO changeFileFolder(HttpSession session, @RequestBody Map<String, String> params) {
        //fileIds 是要移动的文件的id列表，用逗号分隔
        String fileIds=params.get("fileIds");
        //filePid 是要移动到的目录
        String filePid=params.get("filePid");
        //得到当前用户
        SessionWebUserDto webUserDto = SessionUtil.getSessionUser(session);
        //传到service层的对应方法
        fileService.changeFileFolder(fileIds, filePid, webUserDto.getUserId());
        return ResponseVO.success(null);
    }



   //预览视频文件
    @RequestMapping("/ts/getVideoInfo/{fileId}")
    public void getVideoInfo(HttpServletResponse response, HttpSession session, @PathVariable("fileId")  String fileId) {
        SessionWebUserDto webUserDto = SessionUtil.getSessionUser(session);

        getFile(response, fileId, webUserDto.getUserId());
    }

    @RequestMapping("/getFile/{fileId}")
    public void getFile(HttpServletResponse response, HttpSession session, @PathVariable("fileId")  String fileId) {
        SessionWebUserDto webUserDto = SessionUtil.getSessionUser(session);
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, webUserDto.getUserId());
        wp.eq(File::getFileId, fileId);
        File fileInfo = fileService.getOne(wp);
        String fileName = fileInfo.getFileName();
        if (fileName.endsWith("pdf")) {
            response.setContentType("application/pdf");
        }
        getFile(response, fileId, webUserDto.getUserId());
    }
    private void getFile(HttpServletResponse response, String fileId, String userId) {
        String filePath = null;
        if (fileId.endsWith(".ts")) {
            String[] tsAarray = fileId.split("_");
            String realFileId = tsAarray[0];
            //根据原文件的id查询出一个文件集合
            LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
            wp.eq(File::getFileId, realFileId);
            wp.eq(File::getUserId, userId);
            File fileInfo = fileService.getOne(wp);
            if (fileInfo == null) {
                //分享的视频，ts路径记录的是原视频的id,这里通过id直接取出原视频
                wp.clear();
                wp.eq(File::getFileId, realFileId);
                List<File> fileInfoList=fileService.list(wp);
                fileInfo = fileInfoList.get(0);
                if (fileInfo == null) {
                    return;
                }
                //更具当前用户id和路径去查询当前用户是否有该文件，如果没有直接返回
                wp.clear();
                wp.eq(File::getFilePath, fileInfo.getFilePath());
                wp.eq(File::getUserId, userId);
                Long count=fileService.count(wp);
                if (count == 0L) {
                    return;
                }
            }
            String fileName = fileInfo.getFilePath();
            fileName = FileUtil.getFileNameNoSuffix(fileName) + "/" + fileId;
//            filePath = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE + fileName;
            filePath=appConfig.getHadoopNameSpace()+fileName;
        }
        else {
            LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
            wp.eq(File::getFileId, fileId);
            wp.eq(File::getUserId, userId);
            File fileInfo = fileService.getOne(wp);
            if (fileInfo == null) {
                return;
            }

            //视频文件读取.m3u8文件
            if (FileCategoryEnums.VIDEO.getCategory().equals(fileInfo.getFileCategory())) {
                //重新设置文件路径
                String fileNameNoSuffix = FileUtil.getFileNameNoSuffix(fileInfo.getFilePath());
//                filePath = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE + fileNameNoSuffix + "/" + Constants.M3U8_NAME;
                filePath = appConfig.getHadoopNameSpace() + fileNameNoSuffix+"/"+Constants.M3U8_NAME;
                System.out.println(filePath);
                System.out.println("~~~~~~~~~~~~~~~~~~~~~");
            }
            else {
//                filePath = appConfig.getProjectFolder() + Constants.FILE_FOLDER_FILE + fileInfo.getFilePath();
                  filePath = appConfig.getHadoopNameSpace() + fileInfo.getFilePath();
            }
        }


        readFileFromHdfs(response, filePath);

    }




}
