package com.linfan.gaokao.common;

/**
 * 业务异常，由全局异常处理器转换为 {@link Result}。
 */
public class BizException extends RuntimeException {

    private final int code;

    public BizException(String message) {
        this(1, message);
    }

    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int getCode() {
        return code;
    }
}
