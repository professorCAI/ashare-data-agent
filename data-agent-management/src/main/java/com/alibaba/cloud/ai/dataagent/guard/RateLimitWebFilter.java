/*
 * Copyright 2024-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.alibaba.cloud.ai.dataagent.guard;

import java.time.Duration;
import java.util.Optional;

import reactor.core.publisher.Mono;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

/**
 * 针对 /api/stream/search 的固定窗口限流：每 IP 每分钟 N 次（默认 10），超出 429。
 */
@Component
public class RateLimitWebFilter implements WebFilter, Ordered {

	private final StringRedisTemplate redis;

	private final int perMinute;

	public RateLimitWebFilter(StringRedisTemplate redis,
			@Value("${data-agent.guard.rate-limit-per-minute:10}") int perMinute) {
		this.redis = redis;
		this.perMinute = perMinute;
	}

	@Override
	public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
		String path = exchange.getRequest().getPath().value();
		if (!path.startsWith("/api/stream/search")) {
			return chain.filter(exchange);
		}
		String ip = Optional.ofNullable(exchange.getRequest().getRemoteAddress())
			.map(a -> a.getAddress().getHostAddress())
			.orElse("unknown");
		String key = "rl:" + ip + ":" + (System.currentTimeMillis() / 60000);
		Long n = redis.opsForValue().increment(key);
		if (n != null && n == 1L) {
			redis.expire(key, Duration.ofMinutes(1));
		}
		if (n != null && n > perMinute) {
			exchange.getResponse().setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
			return exchange.getResponse().setComplete();
		}
		return chain.filter(exchange);
	}

	@Override
	public int getOrder() {
		return -100;
	}

}
