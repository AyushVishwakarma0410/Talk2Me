package com.example.demo.Configuration;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;


@Configuration
@EnableWebSocketMessageBroker// 1. Tells Spring: "Turn on the Intercom system"
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry){
        // Add .withSockJS() at the very end of the chain
        registry.addEndpoint("/chat-socket")
                .setAllowedOriginPatterns("*") // Change .setAllowedOrigins to .setAllowedOriginPatterns
                .withSockJS();
    }
    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // 3. The "Prefix" for sending messages TO the server
        registry.setApplicationDestinationPrefixes("/app");

        // 4. The "Topic" where users LISTEN for new messages
        registry.enableSimpleBroker("/topic");
    }
}
