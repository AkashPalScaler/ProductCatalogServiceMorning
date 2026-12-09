package com.scaler.productcatalogservice.services;

import com.scaler.productcatalogservice.clients.GroqClient;
import com.scaler.productcatalogservice.dtos.GroqChatResponseDto;
import com.scaler.productcatalogservice.models.Product;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.restclient.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
public class PitchService {

    private final static String MODEL = "openai/gpt-oss-20b";
    private final static String REASONING_EFFORT = "low";
    private final static Integer MAX_TOKEN = 300;
    private final static String SYSTEM_PROMPT = "You are a marketing copywriter for ShopNest, an online store. You write short push notifications that make people want to open the app.";

    private final GroqClient groqClient;
    public PitchService(GroqClient groqClient) {
        this.groqClient = groqClient;
    }

    public String generatePitch(Product product){
        try{

            Map<String, Object> body = Map.of(
                    "model",  MODEL,
                    "reasoning_effort", REASONING_EFFORT,
                    "max_completion_tokens",  MAX_TOKEN,
                    "messages" , List.of(
                            Map.of(
                                    "role", "system",
                                    "content", SYSTEM_PROMPT

                            ),
                            Map.of(
                                    "role", "user",
                                    "content", promptBuilder(product)

                            )));

            String pitch = "Dummy pitch";
            GroqChatResponseDto responseDto = this.groqClient.chat(body);
            if(responseDto != null && responseDto.getChoices() != null && !responseDto.getChoices().isEmpty()
                    && responseDto.getChoices().get(0).getMessage() != null) {
                return responseDto.getChoices().get(0).getMessage().getContent();
            }
            return pitch;
        }catch (Exception e){
            System.out.println("PitchService generatePitch Exception: " + e.getMessage());
            return "Dummy pitch"; // New arrival + product name + "Get yours now!"
        }
    }

    private String promptBuilder(Product product){
        return """
                Write ONE push notification for this product.
                Rules:
                - Maximum 25 words.
                - Mention the price.
                - At most one emoji.
                - No hashtags.
                - Reply with only the notification text.
                
                Product: %s
                Category: %s
                Price: %s
                Details: %s
                """.formatted(product.getName(), product.getCategory().getName(),product.getPrice(), product.getDescription());
    }

}
