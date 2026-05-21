package com.siddhu.controller;

import com.siddhu.util.HCNetDeviceConUtil;
import com.siddhu.util.WebRTCStreamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * WebSocket流控制器
 * 提供视频流的WebSocket控制接口
 */
@RestController
@RequestMapping("/ws-stream")
@CrossOrigin(origins = "*", allowedHeaders = "*")
public class WebSocketStreamController {
    private static final Logger logger = LoggerFactory.getLogger(WebSocketStreamController.class);
    
    @Autowired
    private WebRTCStreamService webRTCStreamService;
    
    /**
     * 开始预览
     */
    @GetMapping("/start")
    public Map<String, Object> startPreview(
            @RequestParam(required = false) String ip,
            @RequestParam(required = false) Integer channel,
            @RequestParam(required = false) Integer streamType,
            @RequestParam(required = false) Boolean isIPChannel) {
        
        // 使用默认参数
        if (ip == null) ip = HCNetDeviceConUtil.m_sDeviceIP;
        if (channel == null) channel = 1; // 默认通道1
        if (streamType == null) streamType = 0; // 默认主码流
        if (isIPChannel == null) isIPChannel = true; // 默认使用IP通道
        
        // 通道号处理逻辑
        int actualChannel = channel;
        if (isIPChannel && channel > 0 && channel <= 32) {
            actualChannel = channel + 32;
            logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel, actualChannel);
        }
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 开始预览
            int previewHandle = webRTCStreamService.startChannelPreview(ip, actualChannel, streamType);
            if (previewHandle != -1) {
                result.put("success", true);
                result.put("message", "开始实时预览成功");
                result.put("previewHandle", previewHandle);
            } else {
                result.put("success", false);
                result.put("message", "开始实时预览失败");
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "开始实时预览异常：" + e.getMessage());
            logger.error("开始实时预览异常", e);
        }
        return result;
    }
    
    /**
     * 停止预览
     */
    @GetMapping("/stop")
    public Map<String, Object> stopPreview(@RequestParam(required = false) Integer channel) {
        // 使用默认参数
        if (channel == null) channel = 1; // 默认通道1
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 停止预览
            boolean success = webRTCStreamService.stopChannelPreview(channel);
            if (success) {
                result.put("success", true);
                result.put("message", "停止实时预览成功");
            } else {
                result.put("success", false);
                result.put("message", "停止实时预览失败");
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "停止实时预览异常：" + e.getMessage());
            logger.error("停止实时预览异常", e);
        }
        return result;
    }
    
    /**
     * 获取通道状态
     */
    @GetMapping("/status")
    public Map<String, Object> getChannelStatus(@RequestParam(required = false) Integer channel) {
        // 使用默认参数
        if (channel == null) channel = 1; // 默认通道1
        
        Map<String, Object> result = new HashMap<>();
        try {
            Map<String, Object> status = webRTCStreamService.getChannelStatus(channel);
            result.put("success", true);
            result.put("message", "获取通道状态成功");
            result.put("status", status);
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "获取通道状态异常：" + e.getMessage());
            logger.error("获取通道状态异常", e);
        }
        return result;
    }
} 