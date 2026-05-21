package com.siddhu.util;

import com.siddhu.sdk.HCNetSDK;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import com.sun.jna.Pointer;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.TimeUnit;

/**
 * WebRTC视频流服务
 * 用于将海康SDK实时视频流转换为WebRTC流，实现低延迟实时预览
 */
@Component
public class WebRTCStreamService {
    private static final Logger logger = LoggerFactory.getLogger(WebRTCStreamService.class);
    
    // 存储每个通道的流数据
    private final Map<Integer, ByteArrayOutputStream> streamBuffers = new ConcurrentHashMap<>();
    
    // 存储通道预览句柄
    private final Map<Integer, Integer> previewHandles = new ConcurrentHashMap<>();
    
    // 用于同步访问缓冲区的锁
    private final Map<Integer, ReentrantLock> bufferLocks = new ConcurrentHashMap<>();
    
    // 用于跟踪各通道的数据统计
    private final Map<Integer, AtomicLong> dataReceivedCounts = new ConcurrentHashMap<>();
    private final Map<Integer, AtomicLong> frameCounters = new ConcurrentHashMap<>();
    
    // SDK实例
    private final HCNetSDKUtil hcNetSDKUtil;
    
    // SDK实例
    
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
                
                // 获取或创建该通道的锁
                ReentrantLock lock = bufferLocks.computeIfAbsent(channel, k -> new ReentrantLock());
                
                // 获取或创建该通道的缓冲区
                ByteArrayOutputStream buffer = streamBuffers.get(channel);
                if (buffer == null) {
                    // 创建新缓冲区
                    buffer = new ByteArrayOutputStream();
                    streamBuffers.put(channel, buffer);
                }
                
                // 获取或创建数据计数器
                AtomicLong dataReceivedCount = dataReceivedCounts.computeIfAbsent(channel, k -> new AtomicLong(0));
                AtomicLong frameCounter = frameCounters.computeIfAbsent(channel, k -> new AtomicLong(0));
                
                switch (dwDataType) {
                    case HCNetSDK.NET_DVR_SYSHEAD: // 系统头数据
                        if (dwBufSize > 0) {
                            logger.info("WebRTC模式接收到系统头数据，通道：{}，长度：{}", channel, dwBufSize);
                            
                            // 清空缓冲区并写入系统头
                            try {
                                if (lock.tryLock(100, TimeUnit.MILLISECONDS)) {
                                    try {
                                        buffer.reset();
                                        byte[] headBuffer = new byte[dwBufSize];
                                        pBuffer.read(0, headBuffer, 0, dwBufSize);
                                        buffer.write(headBuffer, 0, dwBufSize);
                                        
                                        // 更新统计信息
                                        dataReceivedCount.addAndGet(dwBufSize);
                                    } finally {
                                        lock.unlock();
                                    }
                                }
                            } catch (InterruptedException e) {
                                logger.warn("尝试获取锁时被中断，通道：{}", channel);
                                Thread.currentThread().interrupt();
                            }
                        }
                        break;
                        
                    case HCNetSDK.NET_DVR_STREAMDATA: // 流数据
                        if (dwBufSize > 0) {
                            // 更新帧计数器
                            long frames = frameCounter.incrementAndGet();
                            
                            // 每100帧记录一次日志
                            if (frames % 100 == 0) {
                                logger.debug("通道 {} 已接收 {} 帧数据，当前帧大小：{} 字节", channel, frames, dwBufSize);
                            }
                            
                            // 写入流数据
                            try {
                                if (lock.tryLock(100, TimeUnit.MILLISECONDS)) {
                                    try {
                                        byte[] dataBuffer = new byte[dwBufSize];
                                        pBuffer.read(0, dataBuffer, 0, dwBufSize);
                                        buffer.write(dataBuffer, 0, dwBufSize);
                                        
                                        // 更新统计信息
                                        dataReceivedCount.addAndGet(dwBufSize);
                                        
                                        // 如果缓冲区太大，清空一部分
                                        if (buffer.size() > 1024 * 1024) { // 1MB
                                            byte[] data = buffer.toByteArray();
                                            buffer.reset();
                                            // 保留最后512KB的数据
                                            if (data.length > 512 * 1024) {
                                                buffer.write(data, data.length - 512 * 1024, 512 * 1024);
                                            } else {
                                                buffer.write(data, 0, data.length);
                                            }
                                        }
                                    } finally {
                                        lock.unlock();
                                    }
                                }
                            } catch (InterruptedException e) {
                                logger.warn("尝试获取锁时被中断，通道：{}", channel);
                                Thread.currentThread().interrupt();
                            }
                        }
                        break;
                        
                    default:
                        break;
                }
            } catch (Exception e) {
                logger.error("WebRTC模式实时数据处理异常", e);
            }
        }
    };
    
    public WebRTCStreamService(HCNetSDKUtil hcNetSDKUtil) {
        this.hcNetSDKUtil = hcNetSDKUtil;
        logger.info("WebRTCStreamService初始化...");
        
        logger.info("WebRTCStreamService初始化完成");
    }
    
    /**
     * 开始通道预览
     * @param ip 设备IP
     * @param channel 通道号
     * @param streamType 码流类型
     * @return 预览句柄，-1表示失败
     */
    public int startChannelPreview(String ip, int channel, int streamType) {
        try {
            logger.info("开始预览通道 {}，IP：{}，码流类型：{}", channel, ip, streamType);
            
            // 先停止可能存在的预览
            stopChannelPreview(channel);
            
            // 创建一个空的ByteArrayOutputStream用于存储视频数据
            streamBuffers.put(channel, new ByteArrayOutputStream());
            bufferLocks.put(channel, new ReentrantLock());
            
            // 重置统计数据
            dataReceivedCounts.put(channel, new AtomicLong(0));
            frameCounters.put(channel, new AtomicLong(0));
            
            // 获取用户ID
            int userId = hcNetSDKUtil.getUserId(ip);
            if (userId == -1) {
                logger.error("获取用户ID失败，IP：{}", ip);
                return -1;
            }
            
            // 创建预览参数
            HCNetSDK.NET_DVR_CLIENTINFO clientInfo = new HCNetSDK.NET_DVR_CLIENTINFO();
            clientInfo.lChannel = channel;
            clientInfo.hPlayWnd = null;  // 不使用窗口播放
            clientInfo.lLinkMode = 0;    // TCP模式
            clientInfo.bBlocked = 1;     // 阻塞模式
            
            // 开始预览
            int previewHandle = hcNetSDKUtil.getHCNetSDK().NET_DVR_RealPlay_V30(userId, clientInfo, this.realDataCallBack, null, true);
            if (previewHandle != -1) {
                previewHandles.put(channel, previewHandle);
                logger.info("WebRTC模式开始预览成功，IP：{}，通道：{}，预览句柄：{}", ip, channel, previewHandle);
                return previewHandle;
            } else {
                int errorCode = hcNetSDKUtil.getHCNetSDK().NET_DVR_GetLastError();
                logger.error("WebRTC模式开始预览失败，IP：{}，通道：{}，错误码：{}", ip, channel, errorCode);
                return -1;
            }
        } catch (Exception e) {
            logger.error("WebRTC模式开始预览异常", e);
            return -1;
        }
    }
    
    /**
     * 停止通道预览
     * @param channel 通道号
     * @return 是否成功
     */
    public boolean stopChannelPreview(int channel) {
        try {
            Integer previewHandle = previewHandles.get(channel);
            if (previewHandle != null && previewHandle != -1) {
                boolean result = hcNetSDKUtil.getHCNetSDK().NET_DVR_StopRealPlay(previewHandle);
                if (result) {
                    // 获取统计数据用于日志记录
                    AtomicLong dataReceivedCount = dataReceivedCounts.get(channel);
                    AtomicLong frameCounter = frameCounters.get(channel);
                    
                    // 清理资源
                    previewHandles.remove(channel);
                    streamBuffers.remove(channel);
                    bufferLocks.remove(channel);
                    
                    // 打印统计信息
                    logger.info("WebRTC模式停止预览成功，通道：{}，共接收数据：{} 字节，共接收帧数：{}", 
                                channel, 
                                (dataReceivedCount != null ? dataReceivedCount.get() : 0),
                                (frameCounter != null ? frameCounter.get() : 0));
                    
                    // 移除统计数据
                    dataReceivedCounts.remove(channel);
                    frameCounters.remove(channel);
                    
                    return true;
                } else {
                    int errorCode = hcNetSDKUtil.getHCNetSDK().NET_DVR_GetLastError();
                    logger.error("WebRTC模式停止预览失败，通道：{}，错误码：{}", channel, errorCode);
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            logger.error("WebRTC模式停止预览异常", e);
            return false;
        }
    }
    
    /**
     * 获取通道视频数据
     * @param channel 通道号
     * @return 视频数据
     */
    public byte[] getChannelVideoData(int channel) {
        ByteArrayOutputStream buffer = streamBuffers.get(channel);
        ReentrantLock lock = bufferLocks.get(channel);
        
        if (buffer != null && lock != null) {
            try {
                // 使用tryLock避免长时间阻塞
                if (lock.tryLock(100, TimeUnit.MILLISECONDS)) {
                    try {
                        byte[] data = buffer.toByteArray();
                        
                        // 只有当有数据时才重置缓冲区
                        if (data.length > 0) {
                            buffer.reset();
                            

                            
                            // 记录获取到数据的日志
                            AtomicLong frameCounter = frameCounters.get(channel);
                            if (frameCounter != null && frameCounter.get() % 100 == 0) {
                                logger.debug("获取通道 {} 视频数据，大小：{} 字节", channel, data.length);
                            }
                        }
                        return data;
                    } finally {
                        lock.unlock();
                    }
                } else {
                    // 无法获取锁，返回空数据
                    logger.debug("通道 {} 获取锁超时", channel);
                    return new byte[0];
                }
            } catch (InterruptedException e) {
                logger.warn("尝试获取通道 {} 锁时被中断", channel);
                Thread.currentThread().interrupt();
                return new byte[0];
            }
        }
        return new byte[0];
    }
    
    /**
     * 获取通道状态
     * @param channel 通道号
     * @return 状态信息
     */
    public Map<String, Object> getChannelStatus(int channel) {
        Map<String, Object> status = new HashMap<>();
        Integer previewHandle = previewHandles.get(channel);
        ByteArrayOutputStream buffer = streamBuffers.get(channel);
        AtomicLong dataReceivedCount = dataReceivedCounts.get(channel);
        AtomicLong frameCounter = frameCounters.get(channel);
        
        status.put("isActive", previewHandle != null && previewHandle != -1);
        status.put("previewHandle", previewHandle != null ? previewHandle : -1);
        status.put("bufferSize", buffer != null ? buffer.size() : 0);
        status.put("totalDataReceived", dataReceivedCount != null ? dataReceivedCount.get() : 0);
        status.put("totalFrames", frameCounter != null ? frameCounter.get() : 0);
        
        return status;
    }
} 