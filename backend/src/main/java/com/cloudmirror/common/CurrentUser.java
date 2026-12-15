package com.cloudmirror.common;

/**
 * 当前用户钩子。
 *
 * <p>身份来源统一收敛到 {@link UserContext}：单机/演示场景下没有请求上下文时
 * 恒返回 {@link #LOCAL_USER}（0 = 本地默认用户），所有 Service 的 ownerId 过滤都走这里。
 */
public final class CurrentUser {

    /** 本地默认用户 ID */
    public static final long LOCAL_USER = 0L;

    private CurrentUser() {
    }

    public static long id() {
        return UserContext.id();
    }
}