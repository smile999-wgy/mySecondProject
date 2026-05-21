package com.siddhu.controller;

import com.siddhu.util.HCNetDeviceConUtil;
import com.siddhu.util.HikVisionRtspStreamService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * RTSP视频流控制器
 * 用于管理视频流的启动和停止
 */
@RestController
@RequestMapping("/api/rtsp")
public class RtspStreamController {
    private static final Logger logger = LoggerFactory.getLogger(RtspStreamController.class);
    
    @Autowired
    private HikVisionRtspStreamService rtspStreamService;
    
    /**
     * 启动视频流
     * @param channel 通道号
     * @param streamType 码流类型，0-主码流，1-子码流
     * @param isIPChannel 是否是IP通道
     * @return 响应数据
     */
    @PostMapping("/start")
    public ResponseEntity<Map<String, Object>> startStream(
            @RequestParam(defaultValue = "1") int channel,
            @RequestParam(defaultValue = "0") int streamType,
            @RequestParam(defaultValue = "true") boolean isIPChannel) {
        
        logger.info("收到启动RTSP流请求，通道: {}，码流类型: {}，是否IP通道: {}", channel, streamType, isIPChannel);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 通道号处理
            int actualChannel = channel;
            if (isIPChannel && channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，调整通道号: {} -> {}", channel, actualChannel);
            }
            
            // 启动RTSP流
            String rtspUrl = rtspStreamService.startRtspStream(HCNetDeviceConUtil.m_sDeviceIP, actualChannel, streamType);
            
            if (rtspUrl != null) {
                // 获取通道状态
                Map<String, Object> status = rtspStreamService.getChannelStatus(actualChannel);
                
                response.put("success", true);
                response.put("message", "RTSP流启动成功");
                response.put("rtspUrl", rtspUrl);
                response.put("hlsUrl", status.get("hlsUrl"));
                response.put("channel", channel);
                response.put("actualChannel", actualChannel);
                response.put("status", status);
                
                logger.info("RTSP流启动成功，URL: {}", rtspUrl);
                return ResponseEntity.ok(response);
            } else {
                response.put("success", false);
                response.put("message", "RTSP流启动失败");
                response.put("channel", channel);
                
                logger.error("RTSP流启动失败，通道: {}", channel);
                return ResponseEntity.status(500).body(response);
            }
        } catch (Exception e) {
            logger.error("启动RTSP流异常", e);
            
            response.put("success", false);
            response.put("message", "启动RTSP流时发生错误: " + e.getMessage());
            response.put("channel", channel);
            
            return ResponseEntity.status(500).body(response);
        }
    }
    
    /**
     * 停止视频流
     * @param channel 通道号
     * @param isIPChannel 是否是IP通道
     * @return 响应数据
     */
    @PostMapping("/stop")
    public ResponseEntity<Map<String, Object>> stopStream(
            @RequestParam int channel,
            @RequestParam(defaultValue = "true") boolean isIPChannel) {
        
        logger.info("收到停止RTSP流请求，通道: {}，是否IP通道: {}", channel, isIPChannel);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 通道号处理
            int actualChannel = channel;
            if (isIPChannel && channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
            }
            
            // 停止RTSP流
            boolean result = rtspStreamService.stopRtspStream(actualChannel);
            
            response.put("success", result);
            response.put("message", result ? "RTSP流停止成功" : "RTSP流停止失败");
            response.put("channel", channel);
            
            logger.info("RTSP流停止{}，通道: {}", result ? "成功" : "失败", channel);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("停止RTSP流异常", e);
            
            response.put("success", false);
            response.put("message", "停止RTSP流时发生错误: " + e.getMessage());
            response.put("channel", channel);
            
            return ResponseEntity.status(500).body(response);
        }
    }
    
    /**
     * 获取视频流状态
     * @param channel 通道号
     * @param isIPChannel 是否是IP通道
     * @return 响应数据
     */
    @GetMapping("/status")
    public ResponseEntity<Map<String, Object>> getStreamStatus(
            @RequestParam int channel,
            @RequestParam(defaultValue = "true") boolean isIPChannel) {
        
        logger.debug("收到获取RTSP流状态请求，通道: {}，是否IP通道: {}", channel, isIPChannel);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 通道号处理
            int actualChannel = channel;
            if (isIPChannel && channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
            }
            
            // 获取通道状态
            Map<String, Object> status = rtspStreamService.getChannelStatus(actualChannel);
            
            response.put("success", true);
            response.put("channel", channel);
            response.put("actualChannel", actualChannel);
            response.put("status", status);
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("获取RTSP流状态异常", e);
            
            response.put("success", false);
            response.put("message", "获取RTSP流状态时发生错误: " + e.getMessage());
            response.put("channel", channel);
            
            return ResponseEntity.status(500).body(response);
        }
    }
} 