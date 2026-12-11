package com.linfan.gaokao.recommend.dto;

import java.util.List;

/**
 * 志愿顺序调整请求：按数组顺序重排。
 */
public class SortRequest {

    private List<Long> itemIds;

    public List<Long> getItemIds() {
        return itemIds;
    }

    public void setItemIds(List<Long> itemIds) {
        this.itemIds = itemIds;
    }
}
