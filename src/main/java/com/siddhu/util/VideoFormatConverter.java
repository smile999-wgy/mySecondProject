package com.siddhu.util;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.io.IOException;

/**
 * 视频格式转换工具
 * 用于将海康威视的IMKH格式转换为标准格式
 */
@Component
public class VideoFormatConverter {
    private static final Logger logger = LoggerFactory.getLogger(VideoFormatConverter.class);
    
    // MPEG-TS相关常量
    private static final byte SYNC_BYTE = 0x47; // MPEG-TS同步字节
    private static final int TS_PACKET_SIZE = 188; // MPEG-TS包大小
    
    // IMKH格式相关常量
    private static final byte[] IMKH_HEADER = new byte[] { 0x49, 0x4D, 0x4B, 0x48 }; // "IMKH"
    private static final int IMKH_HEADER_SIZE = 32; // 假设IMKH头部大小为32字节
    
    // 状态变量
    private boolean isInitialized = false;
    private byte[] sps = null; // H.264 SPS (序列参数集)
    private byte[] pps = null; // H.264 PPS (图像参数集)
    
    /**
     * 检查数据是否是IMKH格式
     */
    public boolean isIMKHFormat(byte[] data) {
        if (data == null || data.length < 4) {
            return false;
        }
        
        return data[0] == IMKH_HEADER[0] && 
               data[1] == IMKH_HEADER[1] && 
               data[2] == IMKH_HEADER[2] && 
               data[3] == IMKH_HEADER[3];
    }
    
    /**
     * 将IMKH格式转换为MPEG-TS格式
     */
    public byte[] convertIMKHToMPEGTS(byte[] imkhData) {
        if (imkhData == null || imkhData.length < IMKH_HEADER_SIZE) {
            logger.warn("IMKH数据太短，无法转换");
            return new byte[0];
        }
        
        try {
            // 确认是IMKH格式
            if (!isIMKHFormat(imkhData)) {
                logger.warn("数据不是IMKH格式，跳过转换");
                return imkhData; // 如果不是IMKH格式，直接返回原始数据
            }
            
            // 解析IMKH头部
            int dataType = imkhData[8] & 0xFF; // 数据类型
            logger.debug("IMKH数据类型: {}, 总长度: {}", dataType, imkhData.length);
            
            // 记录头部信息用于调试
            if (logger.isDebugEnabled()) {
                StringBuilder hexHeader = new StringBuilder("IMKH头部数据: ");
                for (int i = 0; i < Math.min(32, imkhData.length); i++) {
                    hexHeader.append(String.format("%02X ", imkhData[i] & 0xFF));
                    if ((i + 1) % 16 == 0) hexHeader.append("\n");
                }
                logger.debug(hexHeader.toString());
            }
            
            // 尝试提取H.264数据
            byte[] h264Data = extractH264FromIMKH(imkhData);
            if (h264Data == null || h264Data.length == 0) {
                logger.warn("无法从IMKH中提取H.264数据");
                return new byte[0];
            }
            
            logger.debug("成功从IMKH提取H.264数据，长度: {}", h264Data.length);
            
            // 直接创建MPEG-TS数据
            byte[] mpegtsData = createSimpleMpegTS(h264Data);
            
            // 验证生成的数据
            if (mpegtsData.length > 0) {
                if (mpegtsData[0] != SYNC_BYTE) {
                    logger.error("生成的MPEG-TS数据不以同步字节开头: 0x{}", 
                        String.format("%02X", mpegtsData[0] & 0xFF));
                    
                    // 强制修复
                    mpegtsData = forceFixMpegTSData(mpegtsData);
                }
                
                logger.debug("成功创建MPEG-TS数据，长度: {}", mpegtsData.length);
                
                // 记录前32字节用于调试
                if (logger.isDebugEnabled() && mpegtsData.length >= 32) {
                    StringBuilder hexData = new StringBuilder("MPEG-TS前32字节: ");
                    for (int i = 0; i < 32; i++) {
                        hexData.append(String.format("%02X ", mpegtsData[i] & 0xFF));
                        if ((i + 1) % 16 == 0) hexData.append("\n");
                    }
                    logger.debug(hexData.toString());
                }
            } else {
                logger.warn("生成MPEG-TS数据失败");
            }
            
            return mpegtsData;
        } catch (Exception e) {
            logger.error("转换IMKH到MPEG-TS失败: {}", e.getMessage(), e);
            return new byte[0];
        }
    }
    
    /**
     * 从IMKH格式提取H.264数据
     */
    private byte[] extractH264FromIMKH(byte[] imkhData) {
        try {
            // 先尝试在数据中查找H.264 NAL起始码 (0x00 0x00 0x00 0x01 或 0x00 0x00 0x01)
            int offset = IMKH_HEADER_SIZE; // 从头部之后开始搜索
            
            for (int i = offset; i < imkhData.length - 4; i++) {
                if ((imkhData[i] == 0 && imkhData[i+1] == 0 && imkhData[i+2] == 0 && imkhData[i+3] == 1) ||
                    (imkhData[i] == 0 && imkhData[i+1] == 0 && imkhData[i+2] == 1)) {
                    
                    // 找到起始码，提取数据
                    int startCodeLength = (imkhData[i+2] == 1) ? 3 : 4;
                    
                    // 提取NAL单元类型用于日志
                    int nalType = imkhData[i + startCodeLength] & 0x1F;
                    logger.debug("找到H.264 NAL单元，类型: {}, 偏移量: {}", nalType, i);
                    
                    // 如果是SPS (NAL类型 = 7)
                    if (nalType == 7) {
                        extractSPSPPS(Arrays.copyOfRange(imkhData, i, imkhData.length));
                    }
                    
                    // 提取所有H.264数据
                    return Arrays.copyOfRange(imkhData, i, imkhData.length);
                }
            }
            
            // 如果没有找到标准的NAL起始码，则假设数据从IMKH头部之后就是H.264数据
            // 这是一个fallback选项
            logger.warn("未找到标准NAL起始码，使用默认提取方式");
            return Arrays.copyOfRange(imkhData, IMKH_HEADER_SIZE, imkhData.length);
        } catch (Exception e) {
            logger.error("提取H.264数据失败", e);
            return new byte[0];
        }
    }
    
    /**
     * 提取SPS和PPS
     */
    private void extractSPSPPS(byte[] h264Data) {
        try {
            if (h264Data.length < 10) {
                return;
            }
            
            int offset = 0;
            
            // 查找SPS
            while (offset < h264Data.length - 5) {
                // 检查NAL起始码
                if ((h264Data[offset] == 0 && h264Data[offset+1] == 0 && h264Data[offset+2] == 0 && h264Data[offset+3] == 1) ||
                    (h264Data[offset] == 0 && h264Data[offset+1] == 0 && h264Data[offset+2] == 1)) {
                    
                    int startCodeLength = (h264Data[offset+2] == 1) ? 3 : 4;
                    int nalType = h264Data[offset + startCodeLength] & 0x1F;
                    
                    // 找到SPS (NAL类型 = 7)
                    if (nalType == 7) {
                        // 查找下一个起始码
                        int nextOffset = findNextStartCode(h264Data, offset + startCodeLength);
                        if (nextOffset == -1) {
                            nextOffset = h264Data.length;
                        }
                        
                        // 提取SPS
                        sps = Arrays.copyOfRange(h264Data, offset, nextOffset);
                        logger.debug("提取到SPS，长度: {}", sps.length);
                        
                        // 继续查找PPS
                        offset = nextOffset;
                    } 
                    // 找到PPS (NAL类型 = 8)
                    else if (nalType == 8) {
                        // 查找下一个起始码
                        int nextOffset = findNextStartCode(h264Data, offset + startCodeLength);
                        if (nextOffset == -1) {
                            nextOffset = h264Data.length;
                        }
                        
                        // 提取PPS
                        pps = Arrays.copyOfRange(h264Data, offset, nextOffset);
                        logger.debug("提取到PPS，长度: {}", pps.length);
                        
                        // 设置初始化标志
                        isInitialized = (sps != null && pps != null);
                        return;
                    } else {
                        // 其他NAL类型，继续搜索
                        offset++;
                    }
                } else {
                    offset++;
                }
            }
        } catch (Exception e) {
            logger.error("提取SPS/PPS失败", e);
        }
    }
    
    /**
     * 查找下一个NAL起始码
     */
    private int findNextStartCode(byte[] data, int startOffset) {
        for (int i = startOffset; i < data.length - 3; i++) {
            if ((data[i] == 0 && data[i+1] == 0 && data[i+2] == 0 && data[i+3] == 1) ||
                (data[i] == 0 && data[i+1] == 0 && data[i+2] == 1)) {
                return i;
            }
        }
        return -1;
    }
    
    /**
     * 创建简单的MPEG-TS数据
     * 使用最直接的方式，确保每个包都以0x47开头
     */
    private byte[] createSimpleMpegTS(byte[] h264Data) {
        try {
            if (h264Data == null || h264Data.length == 0) {
                return new byte[0];
            }
            
            // 计算需要多少个TS包
            // 每个TS包可以容纳的有效载荷大小 = 188 - 4 = 184字节
            int payloadSize = TS_PACKET_SIZE - 4;
            int totalPackets = 2 + (h264Data.length + payloadSize - 1) / payloadSize; // PAT + PMT + 数据包
            
            // 创建输出缓冲区
            byte[] tsData = new byte[totalPackets * TS_PACKET_SIZE];
            int tsOffset = 0;
            
            // 1. 添加PAT包
            tsData[tsOffset++] = SYNC_BYTE; // 同步字节 0x47
            tsData[tsOffset++] = 0x40;      // 负载单元起始指示符=1, PID高5位=0
            tsData[tsOffset++] = 0x00;      // PID低8位=0 (PAT的PID固定为0)
            tsData[tsOffset++] = 0x10;      // 仅有效载荷=1, 连续计数器=0
            
            // PAT表数据 (简化版)
            tsData[tsOffset++] = 0x00;      // 指针字段
            tsData[tsOffset++] = 0x00;      // 表ID=0 (PAT)
            tsData[tsOffset++] = (byte)0xB0; // 段语法指示符=1, 私有位=0, 保留位=11, 段长度高4位=0
            tsData[tsOffset++] = 0x0D;      // 段长度低8位=13
            tsData[tsOffset++] = 0x00;      // 传输流ID高8位
            tsData[tsOffset++] = 0x01;      // 传输流ID低8位
            tsData[tsOffset++] = (byte)0xC1; // 保留位=11, 版本号=0, 当前/下一指示符=1
            tsData[tsOffset++] = 0x00;      // 段号=0
            tsData[tsOffset++] = 0x00;      // 最后段号=0
            tsData[tsOffset++] = 0x00;      // 节目号高8位
            tsData[tsOffset++] = 0x01;      // 节目号低8位
            tsData[tsOffset++] = (byte)0xE1; // 保留位=111, PMT PID高5位=0
            tsData[tsOffset++] = 0x00;      // PMT PID低8位=0 (PMT的PID设为0x100)
            
            // CRC32 (使用固定值)
            tsData[tsOffset++] = 0x2A;
            tsData[tsOffset++] = (byte)0xB1;
            tsData[tsOffset++] = 0x04;
            tsData[tsOffset++] = 0x65;
            
            // 填充PAT包剩余部分
            while (tsOffset % TS_PACKET_SIZE != 0) {
                tsData[tsOffset++] = (byte)0xFF;
            }
            
            // 2. 添加PMT包
            tsData[tsOffset++] = SYNC_BYTE; // 同步字节 0x47
            tsData[tsOffset++] = 0x50;      // 负载单元起始指示符=1, PID高5位=0x10
            tsData[tsOffset++] = 0x00;      // PID低8位=0 (PMT的PID设为0x100)
            tsData[tsOffset++] = 0x10;      // 仅有效载荷=1, 连续计数器=0
            
            // PMT表数据 (简化版)
            tsData[tsOffset++] = 0x00;      // 指针字段
            tsData[tsOffset++] = 0x02;      // 表ID=2 (PMT)
            tsData[tsOffset++] = (byte)0xB0; // 段语法指示符=1, 私有位=0, 保留位=11, 段长度高4位=0
            tsData[tsOffset++] = 0x12;      // 段长度低8位=18
            tsData[tsOffset++] = 0x00;      // 节目号高8位
            tsData[tsOffset++] = 0x01;      // 节目号低8位
            tsData[tsOffset++] = (byte)0xC1; // 保留位=11, 版本号=0, 当前/下一指示符=1
            tsData[tsOffset++] = 0x00;      // 段号=0
            tsData[tsOffset++] = 0x00;      // 最后段号=0
            tsData[tsOffset++] = (byte)0xE1; // PCR PID高5位=0
            tsData[tsOffset++] = 0x01;      // PCR PID低8位=1 (PCR PID设为0x101)
            tsData[tsOffset++] = (byte)0xF0; // 保留位=1111, 节目信息长度高4位=0
            tsData[tsOffset++] = 0x00;      // 节目信息长度低8位=0
            
            // 视频流信息
            tsData[tsOffset++] = 0x1B;      // 流类型=0x1B (H.264)
            tsData[tsOffset++] = (byte)0xE1; // 保留位=111, PID高5位=0
            tsData[tsOffset++] = 0x01;      // PID低8位=1 (视频PID设为0x101)
            tsData[tsOffset++] = (byte)0xF0; // 保留位=1111, ES信息长度高4位=0
            tsData[tsOffset++] = 0x00;      // ES信息长度低8位=0
            
            // CRC32 (使用固定值)
            tsData[tsOffset++] = 0x2F;
            tsData[tsOffset++] = 0x44;
            tsData[tsOffset++] = 0x6A;
            tsData[tsOffset++] = 0x24;
            
            // 填充PMT包剩余部分
            while (tsOffset % TS_PACKET_SIZE != 0) {
                tsData[tsOffset++] = (byte)0xFF;
            }
            
            // 3. 添加视频数据包
            int h264Offset = 0;
            int continuityCounter = 0;
            boolean firstPacket = true;
            
            while (h264Offset < h264Data.length) {
                // 确保每个包都以同步字节开头
                tsData[tsOffset++] = SYNC_BYTE; // 同步字节 0x47
                
                // 负载单元起始指示符 + PID
                tsData[tsOffset++] = (byte)(firstPacket ? 0x41 : 0x01); // 第一个包设置负载单元起始指示符=1, PID高5位=0
                tsData[tsOffset++] = 0x01;      // PID低8位=1 (视频PID设为0x101)
                
                // 适应域控制 + 连续计数器
                tsData[tsOffset++] = (byte)(0x10 | (continuityCounter & 0x0F)); // 仅有效载荷=1, 连续计数器
                
                // 计算本次要复制的数据长度
                int bytesToCopy = Math.min(h264Data.length - h264Offset, payloadSize);
                
                // 复制H.264数据
                System.arraycopy(h264Data, h264Offset, tsData, tsOffset, bytesToCopy);
                tsOffset += bytesToCopy;
                
                // 填充剩余部分
                while (tsOffset % TS_PACKET_SIZE != 0) {
                    tsData[tsOffset++] = (byte)0xFF;
                }
                
                // 更新状态
                h264Offset += bytesToCopy;
                firstPacket = false;
                continuityCounter = (continuityCounter + 1) & 0x0F;
            }
            
            // 如果没有用完所有分配的空间，裁剪数组
            if (tsOffset < tsData.length) {
                byte[] result = new byte[tsOffset];
                System.arraycopy(tsData, 0, result, 0, tsOffset);
                return result;
            }
            
            return tsData;
        } catch (Exception e) {
            logger.error("创建简单MPEG-TS数据失败: {}", e.getMessage(), e);
            return new byte[0];
        }
    }
    
    /**
     * 创建PAT包
     */
    private byte[] createPATPacket() {
        byte[] pat = new byte[TS_PACKET_SIZE];
        
        // TS头部
        pat[0] = SYNC_BYTE; // 同步字节 0x47
        pat[1] = 0x40; // 负载单元起始指示符=1, PID高5位=0
        pat[2] = 0x00; // PID低8位=0 (PAT的PID固定为0)
        pat[3] = 0x10; // 仅有效载荷=1, 连续计数器=0
        
        // 指针字段
        pat[4] = 0x00; // 指针字段值为0，表示紧跟着就是表数据
        
        // PAT表
        pat[5] = 0x00; // 表ID=0 (PAT)
        pat[6] = (byte)0xB0; // 段语法指示符=1, 私有位=0, 保留位=11, 段长度高4位=0
        pat[7] = 0x0D; // 段长度低8位=13 (后面还有13字节)
        
        pat[8] = 0x00; // 传输流ID高8位
        pat[9] = 0x01; // 传输流ID低8位
        
        pat[10] = (byte)0xC1; // 保留位=11, 版本号=0, 当前/下一指示符=1
        pat[11] = 0x00; // 段号=0
        pat[12] = 0x00; // 最后段号=0
        
        // 节目号和PMT PID
        pat[13] = 0x00; // 节目号高8位=0
        pat[14] = 0x01; // 节目号低8位=1
        pat[15] = (byte)0xE0; // 保留位=111, PMT PID高5位=0
        pat[16] = 0x01; // PMT PID低8位=1 (PMT的PID设为1)
        
        // CRC32
        int crc = calculateCRC32(pat, 5, 12);
        pat[17] = (byte)((crc >> 24) & 0xFF);
        pat[18] = (byte)((crc >> 16) & 0xFF);
        pat[19] = (byte)((crc >> 8) & 0xFF);
        pat[20] = (byte)(crc & 0xFF);
        
        // 填充
        Arrays.fill(pat, 21, TS_PACKET_SIZE, (byte)0xFF);
        
        return pat;
    }
    
    /**
     * 创建PMT包
     */
    private byte[] createPMTPacket() {
        byte[] pmt = new byte[TS_PACKET_SIZE];
        
        // TS头部
        pmt[0] = SYNC_BYTE; // 同步字节 0x47
        pmt[1] = 0x40; // 负载单元起始指示符=1, PID高5位=0
        pmt[2] = 0x01; // PID低8位=1 (PMT的PID设为1)
        pmt[3] = 0x10; // 仅有效载荷=1, 连续计数器=0
        
        // 指针字段
        pmt[4] = 0x00; // 指针字段值为0，表示紧跟着就是表数据
        
        // PMT表
        pmt[5] = 0x02; // 表ID=2 (PMT)
        pmt[6] = (byte)0xB0; // 段语法指示符=1, 私有位=0, 保留位=11, 段长度高4位=0
        pmt[7] = 0x12; // 段长度低8位=18 (后面还有18字节)
        
        pmt[8] = 0x00; // 节目号高8位=0
        pmt[9] = 0x01; // 节目号低8位=1
        
        pmt[10] = (byte)0xC1; // 保留位=11, 版本号=0, 当前/下一指示符=1
        pmt[11] = 0x00; // 段号=0
        pmt[12] = 0x00; // 最后段号=0
        
        pmt[13] = 0x01; // PCR PID高5位=0 (与视频PID相同)
        pmt[14] = 0x00; // PCR PID低8位=0
        
        pmt[15] = (byte)0xF0; // 保留位=1111, 节目信息长度高4位=0
        pmt[16] = 0x00; // 节目信息长度低8位=0 (无节目信息描述符)
        
        // 视频流信息
        pmt[17] = 0x1B; // 流类型=0x1B (H.264)
        pmt[18] = 0x01; // 保留位=000, PID高5位=1
        pmt[19] = 0x00; // PID低8位=0 (视频PID设为0x100)
        pmt[20] = (byte)0xF0; // 保留位=1111, ES信息长度高4位=0
        pmt[21] = 0x00; // ES信息长度低8位=0 (无ES信息描述符)
        
        // CRC32
        int crc = calculateCRC32(pmt, 5, 17);
        pmt[22] = (byte)((crc >> 24) & 0xFF);
        pmt[23] = (byte)((crc >> 16) & 0xFF);
        pmt[24] = (byte)((crc >> 8) & 0xFF);
        pmt[25] = (byte)(crc & 0xFF);
        
        // 填充
        Arrays.fill(pmt, 26, TS_PACKET_SIZE, (byte)0xFF);
        
        return pmt;
    }
    
    /**
     * 计算CRC32值
     */
    private int calculateCRC32(byte[] data, int offset, int length) {
        int crc = 0xFFFFFFFF;
        for (int i = offset; i < offset + length; i++) {
            crc ^= (data[i] & 0xFF) << 24;
            for (int j = 0; j < 8; j++) {
                if ((crc & 0x80000000) != 0) {
                    crc = (crc << 1) ^ 0x04C11DB7;
                } else {
                    crc <<= 1;
                }
            }
        }
        return crc;
    }
    
    /**
     * 验证生成的MPEG-TS数据
     */
    private void validateMpegTSData(byte[] tsData) {
        int validPackets = 0;
        int invalidPackets = 0;
        
        for (int i = 0; i < tsData.length; i += TS_PACKET_SIZE) {
            if (i + TS_PACKET_SIZE <= tsData.length) {
                if (tsData[i] == SYNC_BYTE) {
                    validPackets++;
                } else {
                    invalidPackets++;
                    logger.warn("无效的TS包在偏移量 {}: 起始字节 0x{} (应为 0x47)", 
                        i, String.format("%02X", tsData[i] & 0xFF));
                }
            }
        }
        
        logger.debug("MPEG-TS数据验证: 总包数 {}, 有效包 {}, 无效包 {}", 
            validPackets + invalidPackets, validPackets, invalidPackets);
        
        if (invalidPackets > 0) {
            logger.warn("警告: 生成的MPEG-TS数据包含 {} 个无效包", invalidPackets);
        }
    }

    /**
     * 强制修复MPEG-TS数据，确保每个TS包都以同步字节开头
     */
    private byte[] forceFixMpegTSData(byte[] tsData) {
        if (tsData == null || tsData.length < TS_PACKET_SIZE) {
            return tsData;
        }
        
        // 检查是否需要修复
        boolean needFix = false;
        int validPackets = 0;
        int totalPackets = tsData.length / TS_PACKET_SIZE;
        
        for (int i = 0; i < tsData.length; i += TS_PACKET_SIZE) {
            if (i + TS_PACKET_SIZE <= tsData.length && tsData[i] == SYNC_BYTE) {
                validPackets++;
            }
        }
        
        // 如果所有包都有效，不需要修复
        if (validPackets == totalPackets) {
            return tsData;
        }
        
        logger.info("需要修复MPEG-TS数据: {}/{} 有效包", validPackets, totalPackets);
        
        // 查找所有同步字节位置
        List<Integer> syncPositions = new ArrayList<>();
        for (int i = 0; i < tsData.length; i++) {
            if (tsData[i] == SYNC_BYTE) {
                syncPositions.add(i);
            }
        }
        
        // 如果没有找到同步字节，无法修复
        if (syncPositions.isEmpty()) {
            logger.warn("无法修复MPEG-TS数据: 未找到同步字节");
            return tsData;
        }
        
        // 尝试找到一个有效的TS包间隔
        int validInterval = -1;
        Map<Integer, Integer> intervalCounts = new HashMap<>();
        
        for (int i = 1; i < syncPositions.size(); i++) {
            int interval = syncPositions.get(i) - syncPositions.get(i-1);
            intervalCounts.put(interval, intervalCounts.getOrDefault(interval, 0) + 1);
        }
        
        // 找出出现次数最多的间隔
        int maxCount = 0;
        for (Map.Entry<Integer, Integer> entry : intervalCounts.entrySet()) {
            if (entry.getValue() > maxCount) {
                maxCount = entry.getValue();
                validInterval = entry.getKey();
            }
        }
        
        // 如果找到了有效间隔，且接近TS_PACKET_SIZE
        if (validInterval > 0 && Math.abs(validInterval - TS_PACKET_SIZE) <= 4) {
            logger.info("检测到有效的TS包间隔: {} 字节", validInterval);
            
            // 创建新的TS数据，每个包都以同步字节开头
            ByteArrayOutputStream fixedData = new ByteArrayOutputStream();
            
            // 从第一个同步字节开始
            int startPos = syncPositions.get(0);
            
            // 复制每个TS包
            while (startPos + TS_PACKET_SIZE <= tsData.length) {
                // 确保包的第一个字节是同步字节
                byte[] packet = new byte[TS_PACKET_SIZE];
                packet[0] = SYNC_BYTE;
                
                // 复制剩余数据
                System.arraycopy(tsData, startPos + 1, packet, 1, TS_PACKET_SIZE - 1);
                
                // 添加到输出
                try {
                    fixedData.write(packet);
                } catch (IOException e) {
                    logger.error("写入修复数据时出错", e);
                }
                
                // 移动到下一个包
                startPos += validInterval;
            }
            
            byte[] result = fixedData.toByteArray();
            logger.info("MPEG-TS数据修复完成: 原始大小 {} 字节, 修复后大小 {} 字节", 
                tsData.length, result.length);
            
            return result;
        } else {
            // 无法确定有效间隔，使用标准修复方法
            logger.warn("无法确定有效的TS包间隔，使用标准修复方法");
            
            // 创建新的TS数据
            ByteArrayOutputStream fixedData = new ByteArrayOutputStream();
            
            // 从每个同步字节位置开始，尝试提取一个完整的TS包
            for (int pos : syncPositions) {
                if (pos + TS_PACKET_SIZE <= tsData.length) {
                    byte[] packet = new byte[TS_PACKET_SIZE];
                    System.arraycopy(tsData, pos, packet, 0, TS_PACKET_SIZE);
                    
                    try {
                        fixedData.write(packet);
                    } catch (IOException e) {
                        logger.error("写入修复数据时出错", e);
                    }
                }
            }
            
            byte[] result = fixedData.toByteArray();
            if (result.length > 0) {
                logger.info("MPEG-TS数据修复完成: 原始大小 {} 字节, 修复后大小 {} 字节", 
                    tsData.length, result.length);
                return result;
            } else {
                logger.warn("修复失败，返回原始数据");
                return tsData;
            }
        }
    }
} 