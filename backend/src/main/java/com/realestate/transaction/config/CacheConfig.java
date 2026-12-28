package com.realestate.transaction.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

/** 조회 응답을 메모리에 담아 두는 기능을 켠다. 무엇을 얼마 동안 담는지는 application.properties 의 spring.cache 에 있다. */
@Configuration
@EnableCaching
public class CacheConfig {
}
