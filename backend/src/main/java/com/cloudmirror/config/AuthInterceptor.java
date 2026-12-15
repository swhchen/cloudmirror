package com.cloudmirror.config;

import com.cloudmirror.common.CurrentUser;
import com.cloudmirror.common.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 轻量身份解析：把请求头里的用户标识写进 {@link UserContext}。
 *
 * <p>识别顺序：
 * <ol>
 *   <li>{@code Authorization: Bearer local-<id>}（预留 JWT 位，当前只认 local- 前缀）</li>
 *   <li>{@code X-User-Id: <id>}</li>
 *   <li>都没有 → 本地默认用户 0（单机 / 演示场景，前端无需登录）</li>
 * </ol>
 *
 * <p>注意：本阶段<b>不做密码校验</b>，只做工程归属隔离。接真实登录时替换本类的解析逻辑即可。
 */
@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(AuthInterceptor.class);
    private static final String BEARER_PREFIX = "Bearer local-";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        UserContext.set(resolve(request));
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserContext.clear();
    }

    private long resolve(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.startsWith(BEARER_PREFIX)) {
            Long id = parse(authorization.substring(BEARER_PREFIX.length()));
            if (id != null) {
                return id;
            }
        }
        Long header = parse(request.getHeader("X-User-Id"));
        if (header != null) {
            return header;
        }
        return CurrentUser.LOCAL_USER;
    }

    private Long parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            long id = Long.parseLong(raw.trim());
            return id >= 0 ? id : null;
        } catch (NumberFormatException e) {
            log.debug("忽略非法的用户标识：{}", raw);
            return null;
        }
    }
}