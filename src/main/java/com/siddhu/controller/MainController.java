package com.siddhu.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class MainController {
    
    @GetMapping("/")
    public String index() {
        return "redirect:/index.html";
    }
    
    @GetMapping("/jsmpeg")
    public String jsmpegPlayer() {
        return "redirect:/jsmpeg_player.html";
    }
    
    @GetMapping("/hls")
    public String hlsPlayer() {
        return "redirect:/hls_player.html";
    }
    
    @GetMapping("/direct")
    public String directPlayer() {
        return "redirect:/direct_player.html";
    }
} 