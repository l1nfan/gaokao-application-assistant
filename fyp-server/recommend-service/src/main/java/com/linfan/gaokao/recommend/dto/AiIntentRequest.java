package com.linfan.gaokao.recommend.dto;

/**
 * AI 自然语言条件解析请求：只传用户输入和当前表单，不包含姓名/手机号等隐私字段。
 */
public class AiIntentRequest {

    private String text;
    private RecommendRequest current;

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public RecommendRequest getCurrent() {
        return current;
    }

    public void setCurrent(RecommendRequest current) {
        this.current = current;
    }
}
