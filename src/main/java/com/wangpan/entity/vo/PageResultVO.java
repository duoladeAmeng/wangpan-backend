package com.wangpan.entity.vo;

import lombok.Data;

import java.util.List;

@Data
public class PageResultVO<T> {
    private List<T> list;         // 当前页数据
    private long totalCount;      // 总记录数
    private long pageSize;        // 每页大小
    private long pageNo;          // 当前页码
    private long pageTotal;       // 总页数

}
