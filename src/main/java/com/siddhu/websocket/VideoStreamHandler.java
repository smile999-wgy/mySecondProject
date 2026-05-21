package com.siddhu.websocket;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.siddhu.util.HCNetDeviceConUtil;
import com.siddhu.util.WebRTCStreamService;
import com.siddhu.util.VideoFormatConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.HashMap;

/**
 * WebSocket视频流处理器
 * 负责处理WebSocket连接和发送视频流数据
 */
@Component
public class VideoStreamHandler extends TextWebSocketHandler {
    private static final Logger logger = LoggerFactory.getLogger(VideoStreamHandler.class);

    private final WebRTCStreamService webRTCStreamService;
    private final ObjectMapper objectMapper;
    private final VideoFormatConverter videoFormatConverter;
    
    // 存储会话和对应的通道
    private final Map<String, Integer> sessionChannelMap = new ConcurrentHashMap<>();
    
    // 存储活动会话
    private final Map<String, WebSocketSession> activeSessions = new ConcurrentHashMap<>();
    
    // 新增：每个session的首帧发送标志
    private final Map<String, Boolean> sessionFirstFrameSent = new ConcurrentHashMap<>();
    
    // 调度器，用于定期发送视频帧
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    
    // 缓冲区大小控制
    private static final int MAX_BUFFER_SIZE = 1024 * 1024; // 1MB
    private static final int MAX_FRAME_SIZE = 1024 * 1024; // 1MB，增加到1MB以支持更大的视频帧

    // 新增：存储通道的活动会话数量，用于防止重复启动预览
    private final Map<Integer, Integer> channelActiveSessionCount = new ConcurrentHashMap<>();

    public VideoStreamHandler(WebRTCStreamService webRTCStreamService, VideoFormatConverter videoFormatConverter) {
        this.webRTCStreamService = webRTCStreamService;
        this.videoFormatConverter = videoFormatConverter;
        this.objectMapper = new ObjectMapper();
        
        // 启动定时任务，减少初始延迟为100ms，每40毫秒发送一次视频帧（约25fps）
        scheduler.scheduleAtFixedRate(this::sendVideoFrames, 100, 40, TimeUnit.MILLISECONDS);
        logger.info("VideoStreamHandler初始化完成，视频帧发送调度器已启动");
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        logger.info("WebSocket连接已建立：{}", session.getId());
        
        try {
            // 存储会话
            activeSessions.put(session.getId(), session);
            
            // 尝试从路径中获取通道号
            String path = session.getUri().getPath();
            int channel = 1; // 默认通道1
            
            // 从路径中提取通道号，例如/ws/video/2 -> 通道号为2
            if (path != null && path.startsWith("/ws/video/")) {
                try {
                    String channelStr = path.substring("/ws/video/".length());
                    channel = Integer.parseInt(channelStr);
                    logger.info("从路径中获取通道号：{}", channel);
                } catch (Exception e) {
                    logger.warn("从路径中获取通道号失败：{}", e.getMessage());
                }
            }
            
            // 如果是IP通道，通道号需要调整
            if (channel > 0 && channel <= 32) {
                channel = channel + 32;
                logger.info("IP通道，原始通道号：{}，调整后通道号：{}", channel - 32, channel);
            }
            
            // 记录此会话使用的通道号
            sessionChannelMap.put(session.getId(), channel);
            
            // 设置首帧发送标志为false
            sessionFirstFrameSent.put(session.getId(), false);
            
            // 检查通道是否已经有活动会话，如果有则增加计数，如果没有则启动预览
            int activeCount = channelActiveSessionCount.getOrDefault(channel, 0);
            if (activeCount == 0) {
                // 自动开始预览
                int previewHandle = webRTCStreamService.startChannelPreview(HCNetDeviceConUtil.m_sDeviceIP, channel, 0);
                
                if (previewHandle == -1) {
                    logger.error("预览启动失败，通道：{}", channel);
                    session.sendMessage(new TextMessage("{\"type\":\"error\",\"message\":\"启动预览失败\"}"));
                }
            }
            
            // 更新通道活动会话计数
            channelActiveSessionCount.put(channel, activeCount + 1);
            logger.info("通道 {} 当前活动会话数: {}", channel, activeCount + 1);
            
        } catch (Exception e) {
            logger.error("WebSocket连接建立处理异常：{}", e.getMessage(), e);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
        logger.info("WebSocket连接已关闭：{}，状态：{}", session.getId(), status);
        
        try {
            // 获取会话对应的通道
            Integer channel = sessionChannelMap.get(session.getId());
            
            if (channel != null) {
                // 更新通道活动会话计数
                int activeCount = channelActiveSessionCount.getOrDefault(channel, 1);
                activeCount = Math.max(0, activeCount - 1);
                
                if (activeCount == 0) {
                    // 如果通道没有活动会话了，停止预览
                    webRTCStreamService.stopChannelPreview(channel);
                    channelActiveSessionCount.remove(channel);
                    logger.info("通道 {} 没有活动会话，已停止预览", channel);
                } else {
                    // 更新计数
                    channelActiveSessionCount.put(channel, activeCount);
                    logger.info("通道 {} 当前活动会话数: {}", channel, activeCount);
                }
            }
            
            // 清理会话相关数据
            sessionChannelMap.remove(session.getId());
            activeSessions.remove(session.getId());
            sessionFirstFrameSent.remove(session.getId());
            
        } catch (Exception e) {
            logger.error("WebSocket连接关闭处理异常：{}", e.getMessage(), e);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws Exception {
        try {
            String payload = message.getPayload();
            logger.debug("收到文本消息：{}", payload);
            
            // 检查会话是否仍然打开
            if (!session.isOpen()) {
                logger.warn("会话已关闭，无法处理消息：{}", session.getId());
                return;
            }
            
            // 解析JSON消息
            Map<String, Object> msgMap = objectMapper.readValue(payload, Map.class);
            String type = (String) msgMap.get("type");
            
            switch (type) {
                case "startPreview":
                    handleStartPreview(session, msgMap);
                    break;
                case "stopPreview":
                    handleStopPreview(session, msgMap);
                    break;
                case "changeChannel":
                    handleChangeChannel(session, msgMap);
                    break;
                default:
                    logger.warn("未知的消息类型：{}", type);
                    break;
            }
        } catch (Exception e) {
            logger.error("处理文本消息异常", e);
            // 只有当会话仍然打开时才发送错误消息
            if (session.isOpen()) {
                try {
                    session.sendMessage(new TextMessage("{\"type\":\"error\",\"message\":\"" + e.getMessage() + "\"}"));
                } catch (Exception sendEx) {
                    logger.error("发送错误消息异常", sendEx);
                }
            }
        }
    }
    
    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) {
        // 这里我们主要是发送视频数据，不需要处理客户端发来的二进制消息
        logger.debug("收到二进制消息：{} bytes", message.getPayloadLength());
    }
    
    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) throws Exception {
        logger.error("WebSocket传输错误：{}，错误：{}", session.getId(), exception.getMessage());
        
        try {
            // 获取通道号
            Integer channel = sessionChannelMap.get(session.getId());
            if (channel != null) {
                // 停止预览
                webRTCStreamService.stopChannelPreview(channel);
            }
            
            // 移除会话
            sessionChannelMap.remove(session.getId());
            activeSessions.remove(session.getId());
            sessionFirstFrameSent.remove(session.getId()); // 清理首帧发送标志
            
            // 关闭会话
            if (session.isOpen()) {
                session.close(CloseStatus.SERVER_ERROR.withReason("传输错误"));
            }
            
            logger.info("已清理传输错误会话 {} 的资源", session.getId());
        } catch (Exception e) {
            logger.error("处理传输错误异常", e);
        }
    }
    
    /**
     * 处理开始预览请求
     */
    private void handleStartPreview(WebSocketSession session, Map<String, Object> msgMap) throws IOException {
        int channel = msgMap.containsKey("channel") ? ((Number) msgMap.get("channel")).intValue() : 1;
        int streamType = msgMap.containsKey("streamType") ? ((Number) msgMap.get("streamType")).intValue() : 0;
        boolean isIPChannel = msgMap.containsKey("isIPChannel") ? (Boolean) msgMap.get("isIPChannel") : true;
        // 通道号处理逻辑（与HCNetSDKController中一致）
        int actualChannel = channel;
        if (isIPChannel && channel > 0 && channel <= 32) {
            actualChannel = channel + 32;
        }
        
        // 记录此会话使用的通道号
        sessionChannelMap.put(session.getId(), actualChannel);
        
        // 开始预览
        int previewHandle = webRTCStreamService.startChannelPreview(HCNetDeviceConUtil.m_sDeviceIP, actualChannel, streamType);
        
        if (previewHandle != -1) {
            // 发送成功消息
            session.sendMessage(new TextMessage("{\"type\":\"previewStarted\",\"previewHandle\":" + previewHandle + "}"));
        } else {
            // 发送失败消息
            session.sendMessage(new TextMessage("{\"type\":\"error\",\"message\":\"开始预览失败\"}"));
        }
    }
    
    /**
     * 处理停止预览请求
     */
    private void handleStopPreview(WebSocketSession session, Map<String, Object> msgMap) throws IOException {
        Integer channel = sessionChannelMap.get(session.getId());
        if (channel != null) {
            // 停止预览
            boolean success = webRTCStreamService.stopChannelPreview(channel);
            
            if (success) {
                // 发送成功消息
                session.sendMessage(new TextMessage("{\"type\":\"previewStopped\"}"));
            } else {
                // 发送失败消息
                session.sendMessage(new TextMessage("{\"type\":\"error\",\"message\":\"停止预览失败\"}"));
            }
        }
    }
    
    /**
     * 处理切换通道请求
     */
    private void handleChangeChannel(WebSocketSession session, Map<String, Object> msgMap) throws IOException {
        Integer oldChannel = sessionChannelMap.get(session.getId());
        int newChannel = ((Number) msgMap.get("channel")).intValue();
        int streamType = msgMap.containsKey("streamType") ? ((Number) msgMap.get("streamType")).intValue() : 0;
        boolean isIPChannel = msgMap.containsKey("isIPChannel") ? (Boolean) msgMap.get("isIPChannel") : true;
        
        // 通道号处理逻辑
        int actualChannel = newChannel;
        if (isIPChannel && newChannel > 0 && newChannel <= 32) {
            actualChannel = newChannel + 32;
        }
        
        // 先停止旧的预览
        if (oldChannel != null) {
            webRTCStreamService.stopChannelPreview(oldChannel);
        }
        
        // 记录新的通道号
        sessionChannelMap.put(session.getId(), actualChannel);
        
        // 开始新的预览
        int previewHandle = webRTCStreamService.startChannelPreview(HCNetDeviceConUtil.m_sDeviceIP, actualChannel, streamType);
        
        if (previewHandle != -1) {
            // 发送成功消息
            session.sendMessage(new TextMessage("{\"type\":\"channelChanged\",\"channel\":" + newChannel + ",\"previewHandle\":" + previewHandle + "}"));
        } else {
            // 发送失败消息
            session.sendMessage(new TextMessage("{\"type\":\"error\",\"message\":\"切换通道失败\"}"));
        }
    }
    
    /**
     * 定时发送视频帧
     */
    private void sendVideoFrames() {
        // 存储需要移除的会话
        Map<String, Integer> sessionsToRemove = new HashMap<>();
        
        try {
            // 遍历所有活动会话
            for (Map.Entry<String, WebSocketSession> entry : activeSessions.entrySet()) {
                String sessionId = entry.getKey();
                WebSocketSession session = entry.getValue();
                
                // 检查会话是否开放
                if (!session.isOpen()) {
                    logger.info("会话已关闭：{}，将被移除", sessionId);
                    sessionsToRemove.put(sessionId, sessionChannelMap.getOrDefault(sessionId, 0));
                    continue;
                }
                
                // 获取此会话对应的通道
                Integer channel = sessionChannelMap.get(sessionId);
                if (channel == null) {
                    logger.warn("会话 {} 没有关联的通道，跳过", sessionId);
                    continue;
                }
                
                try {
                    // 获取视频数据
                    byte[] videoData = webRTCStreamService.getChannelVideoData(channel);
                    
                    // 发送视频帧计数
                    int sentFrames = 0;
                    
                    if (videoData != null && videoData.length > 0) {
                        try {
                            // 检查是否是IMKH格式
                            boolean isIMKH = false;
                            if (videoData.length >= 4 && 
                                videoData[0] == 0x49 && // 'I'
                                videoData[1] == 0x4D && // 'M'
                                videoData[2] == 0x4B && // 'K'
                                videoData[3] == 0x48) { // 'H'
                                isIMKH = true;
                                
                                // 首次发现IMKH格式时记录日志
                                if (!sessionFirstFrameSent.getOrDefault(sessionId, false)) {
                                    logger.info("检测到IMKH格式视频数据，通道: {}, 大小: {} 字节", channel, videoData.length);
                                    // 记录数据头用于调试
                                    StringBuilder hexData = new StringBuilder();
                                    for (int i = 0; i < Math.min(32, videoData.length); i++) {
                                        hexData.append(String.format("%02X ", videoData[i] & 0xFF));
                                        if ((i + 1) % 16 == 0) hexData.append("\n");
                                    }
                                    logger.debug("IMKH数据前32字节:\n{}", hexData.toString());
                                }
                                
                                // 转换IMKH格式为MPEG-TS
                                byte[] mpegtsData = videoFormatConverter.convertIMKHToMPEGTS(videoData);
                                
                                if (mpegtsData.length > 0) {
                                    // 转换成功
                                    if (!sessionFirstFrameSent.getOrDefault(sessionId, false)) {
                                        logger.info("成功将IMKH格式转换为MPEG-TS格式, 通道: {}, 转换后大小: {} 字节", channel, mpegtsData.length);
                                    }
                                    
                                    // 验证MPEG-TS格式
                                    boolean isValidMpegTS = validateMpegTSFormat(mpegtsData);
                                    if (!isValidMpegTS) {
                                        logger.warn("转换后的数据不是有效的MPEG-TS格式，尝试强制修复, 通道: {}", channel);
                                        mpegtsData = forceFixMpegTSData(mpegtsData);
                                        
                                        // 再次验证
                                        isValidMpegTS = validateMpegTSFormat(mpegtsData);
                                        if (!isValidMpegTS) {
                                            logger.warn("修复失败，跳过此帧, 通道: {}", channel);
                                            continue;
                                        } else {
                                            logger.info("MPEG-TS数据修复成功，通道: {}", channel);
                                        }
                                    }
                                    
                                    videoData = mpegtsData;
                                } else {
                                    // 转换失败，跳过此帧
                                    logger.warn("IMKH转换为MPEG-TS失败, 通道: {}", channel);
                                    continue;
                                }
                            }
                            
                            // 检查帧大小，避免过大的帧导致WebSocket传输问题
                            if (videoData.length > MAX_FRAME_SIZE) {
                                logger.warn("视频帧过大: {} 字节，将被分片发送", videoData.length);
                                
                                // 分片发送大帧
                                int totalChunks = (videoData.length + MAX_FRAME_SIZE - 1) / MAX_FRAME_SIZE;
                                logger.info("将大帧分为 {} 个分片发送", totalChunks);
                                
                                for (int i = 0; i < totalChunks; i++) {
                                    int start = i * MAX_FRAME_SIZE;
                                    int end = Math.min(start + MAX_FRAME_SIZE, videoData.length);
                                    int chunkSize = end - start;
                                    
                                    byte[] chunk = new byte[chunkSize];
                                    System.arraycopy(videoData, start, chunk, 0, chunkSize);
                                    
                                    // 发送分片
                                    BinaryMessage chunkMessage = new BinaryMessage(ByteBuffer.wrap(chunk));
                                    session.sendMessage(chunkMessage);
                                    
                                    logger.debug("发送分片 {}/{}, 大小: {} 字节", i+1, totalChunks, chunkSize);
                                }
                            } else {
                                // 检查首帧标志
                                if (!sessionFirstFrameSent.getOrDefault(sessionId, false)) {
                                    sessionFirstFrameSent.put(sessionId, true);
                                }
                                
                                // 记录数据类型和大小用于调试
                                if (sentFrames % 100 == 0) {
                                    logger.debug("获取到视频数据, 通道: {}, 大小: {} 字节, 前4字节: {}", 
                                        channel, 
                                        videoData.length,
                                        videoData.length >= 4 ? String.format("%02X %02X %02X %02X", 
                                            videoData[0] & 0xFF, 
                                            videoData[1] & 0xFF, 
                                            videoData[2] & 0xFF, 
                                            videoData[3] & 0xFF) : "无数据");
                                }
                                
                                // 发送视频数据
                                try {
                                    // 使用二进制消息发送数据
                                    BinaryMessage binaryMessage = new BinaryMessage(ByteBuffer.wrap(videoData));
                                    
                                    // 检查消息大小
                                    if (binaryMessage.getPayloadLength() > 0) {
                                        session.sendMessage(binaryMessage);
                                        sentFrames++;
                                        
                                        // 每50帧记录一次日志
                                        if (sentFrames % 50 == 0) {
                                            logger.debug("已发送视频帧到会话 {}, 帧大小: {} 字节", sessionId, videoData.length);
                                        }
                                    } else {
                                        logger.warn("跳过发送空帧");
                                    }
                                } catch (IOException e) {
                                    // 判断会话是否已关闭
                                    if (e.getMessage() != null && e.getMessage().contains("closed")) {
                                        logger.info("发送帧失败，会话已关闭：{}，移除会话", sessionId);
                                        sessionsToRemove.put(sessionId, channel);
                                    } else {
                                        logger.error("发送视频帧到会话 {} 失败: {}", sessionId, e.getMessage());
                                        // 其他IO异常，可能是临时的，不立即移除会话
                                    }
                                }
                            }
                        } catch (Exception e) {
                            logger.error("处理视频数据异常, 会话: {}, 通道: {}, 错误: {}", sessionId, channel, e.getMessage(), e);
                        }
                    } else {
                        // 无数据可发送，可能是预览尚未启动或已停止
                        // 不做特殊处理，等待下一次调度
                    }
                } catch (Exception e) {
                    logger.error("处理会话 {} 的视频帧异常: {}", sessionId, e.getMessage(), e);
                }
            }
            
            // 移除需要关闭的会话
            for (Map.Entry<String, Integer> entry : sessionsToRemove.entrySet()) {
                String sessionId = entry.getKey();
                Integer channel = entry.getValue();
                
                try {
                    WebSocketSession session = activeSessions.get(sessionId);
                    if (session != null && session.isOpen()) {
                        session.close();
                    }
                } catch (Exception e) {
                    logger.warn("关闭会话 {} 异常: {}", sessionId, e.getMessage());
                }
                
                // 清理会话相关数据
                activeSessions.remove(sessionId);
                sessionChannelMap.remove(sessionId);
                sessionFirstFrameSent.remove(sessionId);
                
                // 更新通道活动会话计数
                if (channel != null && channel > 0) {
                    int activeCount = channelActiveSessionCount.getOrDefault(channel, 1);
                    activeCount = Math.max(0, activeCount - 1);
                    
                    if (activeCount == 0) {
                        // 如果通道没有活动会话了，停止预览
                        webRTCStreamService.stopChannelPreview(channel);
                        channelActiveSessionCount.remove(channel);
                        logger.info("通道 {} 没有活动会话，已停止预览", channel);
                    } else {
                        // 更新计数
                        channelActiveSessionCount.put(channel, activeCount);
                        logger.info("通道 {} 当前活动会话数: {}", channel, activeCount);
                    }
                }
            }
        } catch (Exception e) {
            logger.error("发送视频帧任务异常: {}", e.getMessage(), e);
        }
    }
    
    /**
     * 查找会话
     */
    private WebSocketSession findSession(String sessionId) {
        // 使用ConcurrentHashMap存储会话
        return activeSessions.get(sessionId);
    }

    /**
     * 验证MPEG-TS格式
     * @param data 待验证的数据
     * @return true if it's a valid MPEG-TS, false otherwise
     */
    private boolean validateMpegTSFormat(byte[] data) {
        final int TS_PACKET_SIZE = 188; // MPEG-TS包大小
        final byte SYNC_BYTE = 0x47;    // MPEG-TS同步字节
        
        // 数据太小，不可能是有效的MPEG-TS
        if (data == null || data.length < TS_PACKET_SIZE) {
            logger.warn("数据太小，无法验证MPEG-TS格式: {} 字节", data != null ? data.length : 0);
            return false;
        }
        
        // 检查第一个字节是否为同步字节(0x47)
        if (data[0] != SYNC_BYTE) {
            logger.warn("数据不是MPEG-TS格式: 第一个字节 0x{} 不是同步字节 0x47", 
                String.format("%02X", data[0] & 0xFF));
            
            // 记录前16字节用于调试
            StringBuilder hexData = new StringBuilder();
            for (int i = 0; i < Math.min(16, data.length); i++) {
                hexData.append(String.format("%02X ", data[i] & 0xFF));
            }
            logger.warn("数据前16字节: {}", hexData.toString());
            return false;
        }
        
        // 检查每个188字节包的起始是否为同步字节
        int validPackets = 0;
        int totalPackets = 0;
        
        for (int i = 0; i < data.length; i += TS_PACKET_SIZE) {
            if (i + TS_PACKET_SIZE <= data.length) {
                totalPackets++;
                if (data[i] == SYNC_BYTE) {
                    validPackets++;
                }
            }
        }
        
        // 计算有效包比例
        double validRatio = totalPackets > 0 ? (double) validPackets / totalPackets : 0;
        
        // 如果至少有70%的包是有效的，认为是有效的MPEG-TS
        boolean isValid = validPackets >= 3 && validRatio >= 0.7;
        
        if (!isValid) {
            logger.warn("MPEG-TS数据有效性检查: {}/{} 有效包 ({}%)", 
                validPackets, totalPackets, String.format("%.1f", validRatio * 100));
        } else if (validPackets < totalPackets) {
            logger.info("MPEG-TS数据部分有效: {}/{} 有效包 ({}%)", 
                validPackets, totalPackets, String.format("%.1f", validRatio * 100));
        }
        
        return isValid;
    }

    /**
     * 强制修复MPEG-TS数据，确保每个包都以0x47开头
     * @param data 待修复的数据
     * @return 修复后的数据
     */
    private byte[] forceFixMpegTSData(byte[] data) {
        if (data == null || data.length == 0) {
            return new byte[0];
        }

        // 创建一个新的字节数组，长度与原始数据相同
        byte[] fixedData = new byte[data.length];
        System.arraycopy(data, 0, fixedData, 0, data.length);

        // 遍历数据，确保每个188字节包的起始都是0x47
        final int TS_PACKET_SIZE = 188;
        for (int i = 0; i < fixedData.length; i += TS_PACKET_SIZE) {
            if (i + TS_PACKET_SIZE <= fixedData.length) {
                // 如果当前包的起始不是0x47，则将其替换为0x47
                if (fixedData[i] != 0x47) {
                    fixedData[i] = 0x47;
                    logger.debug("修复MPEG-TS数据: 将位置 {} 的0x{} 替换为 0x47", i, String.format("%02X", fixedData[i] & 0xFF));
                }
            }
        }
        return fixedData;
    }
} 