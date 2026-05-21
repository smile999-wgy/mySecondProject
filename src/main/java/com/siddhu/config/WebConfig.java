package com.siddhu.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web配置类
 * 用于配置静态资源映射和CORS跨域
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {
    
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 配置HLS文件访问路径
        registry.addResourceHandler("/hls/**")
                .addResourceLocations("file:D:/temp/hls/");
        
        // 配置SDK文件访问路径
        registry.addResourceHandler("/sdk/**")
                .addResourceLocations("file:D:/temp/sdk/");
    }
    
    /**
     * 配置CORS跨域
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        // 为RESTful API配置CORS
        registry.addMapping("/api/**")
                .allowedOriginPatterns("*") // 使用模式匹配代替单一来源
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(false) // 改回false，因为我们使用的是通配符
                .maxAge(3600);
                
        registry.addMapping("/sdk/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(false) // 改回false，因为我们使用的是通配符
                .maxAge(3600);
                
        registry.addMapping("/ws-stream/**")
                .allowedOriginPatterns("*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(false) // 设置为false
                .maxAge(3600);
        
        // 不要为WebSocket路径配置CORS，避免冲突
        // registry.addMapping("/ws/**")...
    }
} 