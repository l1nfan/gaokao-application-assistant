package com.linfan.gaokao.user.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * 家长绑定考生请求。
 */
public class BindRequest {

    @NotBlank(message = "邀请码不能为空")
    private String inviteCode;

    /** 关系：父亲/母亲/其他，可为空 */
    private String relation;

    public String getInviteCode() {
        return inviteCode;
    }

    public void setInviteCode(String inviteCode) {
        this.inviteCode = inviteCode;
    }

    public String getRelation() {
        return relation;
    }

    public void setRelation(String relation) {
        this.relation = relation;
    }
}
