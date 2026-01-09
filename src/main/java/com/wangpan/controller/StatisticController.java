package com.wangpan.controller;


import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.wangpan.annotation.GlobalInterceptor;
import com.wangpan.constants.FileCategoryEnums;
import com.wangpan.constants.FileDelFlagEnums;
import com.wangpan.constants.FileFolderTypeEnums;
import com.wangpan.constants.FileTypeEnums;
import com.wangpan.entity.dto.UserSpaceDto;
import com.wangpan.entity.pojo.File;
import com.wangpan.entity.pojo.FileShare;
import com.wangpan.entity.vo.ResponseVO;
import com.wangpan.service.FileService;
import com.wangpan.service.FileShareService;
import com.wangpan.service.UserService;
import com.wangpan.utils.RedisComponent;
import com.wangpan.utils.SessionUtil;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;
import javax.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController()
@RequestMapping("/statistic")
public class StatisticController {

    @Resource
    private FileService fileService;
    @Resource
    private UserService userService;
    @Resource
    private FileShareService fileShareService;
    @Resource
    private RedisComponent redisComponent;



    @GlobalInterceptor
    @RequestMapping("/all")
    public ResponseVO loadAll(HttpSession session) {
        String userId = SessionUtil.getSessionUser(session).getUserId();
        JSONObject jsonObject = new JSONObject();
        //上传文件总数
        long totalUploadCount=getTotalUploadCount(userId);
        //分享次数
        long totalShareCount=getTotalShareCount(userId);
        UserSpaceDto userSpaceDto = getUserSpaceDto(userId);
        //总空间
        long totalSpace=userSpaceDto.getTotalSpace();
        //已经使用的空间
        long useSpace=userSpaceDto.getUseSpace();
        //文件类型分布
        ArrayList<JSONObject> fileCategoryDistribution=getFileCategoryDistribution(userId);

        List<Integer> fileCountForLast30Days = fileService.getFileCountForLast30Days();

        ArrayList<JSONObject> shareUsage = getShareUsage(userId);


        jsonObject.put("totalUploadCount", totalUploadCount);
        jsonObject.put("totalShareCount", totalShareCount);
        jsonObject.put("useSpace", useSpace);
        jsonObject.put("totalSpace", totalSpace);
        jsonObject.put("fileCategoryDistribution", fileCategoryDistribution);
        jsonObject.put("fileCountForLast30Days", fileCountForLast30Days);
        jsonObject.put("shareUsage", shareUsage);
        return ResponseVO.success(jsonObject);
    }

    //用户上传的文件总数
    private Long getTotalUploadCount(String userId) {
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFolderType, FileFolderTypeEnums.FILE);
        wp.ne(File::getDelFlag, FileDelFlagEnums.DEL.getFlag());
        long cnt=fileService.count(wp);
        return cnt;
    }

    //用户分享的文件总数
    private Long getTotalShareCount(String userId) {
        LambdaQueryWrapper<FileShare> wp = new LambdaQueryWrapper<>();
        wp.eq(FileShare::getUserId, userId);
        long cnt=fileShareService.count(wp);
        return cnt;
    }

    //用户空间使用情况
    private UserSpaceDto getUserSpaceDto(String userId) {
        return redisComponent.getUserSpaceUse(userId);
    }

    private ArrayList<JSONObject> getFileCategoryDistribution(String userId){
//        [
//        { value: 40, name: '图片' },
//        { value: 20, name: '视频' },
//        { value: 15, name: '文档' },
//        { value: 10, name: '音频' },
//        { value: 15, name: '其他' }

//  ];
        ArrayList<JSONObject> re=new ArrayList<>();
        LambdaQueryWrapper<File> wp = new LambdaQueryWrapper<>();
        wp.eq(File::getUserId, userId);
        wp.eq(File::getFolderType, FileFolderTypeEnums.FILE);
        wp.ne(File::getDelFlag, FileDelFlagEnums.DEL.getFlag());

        List<File> list = fileService.list(wp);
        HashMap<Integer, Integer> map = new HashMap<>();

        for(File file:list){
            int categoryCode=file.getFileCategory();
            if(map.containsKey(categoryCode)){
                map.put(categoryCode, map.get(categoryCode)+1);
            }else
                map.put(categoryCode, 1);
        }
        for (Integer i : map.keySet()) {
            JSONObject jsonObject = new JSONObject();
            jsonObject.put("name", FileCategoryEnums.getByCategory(i).getCode());
            jsonObject.put("value", map.get(i));
            re.add(jsonObject);
        }
        return re;
    }


//    private ArrayList<JSONObject> getShareUsage(String userId){
////        返回这样的数据
////        [
////        { validType: '1天', count: 80 },
////        { validType: '7天', count: 100 },
////        { validType: '30天', count: 80 },
////        { validType: '永久有效', count: 91 }
////    ]
//    }


public ArrayList<JSONObject> getShareUsage(String userId) {
    // 1. 查询该用户的所有分享记录
    LambdaQueryWrapper<FileShare> queryWrapper = new LambdaQueryWrapper<>();
    queryWrapper.eq(FileShare::getUserId, userId);
    List<FileShare> shares = fileShareService.list(queryWrapper);

    // 2. 按validType分组统计数量
    Map<Integer, Long> typeCountMap = shares.stream()
            .collect(Collectors.groupingBy(FileShare::getValidType, Collectors.counting()));

    // 3. 准备结果列表
    ArrayList<JSONObject> result = new ArrayList<>();

    // 4. 定义有效期类型和对应的显示文本
    String[] validTypeTexts = {"1天", "7天", "30天", "永久有效"};

    // 5. 遍历所有可能的有效期类型，确保结果包含所有类型
    for (int i = 0; i < validTypeTexts.length; i++) {
        JSONObject item = new JSONObject();
        item.put("validType", validTypeTexts[i]);

        // 从map中获取对应类型的数量，如果没有则为0
        long count = typeCountMap.getOrDefault(i, 0L);
        item.put("count", count);

        result.add(item);
    }

    return result;
}

}
