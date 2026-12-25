package com.example.demo;

import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class ActiveUserManager {

    private final ConcurrentHashMap<String, Set<String>> roomUsers = new ConcurrentHashMap<>();

    private String normalizeRoom(String roomId) {
        return (roomId == null || roomId.isBlank()) ? "general" : roomId.trim().toLowerCase();
    }

    public void addUser(String roomId, String username) {
        if (username == null || username.isBlank()) return;
        String room = normalizeRoom(roomId);
        roomUsers
                .computeIfAbsent(room, k -> Collections.synchronizedSet(new LinkedHashSet<>()))
                .add(username.trim());
    }

    public void removeUser(String roomId, String username) {
        if (username == null) return;
        String room = normalizeRoom(roomId);
        Set<String> users = roomUsers.get(room);
        if (users != null) {
            users.remove(username.trim());
            if (users.isEmpty()) {
                roomUsers.remove(room, users);
            }
        }
    }

    public Set<String> getActiveUsers(String roomId) {
        String room = normalizeRoom(roomId);
        Set<String> users = roomUsers.get(room);
        if (users == null) return Set.of();
        synchronized (users) {
            return new LinkedHashSet<>(users);
        }
    }
}