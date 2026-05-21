package com.siddhu.util;

import com.siddhu.sdk.HCNetSDK;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.sun.jna.Pointer;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 海康摄像头FFmpeg集成服务
 * 将SDK获取的H.264视频流转换为RTSP和HLS流
 */
@Component
public class HikVisionFFmpegService {
    private static final Logger logger = LoggerFactory.getLogger(HikVisionFFmpegService.class);
    
    @Value("${rtsp.server.address:127.0.0.1}")
    private String rtspServerAddress;
    
    @Value("${rtsp.server.port:8554}")
    private String rtspServerPort;
    
    @Value("${rtsp.stream.path.prefix:/live}")
    private String rtspPathPrefix;
    
    @Value("${hls.server.address:127.0.0.1}")
    private String hlsServerAddress;
    
    @Value("${hls.server.port:8080}")
    private String hlsServerPort;
    
    @Value("${hls.stream.path.prefix:/live}")
    private String hlsPathPrefix;
    
    @Autowired
    private HCNetSDKUtil hcNetSDKUtil;
    
    @Autowired
    private FFmpegUtils ffmpegUtils;
    
    // 存储通道的预览句柄
    private final Map<Integer, Integer> previewHandles = new ConcurrentHashMap<>();
    
    // 存储通道的流ID
    private final Map<Integer, String> channelStreamIds = new ConcurrentHashMap<>();
    
    // 统计信息
    private final Map<Integer, AtomicLong> dataReceivedCounts = new ConcurrentHashMap<>();
    private final Map<Integer, AtomicLong> frameCounters = new ConcurrentHashMap<>();
    
    // 实时数据回调函数
    private final HCNetSDK.FRealDataCallBack realDataCallBack = new HCNetSDK.FRealDataCallBack() {
        @Override
        public void invoke(int lRealHandle, int dwDataType, Pointer pBuffer, int dwBufSize, Pointer pUser) {
            try {
                // 检查参数有效性
                if (pBuffer == null || dwBufSize <= 0) {
                    return;
                }
                
                // 获取通道号
                int channel = -1;
                for (Map.Entry<Integer, Integer> entry : previewHandles.entrySet()) {
                    if (entry.getValue() == lRealHandle) {
                        channel = entry.getKey();
                        break;
                    }
                }
                
                if (channel == -1) {
                    // 没有找到对应的通道，可能是已停止的预览
                    return;
                }
                
                // 获取流ID
                String streamId = channelStreamIds.get(channel);
                if (streamId == null) {
                    // 没有对应的流ID
                    return;
                }
                
                // 获取或创建数据计数器
                AtomicLong dataReceivedCount = dataReceivedCounts.computeIfAbsent(channel, k -> new AtomicLong(0));
                AtomicLong frameCounter = frameCounters.computeIfAbsent(channel, k -> new AtomicLong(0));
                
                switch (dwDataType) {
                    case HCNetSDK.NET_DVR_SYSHEAD: // 系统头数据
                        if (dwBufSize > 0) {
                            logger.info("接收到系统头数据，通道：{}，长度：{}", channel, dwBufSize);
                            
                            // 写入系统头数据到FFmpeg
                            byte[] headBuffer = new byte[dwBufSize];
                            pBuffer.read(0, headBuffer, 0, dwBufSize);
                            boolean result = ffmpegUtils.writeH264Data(streamId, headBuffer);
                            
                            // 更新统计信息
                            if (result) {
                                dataReceivedCount.addAndGet(dwBufSize);
                            } else {
                                logger.warn("写入系统头数据失败，通道：{}", channel);
                            }
                        }
                        break;
                        
                    case HCNetSDK.NET_DVR_STREAMDATA: // 流数据
                        if (dwBufSize > 0) {
                            // 更新帧计数器
                            long frames = frameCounter.incrementAndGet();
                            
                            // 每100帧记录一次日志
                            if (frames % 100 == 0) {
                                logger.debug("通道 {} 已接收 {} 帧数据，当前帧大小：{} 字节", 
                                    channel, frames, dwBufSize);
                            }
                            
                            // 写入流数据到FFmpeg
                            byte[] dataBuffer = new byte[dwBufSize];
                            pBuffer.read(0, dataBuffer, 0, dwBufSize);
                            boolean result = ffmpegUtils.writeH264Data(streamId, dataBuffer);
                            
                            // 更新统计信息
                            if (result) {
                                dataReceivedCount.addAndGet(dwBufSize);
                            }
                        }
                        break;
                        
                    default:
                        break;
                }
            } catch (Exception e) {
                logger.error("实时数据处理异常", e);
            }
        }
    };
    
    /**
     * 启动指定通道的视频流服务
     * @param deviceIp 设备IP
     * @param channel 通道号
     * @param streamType 码流类型，0-主码流，1-子码流
     * @return 包含RTSP和HLS URL的Map，失败返回null
     */
    public Map<String, String> startVideoStream(String deviceIp, int channel, int streamType) {
        try {
            logger.info("开始启动通道 {} 的视频流服务", channel);
            
            // 先停止可能存在的预览
            stopVideoStream(channel);
            
            // 创建流ID
            String streamId = "camera_" + channel;
            
            // 创建RTSP流路径
            String streamPath = rtspPathPrefix + "/" + streamId;
            
            // 启动FFmpeg进程
            String rtspUrl = ffmpegUtils.startH264ToRtsp(streamId, rtspServerAddress, Integer.parseInt(rtspServerPort), streamPath);
            
            if (rtspUrl == null) {
                logger.error("启动H264转RTSP失败，通道：{}", channel);
                return null;
            }
            
            // 存储流ID
            channelStreamIds.put(channel, streamId);
            
            // 重置统计数据
            dataReceivedCounts.put(channel, new AtomicLong(0));
            frameCounters.put(channel, new AtomicLong(0));
            
            // 开始预览
            int userId = hcNetSDKUtil.getUserId(deviceIp);
            if (userId == -1) {
                logger.error("获取用户ID失败，IP：{}", deviceIp);
                ffmpegUtils.stopFFmpeg(streamId);
                channelStreamIds.remove(channel);
                return null;
            }
            
            // 创建预览参数
            HCNetSDK.NET_DVR_PREVIEWINFO previewInfo = new HCNetSDK.NET_DVR_PREVIEWINFO();
            previewInfo.lChannel = channel;
            previewInfo.dwStreamType = streamType;
            previewInfo.bBlocked = 1; // 阻塞模式
            previewInfo.hPlayWnd = null; // 不使用窗口播放
            
            // 开始预览
            int previewHandle = hcNetSDKUtil.getHCNetSDK().NET_DVR_RealPlay_V40(userId, previewInfo, realDataCallBack, null);
            if (previewHandle != -1) {
                previewHandles.put(channel, previewHandle);
                logger.info("开始预览成功，IP：{}，通道：{}，预览句柄：{}", deviceIp, channel, previewHandle);
                
                // 构建HLS URL
                String hlsUrl = "http://" + hlsServerAddress + ":" + hlsServerPort + hlsPathPrefix + "/" + streamId + "/index.m3u8";
                
                // 返回URL
                Map<String, String> urls = new ConcurrentHashMap<>();
                urls.put("rtspUrl", rtspUrl);
                urls.put("hlsUrl", hlsUrl);
                
                logger.info("视频流服务启动成功，RTSP URL：{}，HLS URL：{}", rtspUrl, hlsUrl);
                
                return urls;
            } else {
                int errorCode = hcNetSDKUtil.getHCNetSDK().NET_DVR_GetLastError();
                logger.error("开始预览失败，IP：{}，通道：{}，错误码：{}", deviceIp, channel, errorCode);
                ffmpegUtils.stopFFmpeg(streamId);
                channelStreamIds.remove(channel);
                return null;
            }
        } catch (Exception e) {
            logger.error("启动视频流服务异常", e);
            // 清理资源
            cleanupResources(channel);
            return null;
        }
    }
    
    /**
     * 启动指定通道的HLS服务
     * @param rtspUrl 已有的RTSP URL
     * @param outputDir 输出目录
     * @return HLS URL
     */
    public String startHlsService(String rtspUrl, String outputDir) {
        try {
            // 从RTSP URL提取流ID
            String streamId = extractStreamId(rtspUrl);
            if (streamId == null) {
                logger.error("无法从RTSP URL提取流ID: {}", rtspUrl);
                return null;
            }
            
            // 启动RTSP转HLS
            ffmpegUtils.startRtspToHls(rtspUrl, outputDir);
            
            // 构建HLS URL
            String hlsUrl = "http://" + hlsServerAddress + ":" + hlsServerPort + hlsPathPrefix + "/" + streamId + "/index.m3u8";
            logger.info("HLS服务启动成功，HLS URL：{}", hlsUrl);
            
            return hlsUrl;
        } catch (IOException e) {
            logger.error("启动HLS服务异常", e);
            return null;
        }
    }
    
    /**
     * 停止指定通道的视频流服务
     * @param channel 通道号
     * @return 是否成功
     */
    public boolean stopVideoStream(int channel) {
        try {
            logger.info("停止通道 {} 的视频流服务", channel);
            
            // 停止预览
            Integer previewHandle = previewHandles.get(channel);
            if (previewHandle != null && previewHandle != -1) {
                boolean result = hcNetSDKUtil.getHCNetSDK().NET_DVR_StopRealPlay(previewHandle);
                
                // 获取统计数据用于日志记录
                AtomicLong dataReceivedCount = dataReceivedCounts.get(channel);
                AtomicLong frameCounter = frameCounters.get(channel);
                
                logger.info("停止预览，通道：{}，结果：{}，共接收数据：{} 字节，共接收帧数：{}", 
                    channel, 
                    result ? "成功" : "失败",
                    (dataReceivedCount != null ? dataReceivedCount.get() : 0),
                    (frameCounter != null ? frameCounter.get() : 0));
                
                previewHandles.remove(channel);
            }
            
            // 停止FFmpeg进程
            String streamId = channelStreamIds.remove(channel);
            if (streamId != null) {
                ffmpegUtils.stopFFmpeg(streamId);
                logger.info("已停止FFmpeg进程，流ID：{}", streamId);
            }
            
            // 清理资源
            cleanupResources(channel);
            
            return true;
        } catch (Exception e) {
            logger.error("停止视频流服务异常", e);
            return false;
        }
    }
    
    /**
     * 清理资源
     */
    private void cleanupResources(int channel) {
        try {
            // 清除统计信息
            dataReceivedCounts.remove(channel);
            frameCounters.remove(channel);
            
            logger.info("通道 {} 的资源清理完成", channel);
        } catch (Exception e) {
            logger.error("清理资源异常", e);
        }
    }
    
    /**
     * 从RTSP URL提取流ID
     */
    private String extractStreamId(String rtspUrl) {
        try {
            // 示例URL: rtsp://127.0.0.1:8554/live/camera_1
            String[] parts = rtspUrl.split("/");
            return parts[parts.length - 1];
        } catch (Exception e) {
            logger.error("从RTSP URL提取流ID异常", e);
            return null;
        }
    }
    
    /**
     * 获取通道状态信息
     */
    public Map<String, Object> getChannelStatus(int channel) {
        Map<String, Object> status = new ConcurrentHashMap<>();
        
        Integer previewHandle = previewHandles.get(channel);
        status.put("active", previewHandle != null && previewHandle != -1);
        
        AtomicLong dataReceived = dataReceivedCounts.get(channel);
        status.put("bytesReceived", dataReceived != null ? dataReceived.get() : 0);
        
        AtomicLong frames = frameCounters.get(channel);
        status.put("framesReceived", frames != null ? frames.get() : 0);
        
        String streamId = channelStreamIds.get(channel);
        status.put("streamId", streamId);
        
        // 构建URL
        if (streamId != null) {
            String rtspUrl = "rtsp://" + rtspServerAddress + ":" + rtspServerPort + rtspPathPrefix + "/" + streamId;
            status.put("rtspUrl", rtspUrl);
            
            String hlsUrl = "http://" + hlsServerAddress + ":" + hlsServerPort + hlsPathPrefix + "/" + streamId + "/index.m3u8";
            status.put("hlsUrl", hlsUrl);
        }
        
        return status;
    }
    
    /**
     * 停止所有视频流
     */
    @PreDestroy
    public void stopAllStreams() {
        logger.info("正在停止所有视频流...");
        
        // 复制键集以避免并发修改异常
        int[] channels = previewHandles.keySet().stream().mapToInt(Integer::intValue).toArray();
        
        // 停止每个通道
        for (int channel : channels) {
            stopVideoStream(channel);
        }
        
        // 停止所有FFmpeg进程
        ffmpegUtils.stopAllFFmpeg();
        
        logger.info("所有视频流已停止");
    }
} 