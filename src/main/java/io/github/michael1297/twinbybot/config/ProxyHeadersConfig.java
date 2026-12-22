package io.github.michael1297.twinbybot.config;

import jakarta.servlet.Filter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.ForwardedHeaderFilter;

import java.net.InetAddress;

@Configuration(proxyBeanMethods = false)
class ProxyHeadersConfig {

    /** Only the local reverse proxy may supply the public origin used by Spring Security. */
    @Bean
    FilterRegistrationBean<Filter> proxyHeaders() {
        ForwardedHeaderFilter local = new ForwardedHeaderFilter();
        ForwardedHeaderFilter external = new ForwardedHeaderFilter();
        external.setRemoveOnly(true);
        FilterRegistrationBean<Filter> registration = new FilterRegistrationBean<>();
        registration.setFilter((request, response, chain) -> {
            boolean loopback = InetAddress.getByName(request.getRemoteAddr()).isLoopbackAddress();
            (loopback ? local : external).doFilter(request, response, chain);
        });
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }
}
