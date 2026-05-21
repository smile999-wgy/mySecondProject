package com.siddhu.util;

import java.io.UnsupportedEncodingException;

/**
 * @author: xxm
 * @description:海康设备账号和密码
 * @date: 2025/2/20 16:49
 */
public class HCNetDeviceConUtil {

    // 登录IP
    public static final String m_sDeviceIP =
            "192.168.2.33"; // （登录IP 例如 192.168.0.1，它可以用来组网，可以在海康后台组建由这个ip控制的某几个海康摄像头）
    // 登录名
    public static final String USERNAME = "admin"; // （例如 admin）
    // 密码
    public static final String PASSWORD = "Ab147258"; // （例如 123456）
    // 设备端口号
    public static final Integer PORT = 8000;
    // 加载海康HCNetSDK.dll文件的路径
    public static final String loadLibrary = HCNetSDKPath.DLL_PATH;

    public static class HCNetSDKPath {
        public static String DLL_PATH;
        
        static {
            try {
                // 首先尝试从资源目录加载
                java.net.URL url = HCNetSDKPath.class.getClassLoader().getResource("sdk/HCNetSDK.dll");
                if (url != null) {
                    String path = url.getPath().replaceAll("%20", " ");
                    // 在Windows系统下，需要去掉路径开头的斜杠
                    if (path.startsWith("/") && System.getProperty("os.name").toLowerCase().contains("win")) {
                        path = path.substring(1);
                    }
                    path = path.replace("/", "\\");
                DLL_PATH = java.net.URLDecoder.decode(path, "utf-8");
                } else {
                    // 如果从资源目录加载失败，则使用绝对路径
                    DLL_PATH = "D:\\software\\sdk\\HCNetSDK.dll";
                }
                System.out.println("SDK DLL路径: " + DLL_PATH);
            } catch (Exception e) {
                e.printStackTrace();
                // 使用默认路径作为备选
                DLL_PATH = "D:\\software\\sdk\\HCNetSDK.dll";
            }
        }
    }
}