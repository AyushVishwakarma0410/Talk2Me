package com.example.demo.Exception;

public class RoomHostConflictException extends RuntimeException {
    public RoomHostConflictException(String message) {
        super(message);
    }
}