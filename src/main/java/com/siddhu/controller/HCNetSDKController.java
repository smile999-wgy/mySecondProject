package com.siddhu.controller;

import com.siddhu.util.HCNetDeviceConUtil;
import com.siddhu.util.HCNetSDKUtil;
import com.siddhu.util.FFmpegUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.WebSocketSession;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 海康威视SDK控制器
 * 提供基于SDK的视频流和回放功能
 */
@RestController
@RequestMapping("/sdk")
@CrossOrigin(origins = "*", allowedHeaders = "*")
public class HCNetSDKController {
    private static final Logger logger = LoggerFactory.getLogger(HCNetSDKController.class);
    
    @Autowired
    private HCNetSDKUtil hcNetSDKUtil;
    
    @Autowired
    private FFmpegUtils ffmpegUtils;
    
    // 存储转码进程
    private Process ffmpegProcess;
    
    // 存储WebSocket会话映射表，key为通道号，value为WebSocketSession
    private static final Map<Integer, WebSocketSession> webSocketSessions = new ConcurrentHashMap<>();
    
    // 存储通道的预览句柄
    private static final Map<Integer, Integer> previewHandles = new ConcurrentHashMap<>();
    
    // 存储通道的流ID
    private static final Map<Integer, String> channelStreamIds = new ConcurrentHashMap<>();

    /**
     * 初始化SDK
     */
    @GetMapping("/init")
    public Map<String, Object> init() {
        Map<String, Object> result = new HashMap<>();
        try {
            hcNetSDKUtil.init();
            result.put("success", true);
            result.put("message", "SDK初始化成功");
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "SDK初始化失败：" + e.getMessage());
            logger.error("SDK初始化异常", e);
        }
        return result;
    }
    
    /**
     * 登录设备
     */
    @GetMapping("/login")
    public Map<String, Object> login(
            @RequestParam(required = false) String ip,
            @RequestParam(required = false) Integer port,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String password) {
        
        // 使用默认参数
        if (ip == null) ip = HCNetDeviceConUtil.m_sDeviceIP;
        if (port == null) port = HCNetDeviceConUtil.PORT;
        if (username == null) username = HCNetDeviceConUtil.USERNAME;
        if (password == null) password = HCNetDeviceConUtil.PASSWORD;

        Map<String, Object> result = new HashMap<>();
        try {
            int userId = hcNetSDKUtil.login(ip, port, username, password);
            if (userId != -1) {
                result.put("success", true);
                result.put("message", "登录设备成功");
                result.put("userId", userId);
            } else {
                result.put("success", false);
                result.put("message", "登录设备失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "登录设备异常：" + e.getMessage());
            logger.error("登录设备异常", e);
        }
        return result;
    }
    
    /**
     * 注销设备
     */
    @GetMapping("/logout")
    public Map<String, Object> logout(@RequestParam(required = false) String ip) {
        // 使用默认参数
        if (ip == null) ip = HCNetDeviceConUtil.m_sDeviceIP;
        
        Map<String, Object> result = new HashMap<>();
        try {
            boolean success = hcNetSDKUtil.logout(ip);
            if (success) {
                result.put("success", true);
                result.put("message", "注销设备成功");
            } else {
                result.put("success", false);
                result.put("message", "注销设备失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "注销设备异常：" + e.getMessage());
            logger.error("注销设备异常", e);
        }
        return result;
    }
    
    /**
     * 开始实时预览
     * 支持多播功能
     */
    @GetMapping("/startRealPlay")
    public Map<String, Object> startRealPlay(
            @RequestParam(required = false) String ip,
            @RequestParam(required = false) Integer channel,
            @RequestParam(required = false) Integer streamType,
            @RequestParam(required = false) Boolean useMulticast,
            @RequestParam(required = false) Boolean isIPChannel) {
        
        // 使用默认参数
        if (ip == null) ip = HCNetDeviceConUtil.m_sDeviceIP;
        if (channel == null) channel = 1; // 默认通道1
        if (streamType == null) streamType = 0; // 默认主码流
        if (useMulticast == null) useMulticast = true; // 默认使用多播
        if (isIPChannel == null) isIPChannel = true; // 默认使用IP通道
        
        // 通道号处理逻辑
        int actualChannel = channel;
        
        // 如果是IP通道，通道号需要调整
        if (isIPChannel) {
            // 对于大部分海康设备，IP通道从32开始编号
            // 但有些设备可能从33或其他数字开始，这里做一个通用处理
            if (channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel, actualChannel);
            } else {
                // 如果已经是大于32的通道号，可能已经是IP通道号，不做调整
                actualChannel = channel;
                logger.info("使用原始IP通道号：{}", actualChannel);
            }
        } else {
            // 模拟通道，不做调整
            logger.info("模拟通道，使用原始通道号：{}", actualChannel);
        }
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 创建输出目录
            String outputDir = "D:\\temp\\sdk";
            File dir = new File(outputDir);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            
            // 输出文件名
            String outputFile = outputDir + "\\realplay_" + actualChannel + "_" + System.currentTimeMillis() + ".h264";
            
            // 开始预览
            logger.info("开始预览，IP：{}，通道：{}，码流类型：{}，输出文件：{}", ip, actualChannel, streamType, outputFile);
            int previewHandle = hcNetSDKUtil.startRealPlay(ip, actualChannel, streamType, outputFile);
            if (previewHandle != -1) {
                // 启动FFmpeg转码
                logger.info("预览成功，开始FFmpeg转码，输出文件：{}", outputFile);
                startFFmpegConvert(outputFile, useMulticast);
                
                result.put("success", true);
                result.put("message", "开始实时预览成功");
                result.put("previewHandle", previewHandle);
                result.put("hlsUrl", "http://localhost:9999/hls/stream.m3u8");
            } else {
                result.put("success", false);
                result.put("message", "开始实时预览失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "开始实时预览异常：" + e.getMessage());
            logger.error("开始实时预览异常", e);
        }
        return result;
    }
    
    /**
     * 停止实时预览
     */
    @GetMapping("/stopRealPlay")
    public Map<String, Object> stopRealPlay(@RequestParam(required = false) Integer channel) {
        // 使用默认参数
        if (channel == null) channel = 1; // 默认通道1
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 停止FFmpeg转码
            stopFFmpegConvert();
            
            // 停止预览
            boolean success = hcNetSDKUtil.stopRealPlay(channel);
            if (success) {
                result.put("success", true);
                result.put("message", "停止实时预览成功");
            } else {
                result.put("success", false);
                result.put("message", "停止实时预览失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "停止实时预览异常：" + e.getMessage());
            logger.error("停止实时预览异常", e);
        }
        return result;
    }
    
    /**
     * 查找录像文件
     */
    @GetMapping("/findRecordFiles")
    public Map<String, Object> findRecordFiles(
            @RequestParam(required = false) String ip,
            @RequestParam Integer channel,
            @RequestParam String startTime,
            @RequestParam String endTime,
            @RequestParam(required = false) Boolean isIPChannel) {
        
        // 使用默认参数
        if (ip == null) ip = HCNetDeviceConUtil.m_sDeviceIP;
        if (isIPChannel == null) isIPChannel = true; // 默认使用IP通道
        
        // 通道号处理逻辑
        int actualChannel = channel;
        
        // 如果是IP通道，通道号需要调整
        if (isIPChannel) {
            if (channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel, actualChannel);
            } else {
                actualChannel = channel;
                logger.info("使用原始IP通道号：{}", actualChannel);
            }
        } else {
            logger.info("模拟通道，使用原始通道号：{}", actualChannel);
        }
        
        Map<String, Object> result = new HashMap<>();
        try {
            logger.info("查找录像文件，IP：{}，通道：{}，开始时间：{}，结束时间：{}", ip, actualChannel, startTime, endTime);
            Map<String, Object> files = hcNetSDKUtil.findRecordFiles(ip, actualChannel, startTime, endTime);
            
            if (files != null) {
                result.put("success", true);
                result.put("message", "查找录像文件成功");
                result.put("files", files.get("files"));
                result.put("count", files.get("count"));
            } else {
                result.put("success", false);
                result.put("message", "查找录像文件失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "查找录像文件异常：" + e.getMessage());
            logger.error("查找录像文件异常", e);
        }
        return result;
    }
    
    /**
     * 开始回放
     */
    @GetMapping("/startPlayback")
    public Map<String, Object> startPlayback(
            @RequestParam(required = false) String ip,
            @RequestParam Integer channel,
            @RequestParam String fileName,
            @RequestParam(required = false) Boolean isIPChannel) {
        
        // 使用默认参数
        if (ip == null) ip = HCNetDeviceConUtil.m_sDeviceIP;
        if (isIPChannel == null) isIPChannel = true; // 默认使用IP通道
        
        // 通道号处理逻辑
        int actualChannel = channel;
        
        // 如果是IP通道，通道号需要调整
        if (isIPChannel) {
            if (channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel, actualChannel);
            } else {
                actualChannel = channel;
                logger.info("使用原始IP通道号：{}", actualChannel);
            }
        } else {
            logger.info("模拟通道，使用原始通道号：{}", actualChannel);
        }
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 创建输出目录
            String outputDir = "D:\\temp\\sdk";
            File dir = new File(outputDir);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            
            // 输出文件名
            String outputFile = outputDir + "\\playback_" + actualChannel + "_" + System.currentTimeMillis() + ".h264";
            
            // 开始回放
            logger.info("开始回放，IP：{}，通道：{}，文件名：{}，输出文件：{}", ip, actualChannel, fileName, outputFile);
            int playbackHandle = hcNetSDKUtil.startPlayBackByFile(ip, actualChannel, fileName, outputFile);
            if (playbackHandle != -1) {
                // 启动FFmpeg转码
                logger.info("回放成功，开始FFmpeg转码，输出文件：{}", outputFile);
                startFFmpegConvert(outputFile, false);
                
                result.put("success", true);
                result.put("message", "开始回放成功");
                result.put("playbackHandle", playbackHandle);
                result.put("hlsUrl", "http://localhost:9999/hls/stream.m3u8");
            } else {
                result.put("success", false);
                result.put("message", "开始回放失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "开始回放异常：" + e.getMessage());
            logger.error("开始回放异常", e);
        }
        return result;
    }
    
    /**
     * 按时间回放
     */
    @GetMapping("/startPlayBackByTime")
    public Map<String, Object> startPlaybackByTime(
            @RequestParam(required = false) String ip,
            @RequestParam Integer channel,
            @RequestParam String startTime,
            @RequestParam String endTime,
            @RequestParam(required = false) Boolean isIPChannel) {
        
        // 使用默认参数
        if (ip == null) ip = HCNetDeviceConUtil.m_sDeviceIP;
        if (isIPChannel == null) isIPChannel = true; // 默认使用IP通道
        
        // 通道号处理逻辑
        int actualChannel = channel;
        
        // 如果是IP通道，通道号需要调整
        if (isIPChannel) {
            if (channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel, actualChannel);
            } else {
                actualChannel = channel;
                logger.info("使用原始IP通道号：{}", actualChannel);
            }
        } else {
            logger.info("模拟通道，使用原始通道号：{}", actualChannel);
        }
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 创建输出目录
            String outputDir = "D:\\temp\\sdk";
            File dir = new File(outputDir);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            
            // 输出文件名
            String outputFile = outputDir + "\\playback_" + actualChannel + "_" + System.currentTimeMillis() + ".h264";
            
            // 开始回放
            logger.info("开始按时间回放，IP：{}，通道：{}，开始时间：{}，结束时间：{}，输出文件：{}", ip, actualChannel, startTime, endTime, outputFile);
            int playbackHandle = hcNetSDKUtil.startPlayBackByTime(ip, actualChannel, startTime, endTime, outputFile);
            if (playbackHandle != -1) {
                // 启动FFmpeg转码
                logger.info("按时间回放成功，开始FFmpeg转码，输出文件：{}", outputFile);
                startFFmpegConvert(outputFile, false);
                
                result.put("success", true);
                result.put("message", "开始按时间回放成功");
                result.put("playbackHandle", playbackHandle);
                result.put("hlsUrl", "http://localhost:9999/hls/stream.m3u8");
            } else {
                result.put("success", false);
                result.put("message", "开始按时间回放失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "开始按时间回放异常：" + e.getMessage());
            logger.error("开始按时间回放异常", e);
        }
        return result;
    }
    
    /**
     * 停止回放
     */
    @GetMapping("/stopPlayback")
    public Map<String, Object> stopPlayback(
            @RequestParam Integer channel,
            @RequestParam(required = false) Boolean isIPChannel) {
        
        // 使用默认参数
        if (isIPChannel == null) isIPChannel = true; // 默认使用IP通道
        
        // 通道号处理逻辑
        int actualChannel = channel;
        
        // 如果是IP通道，通道号需要调整
        if (isIPChannel) {
            if (channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel, actualChannel);
            } else {
                actualChannel = channel;
                logger.info("使用原始IP通道号：{}", actualChannel);
            }
        } else {
            logger.info("模拟通道，使用原始通道号：{}", actualChannel);
        }
        
        Map<String, Object> result = new HashMap<>();
        try {
            logger.info("停止回放，通道：{}", actualChannel);
            boolean stopResult = hcNetSDKUtil.stopPlayBack(actualChannel);
            
            // 停止FFmpeg转码
            if (ffmpegProcess != null && ffmpegProcess.isAlive()) {
                logger.info("停止FFmpeg转码进程");
                ffmpegProcess.destroy();
                ffmpegProcess = null;
            }
            
            if (stopResult) {
                result.put("success", true);
                result.put("message", "停止回放成功");
            } else {
                result.put("success", false);
                result.put("message", "停止回放失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "停止回放异常：" + e.getMessage());
            logger.error("停止回放异常", e);
        }
        return result;
    }
    
    /**
     * 获取设备信息
     */
    @GetMapping("/device-info")
    public Map<String, Object> getDeviceInfo(
            @RequestParam(required = false) String ip,
            @RequestParam(required = false) Integer port,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String password) {
        
        // 使用默认参数
        if (ip == null) ip = HCNetDeviceConUtil.m_sDeviceIP;
        if (port == null) port = HCNetDeviceConUtil.PORT;
        if (username == null) username = HCNetDeviceConUtil.USERNAME;
        if (password == null) password = HCNetDeviceConUtil.PASSWORD;
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 先登录设备
            int userId = hcNetSDKUtil.login(ip, port, username, password);
            if (userId == -1) {
                result.put("success", false);
                result.put("message", "登录设备失败：" + hcNetSDKUtil.getLastErrorMsg());
                return result;
            }
            
            // 获取设备信息
            Map<String, Object> deviceInfo = hcNetSDKUtil.getDeviceInfo(ip);
            if (deviceInfo != null) {
                result.put("success", true);
                result.put("message", "获取设备信息成功");
                result.put("deviceInfo", deviceInfo);
            } else {
                result.put("success", false);
                result.put("message", "获取设备信息失败：" + hcNetSDKUtil.getLastErrorMsg());
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "获取设备信息异常：" + e.getMessage());
            logger.error("获取设备信息异常", e);
        }
        return result;
    }
    
    /**
     * 开始直接预览 - 将H.264数据转换为HLS流
     * @param ip 设备IP
     * @param channel 通道号
     * @param streamType 码流类型
     * @param isIPChannel 是否是IP通道
     * @return 结果
     */
    @GetMapping("/startDirectStream")
    public Map<String, Object> startDirectStream(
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
        
        // 如果是IP通道，通道号需要调整
        if (isIPChannel) {
            // 对于大部分海康设备，IP通道从32开始编号
            if (channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel, actualChannel);
            } else {
                // 如果已经是大于32的通道号，可能已经是IP通道号，不做调整
                actualChannel = channel;
                logger.info("使用原始IP通道号：{}", actualChannel);
            }
        } else {
            // 模拟通道，不做调整
            logger.info("模拟通道，使用原始通道号：{}", actualChannel);
        }
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 创建流ID
            String streamId = "camera_" + actualChannel;
            channelStreamIds.put(actualChannel, streamId);
            
            // 确保输出目录存在
            String hlsOutputDir = "D:\\temp\\hls";
            File hlsDir = new File(hlsOutputDir + File.separator + streamId);
            if (!hlsDir.exists()) {
                hlsDir.mkdirs();
            }
            
            // 启动直接H.264转HLS
            String hlsFilePath = ffmpegUtils.startH264ToHlsDirect(streamId, hlsOutputDir);
            
            if (hlsFilePath != null) {
                // 构建HLS URL
                String hlsUrl = "http://localhost:9999/live/" + streamId + "/index.m3u8";
                
                // 获取用户ID
                int userId = hcNetSDKUtil.getUserId(ip);
                if (userId == -1) {
                    logger.error("获取用户ID失败，请确保已登录设备");
                    ffmpegUtils.stopFFmpeg(streamId);
                    result.put("success", false);
                    result.put("message", "获取用户ID失败，请先调用/sdk/login接口登录设备");
                    return result;
                }
                
                // 开始预览
                int previewHandle = startDirectPreview(userId, actualChannel, streamType, streamId);
                if (previewHandle != -1) {
                    // 保存预览句柄
                    previewHandles.put(actualChannel, previewHandle);
                    
                    result.put("success", true);
                    result.put("message", "开始直接预览成功");
                    result.put("previewHandle", previewHandle);
                    result.put("hlsUrl", hlsUrl);
                    result.put("channel", channel);
                    result.put("actualChannel", actualChannel);
                    
                    logger.info("开始直接预览成功，通道: {}, HLS URL: {}", channel, hlsUrl);
                } else {
                    ffmpegUtils.stopFFmpeg(streamId);
                    result.put("success", false);
                    result.put("message", "开始预览失败");
                    
                    logger.error("开始预览失败，通道: {}", channel);
                }
            } else {
                result.put("success", false);
                result.put("message", "启动H.264转HLS失败");
                
                logger.error("启动H.264转HLS失败，通道: {}", channel);
            }
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "开始直接预览异常：" + e.getMessage());
            logger.error("开始直接预览异常", e);
        }
        return result;
    }
    
    /**
     * 停止直接预览
     * @param channel 通道号
     * @param isIPChannel 是否是IP通道
     * @return 结果
     */
    @GetMapping("/stopDirectStream")
    public Map<String, Object> stopDirectStream(
            @RequestParam Integer channel,
            @RequestParam(required = false) Boolean isIPChannel) {
        
        // 使用默认参数
        if (isIPChannel == null) isIPChannel = true; // 默认使用IP通道
        
        // 通道号处理逻辑
        int actualChannel = channel;
        
        // 如果是IP通道，通道号需要调整
        if (isIPChannel) {
            if (channel > 0 && channel <= 32) {
                actualChannel = channel + 32;
                logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel, actualChannel);
            } else {
                actualChannel = channel;
                logger.info("使用原始IP通道号：{}", actualChannel);
            }
        } else {
            logger.info("模拟通道，使用原始通道号：{}", actualChannel);
        }
        
        Map<String, Object> result = new HashMap<>();
        try {
            // 停止预览
            boolean previewStopped = stopDirectPreview(actualChannel);
            
            // 停止FFmpeg进程
            String streamId = channelStreamIds.remove(actualChannel);
            boolean ffmpegStopped = false;
            
            if (streamId != null) {
                ffmpegUtils.stopFFmpeg(streamId);
                ffmpegStopped = true;
                logger.info("已停止FFmpeg进程，流ID: {}", streamId);
            }
            
            result.put("success", previewStopped || ffmpegStopped);
            result.put("message", (previewStopped || ffmpegStopped) ? "停止直接预览成功" : "停止直接预览失败");
            result.put("channel", channel);
            
            logger.info("停止直接预览{}，通道: {}", (previewStopped || ffmpegStopped) ? "成功" : "失败", channel);
        } catch (Exception e) {
            result.put("success", false);
            result.put("message", "停止直接预览异常：" + e.getMessage());
            logger.error("停止直接预览异常", e);
        }
        return result;
    }
    
    /**
     * 启动FFmpeg转码
     * @param inputFile 输入文件
     * @param useMulticast 是否使用多播
     */
    private void startFFmpegConvert(String inputFile, boolean useMulticast) {
        try {
            // 停止已有转码进程
            stopFFmpegConvert();
            
            // FFmpeg可执行文件路径
            String ffmpegPath = "D:\\software\\ffmpeg-7.0.2-essentials_build\\bin\\ffmpeg.exe";
            
            // HLS输出目录
            String outputDir = "D:\\temp\\hls";
            File dir = new File(outputDir);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            logger.info("HLS输出目录：{}", outputDir);
            
            // 构建命令
            ProcessBuilder pb = new ProcessBuilder();
            List<String> command = new ArrayList<>();
            command.add(ffmpegPath);
            
            // 输入文件
            command.add("-i");
            command.add(inputFile);
            
            // 视频编码选项
            command.add("-c:v");
            command.add("libx264");         // 视频编码器
            command.add("-preset");
            command.add("ultrafast");       // 编码速度优先（降低延迟）
            command.add("-tune");
            command.add("zerolatency");     // 零延迟优化
            command.add("-profile:v");
            command.add("baseline");        // 使用基础配置文件，更兼容
            command.add("-level");
            command.add("3.0");             // 兼容性级别
            command.add("-g");
            command.add("15");              // GOP大小，关键帧间隔
            command.add("-keyint_min");
            command.add("15");              // 最小关键帧间隔
            command.add("-sc_threshold");
            command.add("0");               // 禁用场景变化检测
            command.add("-bf");
            command.add("0");               // 不使用B帧，降低延迟
            
            // 音频编码
            command.add("-c:a");
            command.add("aac");             // 音频编码器
            command.add("-ar");
            command.add("44100");           // 音频采样率
            command.add("-b:a");
            command.add("128k");            // 音频比特率
            
            // HLS特定选项
            command.add("-f");
            command.add("hls");             // 输出格式为HLS
            command.add("-hls_time");
            command.add("1");               // 每个分片1秒，减少延迟
            command.add("-hls_list_size");
            command.add("3");               // 保持较小的分片列表，降低延迟
            
            // HLS标志选项
            command.add("-hls_flags");
            if (useMulticast) {
                command.add("delete_segments+append_list+discont_start"); // 删除旧分片+动态更新+允许不连续
            } else {
                command.add("delete_segments+discont_start"); // 删除旧分片+允许不连续
            }
            
            command.add("-hls_allow_cache");
            command.add("0");               // 禁止客户端缓存
            command.add("-hls_segment_type");
            command.add("mpegts");          // 使用MPEG-TS分片格式，更兼容
            
            // 输出文件
            command.add(outputDir + "\\stream.m3u8");
            
            // 设置命令
            pb.command(command);
            
            // 启动进程
            pb.redirectErrorStream(true);
            ffmpegProcess = pb.start();
            
            logger.info("启动FFmpeg转码成功，输入文件：{}", inputFile);
        } catch (Exception e) {
            logger.error("启动FFmpeg转码异常", e);
        }
    }
    
    /**
     * 停止FFmpeg转码
     */
    private void stopFFmpegConvert() {
        try {
            if (ffmpegProcess != null && ffmpegProcess.isAlive()) {
                ffmpegProcess.destroyForcibly();
                logger.info("停止FFmpeg转码成功");
            }
            
            // 系统级清理
            String os = System.getProperty("os.name").toLowerCase();
            if (os.contains("win")) {
                Runtime.getRuntime().exec("taskkill /F /IM ffmpeg.exe");
            } else {
                Runtime.getRuntime().exec("pkill -9 ffmpeg");
            }
        } catch (Exception e) {
            logger.error("停止FFmpeg转码异常", e);
        }
    }

    /**
     * 开始直接预览
     * @param userId 用户ID
     * @param channel 通道号
     * @param streamType 码流类型
     * @param streamId 流ID
     * @return 预览句柄，失败返回-1
     */
    private int startDirectPreview(int userId, int channel, int streamType, String streamId) {
        try {
            // 创建预览回调
            com.siddhu.sdk.HCNetSDK.FRealDataCallBack realDataCallBack = new com.siddhu.sdk.HCNetSDK.FRealDataCallBack() {
                @Override
                public void invoke(int lRealHandle, int dwDataType, com.sun.jna.Pointer pBuffer, int dwBufSize, com.sun.jna.Pointer pUser) {
                    try {
                        // 检查参数有效性
                        if (pBuffer == null || dwBufSize <= 0) {
                            return;
                        }
                        
                        // 提取数据
                        byte[] data = new byte[dwBufSize];
                        pBuffer.read(0, data, 0, dwBufSize);
                        
                        // 写入数据到FFmpeg
                        ffmpegUtils.writeH264Data(streamId, data);
                    } catch (Exception e) {
                        logger.error("处理预览数据异常", e);
                    }
                }
            };
            
            // 创建预览参数
            com.siddhu.sdk.HCNetSDK.NET_DVR_PREVIEWINFO previewInfo = new com.siddhu.sdk.HCNetSDK.NET_DVR_PREVIEWINFO();
            previewInfo.lChannel = channel;
            previewInfo.dwStreamType = streamType;
            previewInfo.bBlocked = 1; // 阻塞模式
            previewInfo.hPlayWnd = null; // 不使用窗口播放
            
            // 开始预览
            int previewHandle = hcNetSDKUtil.getHCNetSDK().NET_DVR_RealPlay_V40(userId, previewInfo, realDataCallBack, null);
            if (previewHandle != -1) {
                logger.info("开始预览成功，通道: {}，预览句柄: {}", channel, previewHandle);
                return previewHandle;
            } else {
                int errorCode = hcNetSDKUtil.getHCNetSDK().NET_DVR_GetLastError();
                logger.error("开始预览失败，通道: {}，错误码: {}", channel, errorCode);
                return -1;
            }
        } catch (Exception e) {
            logger.error("开始预览异常", e);
            return -1;
        }
    }
    
    /**
     * 停止直接预览
     * @param channel 通道号
     * @return 是否成功
     */
    private boolean stopDirectPreview(int channel) {
        try {
            // 获取预览句柄
            Integer previewHandle = previewHandles.remove(channel);
            if (previewHandle != null && previewHandle != -1) {
                // 停止预览
                boolean result = hcNetSDKUtil.getHCNetSDK().NET_DVR_StopRealPlay(previewHandle);
                logger.info("停止预览，通道: {}，结果: {}", channel, result ? "成功" : "失败");
                return result;
            }
            return false;
        } catch (Exception e) {
            logger.error("停止预览异常", e);
            return false;
        }
    }
} 