package com.example.demo.service;

import com.example.demo.dto.CreateUserRequest;

public class UserService {

    public Long createUser(CreateUserRequest request) {
        return validateAndCreate(request);
    }

    private Long validateAndCreate(CreateUserRequest request) {
        if (request == null) {
            return 0L;
        }
        return 1L;
    }
}
