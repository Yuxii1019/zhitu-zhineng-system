package com.zhitu.ai;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import java.util.*;
@Component
public class OpenAiCompatibleClient implements AiClient {
 private final RestClient client; private final ObjectMapper mapper; private final boolean enabled; private final String apiKey; private final String model;
 public OpenAiCompatibleClient(RestClient.Builder builder,ObjectMapper mapper,@Value("${app.ai.base-url}")String base,@Value("${app.ai.api-key:}")String key,@Value("${app.ai.model:qwen-plus}")String model,@Value("${app.ai.enabled:false}")boolean enabled){this.client=builder.baseUrl(base).build();this.mapper=mapper;this.apiKey=key;this.model=model;this.enabled=enabled&&!key.isBlank();}
 @Override public boolean enabled(){return enabled;}
 @SuppressWarnings("unchecked") @Override public Optional<String> complete(String system,String user){if(!enabled)return Optional.empty();try{
  Map<String,Object>body=Map.of("model",model,"temperature",0.1,"messages",List.of(Map.of("role","system","content",system),Map.of("role","user","content",user)));
  Map<String,Object>r=client.post().uri("/chat/completions").header("Authorization","Bearer "+apiKey).body(body).retrieve().body(Map.class);
  List<Map<String,Object>>choices=(List<Map<String,Object>>)r.get("choices");Map<String,Object>msg=(Map<String,Object>)choices.get(0).get("message");return Optional.ofNullable((String)msg.get("content"));
 }catch(Exception e){return Optional.empty();}}
}
