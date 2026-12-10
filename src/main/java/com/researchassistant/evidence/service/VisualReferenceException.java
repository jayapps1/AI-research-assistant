package com.researchassistant.evidence.service;

public class VisualReferenceException extends com.researchassistant.common.error.CodedApiException {
    public VisualReferenceException(String code,String message) {
        super(org.springframework.http.HttpStatus.BAD_REQUEST,code,message,java.util.Map.of(),null);
    }
}
