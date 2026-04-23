package com.example.demo.dto;

import javax.validation.Valid;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.Size;
import java.util.List;

public class CreateUserRequest {

    @NotBlank
    @Size(max = 32)
    private String name;

    @NotEmpty
    private List<Long> roleIds;

    @Valid
    private AddressRequest address;

    private Integer gender;
}
