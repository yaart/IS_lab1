package com.example.islab1.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SpaController {

    @GetMapping(value = {"/", "/ops"})
    public String forward() {
        return "forward:/index.html";
    }
}
