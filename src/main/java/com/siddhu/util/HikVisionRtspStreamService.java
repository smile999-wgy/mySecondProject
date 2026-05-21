package com.siddhu.util;

import com.siddhu.sdk.HCNetSDK;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.sun.jna.Pointer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 海康视频流转RTSP服务
 * 将SDK获取的H.264视频流通过FFmpeg转换为RTSP流
 */
@Component
public class HikVisionRtspStreamService {
    private static final Logger logger = LoggerFactory.getLogger(HikVisionRtspStreamService.class);
    
    @Value("${rtsp.server.address:127.0.0.1}")
    private String rtspServerAddress;
    
    @Value("${rtsp.server.port:8554}")
    private int rtspServerPort;
    
    @Value("${rtsp.stream.path.prefix:/live}")
    private String rtspPathPrefix;
    
    @Value("${ffmpeg.path:ffmpeg}")
    private String ffmpegPath;
    
    @Autowired
    private HCNetSDKUtil hcNetSDKUtil;
    
    // 存储通道对应的FFmpeg进程
    private final Map<Integer, Process> ffmpegProcesses = new ConcurrentHashMap<>();
    
    // 存储通道对应的输出流
    private final Map<Integer, OutputStream> outputStreams = new ConcurrentHashMap<>();
    
    // 存储通道的预览句柄
    private final Map<Integer, Integer> previewHandles = new ConcurrentHashMap<>();
    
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
                
                // 获取输出流
                OutputStream outputStream = outputStreams.get(channel);
                if (outputStream == null) {
                    return;
                }
                
                // 获取或创建数据计数器
                AtomicLong dataReceivedCount = dataReceivedCounts.computeIfAbsent(channel, k -> new AtomicLong(0));
                AtomicLong frameCounter = frameCounters.computeIfAbsent(channel, k -> new AtomicLong(0));
                
                switch (dwDataType) {
                    case HCNetSDK.NET_DVR_SYSHEAD: // 系统头数据
                        if (dwBufSize > 0) {
                            logger.info("RTSP模式接收到系统头数据，通道：{}，长度：{}", channel, dwBufSize);
                            
                            // 写入系统头数据到FFmpeg
                            byte[] headBuffer = new byte[dwBufSize];
                            pBuffer.read(0, headBuffer, 0, dwBufSize);
                            try {
                                outputStream.write(headBuffer);
                                outputStream.flush();
                                
                                // 更新统计信息
                                dataReceivedCount.addAndGet(dwBufSize);
                            } catch (IOException e) {
                                logger.error("写入系统头数据异常，通道：{}", channel, e);
                            }
                        }
                        break;
                        
                    case HCNetSDK.NET_DVR_STREAMDATA: // 流数据
                        if (dwBufSize > 0) {
                            // 更新帧计数器
                            long frames = frameCounter.incrementAndGet();
                            
                            // 每100帧记录一次日志
                            if (frames % 100 == 0) {
                                logger.debug("RTSP模式: 通道 {} 已接收 {} 帧数据，当前帧大小：{} 字节", 
                                    channel, frames, dwBufSize);
                            }
                            
                            // 写入流数据到FFmpeg
                            byte[] dataBuffer = new byte[dwBufSize];
                            pBuffer.read(0, dataBuffer, 0, dwBufSize);
                            try {
                                outputStream.write(dataBuffer);
                                outputStream.flush();
                                
                                // 更新统计信息
                                dataReceivedCount.addAndGet(dwBufSize);
                            } catch (IOException e) {
                                logger.error("写入流数据异常，通道：{}", channel, e);
                            }
                        }
                        break;
                        
                    default:
                        break;
                }
            } catch (Exception e) {
                logger.error("RTSP模式实时数据处理异常", e);
            }
        }
    };
    
    /**
     * 启动指定通道的视频流转RTSP服务
     * @param deviceIp 设备IP
     * @param channel 通道号
     * @param streamType 码流类型，0-主码流，1-子码流
     * @return RTSP流地址，失败返回null
     */
    public String startRtspStream(String deviceIp, int channel, int streamType) {
        try {
            logger.info("开始启动通道 {} 的RTSP流服务", channel);
            
            // 先停止可能存在的预览
            stopRtspStream(channel);
            
            // 创建RTSP流路径
            String streamName = "camera_" + channel;
            String rtspUrl = "rtsp://" + rtspServerAddress + ":" + rtspServerPort + rtspPathPrefix + "/" + streamName;
            
            // 启动FFmpeg进程
            ProcessBuilder builder = new ProcessBuilder(
                ffmpegPath,
                "-i", "-",                 // 从标准输入读取数据
                "-c:v", "copy",            // 视频编解码器使用复制模式
                "-f", "rtsp",              // 输出格式为RTSP
                "-rtsp_transport", "tcp",  // 使用TCP传输
                "-user_agent", "FFmpeg",   // 设置用户代理
                rtspUrl                    // RTSP流的输出地址
            );

            builder.redirectErrorStream(true); // 将错误输出重定向到标准输出
            Process process = builder.start();
            
            // 存储FFmpeg进程
            ffmpegProcesses.put(channel, process);
            
            // 获取进程的输出流
            OutputStream outputStream = process.getOutputStream();
            outputStreams.put(channel, outputStream);
            
            // 重置统计数据
            dataReceivedCounts.put(channel, new AtomicLong(0));
            frameCounters.put(channel, new AtomicLong(0));
            
            // 启动线程读取FFmpeg输出
            startFfmpegOutputReader(process, channel);
            
            // 开始预览
            int userId = hcNetSDKUtil.getUserId(deviceIp);
            if (userId == -1) {
                logger.error("获取用户ID失败，IP：{}", deviceIp);
                cleanupResources(channel);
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
                logger.info("RTSP模式开始预览成功，IP：{}，通道：{}，预览句柄：{}", deviceIp, channel, previewHandle);
                logger.info("RTSP流地址：{}", rtspUrl);
                return rtspUrl;
            } else {
                int errorCode = hcNetSDKUtil.getHCNetSDK().NET_DVR_GetLastError();
                logger.error("RTSP模式开始预览失败，IP：{}，通道：{}，错误码：{}", deviceIp, channel, errorCode);
                cleanupResources(channel);
                return null;
            }
        } catch (Exception e) {
            logger.error("启动RTSP流服务异常", e);
            cleanupResources(channel);
            return null;
        }
    }
    
    /**
     * 停止指定通道的RTSP流服务
     * @param channel 通道号
     * @return 是否成功
     */
    public boolean stopRtspStream(int channel) {
        try {
            logger.info("停止通道 {} 的RTSP流服务", channel);
            
            // 停止预览
            Integer previewHandle = previewHandles.get(channel);
            if (previewHandle != null && previewHandle != -1) {
                boolean result = hcNetSDKUtil.getHCNetSDK().NET_DVR_StopRealPlay(previewHandle);
                
                // 获取统计数据用于日志记录
                AtomicLong dataReceivedCount = dataReceivedCounts.get(channel);
                AtomicLong frameCounter = frameCounters.get(channel);
                
                logger.info("RTSP模式停止预览，通道：{}，结果：{}，共接收数据：{} 字节，共接收帧数：{}", 
                    channel, 
                    result ? "成功" : "失败",
                    (dataReceivedCount != null ? dataReceivedCount.get() : 0),
                    (frameCounter != null ? frameCounter.get() : 0));
                
                previewHandles.remove(channel);
            }
            
            // 清理资源
            cleanupResources(channel);
            
            return true;
        } catch (Exception e) {
            logger.error("停止RTSP流服务异常", e);
            return false;
        }
    }
    
    /**
     * 清理资源
     */
    private void cleanupResources(int channel) {
        try {
            // 关闭输出流
            OutputStream outputStream = outputStreams.remove(channel);
            if (outputStream != null) {
                try {
                    outputStream.close();
                } catch (IOException e) {
                    logger.error("关闭输出流异常", e);
                }
            }
            
            // 销毁FFmpeg进程
            Process process = ffmpegProcesses.remove(channel);
            if (process != null) {
                process.destroy();
            }
            
            // 清除统计信息
            dataReceivedCounts.remove(channel);
            frameCounters.remove(channel);
            
            logger.info("通道 {} 的资源清理完成", channel);
        } catch (Exception e) {
            logger.error("清理资源异常", e);
        }
    }
    
    /**
     * 启动线程读取FFmpeg输出
     */
    private void startFfmpegOutputReader(Process process, int channel) {
        new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    logger.debug("FFmpeg输出(通道 {}): {}", channel, line);
                }
            } catch (IOException e) {
                // 进程已结束或被终止
                logger.debug("FFmpeg输出读取终止(通道 {})", channel);
            }
        }).start();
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
        
        Process process = ffmpegProcesses.get(channel);
        status.put("ffmpegRunning", process != null && process.isAlive());
        
        // 构建RTSP URL
        if (previewHandle != null && previewHandle != -1) {
            String streamName = "camera_" + channel;
            String rtspUrl = "rtsp://" + rtspServerAddress + ":" + rtspServerPort + rtspPathPrefix + "/" + streamName;
            status.put("rtspUrl", rtspUrl);
            
            // 构建HLS URL (假设ZLMediaKit已配置)
            String hlsUrl = "http://" + rtspServerAddress + ":8080" + rtspPathPrefix + "/" + streamName + "/index.m3u8";
            status.put("hlsUrl", hlsUrl);
        }
        
        return status;
    }
} 