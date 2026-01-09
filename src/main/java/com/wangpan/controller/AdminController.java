package com.wangpan.controller;


import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.wangpan.config.AppConfig;
import com.wangpan.constants.*;
import com.wangpan.entity.dto.AdminViewFileDto;
import com.wangpan.entity.dto.DownloadFileDto;
import com.wangpan.entity.dto.SessionWebUserDto;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.pojo.User;
import com.wangpan.entity.vo.PageResultVO;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.exception.BusinessException;
import com.wangpan.service.FileService;
import com.wangpan.service.UserService;
import com.wangpan.utils.FileUtil;
import com.wangpan.utils.HadoopTemplate;
import com.wangpan.utils.RedisComponent;
import com.wangpan.utils.SessionUtil;
import com.wangpan.entity.dto.SysSettingsDto;
import com.wangpan.utils.StringUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.hadoop.fs.*;
import org.apache.hadoop.hdfs.DistributedFileSystem;
import org.apache.hadoop.hdfs.protocol.DatanodeInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.*;

@RestController
@RequestMapping("/admin")
public class AdminController {

    private static final Logger logger = LoggerFactory.getLogger(AccountController.class);

    @Resource
    private UserService userService;

    @Resource
    private FileService fileService;

    @Resource
    private RedisComponent redisComponent;
    @Resource
    private HadoopTemplate hadoopTemplate;
    @Resource
    private AppConfig appConfig;

    @Autowired
    @Qualifier("fileSystem")
    private FileSystem fileSystem;



    //管理员界面加载用户列表
    @PostMapping("/loadUserList")
    public ResponseVO loadUserList(@RequestBody Map<String, String> map) {
        LambdaQueryWrapper<User> wp = new LambdaQueryWrapper<>();
        //是否有查询参数
        String nickNameFuzzy = map.get("nickNameFuzzy");
        String status = map.get("status");
        if (!StringUtil.isEmpty(nickNameFuzzy)){
            wp.like(User::getNickName, nickNameFuzzy);
        }
        if (!StringUtil.isEmpty(status)){
            wp.eq(User::getStatus, status);
        }
        int pageSize =map.get("pageSize")  == null ? 15 : Integer.parseInt(map.get("pageSize"));
        int pageNo = map.get("pageNo")  == null ? 1 : Integer.parseInt(map.get("pageNo"));
        Page<User> page = userService.page(new Page<>(pageNo, pageSize), wp);
        PageResultVO<User> pageResultVO = new PageResultVO<>();
        pageResultVO.setList(page.getRecords());
        pageResultVO.setTotalCount(page.getTotal());
        pageResultVO.setPageNo(pageNo);
        pageResultVO.setPageSize(pageSize);
        pageResultVO.setPageTotal(page.getTotal());
        return ResponseVO.success(pageResultVO);
    }


    //更新用户状态
    @RequestMapping("/updateUserStatus")
    public ResponseVO updateUserStatus(@RequestBody Map<String, String> map) {
        //参数有用户id和要更新的状态
        String userId=map.get("userId");
        Integer status=Integer.parseInt(map.get("status"));
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(User::getUserId, userId);
        updateWrapper.set(User::getStatus, status);
        userService.update(updateWrapper);
        return ResponseVO.success(null);
    }

    //更新用户空间
    @RequestMapping("/updateUserSpace")
    public ResponseVO updateUserSpace(@RequestBody Map<String, String> map) {
        String userId=map.get("userId");
        Integer changeSpace=Integer.parseInt(map.get("changeSpace"));
        Long space = changeSpace * Constants.MB;//转为字节
        LambdaUpdateWrapper<User> updateWrapper = new LambdaUpdateWrapper<>();
        updateWrapper.eq(User::getUserId, userId);
        updateWrapper.set(User::getTotalSpace, space);
        userService.update(updateWrapper);
        redisComponent.resetUserSpaceUse(userId);
        return  ResponseVO.success(null);
    }


    @PostMapping("/loadFileList")
    public ResponseVO loadFileList(@RequestBody Map<String, String> map) {

        String fileNameFuzzy=map.get("fileNameFuzzy");
        String filePid=map.get("filePid");
        //分页的参数
        int pageSize =map.get("pageSize")  == null ? 15 : Integer.parseInt(map.get("pageSize"));
        int pageNo = map.get("pageNo")  == null ? 1 : Integer.parseInt(map.get("pageNo"));

        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        //模糊查询
        if(!StringUtil.isEmpty(fileNameFuzzy)){
            wp.like(File::getFileName, fileNameFuzzy);
        }
        if (!StringUtil.isEmpty(filePid)){
            wp.eq(File::getFilePid, filePid);
        }
        wp.orderByDesc(File::getLastUpdateTime);
        Page<File> page = fileService.page(new Page<>(pageNo, pageSize), wp);
        List<File> records = page.getRecords();
        ArrayList<AdminViewFileDto> records_=new ArrayList<>();
        LambdaQueryWrapper<User> wp1 = new LambdaQueryWrapper<>();

        for (File file : records) {
             wp1.eq(User::getUserId,file.getUserId());
             String nickName=userService.getOne(wp1).getNickName();
             wp1.clear();
             records_.add(new AdminViewFileDto(file,nickName));
        }

        PageResultVO<AdminViewFileDto> pageResultVO = new PageResultVO<>();
        pageResultVO.setList(records_);
        pageResultVO.setTotalCount(page.getTotal());
        pageResultVO.setPageNo(pageNo);
        pageResultVO.setPageSize(pageSize);
        pageResultVO.setPageTotal(page.getTotal());
        return ResponseVO.success(pageResultVO);

    }


    @PostMapping("/getFolderInfo")
    public ResponseVO getFolderInfo(HttpSession session, @RequestBody Map<String, String> params) {

        String path = params.get("path");
        String[] pathArray = path.split("/");
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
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



    @PostMapping("/delFile")
    public ResponseVO delFile(@RequestBody Map<String, String> map) {
        System.out.println("ssssssssss111");
        String fileIdAndUserIds=map.get("fileIdAndUserIds");
        String[] fileIdAndUserIdArray = fileIdAndUserIds.split(",");
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        for (String fileIdAndUserId : fileIdAndUserIdArray) {
            String[] itemArray = fileIdAndUserId.split("_");
            wp.eq(File::getUserId, itemArray[0]);
            wp.eq(File::getFileId, itemArray[1]);
            File rootFile = fileService.getOne(wp);
            if(rootFile!=null&&rootFile.getFolderType().equals(FileFolderTypeEnums.FILE.getType())){
                //是文件
                hadoopTemplate.delFile(rootFile.getFilePath());
            }
            //是目录
            fileService.remove(wp);
            wp.clear();
        }
        return ResponseVO.success(null);
    }


    @RequestMapping("/createDownloadUrl/{userId}/{fileId}")
    public ResponseVO createDownloadUrl(HttpSession session, @PathVariable("userId") String userId, @PathVariable("fileId") String fileId) {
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
    @RequestMapping("/ts/getVideoInfo/{userId}/{fileId}")
    public void getVideoInfo(HttpServletResponse response,@PathVariable("userId") String userId, @PathVariable("fileId")  String fileId) {
        getFile_(response, fileId, userId);
    }

    @RequestMapping("/getFile/{userId}/{fileId}")
    public void getFile(HttpServletResponse response,@PathVariable("userId") String userId, @PathVariable("fileId")  String fileId) {
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFileId, fileId);
        File fileInfo = fileService.getOne(wp);
        String fileName = fileInfo.getFileName();
        if (fileName.endsWith("pdf")) {
            response.setContentType("application/pdf");
        }

        getFile_(response, fileId, userId);
    }

    private void getFile_(HttpServletResponse response, String fileId, String userId) {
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
            fileName = com.wangpan.utils.FileUtil.getFileNameNoSuffix(fileName) + "/" + fileId;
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
//        java.io.File file = new java.io.File(filePath);
//        if (!file.exists()) {
//            System.out.println(filePath);
//            return;
//        }
        readFileFromHdfs(response, filePath);

    }


    @GetMapping("/cluster-info")
    public Map<String, Object> getClusterInfo() {
        Map<String, Object> result = new HashMap<>();

        try {
            // 获取文件系统状态
            FileSystem fs = hadoopTemplate.getFileSystem();
            FsStatus status = fs.getStatus();

            // 集群容量信息
            result.put("total", status.getCapacity());
            result.put("used", status.getUsed());
            result.put("remaining", status.getRemaining());
            result.put("usedPercent", (double) status.getUsed() / status.getCapacity() * 100);

            // 节点信息
            List<Map<String, String>> nodes = new ArrayList<>();

            // Node1信息
            Map<String, String> node1 = new HashMap<>();
            node1.put("name", "node1");
            node1.put("role", "NameNode, ResourceManager, DataNode, NodeManager");
            nodes.add(node1);

            // Node2信息
            Map<String, String> node2 = new HashMap<>();
            node2.put("name", "node2");
            node2.put("role", "SecondaryNameNode, DataNode, NodeManager");
            nodes.add(node2);

            // Node3信息
            Map<String, String> node3 = new HashMap<>();
            node3.put("name", "node3");
            node3.put("role", "DataNode, NodeManager");
            nodes.add(node3);

            result.put("nodes", nodes);

            // 文件系统信息
            ContentSummary contentSummary = fs.getContentSummary(new Path("/"));
            result.put("directoryCount", contentSummary.getDirectoryCount());
            result.put("fileCount", contentSummary.getFileCount());

            return result;

        } catch (Exception e) {
            e.printStackTrace();
            result.put("error", "获取集群信息失败: " + e.getMessage());
            return result;
        }
    }

    @GetMapping("/data-nodes")
    public List<Map<String, Object>> getDataNodes() {
        List<Map<String, Object>> dataNodes = new ArrayList<>();

        try {
            FileSystem fs = hadoopTemplate.getFileSystem();
            DistributedFileSystem dfs = (DistributedFileSystem) fs;

            // 获取所有DataNode信息
            DatanodeInfo[] liveNodes = dfs.getDataNodeStats();

            for (DatanodeInfo node : liveNodes) {
                Map<String, Object> nodeInfo = new HashMap<>();

                // 节点名称
                String hostName = node.getHostName();
                nodeInfo.put("name", hostName);

                // 节点状态
                nodeInfo.put("status", node.isDecommissioned() ? "Decommissioned" : "Active");

                // 最后通信时间
                long lastContact = (System.currentTimeMillis() - node.getLastUpdate()) / 1000;
                nodeInfo.put("lastContact", lastContact + "秒前");

                // 存储信息
                long used = node.getDfsUsed();
                long remaining = node.getRemaining();
                long capacity = node.getCapacity();

                nodeInfo.put("blocks", node.getNumBlocks());
                nodeInfo.put("used", formatSize(used));
                nodeInfo.put("capacity", formatSize(capacity));
                nodeInfo.put("remaining", formatSize(remaining));

                dataNodes.add(nodeInfo);
            }

        } catch (Exception e) {
            e.printStackTrace();
            // 返回一个错误信息节点
            Map<String, Object> errorNode = new HashMap<>();
            errorNode.put("name", "Error");
            errorNode.put("status", "Error");
            errorNode.put("error", "获取DataNode信息失败: " + e.getMessage());
            dataNodes.add(errorNode);
        }

        return dataNodes;
    }

    // 辅助方法：格式化存储大小
    private String formatSize(long size) {
        if (size < 1024) {
            return size + " B";
        }
        int exp = (int) (Math.log(size) / Math.log(1024));
        char unit = "KMGTPE".charAt(exp-1);
        return String.format("%.1f %sB", size / Math.pow(1024, exp), unit);
    }




    @RequestMapping("/getSysSettings")
    public ResponseVO getSysSettings() {
        return ResponseVO.success(redisComponent.getSysSettingsDto());
    }

    @RequestMapping("/saveSysSettings")
    public ResponseVO saveSysSettings(String registerEmailTitle, String registerEmailContent, Integer userInitUseSpace) {
        SysSettingsDto sysSettingsDto = new SysSettingsDto();
        sysSettingsDto.setRegisterEmailTitle(registerEmailTitle);
        sysSettingsDto.setRegisterEmailContent(registerEmailContent);
        sysSettingsDto.setUserInitUseSpace(userInitUseSpace);//单位是MB
        redisComponent.saveSysSettingsDto(sysSettingsDto);
        return ResponseVO.success(null);
    }


}
