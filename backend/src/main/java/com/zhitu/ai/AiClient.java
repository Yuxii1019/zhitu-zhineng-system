package com.zhitu.ai;
import java.util.Optional;
public interface AiClient { Optional<String> complete(String system,String user); boolean enabled(); }
