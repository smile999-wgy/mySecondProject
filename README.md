# 海康威视SDK视频流应用

这是一个基于海康威视SDK的视频流应用，支持实时预览、多播和录像回放功能。

## 功能特点

- **低延迟实时预览**：使用海康SDK直接取流，比RTSP协议取流延迟更低
- **多播支持**：支持视频流多播功能，节省网络带宽
- **录像回放**：支持按时间和按文件回放录像
- **HLS转码**：将SDK原始流转码为HLS格式，兼容各种浏览器播放

## 系统要求

- Java 17+
- Spring Boot 3.x
- 海康威视SDK（已包含在项目中）
- FFmpeg（用于转码）

## 目录结构

```
src/main/
├── java/
│   └── com/
│       └── siddhu/
│           ├── config/
│           │   └── WebConfig.java            # Web配置类
│           ├── controller/
│           │   ├── StreamController.java     # RTSP流控制器
│           │   └── HCNetSDKController.java   # SDK流控制器
│           ├── sdk/
│           │   └── HCNetSDK.java             # SDK接口封装
│           ├── util/
│           │   ├── FFmpegUtils.java          # FFmpeg工具类
│           │   ├── HCNetDeviceConUtil.java   # 设备连接工具类
│           │   └── HCNetSDKUtil.java         # SDK工具类
│           └── CameraApplication.java        # 应用入口
├── resources/
│   ├── sdk/                                  # SDK库文件
│   │   ├── HCNetSDK.dll
│   │   └── ...
│   └── static/
│       └── sdk_player.html                   # SDK播放器页面
```

## 安装与配置

1. 确保系统已安装FFmpeg，并将其添加到系统环境变量中
2. 在`HCNetDeviceConUtil.java`中配置摄像头的IP地址、用户名和密码
3. 在`FFmpegUtils.java`和`HCNetSDKController.java`中配置FFmpeg可执行文件路径
4. 在`WebConfig.java`中配置HLS文件输出目录

## 使用方法

### 1. 启动应用

```bash
./mvnw spring-boot:run
```

### 2. 访问SDK播放器页面

打开浏览器访问：`http://localhost:8080/sdk_player.html`

### 3. 使用流程

1. 点击"初始化SDK"按钮，初始化SDK
2. 点击"登录设备"按钮，登录摄像头设备
3. 选择通道号和码流类型，点击"开始预览"按钮开始实时预览
4. 设置开始和结束时间，点击"查找录像"按钮查找录像文件
5. 点击录像文件或点击"按时间回放"按钮开始回放

## 两种取流方式对比

| 特性 | RTSP协议取流 | 海康SDK取流 |
|-----|------------|-----------|
| 延迟 | 较高（1-3秒） | 较低（200-300毫秒） |
| 多播支持 | 支持 | 支持 |
| 回放功能 | 不支持 | 支持 |
| 安全性 | 较弱 | 较强 |
| 实现复杂度 | 简单 | 复杂 |
| 平台兼容性 | 好 | 一般 |

## 注意事项

1. 请确保摄像头设备可以正常连接
2. 请确保输出目录有足够的磁盘空间
3. 如果使用多播功能，请确保网络环境支持多播
4. 如果遇到播放问题，请检查浏览器是否支持HLS播放
