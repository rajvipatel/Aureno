package com.example.aureno.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class ProductController {
    private final ObjectMapper objectMapper;


    public ProductController(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }


    @GetMapping("/")
    public String goHome() {
        return "index";
    }

    @GetMapping("/transaction-success")
    public String transactionSuccess() {
        return "transaction-success";
    }

}