package com.example.demo.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Pattern;

public class AddressRequest {

    @NotBlank
    private String city;

    @Pattern(regexp = "^[0-9]{6}$")
    private String zipCode;
}
