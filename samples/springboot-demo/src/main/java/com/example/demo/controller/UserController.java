package com.example.demo.controller;

import com.example.demo.dto.CreateUserRequest;
import com.example.demo.dto.QueryUserRequest;
import com.example.demo.service.UserService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.Valid;

@Validated
@RestController
@RequestMapping("/users")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public Long createUser(@Valid @RequestBody CreateUserRequest request,
                           @RequestHeader(value = "tenant-id", required = false) String tenantId) {
        return userService.createUser(request);
    }

    @GetMapping("/{id}")
    public String getUser(@PathVariable("id") Long id,
                          @RequestParam(value = "verbose", required = false) Boolean verbose) {
        return "ok";
    }

    @GetMapping("/search")
    public String search(QueryUserRequest request) {
        return "ok";
    }
}
