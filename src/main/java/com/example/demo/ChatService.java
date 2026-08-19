package com.example.demo;


import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

//@Service // tells Spring that "This is the chef"
//public class ChatService {
//
//
//    // Our kitchen Counter ( our in memory database)
//    // Every message sent will be added here
//    private List<ChatMessage> allMessages = new ArrayList<>();
//
//
//    public void processMessage(ChatMessage message){
//
////////////////////////////////////// read only when revising //////////////////////////////////////////////////////
//
//        // The chef used the model GETTER to read the message present in the waiter's slip
////        String originalContent = message.getContent();
////
////        //The chef uses a Setter to modify the slip (Adding "Processed : ")
////        message.setContent("Processed : "+ originalContent);
////
////        System.out.println("Chef is done with the message");
////
////
////
////
////        // Moving forward -> storing messages in ram temporarily
////        // Add the waiter slip to our list
////        messageHistory.add(message);
////
////        System.out.println("Total Message in history :" + + messageHistory.size());
////
////
//
//
//
//
////////////////////////////////////////////////////////////////////////////////////////////////////////////////////////
//
//
//        // 1. The Chef reads the slip (Getter)
//        System.out.println("New message from: " + message.getSender());
//
//        // 2. The Chef saves the slip to the stack
//        allMessages.add(message);
//
//    }
//
////    public List<ChatMessage> getAllMessages(){
////        return messageHistory;
////    }
//    // A way for the Waiter to see the whole stack later
//    public List<ChatMessage> getFullHistory() {
//        return allMessages;
//    }
//}
@Service
public class ChatService {

//    @Autowired
    private final ChatRepository chatRepository; // The Filing Cabinet

    ChatService(ChatRepository chatRepository){
        this.chatRepository = chatRepository;

    }


    public void processMessage(ChatMessage message) {
        // Instead of allMessages.add(message)...
        chatRepository.save(message); // Saves to the DB!
    }

    public List<ChatMessage> getFullHistory() {
        // Instead of returning the ArrayList...
        return chatRepository.findAll(); // Fetches everything from the DB!
    }
}