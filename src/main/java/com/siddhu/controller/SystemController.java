package com.siddhu.controller;

import com.siddhu.util.HCNetDeviceConUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * 系统控制器
 * 提供系统相关的接口
 */
@RestController
@RequestMapping("/system")
@CrossOrigin(origins = "*", allowedHeaders = "*")
public class SystemController {
    private static final Logger logger = LoggerFactory.getLogger(SystemController.class);
    
    /**
     * 检查SDK库状态
     */
    @GetMapping("/check-sdk")
    public Map<String, Object> checkSdkStatus() {
        Map<String, Object> result = new HashMap<>();
        
        try {
            // 检查HCNetDeviceConUtil中的SDK路径
            String sdkPath = HCNetDeviceConUtil.loadLibrary;
            result.put("sdkPath", sdkPath);
            
            // 检查文件是否存在
            File sdkFile = new File(sdkPath);
            boolean exists = sdkFile.exists();
            result.put("exists", exists);
            
            if (exists) {
                result.put("fileSize", sdkFile.length());
                result.put("lastModified", sdkFile.lastModified());
                result.put("canRead", sdkFile.canRead());
                result.put("absolutePath", sdkFile.getAbsolutePath());
            }
            
            // 检查备用路径
            String backupPath = "D:\\software\\sdk\\HCNetSDK.dll";
            File backupFile = new File(backupPath);
            result.put("backupPath", backupPath);
            result.put("backupExists", backupFile.exists());
            
            // 检查类路径
            String classPath = System.getProperty("java.class.path");
            result.put("classPath", classPath);
            
            // 检查工作目录
            String workingDir = System.getProperty("user.dir");
            result.put("workingDir", workingDir);
            
            // 检查系统属性
            result.put("osName", System.getProperty("os.name"));
            result.put("osArch", System.getProperty("os.arch"));
            result.put("javaHome", System.getProperty("java.home"));
            
            result.put("success", true);
            result.put("message", "SDK检查完成");
        } catch (Exception e) {
            logger.error("检查SDK状态异常", e);
            result.put("success", false);
            result.put("message", "检查SDK状态异常：" + e.getMessage());
            result.put("exception", e.toString());
        }
        
        return result;
    }
    
    /**
     * 获取系统信息
     */
    @GetMapping("/info")
    public Map<String, Object> getSystemInfo() {
        Map<String, Object> result = new HashMap<>();
        
        try {
            // 系统属性
            result.put("osName", System.getProperty("os.name"));
            result.put("osVersion", System.getProperty("os.version"));
            result.put("osArch", System.getProperty("os.arch"));
            result.put("javaVersion", System.getProperty("java.version"));
            result.put("javaHome", System.getProperty("java.home"));
            result.put("userDir", System.getProperty("user.dir"));
            result.put("userHome", System.getProperty("user.home"));
            
            // 运行时信息
            Runtime runtime = Runtime.getRuntime();
            result.put("availableProcessors", runtime.availableProcessors());
            result.put("freeMemory", runtime.freeMemory());
            result.put("totalMemory", runtime.totalMemory());
            result.put("maxMemory", runtime.maxMemory());
            
            result.put("success", true);
            result.put("message", "获取系统信息成功");
        } catch (Exception e) {
            logger.error("获取系统信息异常", e);
            result.put("success", false);
            result.put("message", "获取系统信息异常：" + e.getMessage());
        }
        
        return result;
    }
} 