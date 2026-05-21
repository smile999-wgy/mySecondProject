package com.siddhu.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.io.File;
/**
 * @author: xxm
 * @description:FFmpeg转码工具类
 * @date: 2025/3/21 17:41
 */
@Component
public class FFmpegUtils {
    private static final Logger logger = LoggerFactory.getLogger(FFmpegUtils.class);

    // FFmpeg可执行文件路径（根据系统调整）
    // Linux/macOS
    // private static final String FFMPEG_PATH = "ffmpeg";
    // Windows
    private static final String FFMPEG_PATH = "D:\\software\\ffmpeg-7.0.2-essentials_build\\bin\\ffmpeg.exe";
    
    // 检测系统并自动选择FFmpeg路径
    private String getFFmpegPath() {
        String osName = System.getProperty("os.name").toLowerCase();
        // 使用固定配置的路径
        if (osName.contains("win")) {
            // Windows系统优先使用配置的路径
            File ffmpegFile = new File(FFMPEG_PATH);
            if (ffmpegFile.exists() && ffmpegFile.canExecute()) {
                logger.info("使用Windows配置的FFmpeg路径: {}", FFMPEG_PATH);
                return FFMPEG_PATH;
            } else {
                // 如果配置路径不存在，尝试使用PATH中的ffmpeg
                logger.info("配置的FFmpeg路径不存在，尝试使用系统PATH中的ffmpeg.exe");
                return "ffmpeg.exe";
            }
        } else {
            // Linux/macOS系统直接使用PATH中的ffmpeg
            logger.info("在Linux/macOS系统使用PATH中的ffmpeg");
            return "ffmpeg";
        }
    }
    
    // 存储转换进程
    private final Map<String, Process> ffmpegProcesses = new ConcurrentHashMap<>();
    private final Map<String, OutputStream> outputStreams = new ConcurrentHashMap<>();
    
    /**
     * 启动RTSP转HLS任务
     * @param rtspUrl RTSP地址（需包含账号密码，如rtsp://admin:password@192.168.1.64:554/...）
     * @param outputDir HLS输出目录（如/var/www/html/hls）
     * @return 进程对象（用于后续管理）
     */
    public Process startRtspToHls(String rtspUrl, String outputDir) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(getFFmpegPath());
        
        // 输入选项：低延迟
        command.add("-rtsp_transport");
        command.add("tcp");             // 使用TCP传输RTSP，更稳定
        command.add("-re");             // 以原始帧率读取输入
        command.add("-i");
        command.add(rtspUrl);           // 输入RTSP地址
        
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
        command.add("-hls_flags");
        command.add("delete_segments+append_list+discont_start"); // 删除旧分片+动态更新+允许不连续
        command.add("-hls_allow_cache");
        command.add("0");               // 禁止客户端缓存
        command.add("-hls_segment_type");
        command.add("mpegts");          // 使用MPEG-TS分片格式，更兼容
        
        command.add(outputDir + "/stream.m3u8"); // 输出文件路径

        // 日志级别
        command.add("-loglevel");
        command.add("warning");         // 只显示警告和错误信息

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);   // 合并错误流到标准输出
        Process process = pb.start();
        ffmpegProcesses.put(rtspUrl, process);
        
        // 启动日志读取线程
        startProcessOutputReader(process, "RTSP->HLS: " + rtspUrl);
        
        return process;
    }
    
    /**
     * 从标准输入接收H.264流数据并转换为RTSP流
     * @param streamId 流标识符（用于区分不同的转换任务）
     * @param rtspServerAddress RTSP服务器地址
     * @param rtspServerPort RTSP服务器端口
     * @param streamPath RTSP流路径
     * @return 转换后的RTSP URL
     * @throws IOException 如果启动进程失败
     */
    public String startH264ToRtsp(String streamId, String rtspServerAddress, int rtspServerPort, String streamPath) throws IOException {
        logger.info("启动H.264转RTSP任务，流ID: {}", streamId);
        
        // 停止可能存在的转换任务
        stopFFmpeg(streamId);
        
        // 构建RTSP URL
        String rtspUrl = "rtsp://" + rtspServerAddress + ":" + rtspServerPort + streamPath;
        
        // 构建命令
        List<String> command = new ArrayList<>();
        command.add(getFFmpegPath());
        
        // 从标准输入读取H.264数据
        command.add("-f");
        command.add("h264");            // 指定输入格式为H.264
        command.add("-i");
        command.add("pipe:0");          // 从标准输入读取
        
        // 视频处理选项
        command.add("-c:v");
        command.add("copy");            // 不重新编码，直接复制
        command.add("-an");             // 没有音频
        command.add("-f");
        command.add("rtsp");            // 输出格式为RTSP
        command.add("-rtsp_transport");
        command.add("tcp");             // 使用TCP传输，更稳定
        
        // RTSP输出地址
        command.add(rtspUrl);
        
        // 日志级别
        command.add("-loglevel");
        command.add("warning");         // 只显示警告和错误
        
        // 启动进程
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);   // 合并错误流到标准输出
        
        Process process = pb.start();
        ffmpegProcesses.put(streamId, process);
        
        // 获取进程的输入流，用于写入H.264数据
        OutputStream outputStream = process.getOutputStream();
        outputStreams.put(streamId, outputStream);
        
        // 启动日志读取线程
        startProcessOutputReader(process, "H264->RTSP: " + streamId);
        
        logger.info("H.264转RTSP任务启动成功，流ID: {}, RTSP URL: {}", streamId, rtspUrl);
        
        return rtspUrl;
    }
    
    /**
     * 向H.264转RTSP流中写入数据
     * @param streamId 流标识符
     * @param data H.264数据
     * @return 是否成功写入
     */
    public boolean writeH264Data(String streamId, byte[] data) {
        OutputStream outputStream = outputStreams.get(streamId);
        if (outputStream == null) {
            logger.warn("找不到流ID: {} 的输出流", streamId);
            return false;
        }
        
        try {
            outputStream.write(data);
            outputStream.flush();
            return true;
        } catch (IOException e) {
            logger.error("写入H.264数据到RTSP转换器失败，流ID: {}", streamId, e);
            // 发生错误时清理资源
            stopFFmpeg(streamId);
            return false;
        }
    }
    
    /**
     * 停止指定ID的转码进程
     * @param streamId 流标识符
     */
    public void stopFFmpeg(String streamId) {
        logger.info("正在停止FFmpeg进程，流ID: {}", streamId);
        
        // 关闭输出流
        OutputStream outputStream = outputStreams.remove(streamId);
        if (outputStream != null) {
            try {
                outputStream.close();
                logger.debug("已关闭输出流，流ID: {}", streamId);
            } catch (IOException e) {
                logger.warn("关闭输出流异常，流ID: {}", streamId, e);
            }
        }
        
        // 停止进程
        Process process = ffmpegProcesses.remove(streamId);
        if (process != null && process.isAlive()) {
            process.destroyForcibly();
            logger.info("已强制终止FFmpeg进程，流ID: {}", streamId);
        }
    }
    
    /**
     * 停止所有转码进程
     */
    public void stopAllFFmpeg() {
        logger.info("正在停止所有FFmpeg进程，当前进程数: {}", ffmpegProcesses.size());
        
        // 复制keySet以避免并发修改异常
        List<String> streamIds = new ArrayList<>(ffmpegProcesses.keySet());
        
        // 停止每个进程
        for (String streamId : streamIds) {
            stopFFmpeg(streamId);
        }
        
        // 补充系统级清理
        killOrphanedFFmpeg();
        
        logger.info("所有FFmpeg进程已停止");
    }
    
    /**
     * 系统级清理残留进程（跨平台）
     */
    private void killOrphanedFFmpeg() {
        try {
            String os = System.getProperty("os.name").toLowerCase();
            if (os.contains("win")) {
                Runtime.getRuntime().exec("taskkill /F /IM ffmpeg.exe");
                logger.info("执行Windows系统级FFmpeg进程清理");
            } else {
                Runtime.getRuntime().exec("pkill -9 ffmpeg");
                logger.info("执行Linux/macOS系统级FFmpeg进程清理");
            }
        } catch (IOException e) {
            logger.error("系统级清理FFmpeg进程异常", e);
        }
    }
    
    /**
     * 启动线程读取进程输出
     */
    private void startProcessOutputReader(Process process, String prefix) {
        new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    logger.debug("{}: {}", prefix, line);
                }
            } catch (IOException e) {
                // 进程已结束或被终止
                logger.debug("{}进程输出读取终止", prefix);
            }
        }).start();
    }

    /**
     * 直接将H.264流转换为HLS流
     * @param streamId 流标识符（用于区分不同的转换任务）
     * @param outputDir HLS输出目录
     * @return HLS流的URL
     * @throws IOException 如果启动进程失败
     */
    public String startH264ToHlsDirect(String streamId, String outputDir) throws IOException {
        logger.info("启动H.264直接转HLS任务，流ID: {}, 输出目录: {}", streamId, outputDir);
        
        // 停止可能存在的转换任务
        stopFFmpeg(streamId);
        
        // 确保输出目录存在
        File dir = new File(outputDir);
        if (!dir.exists()) {
            dir.mkdirs();
        }
        
        // 创建HLS文件路径
        String hlsFilePath = outputDir + File.separator + streamId + File.separator + "index.m3u8";
        File hlsDir = new File(outputDir + File.separator + streamId);
        if (!hlsDir.exists()) {
            hlsDir.mkdirs();
        }
        
        // 构建命令
        List<String> command = new ArrayList<>();
        command.add(getFFmpegPath());
        
        // 从标准输入读取H.264数据
        command.add("-f");
        command.add("h264");            // 指定输入格式为H.264
        command.add("-i");
        command.add("pipe:0");          // 从标准输入读取
        
        // 视频处理选项 - 低延迟配置
        command.add("-c:v");
        command.add("copy");            // 不重新编码，直接复制
        command.add("-an");             // 没有音频
        
        // HLS特定选项
        command.add("-f");
        command.add("hls");             // 输出格式为HLS
        command.add("-hls_time");
        command.add("1");               // 每个分片1秒，减少延迟
        command.add("-hls_list_size");
        command.add("3");               // 保持较小的分片列表，降低延迟
        command.add("-hls_flags");
        command.add("delete_segments+append_list+discont_start"); // 删除旧分片+动态更新+允许不连续
        command.add("-hls_allow_cache");
        command.add("0");               // 禁止客户端缓存
        command.add("-hls_segment_type");
        command.add("mpegts");          // 使用MPEG-TS分片格式，更兼容
        
        // HLS输出路径
        command.add(hlsFilePath);
        
        // 日志级别
        command.add("-loglevel");
        command.add("warning");         // 只显示警告和错误
        
        // 启动进程
        ProcessBuilder pb = new ProcessBuilder(command);
        pb.redirectErrorStream(true);   // 合并错误流到标准输出
        
        Process process = pb.start();
        ffmpegProcesses.put(streamId, process);
        
        // 获取进程的输入流，用于写入H.264数据
        OutputStream outputStream = process.getOutputStream();
        outputStreams.put(streamId, outputStream);
        
        // 启动日志读取线程
        startProcessOutputReader(process, "H264->HLS: " + streamId);
        
        logger.info("H.264直接转HLS任务启动成功，流ID: {}, HLS文件路径: {}", streamId, hlsFilePath);
        
        return hlsFilePath;
    }
}