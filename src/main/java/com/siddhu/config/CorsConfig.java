package com.siddhu.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * CORS跨域配置类
 */
@Configuration
public class CorsConfig {

    /**
     * 创建CORS过滤器
     */
    @Bean
    public CorsFilter corsFilter() {
        // 创建CORS配置
        CorsConfiguration config = new CorsConfiguration();

        // 使用allowedOriginPatterns代替allowedOrigins
        config.addAllowedOriginPattern("*"); 

        // 允许所有头信息
        config.addAllowedHeader("*");

        // 允许所有方法
        config.addAllowedMethod("*");

        // 设置是否允许发送Cookie
        config.setAllowCredentials(false); // 改回false，因为我们使用的是通配符

        // 预检请求的有效期，单位为秒
        config.setMaxAge(3600L);

        // 创建基于URL的CORS配置源
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();

        // 只对REST API应用CORS配置，排除WebSocket路径
        source.registerCorsConfiguration("/api/**", config);
        source.registerCorsConfiguration("/sdk/**", config);
        source.registerCorsConfiguration("/rtsp/**", config);
        source.registerCorsConfiguration("/ws-stream/**", config);
        
        // 不要为WebSocket路径配置CORS
        // source.registerCorsConfiguration("/ws/**", config);

        // 创建并返回CORS过滤器
        return new CorsFilter(source);
    }
}