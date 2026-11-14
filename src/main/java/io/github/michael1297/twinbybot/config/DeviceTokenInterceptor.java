package io.github.michael1297.twinbybot.config;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import lombok.RequiredArgsConstructor;

/** Every /api call must carry the shared secret from {@code twinby.device-token} in {@code X-Device-Token}. */
@Component
@RequiredArgsConstructor
public class DeviceTokenInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    static final String HEADER = "X-Device-Token";

    private final DeviceToken token;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (token.matches(request.getHeader(HEADER))) {
            return true;
        }
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        return false;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/**");
    }
}
