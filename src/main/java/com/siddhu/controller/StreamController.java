//package com.siddhu.controller;
//
//
//import com.siddhu.util.FFmpegUtils;
//import com.siddhu.util.HCNetDeviceConUtil;
//import jakarta.annotation.Resource;
//import org.springframework.web.bind.annotation.GetMapping;
//import org.springframework.web.bind.annotation.RequestMapping;
//import org.springframework.web.bind.annotation.RestController;
//
//import java.io.IOException;
//import java.util.concurrent.TimeUnit;
//
///**
// * @author: xxm
// * @description:取流和转流转码
// * @date: 2025/3/21 17:42
// */
//
//
//@RestController
//@RequestMapping("/stream")
//public class StreamController {
//    @Resource
//    private com.siddhu.util.FFmpegUtils FFmpegUtils;
//    public StreamController() {
//        // 初始化 FFmpegUtils 实例
//        this.FFmpegUtils = new FFmpegUtils();
//    }
//    /**
//     * 启动转码
//     * http://localhost:8080/start?rtspUrl=rtsp://admin:12345@192.168.1.64/Streaming/Channels/1&outputDir=/tmp/hls
//     */
//    @GetMapping("/start")
//    public String startStream() {
//
//        // 停止已有进程（防止重复启动）
//        FFmpegUtils.stopFFmpeg();
//        try {
//            // 延迟 1 秒后执行任务 语义更清晰
//            TimeUnit.SECONDS.sleep(1);
//        } catch (InterruptedException e) {
//            throw new RuntimeException(e);
//        }
//        //摄像头RTSP地址  通道：101/1
//        String rtspUrl = "rtsp://"+ HCNetDeviceConUtil.USERNAME+":"+HCNetDeviceConUtil.PASSWORD+"@"+ HCNetDeviceConUtil.m_sDeviceIP+":554/Streaming/Channels/102?transportmode=multicast";
//        //视频转码流输出目录
//        String outputDir = "D:\\temp\\hls";
//        // 启动新转码任务
//        try {
//            FFmpegUtils.startRtspToHls(rtspUrl, outputDir);
//        } catch (IOException e) {
//            throw new RuntimeException(e);
//        }
//        return "转码已启动，HLS地址：http://localhost:9999/hls/stream.m3u8";
//    }
//
//    /**
//     * 停止转码
//     */
//    @GetMapping("/stop")
//    public String stopStream() {
//        FFmpegUtils.stopFFmpeg();
//        return "转码已停止";
//    }
//}