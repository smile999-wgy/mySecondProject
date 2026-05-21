package com.siddhu.sdk;

import com.sun.jna.*;
import com.sun.jna.ptr.*;
import com.sun.jna.win32.StdCallLibrary;

import java.util.Arrays;
import java.util.List;

/**
 * 海康威视SDK接口封装
 * 定义了与HCNetSDK.dll交互的JNA接口
 */
public interface HCNetSDK extends StdCallLibrary {
    
    // 常量定义
    int NET_DVR_DEV_ADDRESS_MAX_LEN = 129;
    int NET_DVR_LOGIN_USERNAME_MAX_LEN = 64;
    int NET_DVR_LOGIN_PASSWD_MAX_LEN = 64;
    int NET_DVR_SERIALNO_LEN = 48;
    int STREAM_ID_LEN = 32;
    int MAX_DISKNUM_V30 = 33;
    int MAX_CHANNUM_V30 = 64;
    int MAX_ALARMIN_V30 = 160;
    int MAX_ALARMOUT_V30 = 96;
    int MAX_AUDIO_V30 = 2;
    int MAX_IP_DEVICE_V40 = 64;
    int MAX_CHANNUM_V40 = 512;
    int MAX_IP_ALARMIN_V40 = 4096;
    int MAX_IP_ALARMOUT_V40 = 4096;
    int MAX_IP_CHANNEL_V40 = 4096;
    
    // 登录模式
    int ENUM_DVR_LOGIN_PASSWD = 0;    // 普通登录
    int ENUM_DVR_LOGIN_CHALLENGE = 1; // 安全登录
    
    // 预览参数
    int NET_DVR_NOERROR = 0;
    int NET_DVR_SYSHEAD = 1;      // 系统头数据
    int NET_DVR_STREAMDATA = 2;   // 流数据
    int NET_DVR_AUDIOSTREAMDATA = 3;  // 音频数据
    int NET_DVR_PRIVATE_DATA = 112;   // 私有数据
    
    // 预览模式
    int NET_DVR_REALPLAY = 1;     // 实时预览
    int NET_DVR_REALPLAY_V30 = 2; // 实时预览V30
    int NET_DVR_REALPLAY_V40 = 3; // 实时预览V40
    
    // 码流类型
    int NET_DVR_MAIN_STREAM_TYPE = 0;    // 主码流
    int NET_DVR_SUB_STREAM_TYPE = 1;     // 子码流
    int NET_DVR_THIRD_STREAM_TYPE = 2;   // 三码流
    int NET_DVR_FOURTH_STREAM_TYPE = 3;  // 四码流
    
    // 回放控制命令
    int NET_DVR_PLAYSTART = 1;    // 开始播放
    int NET_DVR_PLAYSTOP = 2;     // 停止播放
    int NET_DVR_PLAYPAUSE = 3;    // 暂停播放
    int NET_DVR_PLAYRESTART = 4;  // 恢复播放
    int NET_DVR_PLAYFAST = 5;     // 快放
    int NET_DVR_PLAYSLOW = 6;     // 慢放
    int NET_DVR_PLAYNORMAL = 7;   // 正常速度
    int NET_DVR_PLAYFRAME = 8;    // 单帧放
    int NET_DVR_PLAYSTARTAUDIO = 9;  // 开启声音
    int NET_DVR_PLAYSTOPAUDIO = 10;  // 关闭声音
    int NET_DVR_PLAYSETPOS = 12;     // 改变文件回放的进度
    
    // 回放文件类型
    int NET_DVR_FILE_SUCCESS = 1000;    // 获取文件信息成功
    int NET_DVR_FILE_NOFIND = 1001;     // 没有文件
    int NET_DVR_ISFINDING = 1002;       // 正在查找文件
    int NET_DVR_NOMOREFILE = 1003;      // 查找文件时没有更多的文件
    int NET_DVR_FILE_EXCEPTION = 1004;  // 查找文件时异常
    
    // 文件查找类型
    int NET_DVR_FILE_BY_TIME = 1;       // 按时间查找
    int NET_DVR_FILE_BY_CARD = 2;       // 按卡号查找
    int NET_DVR_FILE_BY_NAME = 4;       // 按文件名查找
    int NET_DVR_FILE_BY_EVENT = 5;      // 按事件查找
    
    /**
     * 设备信息结构体
     */
    @Structure.FieldOrder({"sSerialNumber", "byAlarmInPortNum", "byAlarmOutPortNum", 
            "byDiskNum", "byDVRType", "byChanNum", "byStartChan", "byAudioChanNum", 
            "byIPChanNum", "byZeroChanNum", "byMainProto", "bySubProto", "bySupport", 
            "bySupport1", "bySupport2", "wDevType", "bySupport3", "byMultiStreamProto", 
            "byStartDChan", "byStartDTalkChan", "byHighDChanNum", "bySupport4", 
            "byLanguageType", "byVoiceInChanNum", "byStartVoiceInChanNo", "bySupport5", 
            "bySupport6", "byMirrorChanNum", "wStartMirrorChanNo", "bySupport7", 
            "byRes2"})
    public static class NET_DVR_DEVICEINFO_V30 extends Structure {
        public byte[] sSerialNumber = new byte[NET_DVR_SERIALNO_LEN];  // 序列号
        public byte byAlarmInPortNum;        // 报警输入个数
        public byte byAlarmOutPortNum;       // 报警输出个数
        public byte byDiskNum;               // 硬盘个数
        public byte byDVRType;               // 设备类型
        public byte byChanNum;               // 设备模拟通道个数
        public byte byStartChan;             // 起始通道号
        public byte byAudioChanNum;          // 语音通道数
        public byte byIPChanNum;             // 最大数字通道个数
        public byte byZeroChanNum;           // 零通道编码个数
        public byte byMainProto;             // 主码流传输协议类型
        public byte bySubProto;              // 子码流传输协议类型
        public byte bySupport;               // 能力，位与结果为0表示不支持，1表示支持
        public byte bySupport1;              // 能力集扩展
        public byte bySupport2;              // 能力集扩展
        public short wDevType;               // 设备型号
        public byte bySupport3;              // 能力集扩展
        public byte byMultiStreamProto;      // 多码流是否支持
        public byte byStartDChan;            // 起始数字通道号
        public byte byStartDTalkChan;        // 起始数字对讲通道号
        public byte byHighDChanNum;          // 数字通道个数，高位
        public byte bySupport4;              // 能力集扩展
        public byte byLanguageType;          // 支持语种能力
        public byte byVoiceInChanNum;        // 音频输入通道数
        public byte byStartVoiceInChanNo;    // 音频输入起始通道号
        public byte bySupport5;              // 能力集扩展
        public byte bySupport6;              // 能力集扩展
        public byte byMirrorChanNum;         // 镜像通道个数
        public short wStartMirrorChanNo;     // 起始镜像通道号
        public byte bySupport7;              // 能力集扩展
        public byte[] byRes2 = new byte[2];  // 保留
    }
    
    /**
     * 用户登录信息结构体
     */
    @Structure.FieldOrder({"sDeviceAddress", "byUseTransport", "wPort", "sUserName", 
            "sPassword", "cbLoginResult", "dwDeviceType", "byNetMode", "byAuthMode", 
            "byRes1", "dwAuthCode", "byRes2", "pUser"})
    public static class NET_DVR_USER_LOGIN_INFO extends Structure {
        public byte[] sDeviceAddress = new byte[NET_DVR_DEV_ADDRESS_MAX_LEN];  // 设备地址
        public byte byUseTransport;          // 是否启用能力透传
        public short wPort;                  // 设备端口号
        public byte[] sUserName = new byte[NET_DVR_LOGIN_USERNAME_MAX_LEN];    // 登录用户名
        public byte[] sPassword = new byte[NET_DVR_LOGIN_PASSWD_MAX_LEN];      // 登录密码
        public FLoginResultCallBack cbLoginResult;  // 登录状态回调函数
        public Pointer pUser;                // 用户数据
        public int dwDeviceType;             // 设备类型
        public byte byNetMode;               // 网络连接模式
        public byte byAuthMode;              // 认证方式
        public byte[] byRes1 = new byte[2];  // 保留
        public int dwAuthCode;               // 认证码
        public byte[] byRes2 = new byte[60]; // 保留
    }
    
    /**
     * 预览参数结构体
     */
    @Structure.FieldOrder({"dwSize", "hPlayWnd", "dwStreamType", "dwLinkMode", 
            "bBlocked", "bPassbackRecord", "byPreviewMode", "byStreamID", 
            "byProtoType", "byRes1", "dwDisplayBufNum", "byRes2", "lChannel"})
    public static class NET_DVR_PREVIEWINFO extends Structure {
        public int dwSize;                   // 结构体大小
        public Pointer hPlayWnd;             // 播放窗口句柄
        public int dwStreamType;             // 码流类型
        public int dwLinkMode;               // 连接方式
        public int bBlocked;                 // 是否阻塞取流
        public int bPassbackRecord;          // 是否启用录像回传
        public byte byPreviewMode;           // 预览模式
        public byte[] byStreamID = new byte[STREAM_ID_LEN];  // 流ID
        public byte byProtoType;             // 应用层取流协议
        public byte[] byRes1 = new byte[2];  // 保留
        public int dwDisplayBufNum;          // 播放库显示缓冲区最大帧数
        public byte[] byRes2 = new byte[216];// 保留
        public int lChannel;                 // 通道号
    }
    
    /**
     * 时间参数结构体
     */
    @Structure.FieldOrder({"dwYear", "dwMonth", "dwDay", "dwHour", "dwMinute", "dwSecond"})
    public static class NET_DVR_TIME extends Structure {
        public int dwYear;                   // 年
        public int dwMonth;                  // 月
        public int dwDay;                    // 日
        public int dwHour;                   // 时
        public int dwMinute;                 // 分
        public int dwSecond;                 // 秒
    }
    
    /**
     * 录像文件查找条件结构体
     */
    @Structure.FieldOrder({"dwFileType", "dwIsLocked", "dwUseCardNo", "sCardNumber", 
            "struStartTime", "struStopTime", "byDrawFrame", "byFindType", 
            "byQuickSearch", "byRes", "dwVolumeNum", "byWorkingDeviceGUID", 
            "byRes2"})
    public static class NET_DVR_FILECOND_V40 extends Structure {
        public int dwFileType;               // 文件类型
        public int dwIsLocked;               // 是否锁定
        public int dwUseCardNo;              // 是否使用卡号
        public byte[] sCardNumber = new byte[32];  // 卡号
        public NET_DVR_TIME struStartTime;   // 开始时间
        public NET_DVR_TIME struStopTime;    // 结束时间
        public byte byDrawFrame;             // 是否抽帧
        public byte byFindType;              // 查找类型
        public byte byQuickSearch;           // 是否启用快速查找
        public byte byRes;                   // 保留
        public int dwVolumeNum;              // 存储卷号
        public byte[] byWorkingDeviceGUID = new byte[16];  // 工作机GUID
        public byte[] byRes2 = new byte[132];// 保留
    }

    /**
     * 录像文件信息结构体
     */
    @Structure.FieldOrder({"dwSize", "sFileName", "struStartTime", "struStopTime",
            "dwFileSize", "sCardNum", "byLocked", "byFileType", "byRes"})
    public static class NET_DVR_FINDDATA_V40 extends Structure {
        public int dwSize;                   // 结构体大小
        public byte[] sFileName = new byte[100];  // 文件名
        public NET_DVR_TIME struStartTime;   // 文件开始时间
        public NET_DVR_TIME struStopTime;    // 文件结束时间
        public int dwFileSize;               // 文件大小
        public byte[] sCardNum = new byte[32];    // 卡号
        public byte byLocked;                // 锁定标志
        public byte byFileType;              // 文件类型
        public byte[] byRes = new byte[258]; // 保留
    }

    /**
     * 回放参数结构体
     */
    @Structure.FieldOrder({"dwSize", "hPlayWnd", "byPlayMode", "byPlayBackMode",
            "byStreamType", "byRes1", "dwDisplayBufNum", "byRes"})
    public static class NET_DVR_PLAYBACK_INFO extends Structure {
        public int dwSize;                   // 结构体大小
        public Pointer hPlayWnd;             // 回放窗口句柄
        public byte byPlayMode;              // 回放模式
        public byte byPlayBackMode;          // 回放方式
        public byte byStreamType;            // 码流类型
        public byte[] byRes1 = new byte[2];  // 保留
        public int dwDisplayBufNum;          // 播放库显示缓冲区最大帧数
        public byte[] byRes = new byte[124]; // 保留
    }

    /**
     * 实时数据回调函数
     */
    interface FRealDataCallBack extends Callback {
        void invoke(int lRealHandle, int dwDataType, Pointer pBuffer, int dwBufSize, Pointer pUser);
    }

    /**
     * 登录回调函数
     */
    interface FLoginResultCallBack extends Callback {
        int invoke(int lUserID, int dwResult, NET_DVR_DEVICEINFO_V30 lpDeviceInfo, Pointer pUser);
    }

    /**
     * 回放数据回调函数
     */
    interface FPlayDataCallBack extends Callback {
        void invoke(int lPlayHandle, int dwDataType, Pointer pBuffer, int dwBufSize, Pointer pUser);
    }

    /**
     * 初始化SDK
     * @return true表示成功，false表示失败
     */
    boolean NET_DVR_Init();

    /**
     * 释放SDK资源
     * @return true表示成功，false表示失败
     */
    boolean NET_DVR_Cleanup();

    /**
     * 获取最后的错误码
     * @return 错误码
     */
    int NET_DVR_GetLastError();

    /**
     * 获取错误码对应的错误信息
     * @param dwErrorCode 错误码
     * @return 错误信息
     */
    String NET_DVR_GetErrorMsg(IntByReference pErrorNo);

    /**
     * 用户登录设备
     * @param pLoginInfo 登录信息
     * @param lpDeviceInfo 设备信息
     * @return 用户ID，-1表示失败
     */
    int NET_DVR_Login_V40(NET_DVR_USER_LOGIN_INFO pLoginInfo, NET_DVR_DEVICEINFO_V30 lpDeviceInfo);

    /**
     * 用户注销
     * @param lUserID 用户ID
     * @return true表示成功，false表示失败
     */
    boolean NET_DVR_Logout(int lUserID);

    /**
     * 实时预览
     * @param lUserID 用户ID
     * @param lpPreviewInfo 预览参数
     * @param fRealDataCallBack 实时数据回调函数
     * @param pUser 用户数据
     * @return 预览句柄，-1表示失败
     */
    int NET_DVR_RealPlay_V40(int lUserID, NET_DVR_PREVIEWINFO lpPreviewInfo, FRealDataCallBack fRealDataCallBack, Pointer pUser);

    /**
     * 停止实时预览
     * @param lRealHandle 预览句柄
     * @return true表示成功，false表示失败
     */
    boolean NET_DVR_StopRealPlay(int lRealHandle);

    /**
     * 查找录像文件
     * @param lUserID 用户ID
     * @param pFindCond 查找条件
     * @return 查找句柄，-1表示失败
     */
    int NET_DVR_FindFile_V40(int lUserID, NET_DVR_FILECOND_V40 pFindCond);
    
    /**
     * 查找下一个录像文件
     * @param lFindHandle 查找句柄
     * @param lpFindData 查找结果
     * @return 查找状态
     */
    int NET_DVR_FindNextFile_V40(int lFindHandle, NET_DVR_FINDDATA_V40 lpFindData);
    
    /**
     * 关闭查找
     * @param lFindHandle 查找句柄
     * @return true表示成功，false表示失败
     */
    boolean NET_DVR_FindClose_V30(int lFindHandle);
    
    /**
     * 按文件回放
     * @param lUserID 用户ID
     * @param sPlayBackFileName 回放文件名
     * @param hPlayWnd 回放窗口句柄
     * @return 回放句柄，-1表示失败
     */
    int NET_DVR_PlayBackByName(int lUserID, String sPlayBackFileName, Pointer hPlayWnd);
    
    /**
     * 按时间回放
     * @param lUserID 用户ID
     * @param pPlaybackInfo 回放参数
     * @param fPlayDataCallBack 回放数据回调函数
     * @param pUser 用户数据
     * @return 回放句柄，-1表示失败
     */
    int NET_DVR_PlayBackByTime_V40(int lUserID, NET_DVR_PLAYBACK_INFO pPlaybackInfo, FPlayDataCallBack fPlayDataCallBack, Pointer pUser);
    
    /**
     * 控制回放
     * @param lPlayHandle 回放句柄
     * @param dwControlCode 控制命令
     * @param dwInValue 输入参数
     * @param lpOutValue 输出参数
     * @return true表示成功，false表示失败
     */
    boolean NET_DVR_PlayBackControl(int lPlayHandle, int dwControlCode, int dwInValue, IntByReference lpOutValue);
    
    /**
     * 停止回放
     * @param lPlayHandle 回放句柄
     * @return true表示成功，false表示失败
     */
    boolean NET_DVR_StopPlayBack(int lPlayHandle);

    // V30登录接口
    int NET_DVR_Login_V30(String sDVRIP, short wDVRPort, String sUserName, String sPassword, NET_DVR_DEVICEINFO_V30 lpDeviceInfo);

    // V30实时预览接口
    @Structure.FieldOrder({"lChannel", "hPlayWnd", "lLinkMode", "bBlocked", "bPassbackRecord"})
    public static class NET_DVR_CLIENTINFO extends Structure {
        public int lChannel; // 通道号
        public Pointer hPlayWnd; // 播放窗口句柄
        public int lLinkMode; // 连接方式
        public int bBlocked; // 阻塞取流
        public int bPassbackRecord; // 是否启用录像回传
    }
    int NET_DVR_RealPlay_V30(int lUserID, NET_DVR_CLIENTINFO lpClientInfo, FRealDataCallBack fRealDataCallBack, Pointer pUser, boolean bBlocked);

    // V30录像查找接口
    @Structure.FieldOrder({"lChannel", "struStartTime", "struStopTime"})
    public static class NET_DVR_FINDDATA extends Structure {
        public int lChannel;
        public NET_DVR_TIME struStartTime;
        public NET_DVR_TIME struStopTime;
    }
    int NET_DVR_FindFile(int lUserID, int lChannel, NET_DVR_TIME struStartTime, NET_DVR_TIME struStopTime);
    int NET_DVR_FindNextFile(int lFindHandle, NET_DVR_FINDDATA lpFindData);
    boolean NET_DVR_FindClose(int lFindHandle);
} 