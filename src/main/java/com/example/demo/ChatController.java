package com.example.demo;


import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;

import org.springframework.messaging.handler.annotation.MessageMapping;


import java.util.List;
/*

Your interface

ChatRepository
      ↓
extends JpaRepository
      ↓
Spring Data JPA detects it
      ↓
Spring creates an implementation/proxy at runtime
      ↓
That implementation is registered as a Spring Bean
      ↓
@Autowired can inject it


*/


//////////////////////////////////////////////////////////////////////////////////////////////////////////////////////
//
//@RestController // Tells Spring: "Listen for web requests"
//public class ChatController {
//
//
//    @Autowired // Spring, give me the Chef service object !"
//    private ChatService chatService;
//
//
////    //1. Send a message
//    // The customer "Sends" a message
//    @PostMapping("/send")
//    public String receiveMessage(@RequestBody ChatMessage message){
//        chatService.processMessage(message);
//        return "Message added to history!";
//    }
//
////    // 2. Get all messages
//    // The customer "Asks" for the history
//    @GetMapping("/history")
//    public List<ChatMessage> showHistory() {
//        // The Waiter asks the Chef for the list and returns it
//        return chatService.getFullHistory();
//    }

//}


//You used @PostMapping. You sent a message, and the server said "Got it!" (1-to-1).
/// /////////////////////////////////////////////////////////////////////////////////////////////////////////////////

//You use @MessageMapping. You send a message, and the server immediately shouts it out to every single person connected to the /topic/messages loudspeaker (1-to-Many).







//
//
//@Controller// Note: We use @Controller here, not @RestController
//public class ChatController {
//    @Autowired
//    private ChatService chatService; // 1> Bring in the Chef (The Memory)
//
//    //1. The "In-box" : when a user sends to /app/hello
//    @MessageMapping("/hello")
//    // 2. The "Loudspeaker": Broadcast to everyone listening on /topic/messages
//    @SendTo("/topic/messages")
//    public ChatMessage broadcast(ChatMessage message){
//        chatService.processMessage(message);// 2> Save it to the ArrayList BEFORE shouting it out
//        message.setContent(message.getContent() + " (LIVE)");
//
//        // This 'return' is what actually sends the message out the Loudspeaker
//        return message;
//    }

@RestController
public class ChatController {


    // before it was field injection
//    @Autowired
    private final ChatService chatService;


    // now its constructor injection, why ?
    // because now a Chat controller obj cannot be created with chatService object
    // this helps in unit testing.
    ChatController(ChatService chatService){
        this.chatService = chatService;
    }


    // --- WEBSOCKET PART ---
    @MessageMapping("/hello")
    @SendTo("/topic/messages")
    public ChatMessage broadcast(ChatMessage message){
        chatService.processMessage(message); // Save it!
        message.setContent(message.getContent() + " (LIVE)");
        return message;
    }

    // --- HISTORY PART (Add this back) ---
    @GetMapping("/history")
    @ResponseBody // Important: This tells Spring to return Data, not an HTML page
    public List<ChatMessage> getHistory() {
        return chatService.getFullHistory();
    }

    // NEW: Handles user joining and saves username to WebSocket session
    @MessageMapping("/chat.addUser")
    @SendTo("/topic/messages")
    public ChatMessage addUser(@Payload ChatMessage message, SimpMessageHeaderAccessor headerAccessor) {
        // Add username in web socket session
        headerAccessor.getSessionAttributes().put("username", message.getSender());
        message.setType(ChatMessage.MessageType.JOIN);
        message.setContent(message.getSender() + " joined the chat!");

        // Save the event to DB
        chatService.processMessage(message);
        return message;
    }
}
