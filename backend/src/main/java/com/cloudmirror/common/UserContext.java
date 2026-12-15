package com.cloudmirror.common;

/**
 * 请求级用户上下文（ThreadLocal）。
 *
 * <p>由 {@code AuthInterceptor} 在进入 Controller 前写入、请求结束时清理，
 * 业务层只通过 {@link CurrentUser#id()} 读取，不需要知道身份是怎么解析出来的。
 *
 * <p>当前阶段：不校验密码，只识别调用方声明的用户（演示 / 单机场景），
 * 拿不到身份时回落到本地默认用户 0。将来接 JWT 只需替换 AuthInterceptor 的解析逻辑。
 */
public final class UserContext {

    private static final ThreadLocal<Long> CURRENT = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(long userId) {
        CURRENT.set(userId);
    }

    /** 当前请求的用户 ID；未设置时回落到本地默认用户 */
    public static long id() {
        Long id = CURRENT.get();
        return id == null ? CurrentUser.LOCAL_USER : id;
    }

    public static void clear() {
        CURRENT.remove();
    }
}