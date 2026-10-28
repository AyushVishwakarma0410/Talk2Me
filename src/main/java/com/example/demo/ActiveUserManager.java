package com.example.demo;

import org.springframework.stereotype.Component;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

@Component
public class ActiveUserManager {
    // Thread-safe set to store active usernames
    private final Set<String> activeUsers = Collections.synchronizedSet(new HashSet<>());

    public void addUser(String username) {
        if (username != null && !username.trim().isEmpty()) {
            activeUsers.add(username);
        }
    }

    public void removeUser(String username) {
        if (username != null) {
            activeUsers.remove(username);
        }
    }

    public Set<String> getActiveUsers() {
        synchronized (activeUsers) {
            return new HashSet<>(activeUsers);
        }
    }
}