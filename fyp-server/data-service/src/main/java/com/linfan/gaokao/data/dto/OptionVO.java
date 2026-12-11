package com.linfan.gaokao.data.dto;

/**
 * 筛选器选项：值 + 该值下的数据条数。
 */
public class OptionVO {

    private String value;
    private Long count;

    public OptionVO() {
    }

    public OptionVO(String value, Long count) {
        this.value = value;
        this.count = count;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public Long getCount() {
        return count;
    }

    public void setCount(Long count) {
        this.count = count;
    }
}
