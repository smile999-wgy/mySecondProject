package com.siddhu.controller;

import com.siddhu.util.HCNetDeviceConUtil;
import com.siddhu.util.HikVisionFFmpegService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/**
 * HLS视频流控制器
 * 用于管理视频流的启动和停止
 */
@RestController
@RequestMapping("/api/hls")
public class HLSStreamController {
    private static final Logger logger = LoggerFactory.getLogger(HLSStreamController.class);
    
    @Autowired
    private HikVisionFFmpegService videoStreamService;
    
    @Value("${hls.output.dir:./hls}")
    private String hlsOutputDir;
    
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
        
        logger.info("收到启动HLS流请求，通道: {}，码流类型: {}，是否IP通道: {}", channel, streamType, isIPChannel);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 通道号处理
            int actualChannel = channel;
            if (isIPChannel && channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，调整通道号: {} -> {}", channel, actualChannel);
            }
            
            // 启动视频流
            Map<String, String> urls = videoStreamService.startVideoStream(HCNetDeviceConUtil.m_sDeviceIP, actualChannel, streamType);
            
            if (urls != null) {
                // 获取通道状态
                Map<String, Object> status = videoStreamService.getChannelStatus(actualChannel);
                
                response.put("success", true);
                response.put("message", "HLS流启动成功");
                response.put("rtspUrl", urls.get("rtspUrl"));
                response.put("hlsUrl", urls.get("hlsUrl"));
                response.put("channel", channel);
                response.put("actualChannel", actualChannel);
                response.put("status", status);
                
                logger.info("HLS流启动成功，RTSP URL: {}, HLS URL: {}", urls.get("rtspUrl"), urls.get("hlsUrl"));
                return ResponseEntity.ok(response);
            } else {
                response.put("success", false);
                response.put("message", "HLS流启动失败");
                response.put("channel", channel);
                
                logger.error("HLS流启动失败，通道: {}", channel);
                return ResponseEntity.status(500).body(response);
            }
        } catch (Exception e) {
            logger.error("启动HLS流异常", e);
            
            response.put("success", false);
            response.put("message", "启动HLS流时发生错误: " + e.getMessage());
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
        
        logger.info("收到停止HLS流请求，通道: {}，是否IP通道: {}", channel, isIPChannel);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 通道号处理
            int actualChannel = channel;
            if (isIPChannel && channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
            }
            
            // 停止视频流
            boolean result = videoStreamService.stopVideoStream(actualChannel);
            
            response.put("success", result);
            response.put("message", result ? "HLS流停止成功" : "HLS流停止失败");
            response.put("channel", channel);
            
            logger.info("HLS流停止{}，通道: {}", result ? "成功" : "失败", channel);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("停止HLS流异常", e);
            
            response.put("success", false);
            response.put("message", "停止HLS流时发生错误: " + e.getMessage());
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
        
        logger.debug("收到获取HLS流状态请求，通道: {}，是否IP通道: {}", channel, isIPChannel);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 通道号处理
            int actualChannel = channel;
            if (isIPChannel && channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
            }
            
            // 获取通道状态
            Map<String, Object> status = videoStreamService.getChannelStatus(actualChannel);
            
            response.put("success", true);
            response.put("channel", channel);
            response.put("actualChannel", actualChannel);
            response.put("status", status);
            
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("获取HLS流状态异常", e);
            
            response.put("success", false);
            response.put("message", "获取HLS流状态时发生错误: " + e.getMessage());
            response.put("channel", channel);
            
            return ResponseEntity.status(500).body(response);
        }
    }
    
    /**
     * 将RTSP流转换为HLS流
     * @param rtspUrl RTSP URL
     * @return 响应数据
     */
    @PostMapping("/convert")
    public ResponseEntity<Map<String, Object>> convertRtspToHls(
            @RequestParam String rtspUrl) {
        
        logger.info("收到RTSP转HLS请求，RTSP URL: {}", rtspUrl);
        
        Map<String, Object> response = new HashMap<>();
        
        try {
            // 启动HLS服务
            String hlsUrl = videoStreamService.startHlsService(rtspUrl, hlsOutputDir);
            
            if (hlsUrl != null) {
                response.put("success", true);
                response.put("message", "RTSP转HLS成功");
                response.put("rtspUrl", rtspUrl);
                response.put("hlsUrl", hlsUrl);
                
                logger.info("RTSP转HLS成功，HLS URL: {}", hlsUrl);
                return ResponseEntity.ok(response);
            } else {
                response.put("success", false);
                response.put("message", "RTSP转HLS失败");
                response.put("rtspUrl", rtspUrl);
                
                logger.error("RTSP转HLS失败，RTSP URL: {}", rtspUrl);
                return ResponseEntity.status(500).body(response);
            }
        } catch (Exception e) {
            logger.error("RTSP转HLS异常", e);
            
            response.put("success", false);
            response.put("message", "RTSP转HLS时发生错误: " + e.getMessage());
            response.put("rtspUrl", rtspUrl);
            
            return ResponseEntity.status(500).body(response);
        }
    }
} 