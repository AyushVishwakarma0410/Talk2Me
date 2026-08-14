package com.example.demo;


///  DAY 3
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ChatRepository extends JpaRepository<ChatMessage, Long> {
    // Spring Boot automatically implements save(), findAll(), delete(), etc.
}