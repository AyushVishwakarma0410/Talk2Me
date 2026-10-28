package com.example.demo;
// Initially
//public class ChatMessage {
//        private String sender;
//        private String content;
//
//        // Default Constructor -> The "blank" Slip
//        ChatMessage(){}
//
//        // Constructor with fields -> The filled slip
//        public ChatMessage(String sender, String content){
//            this.sender = sender;
//            this.content = content;
//        }
//
//        // Getters and Setters (How the Waiter reads/ writes on the slip)
//        public String getSender()
//        {
//            return sender;
//        }
//
//        public void setSender(String sender){
//            this.sender = sender;
//        }
//        public String getContent() {
//            return content;
//        }
//        public void setContent(String content) {
//            this.content = content;
//        }
//}


 ///  DAY 3 -> adding JPA repo and making db
 ///  After months date 13 august : Added time stamps

import jakarta.persistence.*;
import org.aspectj.bridge.Message;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Entity // This creates the "Messages" table in the DB
public class ChatMessage {


    //Enum to differentiate message types
    public enum MessageType{
        CHAT,
        JOIN,
        LEAVE
    }



    @Id // Primary Key
    @GeneratedValue(strategy = GenerationType.IDENTITY) // Auto-increment (1, 2, 3...)
    private Long id;

    private String sender;
    private String content;


    @Enumerated(EnumType.STRING)
    private MessageType type = MessageType.CHAT; // Default to CHAT

    // NEW: The time the message was created
    private LocalDateTime timestamp;

    // 1. Default Constructor (Required by JPA)
    public ChatMessage() {
        this.timestamp = LocalDateTime.now();
    }

    public ChatMessage(String sender, String content, MessageType type) {
        this();
        this.sender = sender;
        this.content = content;
        this.type = type;
    }

    // Add a helper method to get a "Pretty" time string
    public String getFormattedTime() {
        if (this.timestamp == null) {
            return "";
        }
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("HH:mm");
        return timestamp.format(formatter);
    }
    // Inside ChatMessage.java, add this field:
    private java.util.Set<String> activeUsers;

    // And add its getter/setter:
    public java.util.Set<String> getActiveUsers() { return activeUsers; }
    public void setActiveUsers(java.util.Set<String> activeUsers) { this.activeUsers = activeUsers; }


    // Getters and Setters
    public MessageType getType(){return type;}
    public void setType(MessageType type) { this.type = type; }

    public LocalDateTime getTimestamp(){return timestamp;}
    public void setTimestamp(LocalDateTime timestamp){ this.timestamp = timestamp;}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getSender() { return sender; }
    public void setSender(String sender) { this.sender = sender; }

    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
}