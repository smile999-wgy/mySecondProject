package com.siddhu.util;

import com.siddhu.sdk.HCNetSDK;
import com.sun.jna.Native;
import com.sun.jna.NativeLong;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.IntByReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 海康威视SDK工具类
 * 封装了SDK的初始化、登录、预览、回放等操作
 */
@Component
public class HCNetSDKUtil {
    private static final Logger logger = LoggerFactory.getLogger(HCNetSDKUtil.class);
    
    // SDK实例
    private static HCNetSDK hCNetSDK = null;
    
    // 用户ID映射表，key为IP，value为用户ID
    private static Map<String, Integer> userIdMap = new HashMap<>();
    
    // 预览句柄映射表，key为通道号，value为预览句柄
    private static Map<Integer, Integer> previewHandleMap = new HashMap<>();
    
    // 回放句柄映射表，key为通道号，value为回放句柄
    private static Map<Integer, Integer> playbackHandleMap = new HashMap<>();
    
    // 是否已初始化
    private static AtomicBoolean initialized = new AtomicBoolean(false);
    
    // 实时流数据回调函数
    private HCNetSDK.FRealDataCallBack realDataCallBack = null;
    
    // 回放数据回调函数
    private HCNetSDK.FPlayDataCallBack playDataCallBack = null;
    
    // 输出文件流
    private FileOutputStream outputStream = null;
    
    /**
     * 初始化SDK
     */
    @PostConstruct
    public void init() {
        if (initialized.get()) {
            return;
        }
        
        try {
            // 获取SDK库路径
            String libraryPath = getLibraryPath();
            logger.info("开始加载SDK库，路径：{}", libraryPath);
            
            // 检查文件是否存在
            File dllFile = new File(libraryPath);
            if (!dllFile.exists()) {
                logger.error("SDK库文件不存在：{}", libraryPath);
                
                // 尝试使用备用路径
                String backupPath = "D:\\software\\sdk\\HCNetSDK.dll";
                logger.info("尝试使用备用路径：{}", backupPath);
                dllFile = new File(backupPath);
                if (dllFile.exists()) {
                    libraryPath = backupPath;
                } else {
                    logger.error("备用路径文件也不存在：{}", backupPath);
                    return;
                }
            }
            
            // 加载SDK库
            logger.info("正在加载SDK库：{}", libraryPath);
            hCNetSDK = (HCNetSDK) Native.load(libraryPath, HCNetSDK.class);
            logger.info("SDK库加载成功");
            
            // 初始化SDK
            boolean initSuc = hCNetSDK.NET_DVR_Init();
            if (!initSuc) {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("初始化SDK失败，错误码：{}", errorCode);
                return;
            }
            
            initialized.set(true);
            logger.info("初始化SDK成功");
            
            // 初始化回调函数
            initCallbacks();
        } catch (UnsatisfiedLinkError e) {
            logger.error("SDK库加载失败，无法找到指定的DLL文件", e);
        } catch (Exception e) {
            logger.error("初始化SDK异常", e);
        }
    }
    
    /**
     * 获取库路径
     */
    private String getLibraryPath() {
        try {
            // 优先使用HCNetDeviceConUtil中定义的路径
            if (HCNetDeviceConUtil.loadLibrary != null) {
                logger.info("使用HCNetDeviceConUtil中定义的SDK路径: {}", HCNetDeviceConUtil.loadLibrary);
                return HCNetDeviceConUtil.loadLibrary;
            }
            
            // 尝试从类路径加载
            java.net.URL url = getClass().getClassLoader().getResource("sdk/HCNetSDK.dll");
            if (url != null) {
                String path = url.getPath().replaceAll("%20", " ");
                // 在Windows系统下，需要去掉路径开头的斜杠
                if (path.startsWith("/") && System.getProperty("os.name").toLowerCase().contains("win")) {
                    path = path.substring(1);
                }
                path = path.replace("/", "\\");
                logger.info("从类路径加载SDK: {}", path);
                return path;
            }
            
            // 默认路径
            String defaultPath = "D:\\software\\sdk\\HCNetSDK.dll";
            logger.info("使用默认SDK路径: {}", defaultPath);
            return defaultPath;
        } catch (Exception e) {
            logger.error("获取SDK路径异常", e);
            return "D:\\software\\sdk\\HCNetSDK.dll";
        }
    }
    
    /**
     * 初始化回调函数
     */
    private void initCallbacks() {
        // 实时流数据回调
        realDataCallBack = new HCNetSDK.FRealDataCallBack() {
            @Override
            public void invoke(int lRealHandle, int dwDataType, Pointer pBuffer, int dwBufSize, Pointer pUser) {
                try {
                    switch (dwDataType) {
                        case HCNetSDK.NET_DVR_SYSHEAD: // 系统头数据
                            if (dwBufSize > 0) {
                                logger.debug("接收到系统头数据，长度：{}", dwBufSize);
                            }
                            break;
                        case HCNetSDK.NET_DVR_STREAMDATA: // 流数据
                            if (dwBufSize > 0 && outputStream != null) {
                                byte[] byteBuffer = new byte[dwBufSize];
                                pBuffer.read(0, byteBuffer, 0, dwBufSize);
                                outputStream.write(byteBuffer, 0, dwBufSize);
                            }
                            break;
                        default:
                            break;
                    }
                } catch (Exception e) {
                    logger.error("实时流数据回调异常", e);
                }
            }
        };
        
        // 回放数据回调
        playDataCallBack = new HCNetSDK.FPlayDataCallBack() {
            @Override
            public void invoke(int lPlayHandle, int dwDataType, Pointer pBuffer, int dwBufSize, Pointer pUser) {
                try {
                    switch (dwDataType) {
                        case HCNetSDK.NET_DVR_SYSHEAD: // 系统头数据
                            if (dwBufSize > 0) {
                                logger.debug("接收到回放系统头数据，长度：{}", dwBufSize);
                            }
                            break;
                        case HCNetSDK.NET_DVR_STREAMDATA: // 流数据
                            if (dwBufSize > 0 && outputStream != null) {
                                byte[] byteBuffer = new byte[dwBufSize];
                                pBuffer.read(0, byteBuffer, 0, dwBufSize);
                                outputStream.write(byteBuffer, 0, dwBufSize);
                            }
                            break;
                        default:
                            break;
                    }
                } catch (Exception e) {
                    logger.error("回放数据回调异常", e);
                }
            }
        };
    }
    
    /**
     * 释放SDK资源
     */
    @PreDestroy
    public void cleanup() {
        if (!initialized.get()) {
            return;
        }
        
        try {
            // 停止所有预览
            for (Integer previewHandle : previewHandleMap.values()) {
                if (previewHandle != null && previewHandle != -1) {
                    hCNetSDK.NET_DVR_StopRealPlay(previewHandle);
                }
            }
            previewHandleMap.clear();
            
            // 停止所有回放
            for (Integer playbackHandle : playbackHandleMap.values()) {
                if (playbackHandle != null && playbackHandle != -1) {
                    hCNetSDK.NET_DVR_StopPlayBack(playbackHandle);
                }
            }
            playbackHandleMap.clear();
            
            // 注销所有用户
            for (Integer userId : userIdMap.values()) {
                if (userId != null && userId != -1) {
                    hCNetSDK.NET_DVR_Logout(userId);
                }
            }
            userIdMap.clear();
            
            // 释放SDK资源
            hCNetSDK.NET_DVR_Cleanup();
            initialized.set(false);
            logger.info("释放SDK资源成功");
        } catch (Exception e) {
            logger.error("释放SDK资源异常", e);
        }
    }
    
    /**
     * 登录设备（V30）
     */
    public int login(String ip, int port, String username, String password) {
        if (!initialized.get()) {
            init();
        }
        if (userIdMap.containsKey(ip)) {
            return userIdMap.get(ip);
        }
        HCNetSDK.NET_DVR_DEVICEINFO_V30 deviceInfo = new HCNetSDK.NET_DVR_DEVICEINFO_V30();
        int userId = -1;
        try {
            logger.info("正在登录设备(V30)...");
            userId = hCNetSDK.NET_DVR_Login_V30(ip, (short) port, username, password, deviceInfo);
            if (userId == -1) {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("登录设备失败(V30)，IP：{}，错误码：{}", ip, errorCode);
                return -1;
            }
            logger.info("设备序列号：{}", new String(deviceInfo.sSerialNumber).trim());
            logger.info("设备通道数：{}", deviceInfo.byChanNum);
            logger.info("设备起始通道：{}", deviceInfo.byStartChan);
            logger.info("设备IP通道数：{}", deviceInfo.byIPChanNum);
        } catch (Exception e) {
            logger.error("登录设备异常(V30)", e);
            return -1;
        }
        userIdMap.put(ip, userId);
        logger.info("登录设备成功(V30)，IP：{}，用户ID：{}", ip, userId);
        return userId;
    }
    
    /**
     * 注销设备
     * @param ip 设备IP
     * @return true表示成功，false表示失败
     */
    public boolean logout(String ip) {
        if (!initialized.get() || !userIdMap.containsKey(ip)) {
            return false;
        }
        
        int userId = userIdMap.get(ip);
        boolean result = hCNetSDK.NET_DVR_Logout(userId);
        if (result) {
            userIdMap.remove(ip);
            logger.info("注销设备成功，IP：{}", ip);
        } else {
            int errorCode = hCNetSDK.NET_DVR_GetLastError();
            logger.error("注销设备失败，IP：{}，错误码：{}", ip, errorCode);
        }
        
        return result;
    }
    
    /**
     * 开始实时预览（V30）
     */
    public int startRealPlay(String ip, int channel, int streamType, String outputPath) {
        if (!initialized.get() || !userIdMap.containsKey(ip)) {
            logger.error("未初始化SDK或未登录设备，IP：{}", ip);
            return -1;
        }
        try {
            stopRealPlay(channel);
            if (outputPath != null) {
                File outputFile = new File(outputPath);
                if (!outputFile.getParentFile().exists()) {
                    outputFile.getParentFile().mkdirs();
                }
                outputStream = new FileOutputStream(outputFile);
                logger.info("打开输出文件：{}", outputPath);
            }
            HCNetSDK.NET_DVR_CLIENTINFO clientInfo = new HCNetSDK.NET_DVR_CLIENTINFO();
            clientInfo.lChannel = channel;
            clientInfo.hPlayWnd = null;
            clientInfo.lLinkMode = 0; // TCP
            clientInfo.bBlocked = 1;
            clientInfo.bPassbackRecord = 0;
            int userId = userIdMap.get(ip);
            int previewHandle = hCNetSDK.NET_DVR_RealPlay_V30(userId, clientInfo, realDataCallBack, null, true);
            if (previewHandle == -1) {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("开始预览失败(V30)，IP：{}，通道：{}，错误码：{}", ip, channel, errorCode);
                return -1;
            }
            previewHandleMap.put(channel, previewHandle);
            logger.info("开始预览成功(V30)，IP：{}，通道：{}，预览句柄：{}", ip, channel, previewHandle);
            return previewHandle;
        } catch (Exception e) {
            logger.error("开始预览异常(V30)", e);
            return -1;
        }
    }
    
    /**
     * 停止实时预览
     * @param channel 通道号
     * @return true表示成功，false表示失败
     */
    public boolean stopRealPlay(int channel) {
        if (!initialized.get() || !previewHandleMap.containsKey(channel)) {
            return false;
        }
        
        try {
            // 关闭输出文件
            if (outputStream != null) {
                outputStream.close();
                outputStream = null;
            }
            
            // 停止预览
            int previewHandle = previewHandleMap.get(channel);
            boolean result = hCNetSDK.NET_DVR_StopRealPlay(previewHandle);
            if (result) {
                previewHandleMap.remove(channel);
                logger.info("停止预览成功，通道：{}", channel);
            } else {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("停止预览失败，通道：{}，错误码：{}", channel, errorCode);
            }
            
            return result;
        } catch (Exception e) {
            logger.error("停止预览异常", e);
            return false;
        }
    }
    
    /**
     * 查找录像文件
     * @param ip 设备IP
     * @param channel 通道号
     * @param startTime 开始时间，格式：yyyy-MM-dd HH:mm:ss
     * @param endTime 结束时间，格式：yyyy-MM-dd HH:mm:ss
     * @return 录像文件列表
     */
    public Map<String, Object> findRecordFiles(String ip, int channel, String startTime, String endTime) {
        if (!initialized.get() || !userIdMap.containsKey(ip)) {
            logger.error("未初始化SDK或未登录设备，IP：{}", ip);
            return null;
        }
        
        Map<String, Object> recordFiles = new HashMap<>();
        
        try {
            // 解析时间
            String[] startTimeParts = startTime.split("[-: ]");
            String[] endTimeParts = endTime.split("[-: ]");
            
            // 查找条件
            HCNetSDK.NET_DVR_FILECOND_V40 findCond = new HCNetSDK.NET_DVR_FILECOND_V40();
            findCond.dwFileType = 0xff; // 全部类型
            findCond.dwIsLocked = 0xff; // 全部文件
            findCond.dwUseCardNo = 0; // 不使用卡号
            
            // 开始时间
            findCond.struStartTime = new HCNetSDK.NET_DVR_TIME();
            findCond.struStartTime.dwYear = Integer.parseInt(startTimeParts[0]);
            findCond.struStartTime.dwMonth = Integer.parseInt(startTimeParts[1]);
            findCond.struStartTime.dwDay = Integer.parseInt(startTimeParts[2]);
            findCond.struStartTime.dwHour = Integer.parseInt(startTimeParts[3]);
            findCond.struStartTime.dwMinute = Integer.parseInt(startTimeParts[4]);
            findCond.struStartTime.dwSecond = Integer.parseInt(startTimeParts[5]);
            
            // 结束时间
            findCond.struStopTime = new HCNetSDK.NET_DVR_TIME();
            findCond.struStopTime.dwYear = Integer.parseInt(endTimeParts[0]);
            findCond.struStopTime.dwMonth = Integer.parseInt(endTimeParts[1]);
            findCond.struStopTime.dwDay = Integer.parseInt(endTimeParts[2]);
            findCond.struStopTime.dwHour = Integer.parseInt(endTimeParts[3]);
            findCond.struStopTime.dwMinute = Integer.parseInt(endTimeParts[4]);
            findCond.struStopTime.dwSecond = Integer.parseInt(endTimeParts[5]);
            
            // 开始查找
            int userId = userIdMap.get(ip);
            int findHandle = hCNetSDK.NET_DVR_FindFile_V40(userId, findCond);
            if (findHandle == -1) {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("查找录像文件失败，IP：{}，通道：{}，错误码：{}", ip, channel, errorCode);
                return null;
            }
            
            // 循环查找
            HCNetSDK.NET_DVR_FINDDATA_V40 findData = new HCNetSDK.NET_DVR_FINDDATA_V40();
            int findResult = hCNetSDK.NET_DVR_FindNextFile_V40(findHandle, findData);
            while (findResult == HCNetSDK.NET_DVR_FILE_SUCCESS) {
                // 文件名
                String fileName = new String(findData.sFileName).trim();
                
                // 保存文件信息
                recordFiles.put(fileName, findData);
                
                // 继续查找
                findResult = hCNetSDK.NET_DVR_FindNextFile_V40(findHandle, findData);
            }
            
            // 关闭查找
            hCNetSDK.NET_DVR_FindClose_V30(findHandle);
            
            logger.info("查找录像文件成功，IP：{}，通道：{}，文件数：{}", ip, channel, recordFiles.size());
            
            return recordFiles;
        } catch (Exception e) {
            logger.error("查找录像文件异常", e);
            return null;
        }
    }
    
    /**
     * 按文件回放
     * @param ip 设备IP
     * @param channel 通道号
     * @param fileName 文件名
     * @param outputPath 输出文件路径，为null时不保存文件
     * @return 回放句柄，-1表示失败
     */
    public int startPlayBackByFile(String ip, int channel, String fileName, String outputPath) {
        if (!initialized.get() || !userIdMap.containsKey(ip)) {
            logger.error("未初始化SDK或未登录设备，IP：{}", ip);
            return -1;
        }
        
        try {
            // 停止已有回放
            stopPlayBack(channel);
            
            // 打开输出文件
            if (outputPath != null) {
                File outputFile = new File(outputPath);
                if (!outputFile.getParentFile().exists()) {
                    outputFile.getParentFile().mkdirs();
                }
                outputStream = new FileOutputStream(outputFile);
            }
            
            // 开始回放
            int userId = userIdMap.get(ip);
            int playbackHandle = hCNetSDK.NET_DVR_PlayBackByName(userId, fileName, null);
            if (playbackHandle == -1) {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("按文件回放失败，IP：{}，通道：{}，文件：{}，错误码：{}", ip, channel, fileName, errorCode);
                return -1;
            }
            
            // 控制回放
            IntByReference intRef = new IntByReference(0);
            boolean controlResult = hCNetSDK.NET_DVR_PlayBackControl(playbackHandle, HCNetSDK.NET_DVR_PLAYSTART, 0, intRef);
            if (!controlResult) {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("控制回放失败，IP：{}，通道：{}，文件：{}，错误码：{}", ip, channel, fileName, errorCode);
                hCNetSDK.NET_DVR_StopPlayBack(playbackHandle);
                return -1;
            }
            
            // 保存回放句柄
            playbackHandleMap.put(channel, playbackHandle);
            logger.info("按文件回放成功，IP：{}，通道：{}，文件：{}，回放句柄：{}", ip, channel, fileName, playbackHandle);
            
            return playbackHandle;
        } catch (Exception e) {
            logger.error("按文件回放异常", e);
            return -1;
        }
    }
    
    /**
     * 按时间回放
     * @param ip 设备IP
     * @param channel 通道号
     * @param startTime 开始时间，格式：yyyy-MM-dd HH:mm:ss
     * @param endTime 结束时间，格式：yyyy-MM-dd HH:mm:ss
     * @param outputPath 输出文件路径，为null时不保存文件
     * @return 回放句柄，-1表示失败
     */
    public int startPlayBackByTime(String ip, int channel, String startTime, String endTime, String outputPath) {
        if (!initialized.get() || !userIdMap.containsKey(ip)) {
            logger.error("未初始化SDK或未登录设备，IP：{}", ip);
            return -1;
        }
        
        try {
            // 停止已有回放
            stopPlayBack(channel);
            
            // 打开输出文件
            if (outputPath != null) {
                File outputFile = new File(outputPath);
                if (!outputFile.getParentFile().exists()) {
                    outputFile.getParentFile().mkdirs();
                }
                outputStream = new FileOutputStream(outputFile);
            }
            
            // 解析时间
            String[] startTimeParts = startTime.split("[-: ]");
            String[] endTimeParts = endTime.split("[-: ]");
            
            // 回放参数
            HCNetSDK.NET_DVR_PLAYBACK_INFO playbackInfo = new HCNetSDK.NET_DVR_PLAYBACK_INFO();
            playbackInfo.dwSize = playbackInfo.size();
            playbackInfo.hPlayWnd = null; // 不显示回放画面
            playbackInfo.byStreamType = 0; // 主码流
            playbackInfo.byPlayBackMode = 0; // 按绝对时间回放
            
            // 开始回放
            int userId = userIdMap.get(ip);
            int playbackHandle = hCNetSDK.NET_DVR_PlayBackByTime_V40(userId, playbackInfo, playDataCallBack, null);
            if (playbackHandle == -1) {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("按时间回放失败，IP：{}，通道：{}，错误码：{}", ip, channel, errorCode);
                return -1;
            }
            
            // 保存回放句柄
            playbackHandleMap.put(channel, playbackHandle);
            logger.info("按时间回放成功，IP：{}，通道：{}，回放句柄：{}", ip, channel, playbackHandle);
            
            return playbackHandle;
        } catch (Exception e) {
            logger.error("按时间回放异常", e);
            return -1;
        }
    }
    
    /**
     * 停止回放
     * @param channel 通道号
     * @return true表示成功，false表示失败
     */
    public boolean stopPlayBack(int channel) {
        if (!initialized.get() || !playbackHandleMap.containsKey(channel)) {
            return false;
        }
        
        try {
            // 关闭输出文件
            if (outputStream != null) {
                outputStream.close();
                outputStream = null;
            }
            
            // 停止回放
            int playbackHandle = playbackHandleMap.get(channel);
            boolean result = hCNetSDK.NET_DVR_StopPlayBack(playbackHandle);
            if (result) {
                playbackHandleMap.remove(channel);
                logger.info("停止回放成功，通道：{}", channel);
            } else {
                int errorCode = hCNetSDK.NET_DVR_GetLastError();
                logger.error("停止回放失败，通道：{}，错误码：{}", channel, errorCode);
            }
            
            return result;
        } catch (Exception e) {
            logger.error("停止回放异常", e);
            return false;
        }
    }
    
    /**
     * 设置输出文件
     * @param outputPath 输出文件路径
     * @return true表示成功，false表示失败
     */
    public boolean setOutputFile(String outputPath) {
        try {
            // 关闭已有输出文件
            if (outputStream != null) {
                outputStream.close();
                outputStream = null;
            }
            
            // 打开新输出文件
            if (outputPath != null) {
                File outputFile = new File(outputPath);
                if (!outputFile.getParentFile().exists()) {
                    outputFile.getParentFile().mkdirs();
                }
                outputStream = new FileOutputStream(outputFile);
                logger.info("设置输出文件成功，路径：{}", outputPath);
                return true;
            }
            
            return false;
        } catch (Exception e) {
            logger.error("设置输出文件异常", e);
            return false;
        }
    }
    
    /**
     * 获取错误信息
     * @return 错误信息
     */
    public String getLastErrorMsg() {
        if (!initialized.get()) {
            return "SDK未初始化";
        }
        
        int errorCode = hCNetSDK.NET_DVR_GetLastError();
        IntByReference intRef = new IntByReference(errorCode);
        String errorMsg = hCNetSDK.NET_DVR_GetErrorMsg(intRef);
        return String.format("错误码：%d，错误信息：%s", errorCode, errorMsg);
    }

    /**
     * 获取设备信息
     * @param ip 设备IP
     * @return 设备信息
     */
    public Map<String, Object> getDeviceInfo(String ip) {
        if (!initialized.get() || !userIdMap.containsKey(ip)) {
            logger.error("未初始化SDK或未登录设备，IP：{}", ip);
            return null;
        }
        
        Map<String, Object> deviceInfo = new HashMap<>();
        try {
            int userId = userIdMap.get(ip);
            
            // 添加基本信息
            deviceInfo.put("ip", ip);
            deviceInfo.put("userId", userId);
            
            // 获取设备能力集
            HCNetSDK.NET_DVR_DEVICEINFO_V30 info = new HCNetSDK.NET_DVR_DEVICEINFO_V30();
            
            // 模拟通道数
            deviceInfo.put("analogChannelNum", info.byChanNum & 0xFF);
            // 起始通道号
            deviceInfo.put("startChannel", info.byStartChan & 0xFF);
            // IP通道数
            deviceInfo.put("ipChannelNum", info.byIPChanNum & 0xFF);
            
            // 计算可用通道列表
            List<Integer> analogChannels = new ArrayList<>();
            int startChan = info.byStartChan & 0xFF;
            int chanNum = info.byChanNum & 0xFF;
            for (int i = 0; i < chanNum; i++) {
                analogChannels.add(startChan + i);
            }
            deviceInfo.put("analogChannels", analogChannels);
            
            // IP通道通常从33开始
            List<Integer> ipChannels = new ArrayList<>();
            int ipChanNum = info.byIPChanNum & 0xFF;
            for (int i = 0; i < ipChanNum; i++) {
                ipChannels.add(33 + i); // IP通道通常从33开始
            }
            deviceInfo.put("ipChannels", ipChannels);
            
            logger.info("获取设备信息成功，IP：{}", ip);
            return deviceInfo;
        } catch (Exception e) {
            logger.error("获取设备信息异常", e);
            return null;
        }
    }
    
    /**
     * 获取用户ID
     * @param ip 设备IP
     * @return 用户ID
     */
    public int getUserId(String ip) {
        return userIdMap.getOrDefault(ip, -1);
    }
    
    /**
     * 获取SDK实例
     * @return SDK实例
     */
    public HCNetSDK getHCNetSDK() {
        return hCNetSDK;
    }
} 